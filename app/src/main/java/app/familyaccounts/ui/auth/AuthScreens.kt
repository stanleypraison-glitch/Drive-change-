package app.familyaccounts.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.familyaccounts.data.Session
import app.familyaccounts.ui.components.CenteredMessage
import app.familyaccounts.ui.components.LocalContainer
import app.familyaccounts.ui.components.SectionCard
import app.familyaccounts.ui.components.TextInput
import kotlinx.coroutines.launch

@Composable
private fun AuthPage(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("🏠", style = MaterialTheme.typography.displayMedium)
        Text("Family Accounts", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
fun AuthScreen() {
    val session = LocalContainer.current.session
    val scope = rememberCoroutineScope()
    var createMode by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var info by rememberSaveable { mutableStateOf<String?>(null) }

    AuthPage {
        Text(
            "Keep track of the family's money together. Each of you signs in on your own phone.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = !createMode, onClick = { createMode = false; error = null },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
            ) { Text("Sign in") }
            SegmentedButton(
                selected = createMode, onClick = { createMode = true; error = null },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
            ) { Text("Create account") }
        }
        if (createMode) {
            TextInput(name, { name = it }, "Your name", capitalization = KeyboardCapitalization.Words)
        }
        TextInput(
            email, { email = it.trim() }, "Email",
            capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Email,
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            supportingText = if (createMode) ({ Text("At least 6 characters") }) else null,
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
        info?.let { Text(it, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center) }
        Button(
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            onClick = {
                error = null
                info = null
                when {
                    createMode && name.isBlank() -> error = "Please enter your name."
                    !email.contains('@') -> error = "Please enter a valid email."
                    password.length < 6 -> error = "The password needs at least 6 characters."
                    else -> scope.launch {
                        busy = true
                        try {
                            if (createMode) {
                                val signedIn = session.signUp(name, email, password)
                                if (!signedIn) {
                                    info = "Account created. Open the confirmation email we sent to $email, then come back and sign in."
                                    createMode = false
                                }
                            } else {
                                session.signIn(email, password)
                            }
                        } catch (e: Exception) {
                            error = e.message ?: "Something went wrong."
                        } finally {
                            busy = false
                        }
                    }
                }
            },
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Text(if (createMode) "Create account" else "Sign in")
        }
    }
}

@Composable
fun FamilySetupScreen(sessionInfo: Session) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var yourName by rememberSaveable { mutableStateOf(sessionInfo.displayName) }
    var familyName by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    fun run(action: suspend () -> Unit) {
        error = null
        if (yourName.isBlank()) {
            error = "Please enter your name."
            return
        }
        scope.launch {
            busy = true
            try {
                action()
            } catch (e: Exception) {
                error = e.message ?: "Something went wrong."
            } finally {
                busy = false
            }
        }
    }

    AuthPage {
        Text(
            "Signed in as ${sessionInfo.email}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextInput(yourName, { yourName = it }, "Your name (shown to your family)", capitalization = KeyboardCapitalization.Words)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }

        SectionCard(title = "Start a new family") {
            Text(
                "Do this on ONE phone only. You'll get an invite code to share with your spouse.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            TextInput(familyName, { familyName = it }, "Family name", capitalization = KeyboardCapitalization.Words)
            Spacer(Modifier.height(8.dp))
            Button(
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (familyName.isBlank()) error = "Please enter a family name."
                    else run { container.session.createFamily(familyName, yourName) }
                },
            ) { Text("Create family") }
        }

        SectionCard(title = "Join your family") {
            Text(
                "On the second phone, enter the invite code shown on the first phone under More → Family.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            TextInput(
                code, { code = it.uppercase() }, "Invite code",
                capitalization = KeyboardCapitalization.Characters,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (code.isBlank()) error = "Please enter the invite code."
                    else run { container.session.joinFamily(code, yourName) }
                },
            ) { Text("Join family") }
        }

        if (busy) CircularProgressIndicator()
        HorizontalDivider()
        TextButton(onClick = { scope.launch { container.session.signOut() } }) { Text("Sign out") }
    }
}

@Composable
fun NotConfiguredScreen() {
    CenteredMessage {
        Text("⚙️", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(12.dp))
        Text("Almost ready", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "This copy of the app was built without the Supabase project details. " +
                "Fill in supabase.properties and build the app again.",
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun LoadingScreen() {
    CenteredMessage { CircularProgressIndicator() }
}

@Composable
fun FamilyCheckFailedScreen(message: String) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    CenteredMessage {
        Text("📶", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(12.dp))
        Text("Couldn't reach the server", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(message, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = { scope.launch { container.session.findFamily() } }) { Text("Try again") }
        TextButton(onClick = { scope.launch { container.session.signOut() } }) { Text("Sign out") }
    }
}
