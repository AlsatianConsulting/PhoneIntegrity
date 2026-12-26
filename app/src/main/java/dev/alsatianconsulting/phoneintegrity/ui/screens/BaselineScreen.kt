package dev.alsatianconsulting.phoneintegrity.ui.screens

import androidx.compose.foundation.selection.toggleable
import dev.alsatianconsulting.phoneintegrity.ui.components.ExportPasswordOption
import dev.alsatianconsulting.phoneintegrity.ui.components.rememberExportPasswordState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.alsatianconsulting.phoneintegrity.PhoneIntegrityApp
import dev.alsatianconsulting.phoneintegrity.baseline.BaselineComparer
import dev.alsatianconsulting.phoneintegrity.baseline.BaselineComparison
import dev.alsatianconsulting.phoneintegrity.baseline.DeviceBaseline
import dev.alsatianconsulting.phoneintegrity.baseline.Severity
import dev.alsatianconsulting.phoneintegrity.export.BaselineExport
import dev.alsatianconsulting.phoneintegrity.security.PinManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Baseline: the "phone that came back" check. Take a baseline before handing the phone over and
 * another when it returns; compare any two. No recording session is needed.
 */
@Composable
fun BaselineScreen(app: PhoneIntegrityApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows by app.repository.baselinesFlow().collectAsState(initial = emptyList())
    var label by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(listOf<String>()) }
    var pair by remember { mutableStateOf<Pair<DeviceBaseline, DeviceBaseline>?>(null) }
    var result by remember { mutableStateOf<BaselineComparison?>(null) }
    var pin by remember { mutableStateOf("") }
    val exportPassword = rememberExportPasswordState()

    fun compare(ids: List<String>) {
        scope.launch {
            busy = true
            val loaded = withContext(Dispatchers.IO) { ids.map { app.repository.loadBaseline(it) } }
            busy = false
            if (loaded.any { it == null }) {
                status = "A baseline could not be read, or its stored hash no longer matches."
                return@launch
            }
            val (a, b) = loaded.filterNotNull().sortedBy { it.takenAtUtc }.let { it[0] to it[1] }
            pair = a to b
            result = BaselineComparer.compare(a, b)
            status = ""
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Baseline", style = MaterialTheme.typography.titleLarge)
        Text(
            "Take a baseline before the phone leaves your hands (a border crossing, a repair, a seizure) and another " +
                "when it comes back, then compare them. A baseline records the boot state the phone's secure hardware " +
                "signs, every app and its signing key, added CA certificates, device admins, accessibility services, " +
                "notification listeners, keyboards, profiles, lock screen, ADB, proxy, private DNS and VPN."
        )
        OutlinedTextField(label, { label = it.take(60) }, label = { Text("Label (optional), e.g. before travel") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy, onClick = {
            scope.launch {
                busy = true
                status = "Taking a baseline..."
                val b = runCatching { withContext(Dispatchers.IO) { app.repository.captureBaseline(label) } }
                busy = false
                status = b.fold(
                    { "Baseline taken: ${it.apps.size} apps, boot state ${it.rootOfTrust?.verifiedBootState ?: "unavailable"}" },
                    { "Baseline failed: ${it.message ?: it.javaClass.simpleName}" }
                )
                label = ""
            }
        }) { Text("Take baseline now") }
        if (status.isNotEmpty()) Text(status)

        HorizontalDivider()
        Text("Baselines (${rows.size})", style = MaterialTheme.typography.titleMedium)
        if (rows.size >= 2) {
            OutlinedButton(onClick = { compare(rows.take(2).map { it.id }) }) { Text("Compare the newest with the one before") }
        }
        rows.forEach { row ->
            // The whole row ticks the box, not just the small checkbox.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().toggleable(
                    value = row.id in picked,
                    role = androidx.compose.ui.semantics.Role.Checkbox,
                    onValueChange = { on -> picked = if (on) (picked + row.id).takeLast(2) else picked - row.id }
                )
            ) {
                Checkbox(checked = row.id in picked, onCheckedChange = null)
                Column {
                    Text(row.takenAtUtc.replace('T', ' ').take(19) + " UTC")
                    if (row.label.isNotBlank()) Text(row.label, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (picked.size == 2) Button(onClick = { compare(picked) }) { Text("Compare the two ticked") }

        result?.let { c ->
            HorizontalDivider()
            Text(
                "${c.findings.size} ${if (c.findings.size == 1) "change" else "changes"}: ${c.high} high, ${c.medium} medium",
                style = MaterialTheme.typography.titleMedium
            )
            Text("${c.beforeTakenAtUtc.take(19)} -> ${c.afterTakenAtUtc.take(19)} UTC", style = MaterialTheme.typography.bodySmall)
            if (c.findings.isEmpty()) Text("Nothing changed in what a baseline records.")
            c.findings.forEach { f ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        "${f.severity.name.uppercase()}  ${f.area}: ${f.title}",
                        fontWeight = FontWeight.SemiBold,
                        color = when (f.severity) {
                            Severity.High -> Color(0xFFFF6E6E)
                            Severity.Medium -> Color(0xFFFFB74D)
                            Severity.Info -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Text(f.detail, style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(
                "These are changes, not proof of tampering: an OS update, for one, changes the patch level and fingerprint.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit) }, label = { Text("PIN") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
            ExportPasswordOption(exportPassword)
            Button(onClick = {
                scope.launch {
                    val p = pair ?: return@launch
                    val password = exportPassword.choose(pin)
                    if (password.isFailure) { status = password.exceptionOrNull()?.message ?: "Check the export passphrase."; return@launch }
                    status = if (!PinManager(context).verify(pin)) PinManager.lastFailureText.ifBlank { "PIN required to export." } else runCatching {
                        withContext(Dispatchers.IO) { BaselineExport.export(context, p.first, p.second, c, password.getOrThrow()) }
                    }.fold({ exportPassword.clear(); "Exported: ${it.absolutePath}" }, { "Export failed: ${it.message}" })
                }
            }) { Text("Export this comparison") }
            OutlinedButton(onClick = {
                scope.launch {
                    val p = pair ?: return@launch
                    if (!PinManager(context).verify(pin)) { status = PinManager.lastFailureText.ifBlank { "PIN required to delete." }; return@launch }
                    withContext(Dispatchers.IO) { app.repository.deleteBaselineWithCryptoErase(p.first.id, true) }
                    result = null; pair = null; picked = emptyList()
                    status = "The earlier baseline was deleted and crypto-erased."
                }
            }) { Text("Delete the earlier baseline") }
            if (status.isNotEmpty()) Text(status)
        }
    }
}
