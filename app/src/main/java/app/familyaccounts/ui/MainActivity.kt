package app.familyaccounts.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.familyaccounts.FamilyApp
import app.familyaccounts.data.AppState
import app.familyaccounts.ui.auth.AuthScreen
import app.familyaccounts.ui.auth.FamilyCheckFailedScreen
import app.familyaccounts.ui.auth.FamilySetupScreen
import app.familyaccounts.ui.auth.LoadingScreen
import app.familyaccounts.ui.auth.NotConfiguredScreen
import app.familyaccounts.ui.components.LocalContainer
import app.familyaccounts.ui.theme.FamilyAccountsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as FamilyApp).container
        setContent {
            FamilyAccountsTheme {
                CompositionLocalProvider(LocalContainer provides container) {
                    val state by container.session.state.collectAsStateWithLifecycle()
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        when (val s = state) {
                            AppState.NotConfigured -> NotConfiguredScreen()
                            AppState.SignedOut -> AuthScreen()
                            AppState.Loading -> LoadingScreen()
                            is AppState.NeedsFamily -> FamilySetupScreen(s.session)
                            is AppState.FamilyCheckFailed -> FamilyCheckFailedScreen(s.message)
                            is AppState.Ready -> MainScaffold(s)
                        }
                    }
                }
            }
        }
    }
}
