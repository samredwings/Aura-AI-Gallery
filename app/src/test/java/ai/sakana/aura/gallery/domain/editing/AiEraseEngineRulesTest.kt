package ai.sakana.aura.gallery.domain.editing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiEraseEngineRulesTest {
    @Test
    fun localEngineRequiresTheOnDeviceModel() {
        assertTrue(AiEraseEngineRules.canRun(AiEraseEngine.ON_DEVICE, localModelReady = true, colabConfigured = false))
        assertFalse(AiEraseEngineRules.canRun(AiEraseEngine.ON_DEVICE, localModelReady = false, colabConfigured = true))
    }

    @Test
    fun cloudEngineRequiresSavedColabCredentialsAndNeverFallsBackToLocal() {
        assertTrue(AiEraseEngineRules.canRun(AiEraseEngine.COLAB_GPU, localModelReady = false, colabConfigured = true))
        assertFalse(AiEraseEngineRules.canRun(AiEraseEngine.COLAB_GPU, localModelReady = true, colabConfigured = false))
    }
}
