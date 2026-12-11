package ai.sakana.aura.gallery.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.sakana.aura.gallery.design.AuraTokens
import ai.sakana.aura.gallery.design.InstrumentSerif
import ai.sakana.aura.gallery.design.JetBrainsMono
import ai.sakana.aura.gallery.design.Manrope

/**
 * Shared presentation primitives used by the gallery's feature screens.
 *
 * Kept separate from GalleryRoute so navigation and feature orchestration
 * do not own the reusable empty states, headers, actions and settings rows.
 */
@Composable
internal fun FirstRunLibrary(onChoosePhotos: () -> Unit, onAllowAccess: () -> Unit, accessPermanentlyDenied: Boolean = false) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("No media yet", color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 34.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            if (accessPermanentlyDenied) {
                "Media access is turned off in Android settings. Open app settings to allow Aura to show your device library, or choose photos directly."
            } else {
                "Choose photos, or allow Aura to show your device library. You stay in control of what the app can see."
            },
            color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 14.sp, lineHeight = 22.sp,
        )
        Spacer(Modifier.height(24.dp))
        AmberButton("PICK PHOTOS & VIDEOS", onChoosePhotos)
        TextButton(onClick = onAllowAccess) {
            Text(if (accessPermanentlyDenied) "OPEN APP SETTINGS" else "ALLOW LIBRARY ACCESS", color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 10.sp, letterSpacing = 1.sp)
        }
    }
}

@Composable
internal fun EmptyGallery(onChoosePhotos: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("No media yet", color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 34.sp)
        Spacer(Modifier.height(12.dp))
        Text("Your library is empty.", color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 14.sp)
        Spacer(Modifier.height(18.dp))
        AmberButton("PICK PHOTOS & VIDEOS", onChoosePhotos)
    }
}

@Composable
internal fun EmptyIndexState(title: String, message: String) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.Center) {
        Text(title, color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 32.sp)
        Spacer(Modifier.height(8.dp))
        Text(message, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 14.sp, lineHeight = 22.sp)
    }
}

@Composable
internal fun PageHeader(title: String, metadata: String, onBack: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 10.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = AuraTokens.Paper)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = AuraTokens.Paper, fontFamily = InstrumentSerif, fontSize = 36.sp, lineHeight = 40.sp)
            Spacer(Modifier.height(6.dp))
            Text(metadata, color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 10.sp, letterSpacing = 1.sp)
        }
    }
}

@Composable
internal fun MetricCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(AuraTokens.Surface1).border(1.dp, AuraTokens.Hairline).padding(16.dp),
    ) {
        Text(title.uppercase(), color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 10.sp, letterSpacing = 1.1.sp)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
internal fun SettingsGroup(title: String) {
    Text(title, Modifier.padding(top = 18.dp, bottom = 4.dp), color = AuraTokens.PaperFaint, fontFamily = JetBrainsMono, fontSize = 10.sp, letterSpacing = 1.5.sp)
}

@Composable
internal fun SettingsRow(title: String, hint: String, value: String) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 58.dp).drawBehind {
            drawLine(AuraTokens.Hairline, Offset(0f, size.height - 1.dp.toPx()), Offset(size.width, size.height - 1.dp.toPx()), 1.dp.toPx())
        }.padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(hint, color = AuraTokens.PaperFaint, fontFamily = Manrope, fontSize = 10.sp, lineHeight = 15.sp)
        }
        Text(value, color = AuraTokens.PaperMuted, fontFamily = JetBrainsMono, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
internal fun InfoRule(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().background(AuraTokens.Surface1)) {
        Box(Modifier.width(2.dp).height(72.dp).background(AuraTokens.Safelight))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(title, color = AuraTokens.Paper, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(Modifier.height(3.dp))
            Text(message, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 11.sp, lineHeight = 17.sp)
            if (action != null && onAction != null) {
                TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) {
                    Text(action, color = AuraTokens.Safelight, fontFamily = JetBrainsMono, fontSize = 10.sp, letterSpacing = 0.7.sp)
                }
            }
        }
    }
}

@Composable
internal fun ErrorRule(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().background(AuraTokens.Surface1), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(2.dp).height(50.dp).background(AuraTokens.Safelight))
        Text(message, color = AuraTokens.PaperMuted, fontFamily = Manrope, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 9.dp))
        IconButton(onClick = onDismiss, modifier = Modifier.size(42.dp)) {
            Icon(Icons.Outlined.Close, "Dismiss error", tint = AuraTokens.PaperMuted)
        }
    }
}

@Composable
internal fun AmberButton(text: String, onClick: () -> Unit, height: Int = 48, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.height(height.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = AuraTokens.Safelight, contentColor = AuraTokens.InkOnAccent),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(text, fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 0.2.sp)
    }
}

@Composable
internal fun HairlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier.height(48.dp).border(1.dp, AuraTokens.HairlineStrong.copy(alpha = if (enabled) 1f else 0.45f), RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp)).then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = AuraTokens.Paper.copy(alpha = if (enabled) 1f else 0.38f), fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    }
}
