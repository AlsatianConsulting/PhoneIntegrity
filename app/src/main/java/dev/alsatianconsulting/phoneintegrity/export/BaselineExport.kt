package dev.alsatianconsulting.phoneintegrity.export

import android.content.Context
import dev.alsatianconsulting.phoneintegrity.baseline.BaselineComparison
import dev.alsatianconsulting.phoneintegrity.baseline.DeviceBaseline
import dev.alsatianconsulting.phoneintegrity.util.AppJson
import dev.alsatianconsulting.phoneintegrity.util.Time
import kotlinx.serialization.encodeToString
import java.io.File

/**
 * A baseline comparison as an AES-encrypted ZIP, like a session export: both baselines whole,
 * the comparison as JSON and CSV, and a manifest of SHA-256 hashes signed with Ed25519.
 * Made only when the owner asks, with the PIN, or a separate export passphrase the owner chose, as the ZIP password.
 */
object BaselineExport {

    fun files(before: DeviceBaseline, after: DeviceBaseline, comparison: BaselineComparison): MutableMap<String, ByteArray> {
        val json = AppJson.instance
        return linkedMapOf(
            "baseline_before.json" to json.encodeToString(before).toByteArray(),
            "baseline_after.json" to json.encodeToString(after).toByteArray(),
            "comparison.json" to json.encodeToString(comparison).toByteArray(),
            "findings.csv" to csv(comparison).toByteArray()
        )
    }

    fun csv(c: BaselineComparison): String = buildString {
        append("severity,area,title,detail\n")
        c.findings.forEach { f ->
            append(listOf(f.severity.name, f.area, f.title, f.detail).joinToString(",") { cell(it) }).append('\n')
        }
    }

    private fun cell(v: String): String =
        if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v

    fun export(context: Context, before: DeviceBaseline, after: DeviceBaseline, comparison: BaselineComparison, password: String): File {
        val base = files(before, after, comparison)
        val key = Signer.generateSigningKey()
        val manifest = ManifestBuilder.build(BuildConfigVersion.value(context), Time.utcNow(), base, Signer.publicKeyBase64(key))
            .toByteArray(Charsets.UTF_8)
        val signature = Signer.signManifest(key, manifest).signatureBase64.toByteArray(Charsets.UTF_8)
        val all = base + mapOf("manifest.json" to manifest, "signature.sig" to signature)
        check(Verifier.verifyExportFiles(all)) { "Generated baseline export failed manifest/signature verification" }
        val out = File(context.getExternalFilesDir(null), "exports/phone-integrity-baseline-${after.id}.zip")
        ZipExporter.writeEncrypted(out, all, password)
        return out
    }
}
