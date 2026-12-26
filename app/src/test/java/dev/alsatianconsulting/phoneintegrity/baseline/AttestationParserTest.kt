package dev.alsatianconsulting.phoneintegrity.baseline

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttestationParserTest {

    // ---- a tiny DER writer, the inverse of the parser's reader ----
    private fun len(n: Int): ByteArray = when {
        n < 0x80 -> byteArrayOf(n.toByte())
        n < 0x100 -> byteArrayOf(0x81.toByte(), n.toByte())
        else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
    }
    private fun tlv(tag: ByteArray, v: ByteArray) = tag + len(v.size) + v
    private fun seq(vararg parts: ByteArray) = tlv(byteArrayOf(0x30), parts.fold(ByteArray(0)) { a, b -> a + b })
    private fun int(v: Int, tag: Int = 0x02): ByteArray {
        var bytes = java.math.BigInteger.valueOf(v.toLong()).toByteArray()
        return tlv(byteArrayOf(tag.toByte()), bytes)
    }
    private fun enum(v: Int) = int(v, 0x0A)
    private fun octets(v: ByteArray) = tlv(byteArrayOf(0x04), v)
    private fun bool(v: Boolean) = tlv(byteArrayOf(0x01), byteArrayOf(if (v) 0xFF.toByte() else 0))
    /** [n] EXPLICIT, context class, constructed: high tag numbers in base-128. */
    private fun explicit(n: Int, inner: ByteArray): ByteArray {
        val tag = if (n < 31) byteArrayOf((0xA0 or n).toByte())
        else {
            val digits = mutableListOf<Int>()
            var x = n
            do { digits.add(0, x and 0x7F); x = x shr 7 } while (x > 0)
            byteArrayOf(0xBF.toByte()) + digits.mapIndexed { i, d -> (if (i < digits.size - 1) d or 0x80 else d).toByte() }.toByteArray()
        }
        return tlv(tag, inner)
    }

    private val bootKey = ByteArray(32) { it.toByte() }
    private val challenge = "challenge-1234".toByteArray()

    private fun extension(locked: Boolean, state: Int, inHardware: Boolean = true): ByteArray {
        val rot = seq(octets(bootKey), bool(locked), enum(state), octets(ByteArray(32)))
        val hw = seq(
            explicit(1, seq(int(2))), // purpose: low tag, ignored
            *(if (inHardware) arrayOf(explicit(704, rot)) else emptyArray()),
            explicit(705, int(160000)),
            explicit(706, int(202611)),
            explicit(718, int(20261105)),
            explicit(719, int(20261105))
        )
        val sw = if (inHardware) seq() else seq(explicit(704, rot))
        val desc = seq(int(300), enum(1), int(300), enum(1), octets(challenge), octets(ByteArray(0)), sw, hw)
        return octets(desc) // getExtensionValue wraps the value in an OCTET STRING
    }

    @Test
    fun readsALockedVerifiedPhone() {
        val p = AttestationParser.parse(extension(locked = true, state = 0), "root")!!
        val r = p.rootOfTrust!!
        assertTrue(r.deviceLocked)
        assertEquals("Verified", r.verifiedBootState)
        assertEquals("TrustedEnvironment", r.securityLevel)
        assertEquals(AttestationParser.sha256Hex(bootKey), r.verifiedBootKeySha256)
        assertEquals(160000, r.osVersion)
        assertEquals(202611, r.osPatchLevel)
        assertEquals(20261105, r.bootPatchLevel)
        assertEquals(20261105, r.vendorPatchLevel)
        assertEquals("root", r.chainRootKeySha256)
        assertArrayEquals(challenge, p.challenge)
    }

    @Test
    fun readsAnUnlockedBootloader() {
        val r = AttestationParser.parse(extension(locked = false, state = 2))!!.rootOfTrust!!
        assertFalse(r.deviceLocked)
        assertEquals("Unverified", r.verifiedBootState)
    }

    @Test
    fun fallsBackToTheSoftwareList() {
        val r = AttestationParser.parse(extension(locked = true, state = 1, inHardware = false))!!.rootOfTrust
        assertNotNull(r)
        assertEquals("SelfSigned", r!!.verifiedBootState)
    }

    @Test
    fun junkIsNotARecord() {
        assertNull(AttestationParser.parse(byteArrayOf(0x04, 0x02, 0x30, 0x7F)))
        assertNull(AttestationParser.parse(ByteArray(0)))
    }
}
