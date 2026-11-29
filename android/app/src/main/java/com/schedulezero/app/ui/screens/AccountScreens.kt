package com.schedulezero.app.ui.screens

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
import androidx.compose.material3.Button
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
import com.schedulezero.app.ui.components.PersonDot
import kotlinx.coroutines.launch

/** "Who's using this phone?" Only the three accounts exist, so it's a choice, not a text box. */
@Composable
fun PersonPickerScreen(onChosen: (Person) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .background(cs.background)
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Who's this?", style = MaterialTheme.typography.headlineMedium, color = cs.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(
            "Pick your dot. Your schedule syncs to every device you sign in on.",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Person.entries.forEach { p -> PersonChoice(p, selected = false) { onChosen(p) } }
        }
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
            .background(cs.background)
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
