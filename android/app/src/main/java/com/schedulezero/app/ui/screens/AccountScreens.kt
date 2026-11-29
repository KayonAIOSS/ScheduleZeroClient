package com.schedulezero.app.ui.screens

import com.schedulezero.app.ui.theme.appBackground

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.schedulezero.app.ui.theme.AppButton as Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.schedulezero.app.data.Person
import com.schedulezero.app.sync.SyncManager
import com.schedulezero.app.sync.SyncManager.PasswordResult
import com.schedulezero.app.ui.components.PersonChoice
import com.schedulezero.app.ui.components.AccountFormState
import com.schedulezero.app.ui.components.AccountFormFields
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import com.schedulezero.app.ui.components.PersonDot
import kotlinx.coroutines.launch

/** "Who's using this phone?" Everyone with an account, plus "Create account". */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PersonPickerScreen(onChosen: (Person) -> Unit, onCreate: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val people = Person.all()
    var loading by rememberSaveable { mutableStateOf(true) }
    androidx.compose.runtime.LaunchedEffect(Unit) { SyncManager.loadUsers(); loading = false }
    Column(
        Modifier
            .fillMaxSize()
            .appBackground()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Spacer(Modifier.height(32.dp))
        Text("Who's this?", style = MaterialTheme.typography.headlineMedium, color = cs.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(
            "Pick your dot. Your schedule syncs to every device you sign in on.",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        if (people.isEmpty()) {
            if (loading) CircularProgressIndicator()
            else Text(
                "Can't load the accounts. Check the connection, or create the first account.",
                color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            people.forEach { p -> Box(Modifier.width(110.dp), contentAlignment = Alignment.Center) { PersonChoice(p, selected = false) { onChosen(p) } } }
        }
        if (people.any { !it.hasPassword }) {
            Spacer(Modifier.height(12.dp))
            Text(
                "\"No password\" = user with no password, please reset your password after signing in.",
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(24.dp))
        androidx.compose.material3.OutlinedButton(onClick = onCreate) { Text("Create account") }
        Spacer(Modifier.height(32.dp))
    }
}

/** A new account: name, colour, accent and password. Signs this phone in as it. */
@Composable
fun CreateAccountScreen(onBack: () -> Unit, setup: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val f = androidx.compose.runtime.remember { AccountFormState() }
    // Setting up an empty server: this first account is its main one, and it picks the phrase that
    // confirms "reset all data" (plain text: it's a confirmation, not a secret).
    var resetPhrase by rememberSaveable { mutableStateOf("IWantToDeleteAllData") }
    androidx.activity.compose.BackHandler(onBack = onBack)
    Column(
        Modifier
            .fillMaxSize()
            .appBackground()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (setup) "Set up this server" else "Create account", style = MaterialTheme.typography.headlineSmall, color = cs.onBackground)
        if (setup) {
            Spacer(Modifier.height(6.dp))
            Text("Nobody is on this server yet. This first account is its main account.", style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        AccountFormFields(f, withPassword = true)
        if (setup) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = resetPhrase, onValueChange = { resetPhrase = it.take(80) }, label = { Text("Reset password") }, singleLine = true,
                supportingText = { Text("Typed to confirm \"Reset all data\" in Settings (case-sensitive). Not a secret: your account can show it any time.") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                when {
                    f.name.isBlank() -> f.error = "Pick a name."
                    f.password.length < 4 -> f.error = "Use at least 4 characters for the password."
                    f.password != f.password2 -> f.error = "Passwords don't match."
                    setup && resetPhrase.isBlank() -> f.error = "Pick a reset password (it can stay IWantToDeleteAllData)."
                    else -> {
                        f.busy = true
                        scope.launch {
                            f.error = SyncManager.createAccount(f.name.trim(), f.color, f.accent, f.password, if (setup) resetPhrase.trim() else null)
                            f.busy = false
                        }
                    }
                }
            },
            enabled = !f.busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (f.busy) CircularProgressIndicator(Modifier.height(20.dp), strokeWidth = 2.dp) else Text(if (setup) "Set up" else "Create account")
        }
        if (!setup) TextButton(onClick = onBack) { Text("Back") }
    }
}

/**
 * Create (first time) or enter the password for [person]. Also shown again if the password file
 * was deleted on the server.
 */
@Composable
fun PasswordScreen(
    person: Person,
    hasPassword: Boolean,
    isBackup: Boolean,
    onSwitchPerson: () -> Unit,
    onSkip: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    val setup = !hasPassword

    fun submit() {
        if (busy) return
        if (password.length < 4) { error = "Use at least 4 characters."; return }
        if (setup && password != confirm) { error = "Passwords don't match."; return }
        busy = true
        error = null
        scope.launch {
            val r = SyncManager.submitPassword(password, setup)
            busy = false
            error = when (r) {
                PasswordResult.Ok -> null
                PasswordResult.Wrong -> "That password isn't right."
                PasswordResult.TooShort -> "Use at least 4 characters."
                PasswordResult.AlreadySet -> "A password was just set from another device. Enter that one."
                PasswordResult.NotSet -> "No password yet. Create one."
                PasswordResult.Unreachable -> "Can't reach the server right now. Try again, or use offline for now."
            }
            if (r == PasswordResult.AlreadySet || r == PasswordResult.NotSet) { password = ""; confirm = "" }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .appBackground()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Spacer(Modifier.height(48.dp))
        PersonDot(person, 64.dp)
        Spacer(Modifier.height(16.dp))
        if (setup) {
            Text(
                "User with no password, please reset your password.",
                color = cs.error, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().background(cs.error.copy(alpha = 0.14f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).padding(12.dp),
            )
            Spacer(Modifier.height(12.dp))
        }
        Text(
            if (setup) "Hi ${person.displayName}! Create a password" else "Welcome back, ${person.displayName}",
            style = MaterialTheme.typography.headlineSmall,
            color = cs.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            (if (setup) "You'll use it to sign in on any of your devices." else "Enter your password to sync this device.") +
                if (isBackup) "\n\nYour main server can't be reached, so this is for the backup server." else "",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; error = null },
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = if (setup) ImeAction.Next else ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (setup) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = confirm,
                onValueChange = { confirm = it; error = null },
                label = { Text("Confirm password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        error?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = cs.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = { submit() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            if (busy) CircularProgressIndicator(Modifier.height(20.dp), strokeWidth = 2.dp)
            else Text(if (setup) "Create password" else "Sign in")
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onSkip) { Text("Use offline for now") }
        TextButton(onClick = onSwitchPerson) { Text("Not ${person.displayName}? Switch person") }
    }
}
