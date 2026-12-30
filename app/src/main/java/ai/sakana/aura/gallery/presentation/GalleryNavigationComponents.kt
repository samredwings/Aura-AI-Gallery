package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.sakana.aura.gallery.R
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.Manrope

internal enum class Destination { PHOTOS, ALBUMS, EXPLORE, AGENT, PEOPLE, AI_SETS, GENERATION, IMAGE_STUDIO, OPTIMIZE, SETTINGS }

@Composable
internal fun SheetNavigationRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) AuraTokens.AngelicVeilMid else Color.Transparent)
            .then(
                if (selected) Modifier.border(1.dp, AuraTokens.HairlineStrong, RoundedCornerShape(14.dp))
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) AuraTokens.AngelicVeilHigh else AuraTokens.AngelicVeilLow)
                .border(1.dp, if (selected) AuraTokens.HairlineStrong else AuraTokens.Hairline, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) AuraTokens.Paper else AuraTokens.Safelight,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
            Text(
                title,
                color = AuraTokens.Paper,
                fontFamily = Manrope,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                subtitle,
                color = AuraTokens.PaperMuted,
                fontFamily = Manrope,
                fontSize = 11.sp,
            )
        }
        Text(
            "›",
            color = if (selected) AuraTokens.Paper else AuraTokens.PaperFaint,
            fontSize = 20.sp,
        )
    }
}

@Composable
internal fun AuraBottomBar(selected: Destination, onSelect: (Destination) -> Unit) {
    val exploreGroupSelected = selected == Destination.EXPLORE ||
        selected == Destination.AGENT ||
        selected == Destination.PEOPLE ||
        selected == Destination.AI_SETS ||
        selected == Destination.GENERATION ||
        selected == Destination.IMAGE_STUDIO ||
        selected == Destination.OPTIMIZE ||
        selected == Destination.SETTINGS

    Column(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(AuraTokens.GlassMid, AuraTokens.Void),
                ),
            ),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(AuraTokens.Hairline))
        Row(
            Modifier
                .fillMaxWidth()
                .height(66.dp)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavItem(stringResource(R.string.nav_photos), selected == Destination.PHOTOS, Icons.Outlined.GridView) {
                onSelect(Destination.PHOTOS)
            }
            NavItem(stringResource(R.string.nav_albums), selected == Destination.ALBUMS, Icons.Outlined.Folder) {
                onSelect(Destination.ALBUMS)
            }
            NavItem(stringResource(R.string.nav_explore), exploreGroupSelected, Icons.Outlined.Explore) {
                onSelect(Destination.EXPLORE)
            }
        }
    }
}

@Composable
private fun NavItem(label: String, selected: Boolean, icon: ImageVector, onClick: () -> Unit) {
    Column(
        Modifier
            .width(88.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) AuraTokens.AngelicVeilMid else Color.Transparent)
            .then(
                if (selected) Modifier.border(1.dp, AuraTokens.HairlineStrong, RoundedCornerShape(14.dp))
                else Modifier
            )
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) AuraTokens.Paper else AuraTokens.PaperFaint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            color = if (selected) AuraTokens.Paper else AuraTokens.PaperFaint,
            fontFamily = Manrope,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}


@Composable
internal fun AuraAdaptiveNavigation(
    selected: Destination,
    expanded: Boolean,
    onSelect: (Destination) -> Unit,
) {
    val exploreSelected = selected in setOf(
        Destination.EXPLORE,
        Destination.AGENT,
        Destination.PEOPLE,
        Destination.AI_SETS,
        Destination.GENERATION,
        Destination.IMAGE_STUDIO,
        Destination.OPTIMIZE,
        Destination.SETTINGS,
    )

    Column(
        Modifier
            .width(if (expanded) 232.dp else 88.dp)
            .fillMaxHeight()
            .background(Brush.horizontalGradient(listOf(AuraTokens.GlassMid, AuraTokens.Void)))
            .padding(horizontal = if (expanded) 12.dp else 6.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (expanded) {
            Text(
                "AURA",
                Modifier.padding(start = 14.dp, top = 8.dp, bottom = 18.dp),
                color = AuraTokens.Paper,
                fontFamily = Manrope,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
            )
        } else {
            Spacer(Modifier.height(8.dp))
        }
        AdaptiveNavItem(stringResource(R.string.nav_photos), selected == Destination.PHOTOS, Icons.Outlined.GridView, expanded) {
            onSelect(Destination.PHOTOS)
        }
        AdaptiveNavItem(stringResource(R.string.nav_albums), selected == Destination.ALBUMS, Icons.Outlined.Folder, expanded) {
            onSelect(Destination.ALBUMS)
        }
        AdaptiveNavItem(stringResource(R.string.nav_explore), exploreSelected, Icons.Outlined.Explore, expanded) {
            onSelect(Destination.EXPLORE)
        }
    }
}

@Composable
private fun AdaptiveNavItem(
    label: String,
    selected: Boolean,
    icon: ImageVector,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val itemModifier = Modifier
        .fillMaxWidth()
        .height(if (expanded) 52.dp else 68.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(if (selected) AuraTokens.AngelicVeilMid else Color.Transparent)
        .then(
            if (selected) Modifier.border(1.dp, AuraTokens.HairlineStrong, RoundedCornerShape(14.dp))
            else Modifier
        )
        .selectable(selected = selected, role = Role.Tab, onClick = onClick)
        .padding(horizontal = if (expanded) 14.dp else 4.dp, vertical = 6.dp)

    if (expanded) {
        Row(itemModifier, verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) AuraTokens.Paper else AuraTokens.PaperFaint,
                modifier = Modifier.size(20.dp),
            )
            Text(
                label,
                Modifier.padding(start = 14.dp),
                color = if (selected) AuraTokens.Paper else AuraTokens.PaperFaint,
                fontFamily = Manrope,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    } else {
        Column(
            itemModifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) AuraTokens.Paper else AuraTokens.PaperFaint,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                label,
                color = if (selected) AuraTokens.Paper else AuraTokens.PaperFaint,
                fontFamily = Manrope,
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}
