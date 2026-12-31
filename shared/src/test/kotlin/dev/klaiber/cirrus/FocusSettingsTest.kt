package dev.klaiber.cirrus

import dev.klaiber.cirrus.domain.model.GenerationParams
import dev.klaiber.cirrus.domain.model.ThinkMode
import org.junit.Assert.*
import org.junit.Test

class FocusSettingsTest {
    @Test
    fun presetsAndResetCannotQuietlyTurnOffFocus() {
        val focus = GenerationParams(focus = true)
        val custom = GenerationParams(thinkMode = ThinkMode.LOW)
        assertTrue(custom.hasOverrides)
        assertTrue(focus.applying(custom).focus)
        assertEquals(ThinkMode.LOW, focus.applying(custom).thinkMode)
        assertEquals(focus, focus.applying(custom).applying(GenerationParams.Default))
        assertEquals(focus, custom.applying(focus))
        assertFalse(GenerationParams.Default.applying(custom).focus)
    }
}
