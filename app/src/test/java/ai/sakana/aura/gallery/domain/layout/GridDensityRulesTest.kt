package ai.sakana.aura.gallery.domain.layout

import org.junit.Assert.assertEquals
import org.junit.Test

class GridDensityRulesTest {
    @Test
    fun `spreading fingers reduces the number of columns`() {
        assertEquals(2, GridDensityRules.adjustForPinch(currentColumns = 3, zoomFactor = 1.2f))
    }

    @Test
    fun `pinching fingers together increases the number of columns`() {
        assertEquals(4, GridDensityRules.adjustForPinch(currentColumns = 3, zoomFactor = 0.8f))
    }

    @Test
    fun `density is never reduced below two columns`() {
        assertEquals(2, GridDensityRules.adjustForPinch(currentColumns = 2, zoomFactor = 1.5f))
    }

    @Test
    fun `density is never increased above six columns`() {
        assertEquals(6, GridDensityRules.adjustForPinch(currentColumns = 6, zoomFactor = 0.5f))
    }

    @Test
    fun `small scale changes do not cause accidental density changes`() {
        assertEquals(3, GridDensityRules.adjustForPinch(currentColumns = 3, zoomFactor = 1.04f))
        assertEquals(3, GridDensityRules.adjustForPinch(currentColumns = 3, zoomFactor = 0.96f))
    }

    @Test
    fun `invalid zoom and out of range current density fail safely`() {
        assertEquals(2, GridDensityRules.adjustForPinch(currentColumns = 1, zoomFactor = Float.NaN))
        assertEquals(6, GridDensityRules.adjustForPinch(currentColumns = 9, zoomFactor = Float.POSITIVE_INFINITY))
        assertEquals(3, GridDensityRules.adjustForPinch(currentColumns = 3, zoomFactor = 0f))
    }
}
