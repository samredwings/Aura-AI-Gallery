package ai.sakana.aura.gallery.presentation

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import ai.sakana.aura.gallery.design.AuraTheme
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class AuraSplashArtworkTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun splashArtworkRendersAllThreeBrandLayers() {
        composeRule.setContent {
            AuraTheme {
                AuraSplashArtwork()
            }
        }

        assertEquals(1, composeRule.onAllNodesWithContentDescription("Aura energy flames").fetchSemanticsNodes().size)
        assertEquals(1, composeRule.onAllNodesWithContentDescription("Aura orbital ring").fetchSemanticsNodes().size)
        assertEquals(1, composeRule.onAllNodesWithContentDescription("Aura core orb").fetchSemanticsNodes().size)
    }
}
