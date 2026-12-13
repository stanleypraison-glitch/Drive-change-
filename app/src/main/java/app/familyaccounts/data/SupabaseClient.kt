package app.familyaccounts.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A problem the user should see, already worded for them. */
class ApiException(message: String, val status: Int = 0) : Exception(message)

/** The saved sign-in is gone or no longer accepted; the user has to sign in again. */
class SignedOutException : Exception("Please sign in again.")

@Serializable
data class Session(
    val accessToken: String,
    val refreshToken: String,
    /** Unix seconds. */
    val expiresAt: Long,
    val userId: String,
    val email: String,
    val displayName: String = "",
)

/** Keeps the signed-in session in private app storage. */
class SessionStore(context: Context, private val json: Json, prefsName: String = "session") {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val _session = MutableStateFlow(load())
    val session: StateFlow<Session?> = _session

    private fun load(): Session? = prefs.getString("session", null)?.let {
        runCatching { json.decodeFromString(Session.serializer(), it) }.getOrNull()
    }

    fun save(session: Session?) {
        prefs.edit().apply {
            if (session == null) remove("session") else putString("session", json.encodeToString(Session.serializer(), session))
        }.apply()
        _session.value = session
    }
}

/**
 * A small client for the two Supabase services the app needs:
 * Auth (email + password accounts) and the REST API over the database.
 */
