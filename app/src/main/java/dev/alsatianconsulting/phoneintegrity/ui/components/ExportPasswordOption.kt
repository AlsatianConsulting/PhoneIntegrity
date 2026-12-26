package dev.alsatianconsulting.phoneintegrity.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.alsatianconsulting.phoneintegrity.export.ExportPassword

/** Off by default: the export uses the PIN as its password unless the owner ticks the box. */
class ExportPasswordState {
    var separate by mutableStateOf(false)
    var passphrase by mutableStateOf("")
    var confirm by mutableStateOf("")

    fun choose(pin: String): Result<String> = ExportPassword.choose(pin, separate, passphrase, confirm)

    /** Forget the passphrase once the export is made. */
    fun clear() { passphrase = ""; confirm = "" }
}

@Composable
fun rememberExportPasswordState() = remember { ExportPasswordState() }

@Composable
fun ExportPasswordOption(state: ExportPasswordState) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = state.separate, onCheckedChange = { state.separate = it; if (!it) state.clear() })
            Text("Use a separate export passphrase")
        }
        Text(
            if (state.separate)
                "The ZIP is locked with this passphrase instead of the PIN. It is not stored: lose it and the export can't be opened. The PIN is still needed to export."
            else
                "The ZIP's password is the PIN. A PIN is quick to guess once the file has left the phone; a separate passphrase is stronger.",
            style = MaterialTheme.typography.bodySmall
        )
        if (state.separate) {
            OutlinedTextField(state.passphrase, { state.passphrase = it }, label = { Text("Export passphrase (${ExportPassword.MIN_LENGTH}+ characters)") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(state.confirm, { state.confirm = it }, label = { Text("Export passphrase again") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        }
    }
}
