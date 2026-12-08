package ai.sakana.aura.gallery.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ai.sakana.aura.gallery.design.AuraTokens

/** Compact launcher; editing and information actions require exactly one selected media item. */
@Composable
internal fun FloatingAgentActions(
    state: LocalAgentUiState,
    canEdit: Boolean,
    canViewInfo: Boolean,
    onEdit: () -> Unit,
    onViewInfo: () -> Unit,
    onChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val statusColor = when {
        state.modelError != null -> Color(0xFFDB665E)
        state.isModelReady -> AuraTokens.Safelight
        state.colabConnected -> Color(0xFF8FB9D4)
        else -> AuraTokens.PaperFaint
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SmallFloatingActionButton(
                    onClick = { expanded = false; if (canEdit) onEdit() },
                    modifier = Modifier.semantics {
                        contentDescription = "Edit selected photo"
                        if (!canEdit) disabled()
                    },
                    containerColor = AuraTokens.Surface2,
                    contentColor = if (canEdit) AuraTokens.Safelight else AuraTokens.PaperFaint,
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null)
                }
                SmallFloatingActionButton(
                    onClick = { expanded = false; if (canViewInfo) onViewInfo() },
                    modifier = Modifier.semantics {
                        contentDescription = "View selected media information"
                        if (!canViewInfo) disabled()
                    },
                    containerColor = AuraTokens.Surface2,
                    contentColor = if (canViewInfo) AuraTokens.Safelight else AuraTokens.PaperFaint,
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null)
                }
                SmallFloatingActionButton(
                    onClick = { expanded = false; onChat() },
                    modifier = Modifier.semantics { contentDescription = "Chat with Aura Agent" },
                    containerColor = AuraTokens.Surface2,
                    contentColor = AuraTokens.Safelight,
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null)
                }
            }
        }

        Box {
            FloatingActionButton(
                onClick = { expanded = !expanded },
                modifier = Modifier
                    .size(54.dp)
                    .semantics {
                        contentDescription = if (expanded) "Hide Aura Agent actions" else "Show Aura Agent actions"
                    },
                containerColor = AuraTokens.Safelight,
                contentColor = AuraTokens.InkOnAccent,
            ) {
                Icon(
                    if (expanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                )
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
}
