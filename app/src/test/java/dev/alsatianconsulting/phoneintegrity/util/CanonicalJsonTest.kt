package dev.alsatianconsulting.phoneintegrity.util

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CanonicalJsonTest {
    @Test
    fun canonicalJsonSortsKeysDeterministically() {
        val first = buildJsonObject {
            put("b", 2)
            put("a", 1)
        }
        val second = buildJsonObject {
            put("a", 1)
            put("b", 2)
        }

        assertEquals(CanonicalJson.canonicalize(first), CanonicalJson.canonicalize(second))
        assertEquals("""{"a":1,"b":2}""", CanonicalJson.canonicalize(first))
    }

    @Test
    fun canonicalJsonSortsNestedObjectKeysDeterministically() {
        val first = buildJsonObject {
            put("z", 9)
            putJsonObject("a") {
                put("d", 4)
                put("c", 3)
            }
        }
        val second = buildJsonObject {
            putJsonObject("a") {
                put("c", 3)
                put("d", 4)
            }
            put("z", 9)
        }

        assertEquals(CanonicalJson.canonicalize(first), CanonicalJson.canonicalize(second))
        assertEquals("""{"a":{"c":3,"d":4},"z":9}""", CanonicalJson.canonicalize(first))
    }
}
