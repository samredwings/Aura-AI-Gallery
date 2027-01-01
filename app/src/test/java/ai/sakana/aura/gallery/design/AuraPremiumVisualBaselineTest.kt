package ai.sakana.aura.gallery.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class AuraPremiumVisualBaselineTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun lightThemeUsesLightSurfaceAndReadableForegroundRoles() {
        var background = Color.Unspecified
        var foreground = Color.Unspecified

        composeRule.setContent {
            AuraTheme(darkTheme = false) {
                background = MaterialTheme.colorScheme.background
                foreground = MaterialTheme.colorScheme.onBackground
                Surface(color = MaterialTheme.colorScheme.background) {
                    Text("Light theme", color = MaterialTheme.colorScheme.onBackground)
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(AuraPalettes.Light.void, background)
        assertEquals(AuraPalettes.Light.paper, foreground)
    }

    @Test
    fun darkThemeTypographyAndSurfacesHaveAStableVisualBaseline() {
        // Freeze the fixture palette so this snapshot verifies geometry and
        // typography. Live dark/light palette contrast is covered by the
        // AuraColorContrastTest and light-theme semantics tests.
        val fixtureBackground = Color(0xFF0B0D11)
        val fixturePrimary = Color(0xFFD6DEE9)
        val fixtureForeground = Color(0xFFF2F4F8)
        val fixtureMuted = Color(0xFFB8C0CC)

        composeRule.setContent {
            AuraTheme(darkTheme = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = fixtureBackground,
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "Aura AI Gallery",
                            style = MaterialTheme.typography.headlineMedium,
                            color = fixtureForeground,
                        )
                        Text(
                            text = "LIBRARY",
                            style = MaterialTheme.typography.labelLarge,
                            color = fixturePrimary,
                        )
                        Text(
                            text = "Your photos, ready to explore.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = fixtureMuted,
                        )
                    }
                }
            }
        }

        composeRule.onRoot().captureRoboImage()
    }
}
