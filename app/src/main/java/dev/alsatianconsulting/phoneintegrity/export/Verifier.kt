package dev.alsatianconsulting.phoneintegrity.export

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.repository.HashChain
import dev.alsatianconsulting.phoneintegrity.util.AppJson
import dev.alsatianconsulting.phoneintegrity.util.Hashing
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

object Verifier {
    fun verifyHashChain(events: List<IntegrityEvent>): Boolean = HashChain.verify(events)

    fun verifyExportFiles(files: Map<String, ByteArray>): Boolean {
        val manifestBytes = files["manifest.json"] ?: return false
        val signatureBytes = files["signature.sig"] ?: return false
        val manifest = decodeManifest(manifestBytes) ?: return false
        val publicKey = manifest.publicKeyBase64 ?: return false
        val payloadFiles = files - "manifest.json" - "signature.sig"
        return verifyManifestHashes(manifestBytes, payloadFiles) &&
            verifyManifestSignature(
                manifestBytes = manifestBytes,
                signatureBase64 = signatureBytes.toString(Charsets.UTF_8),
                publicKeyBase64 = publicKey
            )
    }

    fun verifyManifestHashes(manifestBytes: ByteArray, files: Map<String, ByteArray>): Boolean {
        val manifest = decodeManifest(manifestBytes) ?: return false
        if (manifest.files.keys != files.keys) return false
        return manifest.files.all { (name, expectedHash) ->
            val bytes = files[name] ?: return false
            Hashing.sha256Hex(bytes) == expectedHash
        }
    }

    fun verifyManifestSignature(
        manifestBytes: ByteArray,
        signatureBase64: String,
        publicKeyBase64: String
    ): Boolean = runCatching {
        val publicKey = KeyFactory.getInstance("Ed25519")
            .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyBase64)))
        val signature = Signature.getInstance("Ed25519")
        signature.initVerify(publicKey)
        signature.update(manifestBytes)
        signature.verify(Base64.getDecoder().decode(signatureBase64))
    }.getOrDefault(false)

    private fun decodeManifest(manifestBytes: ByteArray): ExportManifest? =
        runCatching {
            AppJson.instance.decodeFromString<ExportManifest>(manifestBytes.toString(Charsets.UTF_8))
        }.getOrNull()
}
