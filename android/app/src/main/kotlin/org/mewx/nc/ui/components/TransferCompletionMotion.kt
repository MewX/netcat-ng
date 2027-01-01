package org.mewx.nc.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.mewx.nc.ui.NetcatTestTags
import org.mewx.nc.ui.stream.TransferPhase
import org.mewx.nc.ui.theme.LocalNetcatExtendedColors

/**
 * Returns true when Android's system "Remove animations" / animator scale = 0 setting is active.
 */
fun isSystemReducedMotionEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    ) == 0f
}.getOrDefault(false)

/**
 * Material 3 Expressive morphing status seal for Quick Flow runs (modeled after Google Wallet's
 * M3E confirmation badge):
 * - Running: calm Cobalt circle holding a Bolt icon (keeping visual motion focus on the wave bar).
 * - Completed: springs from [MaterialShapes.Circle] into [MaterialShapes.Cookie9Sided] with
 *   spatial spring physics, a subtle settle twist, a one-shot emerald ripple ring drawn via
 *   `drawBehind` (zero layout expansion), and a progressively drawn checkmark stroke.
 * - Failed: clean non-bouncing error circle with WarningAmber.
 *
 * Strictly finite (zero infinite animation loops once settled) and respects reduced motion.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FlowStatusSeal(
    phase: TransferPhase,
    completionEventId: Long,
    animateFreshCompletion: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val extended = LocalNetcatExtendedColors.current
    val motionScheme = MaterialTheme.motionScheme
    val reducedMotion = remember(context) { isSystemReducedMotionEnabled(context) }

    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val morphPath = remember { Path() }
    val scaleMatrix = remember { Matrix() }
    val checkFullPath = remember { Path() }
    val checkTrimPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    val morphProgress = remember {
        Animatable(if (phase == TransferPhase.COMPLETED && (!animateFreshCompletion || reducedMotion)) 1f else 0f)
    }
    val sealScale = remember { Animatable(1f) }
    val sealRotation = remember { Animatable(0f) }
    val checkProgress = remember {
        Animatable(if (phase == TransferPhase.COMPLETED && (!animateFreshCompletion || reducedMotion)) 1f else 0f)
    }
    val rippleProgress = remember { Animatable(0f) }
    val rippleAlpha = remember { Animatable(0f) }

    LaunchedEffect(phase, completionEventId, animateFreshCompletion, reducedMotion) {
        when (phase) {
            TransferPhase.COMPLETED -> {
                if (!animateFreshCompletion || reducedMotion) {
                    morphProgress.snapTo(1f)
                    sealScale.snapTo(1f)
                    sealRotation.snapTo(0f)
                    checkProgress.snapTo(1f)
                    rippleProgress.snapTo(0f)
                    rippleAlpha.snapTo(0f)
                } else {
                    morphProgress.snapTo(0f)
                    sealScale.snapTo(0.82f)
                    sealRotation.snapTo(-18f)
                    checkProgress.snapTo(0f)
                    rippleProgress.snapTo(0f)
                    rippleAlpha.snapTo(0.36f)

                    val spatialSpec = motionScheme.defaultSpatialSpec<Float>()
                    val effectsSpec = motionScheme.fastEffectsSpec<Float>()
                    launch { morphProgress.animateTo(1f, animationSpec = spatialSpec) }
                    launch { sealScale.animateTo(1f, animationSpec = spatialSpec) }
                    launch { sealRotation.animateTo(0f, animationSpec = spatialSpec) }
                    launch {
                        rippleProgress.animateTo(1f, animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing))
                    }
                    launch {
                        rippleAlpha.animateTo(0f, animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing))
                    }
                    launch {
                        delay(90L)
                        checkProgress.animateTo(1f, animationSpec = effectsSpec)
                    }
                }
            }
            else -> {
                morphProgress.snapTo(0f)
                sealScale.snapTo(1f)
                sealRotation.snapTo(0f)
                checkProgress.snapTo(0f)
                rippleProgress.snapTo(0f)
                rippleAlpha.snapTo(0f)
            }
        }
    }

    val containerColor by animateColorAsState(
        targetValue = when (phase) {
            TransferPhase.COMPLETED -> extended.onlineContainer
            TransferPhase.FAILED -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primaryContainer
        },
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "flow-seal-container"
    )
    val rippleColor = extended.online

    Box(
        modifier = modifier
            .size(44.dp)
            .testTag(NetcatTestTags.TRANSFER_HERO_STATUS_SEAL)
            .drawBehind {
                val a = rippleAlpha.value
                if (a > 0.005f) {
                    val baseRadius = size.minDimension * 0.46f
                    val radius = baseRadius * (0.92f + 0.50f * rippleProgress.value)
                    drawCircle(
                        color = rippleColor.copy(alpha = a),
                        radius = radius,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    scaleX = sealScale.value
                    scaleY = sealScale.value
                    rotationZ = sealRotation.value
                }
        ) {
            morphPath.rewind()
            morph.toPath(progress = morphProgress.value.coerceIn(0f, 1f), path = morphPath)
            scaleMatrix.reset()
            scaleMatrix.scale(size.width, size.height)
            morphPath.transform(scaleMatrix)
            drawPath(path = morphPath, color = containerColor)

            if (phase == TransferPhase.COMPLETED && checkProgress.value > 0.005f) {
                checkFullPath.rewind()
                checkFullPath.moveTo(size.width * 0.29f, size.height * 0.52f)
                checkFullPath.lineTo(size.width * 0.44f, size.height * 0.67f)
                checkFullPath.lineTo(size.width * 0.72f, size.height * 0.36f)

                pathMeasure.setPath(checkFullPath, forceClosed = false)
                checkTrimPath.rewind()
                pathMeasure.getSegment(
                    startDistance = 0f,
                    stopDistance = pathMeasure.length * checkProgress.value.coerceIn(0f, 1f),
                    destination = checkTrimPath,
                    startWithMoveTo = true
                )
                drawPath(
                    path = checkTrimPath,
                    color = extended.online,
                    style = Stroke(
                        width = 2.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }

        if (phase != TransferPhase.COMPLETED) {
            Icon(
                imageVector = if (phase == TransferPhase.FAILED) Icons.Rounded.WarningAmber else Icons.Rounded.Bolt,
                contentDescription = null,
                tint = if (phase == TransferPhase.FAILED) {
                    MaterialTheme.colorScheme.onError
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * Compact segmented step rail for Quick Flow execution & completion (modeled after Google Photos /
 * Android Setup multi-step pipelines). Maintains a strict fixed `6.dp` height so FlowCard below
 * never shifts vertically when steps complete.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FlowStepProgressRail(
    phase: TransferPhase,
    activeStepIndex: Int,
    completedStepCount: Int,
    totalSteps: Int,
    modifier: Modifier = Modifier
) {
    if (totalSteps <= 0) return
    val extended = LocalNetcatExtendedColors.current
    val motionScheme = MaterialTheme.motionScheme
    val cappedSteps = totalSteps.coerceAtMost(12)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .testTag(NetcatTestTags.TRANSFER_HERO_FLOW_STEPS_RAIL),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (idx in 0 until cappedSteps) {
            val isCompleted = phase == TransferPhase.COMPLETED || idx < completedStepCount
            val isCurrentActive = phase == TransferPhase.RUNNING_FLOW && idx == activeStepIndex
            val isCurrentFailed = phase == TransferPhase.FAILED && idx == activeStepIndex

            val segmentWeight by animateFloatAsState(
                targetValue = if (isCurrentActive) 1.45f else 1f,
                animationSpec = motionScheme.defaultSpatialSpec(),
                label = "flow-step-weight-$idx"
            )
            val segmentColor by animateColorAsState(
                targetValue = when {
                    isCompleted -> extended.online
                    isCurrentFailed -> MaterialTheme.colorScheme.error
                    isCurrentActive -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                },
                animationSpec = motionScheme.defaultEffectsSpec(),
                label = "flow-step-color-$idx"
            )

            Box(
                modifier = Modifier
                    .weight(segmentWeight)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(segmentColor)
            )
        }
    }
}

/**
 * Fixed-height (`10.dp`) progress track slot for Quick Flows:
 * - While running: displays MD3 Expressive [LinearWavyProgressIndicator].
 * - On fresh completion: smoothly flattens wave amplitude to `0f` in emerald for 240 ms (Quick Share
 *   pattern), then unmounts the wavy indicator and swaps in-place to a static zero-cost `4.dp`
 *   emerald hairline inside the exact same `10.dp` slot — guaranteeing ZERO vertical reflow that
 *   could shift FlowCard's Run button underneath the user's finger, and ZERO lingering infinite
 *   animation loops for Robolectric `waitForIdle()`.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FlowTrackSlot(
    phase: TransferPhase,
    progressFraction: Float,
    completionEventId: Long,
    animateFreshCompletion: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val extended = LocalNetcatExtendedColors.current
    val reducedMotion = remember(context) { isSystemReducedMotionEnabled(context) }

    var flatteningWave by remember(completionEventId) {
        mutableStateOf(phase == TransferPhase.COMPLETED && animateFreshCompletion && !reducedMotion)
    }

    LaunchedEffect(phase, completionEventId, animateFreshCompletion, reducedMotion) {
        if (phase == TransferPhase.COMPLETED && animateFreshCompletion && !reducedMotion) {
            flatteningWave = true
            delay(240L)
            flatteningWave = false
        } else {
            flatteningWave = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            phase == TransferPhase.RUNNING_FLOW -> {
                if (progressFraction >= 0f) {
                    LinearWavyProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            phase == TransferPhase.COMPLETED && flatteningWave -> {
                LinearWavyProgressIndicator(
                    progress = { 1f },
                    color = extended.online,
                    trackColor = extended.onlineContainer,
                    amplitude = { 0f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            phase == TransferPhase.COMPLETED -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(extended.online.copy(alpha = 0.85f))
                )
            }
            else -> Unit
        }
    }
}

/**
 * Lightweight Material 3 Expressive status seal for single-file sends (modeled after Google Drive
 * & Gmail single-action confirmations):
 * - Smaller (`36.dp`) pure circular badge — no Cookie9Sided morph, no twist, no ripple ring.
 * - Uses `fastSpatialSpec()` / `fastEffectsSpec()` (~220 ms) for a crisp, unobtrusive scale settle
 *   (`0.90f -> 1f`) and immediate rounded checkmark path draw so rapid repeated sends stay snappy.
 * - Strictly finite (zero infinite loops) and respects system reduced motion.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SingleFileStatusSeal(
    phase: TransferPhase,
    completionEventId: Long,
    animateFreshCompletion: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val extended = LocalNetcatExtendedColors.current
    val motionScheme = MaterialTheme.motionScheme
    val reducedMotion = remember(context) { isSystemReducedMotionEnabled(context) }

    val checkFullPath = remember { Path() }
    val checkTrimPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    val sealScale = remember { Animatable(1f) }
    val checkProgress = remember {
        Animatable(if (phase == TransferPhase.COMPLETED && (!animateFreshCompletion || reducedMotion)) 1f else 0f)
    }

    LaunchedEffect(phase, completionEventId, animateFreshCompletion, reducedMotion) {
        when (phase) {
            TransferPhase.COMPLETED -> {
                if (!animateFreshCompletion || reducedMotion) {
                    sealScale.snapTo(1f)
                    checkProgress.snapTo(1f)
                } else {
                    sealScale.snapTo(0.90f)
                    checkProgress.snapTo(0f)
                    val fastSpatial = motionScheme.fastSpatialSpec<Float>()
                    val fastEffects = motionScheme.fastEffectsSpec<Float>()
                    launch { sealScale.animateTo(1f, animationSpec = fastSpatial) }
                    launch { checkProgress.animateTo(1f, animationSpec = fastEffects) }
                }
            }
            else -> {
                sealScale.snapTo(1f)
                checkProgress.snapTo(0f)
            }
        }
    }

    val containerColor by animateColorAsState(
        targetValue = when (phase) {
            TransferPhase.COMPLETED -> extended.onlineContainer
            TransferPhase.FAILED -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primaryContainer
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "single-file-seal-container"
    )

    Box(
        modifier = modifier
            .size(36.dp)
            .testTag(NetcatTestTags.TRANSFER_HERO_FILE_STATUS_SEAL),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(36.dp)
                .graphicsLayer {
                    scaleX = sealScale.value
                    scaleY = sealScale.value
                }
        ) {
            drawCircle(color = containerColor)

            if (phase == TransferPhase.COMPLETED && checkProgress.value > 0.005f) {
                checkFullPath.rewind()
                checkFullPath.moveTo(size.width * 0.28f, size.height * 0.52f)
                checkFullPath.lineTo(size.width * 0.44f, size.height * 0.67f)
                checkFullPath.lineTo(size.width * 0.72f, size.height * 0.36f)

                pathMeasure.setPath(checkFullPath, forceClosed = false)
                checkTrimPath.rewind()
                pathMeasure.getSegment(
                    startDistance = 0f,
                    stopDistance = pathMeasure.length * checkProgress.value.coerceIn(0f, 1f),
                    destination = checkTrimPath,
                    startWithMoveTo = true
                )
                drawPath(
                    path = checkTrimPath,
                    color = extended.online,
                    style = Stroke(
                        width = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }

        if (phase != TransferPhase.COMPLETED) {
            Icon(
                imageVector = if (phase == TransferPhase.FAILED) Icons.Rounded.WarningAmber else Icons.AutoMirrored.Rounded.Send,
                contentDescription = null,
                tint = if (phase == TransferPhase.FAILED) {
                    MaterialTheme.colorScheme.onError
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

/**
 * Slim fixed-height (`8.dp`) progress track slot for single-file sends matching [FlowTrackSlot]:
 * - While active: displays MD3 Expressive [LinearWavyProgressIndicator].
 * - On fresh completion: briskly flattens wave amplitude to `0f` in emerald for 160 ms, then
 *   unmounts the wavy indicator and settles in-place to a static `3.dp` emerald hairline with
 *   ZERO vertical reflow underneath `BinarySourceCard` Send buttons.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SingleFileTrackSlot(
    phase: TransferPhase,
    isActive: Boolean,
    progressFraction: Float,
    completionEventId: Long,
    animateFreshCompletion: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val extended = LocalNetcatExtendedColors.current
    val reducedMotion = remember(context) { isSystemReducedMotionEnabled(context) }

    var flatteningWave by remember(completionEventId) {
        mutableStateOf(phase == TransferPhase.COMPLETED && animateFreshCompletion && !reducedMotion)
    }

    LaunchedEffect(phase, completionEventId, animateFreshCompletion, reducedMotion) {
        if (phase == TransferPhase.COMPLETED && animateFreshCompletion && !reducedMotion) {
            flatteningWave = true
            delay(160L)
            flatteningWave = false
        } else {
            flatteningWave = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            isActive -> {
                if (progressFraction >= 0f) {
                    LinearWavyProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            phase == TransferPhase.COMPLETED && flatteningWave -> {
                LinearWavyProgressIndicator(
                    progress = { 1f },
                    color = extended.online,
                    trackColor = extended.onlineContainer,
                    amplitude = { 0f },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            phase == TransferPhase.COMPLETED -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(extended.online.copy(alpha = 0.72f))
                )
            }
            else -> Unit
        }
    }
}
