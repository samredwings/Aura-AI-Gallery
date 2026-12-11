package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ai.sakana.aura.gallery.R
import ai.sakana.aura.gallery.design.AuraTokens

/** One direct, persistent entry point to Aura Agent. Photo context is resolved by GalleryRoute. */
@Composable
internal fun FloatingAgentActions(
    state: LocalAgentUiState,
    onOpenAgent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val openAgentDescription = stringResource(R.string.agent_open_workspace)
    val statusColor = when {
        state.modelError != null -> Color(0xFFDB665E)
        state.isModelReady -> AuraTokens.Safelight
        state.colabConnected -> Color(0xFF8FB9D4)
        else -> AuraTokens.PaperFaint
    }

    Box(modifier = modifier) {
        FloatingActionButton(
            onClick = onOpenAgent,
            modifier = Modifier
                .size(58.dp)
                .semantics {
                    contentDescription = openAgentDescription
                },
            containerColor = AuraTokens.Safelight,
            contentColor = AuraTokens.InkOnAccent,
        ) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(3.dp)
                .size(10.dp)
                .clip(CircleShape)
                .background(statusColor)
                .border(1.5.dp, AuraTokens.Void, CircleShape),
        )
    }
}
