package dev.alsatianconsulting.phoneintegrity.collectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DataActionChangeClassifierTest {
    @Test
    fun firstObservationBeforeInventoryIsSeen() {
        assertEquals(
            "saf_file_seen",
            DataActionChangeClassifier.eventType(
                sourcePrefix = "saf",
                previousSize = null,
                previousLastModified = null,
                currentSize = 100,
                currentLastModified = 1_000,
                inventoryInitialized = false
            )
        )
    }

    @Test
    fun firstObservationAfterInventoryIsCreated() {
        assertEquals(
            "media_file_created",
            DataActionChangeClassifier.eventType(
                sourcePrefix = "media",
                previousSize = null,
                previousLastModified = null,
                currentSize = 100,
                currentLastModified = 1_000,
                inventoryInitialized = true
            )
        )
    }

    @Test
    fun changedMetadataIsModifiedAndUnchangedMetadataIsIgnored() {
        assertEquals(
            "saf_file_modified",
            DataActionChangeClassifier.eventType(
                sourcePrefix = "saf",
                previousSize = 100,
                previousLastModified = 1_000,
                currentSize = 101,
                currentLastModified = 1_000,
                inventoryInitialized = true
            )
        )
        assertNull(
            DataActionChangeClassifier.eventType(
                sourcePrefix = "saf",
                previousSize = 100,
                previousLastModified = 1_000,
                currentSize = 100,
                currentLastModified = 1_000,
                inventoryInitialized = true
            )
        )
    }
}
