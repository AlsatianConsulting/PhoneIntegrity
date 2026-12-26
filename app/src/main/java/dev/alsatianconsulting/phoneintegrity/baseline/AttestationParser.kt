package dev.alsatianconsulting.phoneintegrity.baseline

/**
 * Reads the RootOfTrust and patch levels out of an Android key attestation extension
 * (OID 1.3.6.1.4.1.11129.2.1.17), as the Android key attestation schema defines it:
 *
 *   KeyDescription ::= SEQUENCE {
 *     attestationVersion INTEGER, attestationSecurityLevel ENUMERATED,
 *     keyMintVersion INTEGER, keyMintSecurityLevel ENUMERATED,
 *     attestationChallenge OCTET STRING, uniqueId OCTET STRING,
 *     softwareEnforced AuthorizationList, hardwareEnforced AuthorizationList }
 *   AuthorizationList: each field EXPLICIT [tag]; rootOfTrust [704], osVersion [705],
 *     osPatchLevel [706], vendorPatchLevel [718], bootPatchLevel [719]
 *   RootOfTrust ::= SEQUENCE { verifiedBootKey OCTET STRING, deviceLocked BOOLEAN,
 *     verifiedBootState ENUMERATED, verifiedBootHash OCTET STRING (v3 and later) }
 *
 * A small DER reader of our own: no dependency, and only these fields are read.
 */
object AttestationParser {
    const val OID = "1.3.6.1.4.1.11129.2.1.17"

    data class Parsed(
        val rootOfTrust: RootOfTrust?,
        val challenge: ByteArray
    )

    private val BOOT_STATES = listOf("Verified", "SelfSigned", "Unverified", "Failed")
    private val LEVELS = listOf("Software", "TrustedEnvironment", "StrongBox")

    /**
     * [extensionValue] is what X509Certificate.getExtensionValue returns: an OCTET STRING whose
     * contents are the KeyDescription. Returns null when it is not one.
     */
    fun parse(extensionValue: ByteArray, chainRootKeySha256: String? = null): Parsed? = runCatching {
        val outer = Der(extensionValue).read()
        require(outer.tag == 0x04) { "not an OCTET STRING" }
        val desc = Der(outer.value).read()
        require(desc.tag == 0x30) { "not a SEQUENCE" }
        val fields = Der(desc.value).readAll()
        require(fields.size >= 8)
        val level = LEVELS.getOrElse(intOf(fields[1].value)) { "Unknown" }
        val challenge = fields[4].value
        val software = authorizations(fields[6].value)
        val hardware = authorizations(fields[7].value)
        fun pick(tag: Int): Tlv? = hardware[tag] ?: software[tag]
        val rot = pick(704)?.let { Der(it.value).read() }?.let { seq ->
            val parts = Der(seq.value).readAll()
            RootOfTrust(
                deviceLocked = parts[1].value.firstOrNull()?.toInt() != 0,
                verifiedBootState = BOOT_STATES.getOrElse(intOf(parts[2].value)) { "Unknown" },
                verifiedBootKeySha256 = sha256Hex(parts[0].value),
                securityLevel = level,
                osVersion = pick(705)?.let { intOf(Der(it.value).read().value) },
                osPatchLevel = pick(706)?.let { intOf(Der(it.value).read().value) },
                bootPatchLevel = pick(719)?.let { intOf(Der(it.value).read().value) },
                vendorPatchLevel = pick(718)?.let { intOf(Der(it.value).read().value) },
                chainRootKeySha256 = chainRootKeySha256
            )
        }
        Parsed(rot, challenge)
    }.getOrNull()

    /** The explicitly tagged entries of an AuthorizationList, by tag number. */
    private fun authorizations(seqContent: ByteArray): Map<Int, Tlv> =
        Der(seqContent).readAll().filter { it.tagClass == 2 }.associateBy { it.tagNumber }

    private fun intOf(bytes: ByteArray): Int {
        var v = 0L
        for (b in bytes) v = (v shl 8) or (b.toLong() and 0xFF)
        return v.toInt()
    }

    fun sha256Hex(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** One DER element: [tag] is the first identifier octet, [tagNumber] the decoded number. */
    class Tlv(val tag: Int, val tagClass: Int, val tagNumber: Int, val value: ByteArray)

    class Der(private val b: ByteArray) {
        private var p = 0

        fun read(): Tlv {
            val first = b[p++].toInt() and 0xFF
            val cls = first shr 6
            var num = first and 0x1F
            if (num == 0x1F) {
                num = 0
                do {
                    val x = b[p++].toInt() and 0xFF
                    num = (num shl 7) or (x and 0x7F)
                } while (x and 0x80 != 0)
            }
            var len = b[p++].toInt() and 0xFF
            if (len and 0x80 != 0) {
                val n = len and 0x7F
                require(n in 1..4) { "bad length" }
                len = 0
                repeat(n) { len = (len shl 8) or (b[p++].toInt() and 0xFF) }
            }
            require(len >= 0 && p + len <= b.size) { "truncated" }
            val v = b.copyOfRange(p, p + len)
            p += len
            return Tlv(first, cls, num, v)
        }

        fun readAll(): List<Tlv> {
            val out = mutableListOf<Tlv>()
            while (p < b.size) out += read()
            return out
        }
    }
}
