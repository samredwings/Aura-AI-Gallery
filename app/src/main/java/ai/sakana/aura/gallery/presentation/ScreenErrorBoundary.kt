package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.sakana.aura.gallery.design.AuraTokens

/** Keeps the active screen mounted and presents state-backed failures as a dismissible banner. */
@Composable
internal fun ScreenErrorBoundary(
    screenName: String,
    errorMessage: String? = null,
    onRetry: () -> Unit,
    onDismissError: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        content()
        if (!errorMessage.isNullOrBlank()) {
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
                color = AuraTokens.Surface2,
                contentColor = AuraTokens.Paper,
                shadowElevation = 8.dp,
                shape = MaterialTheme.shapes.large,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("$screenName needs attention", style = MaterialTheme.typography.titleSmall)
                    Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = AuraTokens.PaperMuted)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismissError) { Text("DISMISS") }
                        Button(onClick = {
                            onDismissError()
                            onRetry()
                        }) { Text("RETRY") }
                    }
                }
            }
        }
    }
}
