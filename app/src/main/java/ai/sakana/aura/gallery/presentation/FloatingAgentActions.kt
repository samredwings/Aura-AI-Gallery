package ai.sakana.aura.gallery.presentation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.sakana.aura.gallery.R
import ai.sakana.aura.gallery.design.AuraTokens
import kotlin.math.roundToInt

/** Draggable, gently animated Agent orb with tap and long-press actions. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FloatingAgentActions(
    state: LocalAgentUiState,
    onOpenAgent: () -> Unit,
    modifier: Modifier = Modifier,
    selectionCount: Int = 0,
    onLongPress: () -> Unit = {},
) {
    val description = stringResource(R.string.agent_open_workspace)
    val active = state.isThinking || state.isGeneratingResponse || state.isLoadingModel ||
        state.isProcessingPendingActions || state.isRetrying
    val statusColor = when {
        state.modelError != null -> AuraTokens.ErrorSoft
        active -> AuraTokens.AuraB
        state.isModelReady -> AuraTokens.Safelight
        state.colabConnected -> AuraTokens.AuraA
        else -> AuraTokens.PaperFaint
    }
    val transition = rememberInfiniteTransition(label = "agent-orb")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = if (active) 1.09f else 1.035f,
        animationSpec = infiniteRepeatable(
            tween(if (active) 720 else 2100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orb-pulse",
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(if (active) 1250 else 9000)),
        label = "orb-rotation",
    )
    val floatOffset by transition.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            tween(if (active) 900 else 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orb-levitation",
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val orbBounds = 82.dp
        val margin = with(density) { 12.dp.toPx() }
        val boundsPx = with(density) { orbBounds.toPx() }
        val maxX = (constraints.maxWidth - boundsPx - margin).coerceAtLeast(margin)
        val maxY = (constraints.maxHeight - boundsPx - margin).coerceAtLeast(margin)
        var customPosition by remember { mutableStateOf(false) }
        var dragging by remember { mutableStateOf(false) }
        var x by remember { mutableFloatStateOf(maxX) }
        var y by remember { mutableFloatStateOf(maxY) }

        LaunchedEffect(maxX, maxY) {
            if (!customPosition) {
                x = maxX
                y = maxY
            } else {
                x = x.coerceIn(margin, maxX)
                y = y.coerceIn(margin, maxY)
            }
        }
        val animatedX by animateFloatAsState(x, spring(dampingRatio = 0.72f, stiffness = 380f), label = "orb-x")
        val animatedY by animateFloatAsState(y, spring(dampingRatio = 0.72f, stiffness = 380f), label = "orb-y")

        Box(
            modifier = Modifier
                .offset { IntOffset(animatedX.roundToInt(), (animatedY + floatOffset).roundToInt()) }
                .size(orbBounds)
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDragStart = { dragging = true; customPosition = true },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                        onDrag = { change, amount ->
                            change.consume()
                            x = (x + amount.x).coerceIn(margin, maxX)
                            y = (y + amount.y).coerceIn(margin, maxY)
                        },
                    )
                }
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onOpenAgent,
                    onLongClickLabel = stringResource(R.string.agent_open_actions),
                    onLongClick = onLongPress,
                )
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize().scale(if (dragging) 1.08f else pulse)) {
                val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(
                            AuraTokens.AuraB.copy(alpha = if (active) 0.40f else 0.20f),
                            AuraTokens.AuraA.copy(alpha = 0.08f),
                            Color.Transparent,
                        ),
                        center = center,
                    ),
                    radius = size.minDimension * 0.5f,
                    center = center,
                )
                val baseRadius = size.minDimension * 0.35f
                val ringRadius = baseRadius + (rotation / 360f) * size.minDimension * 0.035f
                drawCircle(
                    color = AuraTokens.AuraB.copy(alpha = if (active) 0.52f else 0.24f),
                    radius = ringRadius,
                    center = center,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4.dp.toPx()),
                )
                if (active) {
                    val waveProgress = (rotation / 360f).coerceIn(0f, 1f)
                    drawCircle(
                        color = AuraTokens.AuraB.copy(alpha = (1f - waveProgress) * 0.42f),
                        radius = size.minDimension * (0.28f + waveProgress * 0.22f),
                        center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx()),
                    )
                    repeat(4) { index ->
                        val arcRadius = size.minDimension * (0.40f + (index % 2) * 0.035f)
                        val arcSize = androidx.compose.ui.geometry.Size(arcRadius * 2f, arcRadius * 2f)
                        drawArc(
                            color = AuraTokens.AuraB.copy(alpha = 0.68f - index * 0.08f),
                            startAngle = rotation + index * 90f,
                            sweepAngle = 42f,
                            useCenter = false,
                            topLeft = androidx.compose.ui.geometry.Offset(center.x - arcRadius, center.y - arcRadius),
                            size = arcSize,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
                        )
                    }
                    repeat(5) { index ->
                        val angle = (rotation + index * 72f) * 0.0174532925f
                        val orbit = size.minDimension * (0.43f + (index % 2) * 0.035f)
                        val point = androidx.compose.ui.geometry.Offset(
                            center.x + kotlin.math.cos(angle.toDouble()).toFloat() * orbit,
                            center.y + kotlin.math.sin(angle.toDouble()).toFloat() * orbit,
                        )
                        drawCircle(
                            color = AuraTokens.Paper.copy(alpha = 0.72f),
                            radius = (1.5f + (index % 2) * 0.6f).dp.toPx(),
                            center = point,
                        )
                    }
                }
            }
            Box(
                Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(AuraTokens.Surface3, AuraTokens.Void)))
                    .border(1.dp, AuraTokens.HairlineStrong, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_orb),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(58.dp),
                )
            }
            if (selectionCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .sizeIn(minWidth = 22.dp, minHeight = 22.dp)
                        .clip(CircleShape)
                        .background(AuraTokens.Safelight)
                        .border(1.5.dp, AuraTokens.Void, CircleShape)
                        .semantics {
                            contentDescription = if (selectionCount == 1) {
                                "1 item selected for Aura Agent"
                            } else {
                                "$selectionCount items selected for Aura Agent"
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = selectionCount.toString(),
                        color = AuraTokens.InkOnAccent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(9.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(statusColor)
                    .border(1.5.dp, AuraTokens.Void, CircleShape),
            )
        }
    }
}