class SupabaseClient(
    baseUrl: String,
    private val apiKey: String,
    private val store: SessionStore,
    private val json: Json,
) {
    private val baseUrl = baseUrl.trimEnd('/')
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json".toMediaType()
    private val refreshLock = Mutex()

    val isConfigured: Boolean = this.baseUrl.startsWith("https://") && apiKey.isNotBlank()

    // ---------------------------------------------------------------- Auth

    /** Returns the new session, or null when Supabase wants the email confirmed first. */
    suspend fun signUp(email: String, password: String, displayName: String): Session? {
        val body = buildJsonObject {
            put("email", email)
            put("password", password)
            putJsonObject("data") { put("display_name", displayName) }
        }
        val res = call(authRequest("signup", body))
        val obj = json.parseToJsonElement(res).jsonObject
        if (obj["access_token"] == null) return null
        return parseSession(obj).also { store.save(it) }
    }

    suspend fun signIn(email: String, password: String): Session {
        val body = buildJsonObject {
            put("email", email)
            put("password", password)
        }
        val res = call(authRequest("token?grant_type=password", body))
        return parseSession(json.parseToJsonElement(res).jsonObject).also { store.save(it) }
    }

    suspend fun signOut() {
        val session = store.session.value
        store.save(null)
        if (session != null) {
            // Best effort: tell the server to revoke the refresh token.
            runCatching {
                call(
                    Request.Builder().url("$baseUrl/auth/v1/logout")
                        .header("apikey", apiKey)
                        .header("Authorization", "Bearer ${session.accessToken}")
                        .post("{}".toRequestBody(jsonType)).build()
                )
            }
        }
    }

    private fun authRequest(path: String, body: JsonObject): Request =
        Request.Builder().url("$baseUrl/auth/v1/$path")
            .header("apikey", apiKey)
            .post(body.toString().toRequestBody(jsonType))
            .build()

    private fun parseSession(obj: JsonObject): Session {
        val user = obj["user"]?.jsonObject ?: throw ApiException("Unexpected reply from the server.")
        val meta = user["user_metadata"] as? JsonObject
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600
        return Session(
            accessToken = obj.string("access_token"),
            refreshToken = obj.string("refresh_token"),
            expiresAt = obj["expires_at"]?.jsonPrimitive?.longOrNull ?: (System.currentTimeMillis() / 1000 + expiresIn),
            userId = user.string("id"),
            email = user["email"]?.jsonPrimitive?.contentOrNull ?: "",
            displayName = meta?.get("display_name")?.jsonPrimitive?.contentOrNull ?: "",
        )
    }

    /** A session whose access token is good for at least another minute. */
    private suspend fun validSession(forceRefresh: Boolean = false): Session = refreshLock.withLock {
        val current = store.session.value ?: throw SignedOutException()
        val now = System.currentTimeMillis() / 1000
        if (!forceRefresh && current.expiresAt - now > 60) return current
        val body = buildJsonObject { put("refresh_token", current.refreshToken) }
        val res = try {
            call(authRequest("token?grant_type=refresh_token", body))
        } catch (e: ApiException) {
            if (e.status in 400..499) {
                // The refresh token was revoked or expired: only a new sign-in helps.
                store.save(null)
                throw SignedOutException()
            }
            throw e
        }
        val fresh = parseSession(json.parseToJsonElement(res).jsonObject)
            .let { if (it.displayName.isBlank()) it.copy(displayName = current.displayName) else it }
        store.save(fresh)
        fresh
    }

    // ---------------------------------------------------------------- Database (PostgREST)

    /** GET /rest/v1/{table}?{params}; returns the JSON array text. */
    suspend fun select(table: String, params: List<Pair<String, String>>): String {
        val url = restUrl(table, params)
        return authed { token -> Request.Builder().url(url).bearer(token).get().build() }
    }

    /** Inserts rows, or updates them when the id already exists. */
    suspend fun upsert(table: String, rowsJson: String) {
        val url = restUrl(table, emptyList())
        authed { token ->
            Request.Builder().url(url).bearer(token)
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(rowsJson.toRequestBody(jsonType)).build()
        }
    }

    /** Calls a database function, returning its JSON result. */
    suspend fun rpc(function: String, args: JsonObject): String {
        val url = restUrl("rpc/$function", emptyList())
        return authed { token ->
            Request.Builder().url(url).bearer(token).post(args.toString().toRequestBody(jsonType)).build()
        }
    }

    private fun restUrl(path: String, params: List<Pair<String, String>>): HttpUrl =
        "$baseUrl/rest/v1/$path".toHttpUrl().newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()

    private fun Request.Builder.bearer(token: String) =
        header("apikey", apiKey).header("Authorization", "Bearer $token")

    private suspend fun authed(build: (String) -> Request): String {
        val session = validSession()
        return try {
            call(build(session.accessToken))
        } catch (e: ApiException) {
            if (e.status != 401) throw e
            // The token was rejected early (for example the phone clock is off): refresh once.
            call(build(validSession(forceRefresh = true).accessToken))
        }
    }

    // ---------------------------------------------------------------- HTTP

    private suspend fun call(request: Request): String = withContext(Dispatchers.IO) {
        try {
            http.newCall(request).execute().use { res ->
                val text = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw ApiException(friendlyError(res.code, text), res.code)
                text
            }
        } catch (e: IOException) {
            throw ApiException("No internet connection. Changes are saved on this phone and will sync later.")
        }
    }

    private fun friendlyError(status: Int, body: String): String {
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val code = obj?.get("error_code")?.jsonPrimitive?.contentOrNull
        val raw = listOf("msg", "message", "error_description", "error")
            .firstNotNullOfOrNull { obj?.get(it)?.jsonPrimitive?.contentOrNull }
        // PostgREST: a table or column this app version uses is missing on the server.
        val dbCode = obj?.get("code")?.jsonPrimitive?.contentOrNull
        if (dbCode in setOf("PGRST204", "PGRST205", "42703", "42P01")) {
            return "The Supabase database needs updating for this app version " +
                "(run the newest SQL file from supabase/migrations). Your entries are safe on this phone."
        }
        return when (code) {
            "invalid_credentials" -> "Wrong email or password."
            "email_not_confirmed" -> "Please confirm your email first: open the link Supabase emailed you, then sign in."
            "user_already_exists", "email_exists" -> "An account with this email already exists. Sign in instead."
            "weak_password" -> raw ?: "Please choose a longer password (at least 6 characters)."
            "over_email_send_rate_limit", "over_request_rate_limit" -> "Too many attempts. Please wait a few minutes and try again."
            "validation_failed" -> raw ?: "Please check the email and password."
            else -> raw ?: "Server error ($status). Please try again."
        }
    }

    private fun JsonObject.string(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull ?: throw ApiException("Unexpected reply from the server.")
}
