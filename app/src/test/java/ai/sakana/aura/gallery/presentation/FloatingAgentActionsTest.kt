package ai.sakana.aura.gallery.presentation

import ai.sakana.aura.gallery.design.AuraTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
class FloatingAgentActionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectedGalleryMediaIsVisibleOnAgentOrb() {
        composeRule.setContent {
            AuraTheme {
                FloatingAgentActions(
                    state = LocalAgentUiState(),
                    onOpenAgent = {},
                    selectionCount = 3,
                )
            }
        }

        composeRule.onNodeWithText("3").fetchSemanticsNode()
        composeRule.onNodeWithContentDescription("3 items selected for Aura Agent").fetchSemanticsNode()
    }

    @Test
    fun floatingAgentButtonOpensWorkspaceDirectly() {
        var openCount = 0
        composeRule.setContent {
            AuraTheme {
                FloatingAgentActions(
                    state = LocalAgentUiState(),
                    onOpenAgent = { openCount += 1 },
                )
            }
        }

        assertEquals(1, composeRule.onAllNodesWithContentDescription("Open Aura Agent").fetchSemanticsNodes().size)
        composeRule.onNodeWithContentDescription("Open Aura Agent").performClick()
        composeRule.runOnIdle { assertEquals(1, openCount) }
        assertEquals(0, composeRule.onAllNodesWithContentDescription("Edit selected photo").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithContentDescription("View selected media information").fetchSemanticsNodes().size)
    }
    @Test
    fun longPressOpensQuickActionsWithoutOpeningAgent() {
        var openCount = 0
        var longPressCount = 0
        composeRule.setContent {
            AuraTheme {
                FloatingAgentActions(
                    state = LocalAgentUiState(),
                    onOpenAgent = { openCount += 1 },
                    onLongPress = { longPressCount += 1 },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Open Aura Agent").performTouchInput { longClick() }
        composeRule.runOnIdle {
            assertEquals(0, openCount)
            assertEquals(1, longPressCount)
        }
    }

}
