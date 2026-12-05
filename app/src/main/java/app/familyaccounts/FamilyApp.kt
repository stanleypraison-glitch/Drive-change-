package app.familyaccounts

import android.app.Application
import android.content.Context
import app.familyaccounts.data.AppDatabase
import app.familyaccounts.data.Repository
import app.familyaccounts.data.SessionManager
import app.familyaccounts.data.SessionStore
import app.familyaccounts.data.SupabaseClient
import app.familyaccounts.data.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json

class FamilyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Creates the app's long-lived objects once. Tests pass their own settings. */
class AppContainer(
    context: Context,
    supabaseUrl: String = BuildConfig.SUPABASE_URL,
    supabaseKey: String = BuildConfig.SUPABASE_KEY,
    inMemoryDatabase: Boolean = false,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
    }
    val db = AppDatabase.create(context, inMemoryDatabase)
    val store = SessionStore(context, json)
    val client = SupabaseClient(supabaseUrl, supabaseKey, store, json)
    val session = SessionManager(context, client, store, db, json, scope)
    val sync = SyncManager(context, db, client, session, json, scope)
    val repo = Repository(db, session, sync)
}
