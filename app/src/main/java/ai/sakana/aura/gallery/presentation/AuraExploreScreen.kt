package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import ai.sakana.aura.gallery.R
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope

@Composable
internal fun AuraExploreScreen(
    mediaCount: Int,
    peopleCount: Int,
    aiSetCount: Int,
    deletedCount: Int,
    hasPhotos: Boolean,
    onAgent: () -> Unit,
    onMore: () -> Unit,
    onPeople: () -> Unit,
    onAiSets: () -> Unit,
    onGeneration: () -> Unit,
    onImageStudio: () -> Unit,
    onOptimize: () -> Unit,
    onContinuationShots: () -> Unit,
    onAiEraseLatest: () -> Unit,
    onEditLatest: () -> Unit,
    onRecentlyDeleted: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize()
            .background(AuraTokens.Void)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "AURA  /  PERSONAL WORKSPACE",
                    color = AuraTokens.Safelight,
                    fontFamily = JetBrainsMono,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                )
                Text(
                    "Explore",
                    color = AuraTokens.Paper,
                    fontFamily = InstrumentSerif,
                    fontSize = 38.sp,
                    lineHeight = 42.sp,
                )
                Text(
                    "Your library, tools and visual intelligence.",
                    color = AuraTokens.PaperMuted,
                    fontFamily = Manrope,
                    fontSize = 12.sp,
                )
            }
            IconButton(onClick = onMore) {
                Icon(
                    Icons.Outlined.MoreVert,
                    contentDescription = stringResource(R.string.nav_more_destinations),
                    tint = AuraTokens.PaperMuted,
                )
            }
        }

        Card(
            onClick = onAgent,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface2),
            border = BorderStroke(1.dp, AuraTokens.Safelight.copy(alpha = 0.28f)),
        ) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = AuraTokens.Safelight.copy(alpha = 0.14f), modifier = Modifier.size(46.dp)) {
                        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = AuraTokens.Safelight, modifier = Modifier.size(23.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("AURA AGENT", color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.sp)
                        Text("Your gallery, in conversation", color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("↗", color = AuraTokens.Safelight, fontSize = 22.sp)
                }
                Text(
                    "Find a photo, group continuation shots, open an edit, or organize your library with private on-device commands.",
                    color = AuraTokens.PaperMuted,
                    fontFamily = Manrope,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    MiniStatus("PRIVATE", AuraTokens.Safelight)
                    MiniStatus("LOCAL FIRST", AuraTokens.PaperMuted)
                    MiniStatus("ACTION REVIEW", AuraTokens.PaperMuted)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
            WorkspaceStat("$mediaCount", "MEDIA", Modifier.weight(1f))
            WorkspaceStat("$peopleCount", "PEOPLE", Modifier.weight(1f))
            WorkspaceStat("$aiSetCount", "AI SETS", Modifier.weight(1f))
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ExploreSectionLabel("INTELLIGENCE", "Organize relationships and visual context")
            ExploreFeatureCard(
                title = "Generation Intelligence",
                description = "Characters, generator metadata and reviewed media lineage.",
                detail = "CHARACTERS · COLLECTIONS · LINEAGE",
                icon = Icons.Outlined.Timeline,
                accent = AuraTokens.AuraB,
                onClick = onGeneration,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                CompactExploreCard("People", "Face groups", Icons.Outlined.PeopleOutline, Modifier.weight(1f), onClick = onPeople)
                CompactExploreCard("AI Sets", "Scene collections", Icons.Outlined.FolderSpecial, Modifier.weight(1f), onClick = onAiSets)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ExploreSectionLabel("VISUAL WORKFLOWS", "Start an edit or find related shots")
            ExploreFeatureCard(
                title = "Image Studio",
                description = "Generate a new image from a text prompt using Hugging Face Inference. Source photos are not uploaded in this first cloud workflow.",
                detail = "TEXT-TO-IMAGE · SEPARATE GALLERY OUTPUT",
                icon = Icons.Outlined.AutoAwesome,
                accent = AuraTokens.AuraA,
                onClick = onImageStudio,
            )
            ExploreFeatureCard(
                title = "Find continuation shots",
                description = "Review candidate sequences using capture timing, aspect ratio and perceptual similarity. Save only the groups you confirm.",
                detail = "SUGGESTIONS · USER-CONFIRMED SAVE",
                icon = Icons.Outlined.PhotoCamera,
                accent = AuraTokens.AuraA,
                onClick = onContinuationShots,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                CompactExploreCard("AI Erase", if (hasPhotos) "Remove object or text" else "Add a photo first", Icons.Outlined.AutoFixHigh, Modifier.weight(1f), enabled = hasPhotos, onClick = onAiEraseLatest)
                CompactExploreCard("Tone editor", if (hasPhotos) "Light, color and crop" else "Add a photo first", Icons.Outlined.AutoAwesome, Modifier.weight(1f), enabled = hasPhotos, onClick = onEditLatest)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ExploreSectionLabel("TOOLS & LIBRARY", "Review before changing anything")
            ExploreFeatureCard(
                title = "Optimize",
                description = "Find exact and visually similar duplicates. Review every group before moving copies to Trash.",
                detail = "READ-ONLY SCAN · REVIEW TO DELETE",
                icon = Icons.Outlined.Tune,
                accent = AuraTokens.Safelight,
                onClick = onOptimize,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                CompactExploreCard(
                    "Recently Deleted",
                    "$deletedCount items",
                    Icons.Outlined.DeleteOutline,
                    Modifier.weight(1f),
                    onClick = onRecentlyDeleted,
                )
                CompactExploreCard("Settings", "Privacy & storage", Icons.Outlined.Settings, Modifier.weight(1f), onClick = onSettings)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = AuraTokens.PaperFaint, modifier = Modifier.size(14.dp))
            Text(
                "Your device library stays on this device. Similarity suggestions are not identity claims; imported generator metadata stays unverified until reviewed.",
                color = AuraTokens.PaperFaint,
                fontFamily = Manrope,
                fontSize = 9.sp,
                lineHeight = 14.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ExploreSectionLabel(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = AuraTokens.Paper, fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 1.2.sp)
        Text(subtitle, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp)
    }
}

@Composable
private fun MiniStatus(label: String, tint: Color) {
    Surface(shape = RoundedCornerShape(50), color = tint.copy(alpha = 0.09f), border = BorderStroke(1.dp, tint.copy(alpha = 0.18f))) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 5.dp), color = tint, fontFamily = JetBrainsMono, fontSize = 7.sp, letterSpacing = 0.5.sp)
    }
}

@Composable
private fun WorkspaceStat(value: String, label: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(17.dp), color = AuraTokens.Surface1, border = BorderStroke(1.dp, AuraTokens.Hairline)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(value, color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 25.sp)
            Text(label, color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 8.sp, letterSpacing = 0.7.sp)
        }
    }
}

