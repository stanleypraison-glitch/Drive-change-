package app.familyaccounts.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

sealed interface AppState {
    /** supabase.properties was left empty when the app was built. */
    data object NotConfigured : AppState
    data object SignedOut : AppState
    data object Loading : AppState
    data class NeedsFamily(val session: Session) : AppState
    data class FamilyCheckFailed(val session: Session, val message: String) : AppState
    data class Ready(val session: Session, val familyId: String) : AppState
}

/** Who is signed in and which family they belong to. */
class SessionManager(
    context: Context,
    private val client: SupabaseClient,
    private val store: SessionStore,
    private val db: AppDatabase,
    private val json: Json,
    private val scope: CoroutineScope,
    prefsName: String = "family",
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val familyId = MutableStateFlow(prefs.getString("familyId", null))

    private sealed interface Check {
        data object Idle : Check
        data object Running : Check
        data object NoFamily : Check
        data class Failed(val message: String) : Check
    }

    private val check = MutableStateFlow<Check>(Check.Idle)

    val state: StateFlow<AppState> = combine(store.session, familyId, check) { session, fid, c ->
        when {
            !client.isConfigured -> AppState.NotConfigured
            session == null -> AppState.SignedOut
            fid != null -> AppState.Ready(session, fid)
            c is Check.NoFamily -> AppState.NeedsFamily(session)
            c is Check.Failed -> AppState.FamilyCheckFailed(session, c.message)
            else -> AppState.Loading
        }
    }.stateIn(scope, SharingStarted.Eagerly, AppState.Loading)

    val ready: AppState.Ready? get() = state.value as? AppState.Ready

    init {
        if (client.isConfigured && store.session.value != null && familyId.value == null) {
            scope.launch { findFamily() }
        }
    }

    suspend fun signIn(email: String, password: String) {
        val session = client.signIn(email.trim(), password)
        onSignedIn(session)
    }

    /** Returns false when the account was made but the email must be confirmed before signing in. */
    suspend fun signUp(name: String, email: String, password: String): Boolean {
        val session = client.signUp(email.trim(), password, name.trim()) ?: return false
        onSignedIn(session)
        return true
    }

    private suspend fun onSignedIn(session: Session) {
        if (prefs.getString("userId", null) != session.userId) {
            // A different person signed in on this phone: start from a clean copy.
            withContext(Dispatchers.IO) { db.clearAllTables() }
            setFamily(null)
            prefs.edit().putString("userId", session.userId).apply()
        }
        if (familyId.value == null) findFamily()
    }

    /** Looks up the signed-in user's family on the server. */
    suspend fun findFamily() {
        val session = store.session.value ?: return
        check.value = Check.Running
        try {
            val res = client.select(
                "family_members",
                listOf("select" to "family_id", "user_id" to "eq.${session.userId}", "limit" to "1"),
            )
            val rows = json.decodeFromString(ListSerializer(FamilyIdRow.serializer()), res)
            if (rows.isEmpty()) check.value = Check.NoFamily else setFamily(rows.first().family_id)
        } catch (e: SignedOutException) {
            check.value = Check.Idle
        } catch (e: ApiException) {
            check.value = Check.Failed(e.message ?: "Could not reach the server.")
        }
    }

    suspend fun createFamily(familyName: String, yourName: String) {
        val res = client.rpc("create_family", buildJsonObject {
            put("p_name", familyName.trim())
            put("p_display_name", yourName.trim())
        })
        joined(res)
    }

    suspend fun joinFamily(code: String, yourName: String) {
        val res = client.rpc("join_family", buildJsonObject {
            put("p_code", code.trim())
            put("p_display_name", yourName.trim())
        })
        joined(res)
    }

    private suspend fun joined(res: String) {
        val family = json.decodeFromString(Family.serializer(), res)
        withContext(Dispatchers.IO) { db.syncDao().upsertFamilies(listOf(family)) }
        setFamily(family.id)
    }

    private fun setFamily(id: String?) {
        prefs.edit().putString("familyId", id).apply()
        familyId.value = id
        check.value = Check.Idle
    }

    suspend fun signOut() {
        client.signOut()
        setFamily(null)
        withContext(Dispatchers.IO) { db.clearAllTables() }
    }

    @kotlinx.serialization.Serializable
    private data class FamilyIdRow(val family_id: String)
}
