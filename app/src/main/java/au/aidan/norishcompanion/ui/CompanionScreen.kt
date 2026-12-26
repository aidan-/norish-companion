package au.aidan.norishcompanion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import au.aidan.norishcompanion.R

class ConnectionActions(val edit: (Form) -> Unit, val home: () -> Unit, val save: (Boolean) -> Unit)

@Composable
fun CompanionScreen(form: Form, model: ConnectionViewModel, onTest: () -> Unit) {
    if (form.screen == Screen.History) {
        val entries by model.history.collectAsStateWithLifecycle()
        ScreenFrame {
            HistoryScreen(
                entries,
                model.connectionId,
                HistoryActions(
                    model::settings,
                    model::deleteHistory,
                    model::refresh,
                    model::retry,
                    model::sendSkipped
                ),
                refreshHistory = model::refreshHistory
            )
        }
        return
    }
    ConnectionScreen(
        form,
        ConnectionActions({
            if (form.resumeWithKey != it.resumeWithKey) {
                model.resumeWithKey(it.resumeWithKey)
            } else {
                model.edit(it.address, it.key, it.http)
            }
        }, model::home, model::save),
        onTest
    )
}

@Composable
fun ScreenFrame(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
            contentAlignment = Alignment.Center
        ) { content() }
    }
}

@Composable
fun ConnectionScreen(form: Form, actions: ConnectionActions, onTest: () -> Unit) {
    val settings = form.screen == Screen.Settings
    BackHandler(settings) { if (!form.busy) actions.home() }
    ScreenFrame {
        if (form.screen == Screen.Loading) {
            return@ScreenFrame
        }
        Column(
            Modifier.widthIn(
                max = 500.dp
            ).fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painterResource(R.drawable.ic_launcher_foreground),
                null,
                Modifier.size(88.dp).background(Color(0xFF326548), CircleShape)
            )
            Text(
                when (form.screen) {
                    Screen.Settings -> "Connection settings"
                    else -> "Norish Companion"
                },
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            if (!settings) {
                Text(
                    "Connect to your Norish server to get started.",
                    textAlign = TextAlign.Center
                )
            }
            ConnectionFields(form, actions, onTest)
            if (settings) SettingsActions(form.busy, actions)
        }
    }
}

@Composable
private fun ConnectionFields(form: Form, actions: ConnectionActions, onTest: () -> Unit) {
    var show by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Surface(shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(
                form.address, { actions.edit(form.copy(address = it)) }, Modifier.fillMaxWidth(),
                enabled = !form.busy, singleLine = true, shape = shape,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                label = { Text("Server URL") }, placeholder = { Text("https://norish.example.com") }
            )
            if (form.address.isNotBlank() && form.server == null) {
                Text(
                    "Enter an HTTP or HTTPS server URL without credentials, query or fragment.",
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (form.server?.isHttps == false) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(form.http, {
                        actions.edit(form.copy(http = it))
                    }, enabled = !form.busy)
                    Text(
                        "Allow HTTP for this server. My key and recipe links will travel unencrypted.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            OutlinedTextField(
                form.key, { actions.edit(form.copy(key = it)) }, Modifier.fillMaxWidth(),
                enabled = !form.busy, singleLine = true, shape = shape,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = if (show) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                label = { Text("API key") },
                trailingIcon = {
                    TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show") }
                },
                supportingText = { Text("Create a key in Norish under Settings → API keys.") }
            )
            form.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (form.verified != null && form.error == null) {
                Text("Connected successfully", color = MaterialTheme.colorScheme.primary)
            }
            if (form.canResume) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(form.resumeWithKey, {
                        actions.edit(form.copy(resumeWithKey = it))
                    }, enabled = !form.busy)
                    Text(
                        "Resume imports with this key only for the same account. " +
                            "Otherwise, saving stops previous imports.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            OutlinedButton(
                onClick = onTest,
                enabled = form.canTest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Test connection")
            }
            if (form.busy) {
                CircularProgressIndicator(
                    Modifier.align(Alignment.CenterHorizontally).size(24.dp)
                )
            }
            Button(onClick = {
                actions.save(false)
            }, enabled = form.verified != null && !form.busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (form.screen == Screen.Settings) "Save changes" else "Save and continue")
            }
        }
    }
}

@Composable
private fun SettingsActions(busy: Boolean, actions: ConnectionActions) {
    var confirm by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = actions.home, enabled = !busy) { Text("Cancel") }
        TextButton(onClick = {
            confirm = true
        }, enabled = !busy) { Text("Disconnect", color = MaterialTheme.colorScheme.error) }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Disconnect from Norish?") },
            text = { Text("This removes the saved server and API key from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    actions.save(true)
                }) { Text("Disconnect") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}