@Composable
private fun ExploreFeatureCard(
    title: String,
    description: String,
    detail: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = AuraTokens.Surface1),
        border = BorderStroke(1.dp, AuraTokens.Hairline),
    ) {
        Row(
            Modifier.fillMaxWidth().background(AuraTokens.AngelicVeilLow).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(accent.copy(alpha = 0.13f))
                    .border(1.dp, accent.copy(alpha = 0.24f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(description, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 11.sp, lineHeight = 16.sp)
                Text(detail, color = accent.copy(alpha = 0.88f), fontFamily = JetBrainsMono, fontSize = 9.sp, letterSpacing = 0.4.sp)
            }
            Text("›", color = accent, fontSize = 24.sp)
        }
    }
}

@Composable
private fun CompactExploreCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(17.dp),
        color = AuraTokens.Surface1,
        border = BorderStroke(1.dp, if (enabled) AuraTokens.Hairline else AuraTokens.Hairline.copy(alpha = 0.5f)),
    ) {
        Column(
            Modifier
                .background(if (enabled) AuraTokens.AngelicVeilLow else Color.Transparent)
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (enabled) AuraTokens.AngelicVeilMid else AuraTokens.AngelicVeilLow)
                    .border(1.dp, if (enabled) AuraTokens.HairlineStrong else AuraTokens.Hairline, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (enabled) AuraTokens.Safelight else AuraTokens.PaperFaint,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = if (enabled) AuraTokens.Paper else AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
