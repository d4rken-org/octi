package eu.darken.octi.modules.meta.core

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SharedIntervalTest {
    @Test
    fun onlySelectedSenderCanChangeTheInterval() {
        for (mode in listOf("local", "publish", "follow:other")) {
            assertFalse(acceptsInterval(mode, "source", "source", 60))
        }
        assertFalse(acceptsInterval("follow:source", "source", "other", 60))
        assertFalse(acceptsInterval("follow:", "", "", 60))
    }

    @Test
    fun rejectsMissingAndOutOfRangeValues() {
        for (value in listOf(null, 0, 14, 2881)) {
            assertFalse(acceptsInterval("follow:source", "source", "source", value))
        }
        for (value in listOf(15, 60, 2880)) {
            assertTrue(acceptsInterval("follow:source", "source", "source", value))
        }
    }
}
