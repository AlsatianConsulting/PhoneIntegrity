package dev.alsatianconsulting.phoneintegrity.export

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

data class SignatureBundle(
    val publicKeyBase64: String,
    val signatureBase64: String
)

object Signer {
    fun generateSigningKey(): KeyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    fun publicKeyBase64(keyPair: KeyPair): String =
        Base64.getEncoder().encodeToString(keyPair.public.encoded)

    fun signManifest(keyPair: KeyPair, manifestBytes: ByteArray): SignatureBundle {
        val signature = Signature.getInstance("Ed25519")
        signature.initSign(keyPair.private)
        signature.update(manifestBytes)
        return SignatureBundle(
            publicKeyBase64 = publicKeyBase64(keyPair),
            signatureBase64 = Base64.getEncoder().encodeToString(signature.sign())
        )
    }
}
