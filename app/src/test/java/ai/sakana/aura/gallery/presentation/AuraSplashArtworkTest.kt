package ai.sakana.aura.gallery.presentation

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
            AuraSplashArtwork()
        }

        assertEquals(1, composeRule.onNodeWithContentDescription("Aura energy flames").fetchSemanticsNodes(atLeastOneRootRequired = false).size)
        assertEquals(1, composeRule.onNodeWithContentDescription("Aura orbital ring").fetchSemanticsNodes(atLeastOneRootRequired = false).size)
        assertEquals(1, composeRule.onNodeWithContentDescription("Aura core orb").fetchSemanticsNodes(atLeastOneRootRequired = false).size)
    }
}
