package dev.msbs.cyclauncher.seasonal

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SweepGradient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.msbs.cyclauncher.HandSide
import dev.msbs.cyclauncher.R
import dev.msbs.cyclauncher.ui.components.AppModalDialog
import dev.msbs.cyclauncher.ui.components.TouchMarqueeText
import dev.msbs.cyclauncher.ui.components.rememberClampedPopupOffset
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.LocalAnimationsEnabled
import dev.msbs.cyclauncher.ui.theme.LocalShadowSettings
import dev.msbs.cyclauncher.ui.theme.PopupTheme
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Balanced-luminance deterministic multicolor cycle for the shimmering snowflake and rainbow bonus.
 * Wraps back to the initial color so [SweepGradient] produces zero seam.
 */
internal val SEASONAL_RAINBOW_COLORS = intArrayOf(
    0xFFFF4545.toInt(),
    0xFFFFDD2B.toInt(),
    0xFF34C759.toInt(),
    0xFF29B6F6.toInt(),
    0xFFFFFFFF.toInt(),
    0xFFFF4545.toInt()
)

private val SEASONAL_RAINBOW_POSITIONS = floatArrayOf(
    0f,
    0.2f,
    0.4f,
    0.6f,
    0.8f,
    1f
)

internal const val SNOWFLAKE_LINE_BUFFER_SIZE = 36 * 4
private const val COS_60 = 0.5f
private const val SIN_60 = 0.8660254f

/**
 * Draws a crisp 6-branch crystalline snowflake onto a native [android.graphics.Canvas]
 * using the supplied pre-allocated [paint] and [lineBuffer] (`36 * 4` floats).
 */
internal fun drawCrystallineSnowflake(
    canvas: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    paint: Paint,
    lineBuffer: FloatArray,
    rotationRad: Float = 0f
) {
    if (radius <= 1f) return
    paint.style = Paint.Style.STROKE
    paint.strokeCap = Paint.Cap.ROUND
    paint.strokeJoin = Paint.Join.ROUND
    paint.strokeWidth = (radius * 0.16f).coerceAtLeast(1.5f)

    val coreR = radius * 0.22f
    val innerBase = radius * 0.48f
    val innerTipAlong = radius * 0.65f
    val innerTipPerp = radius * 0.21f
    val outerBase = radius * 0.75f
    val outerTipAlong = radius * 0.88f
    val outerTipPerp = radius * 0.135f
    val armStart = radius * 0.08f

    var ux = cos(rotationRad)
    var uy = sin(rotationRad)
    var idx = 0

    var prevCoreX = 0f
    var prevCoreY = 0f
    var firstCoreX = 0f
    var firstCoreY = 0f

    for (i in 0 until 6) {
        val px = -uy
        val py = ux

        // Main arm
        lineBuffer[idx++] = cx + ux * armStart
        lineBuffer[idx++] = cy + uy * armStart
        lineBuffer[idx++] = cx + ux * radius
        lineBuffer[idx++] = cy + uy * radius

        // Inner chevron barbs
        val ibx = cx + ux * innerBase
        val iby = cy + uy * innerBase
        val itx = cx + ux * innerTipAlong
        val ity = cy + uy * innerTipAlong
        lineBuffer[idx++] = ibx
        lineBuffer[idx++] = iby
        lineBuffer[idx++] = itx + px * innerTipPerp
        lineBuffer[idx++] = ity + py * innerTipPerp

        lineBuffer[idx++] = ibx
        lineBuffer[idx++] = iby
        lineBuffer[idx++] = itx - px * innerTipPerp
        lineBuffer[idx++] = ity - py * innerTipPerp

        // Outer chevron barbs
        val obx = cx + ux * outerBase
        val oby = cy + uy * outerBase
        val otx = cx + ux * outerTipAlong
        val oty = cy + uy * outerTipAlong
        lineBuffer[idx++] = obx
        lineBuffer[idx++] = oby
        lineBuffer[idx++] = otx + px * outerTipPerp
        lineBuffer[idx++] = oty + py * outerTipPerp

        lineBuffer[idx++] = obx
        lineBuffer[idx++] = oby
        lineBuffer[idx++] = otx - px * outerTipPerp
        lineBuffer[idx++] = oty - py * outerTipPerp

        // Central hexagonal crystal ring
        val coreX = cx + ux * coreR
        val coreY = cy + uy * coreR
        if (i == 0) {
            firstCoreX = coreX
            firstCoreY = coreY
        } else {
            lineBuffer[idx++] = prevCoreX
            lineBuffer[idx++] = prevCoreY
            lineBuffer[idx++] = coreX
            lineBuffer[idx++] = coreY
        }
        prevCoreX = coreX
        prevCoreY = coreY

        // Advance 60 degrees without extra sin/cos calls
        val nextUx = ux * COS_60 - uy * SIN_60
        val nextUy = ux * SIN_60 + uy * COS_60
        ux = nextUx
        uy = nextUy
    }
    lineBuffer[idx++] = prevCoreX
    lineBuffer[idx++] = prevCoreY
    lineBuffer[idx++] = firstCoreX
    lineBuffer[idx++] = firstCoreY

    canvas.drawLines(lineBuffer, 0, idx, paint)
}

/**
 * Solid-color [Color] convenience overload for Compose `DrawScope` usage.
 */
internal fun drawCrystallineSnowflake(
    canvas: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color,
    paint: Paint,
    lineBuffer: FloatArray,
    rotationRad: Float = 0f
) {
    paint.shader = null
    paint.color = color.toArgb()
    drawCrystallineSnowflake(
        canvas = canvas,
        cx = cx,
        cy = cy,
        radius = radius,
        paint = paint,
        lineBuffer = lineBuffer,
        rotationRad = rotationRad
    )
}

/**
 * Smoothly shimmering multicolor snowflake icon.
 * Colors flow across branches via a rotated [SweepGradient] while the snowflake geometry
 * stays steady, pausing when off-screen or paused for battery efficiency.
 */
@Composable
fun ShimmeringSnowflakeIcon(
    size: Dp,
    isAnimating: Boolean,
    showShadows: Boolean,
    primaryTextColor: PrimaryTextColor,
    modifier: Modifier = Modifier,
    playLaunchSpin: Boolean = false
) {
    val shadowSettings = LocalShadowSettings.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val effectiveAnimating = isAnimating && animationsEnabled
    val lifecycleOwner = LocalLifecycleOwner.current

    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var phaseDeg by remember { mutableFloatStateOf(0f) }
    var spinRotationRad by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(effectiveAnimating, isResumed) {
        if (!effectiveAnimating || !isResumed) return@LaunchedEffect
        val direction = SeasonalWinterPrefs.shimmerDirection
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    phaseDeg = ((phaseDeg + dt * 81f * direction) % 360f + 360f) % 360f
                }
                lastNanos = frameNanos
            }
        }
    }

    LaunchedEffect(playLaunchSpin, effectiveAnimating, isResumed) {
        if (!effectiveAnimating) {
            spinRotationRad = 0f
            return@LaunchedEffect
        }
        if (!playLaunchSpin || !isResumed) return@LaunchedEffect
        if (!SeasonalWinterPrefs.tryStartLaunchSpin()) return@LaunchedEffect
        val direction = SeasonalWinterPrefs.shimmerDirection
        val totalTurnsRad = 4f * PI.toFloat() * direction
        val durationSec = 1.65f
        var elapsed = 0f
        var lastNanos = 0L
        while (elapsed < durationSec) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsed = (elapsed + dt).coerceAtMost(durationSec)
                    val p = (elapsed / durationSec).coerceIn(0f, 1f)
                    val eased = if (p < 0.5f) {
                        4f * p * p * p
                    } else {
                        val inv = -2f * p + 2f
                        1f - (inv * inv * inv) / 2f
                    }
                    spinRotationRad = totalTurnsRad * eased
                }
                lastNanos = frameNanos
            }
        }
        spinRotationRad = 0f
    }

    val shadowColor = remember(primaryTextColor, shadowSettings.shadowColorOverride) {
        primaryTextColor.getShadowColor(shadowSettings.shadowColorOverride).copy(alpha = 0.55f)
    }

    val gradientPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val shadowPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val shaderMatrix = remember { Matrix() }
    val lineBuffer = remember { FloatArray(SNOWFLAKE_LINE_BUFFER_SIZE) }
    val shaderState = remember {
        object {
            var cx = -1f
            var cy = -1f
            var gradient: SweepGradient? = null
        }
    }

    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width * 0.5f
        val cy = this.size.height * 0.5f
        val radius = this.size.minDimension * 0.44f
        val baseAngle = -PI.toFloat() / 6f + spinRotationRad

        if (shaderState.gradient == null || shaderState.cx != cx || shaderState.cy != cy) {
            shaderState.cx = cx
            shaderState.cy = cy
            shaderState.gradient = SweepGradient(
                cx,
                cy,
                SEASONAL_RAINBOW_COLORS,
                SEASONAL_RAINBOW_POSITIONS
            )
        }

        val shader = shaderState.gradient
        if (shader != null) {
            shaderMatrix.setRotate(phaseDeg, cx, cy)
            shader.setLocalMatrix(shaderMatrix)
        }
        gradientPaint.shader = shader

        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas
            if (showShadows) {
                val shadowShift = 1.dp.toPx()
                drawCrystallineSnowflake(
                    canvas = nativeCanvas,
                    cx = cx + shadowShift,
                    cy = cy + shadowShift,
                    radius = radius,
                    color = shadowColor,
                    paint = shadowPaint,
                    lineBuffer = lineBuffer,
                    rotationRad = baseAngle
                )
            }
            drawCrystallineSnowflake(
                canvas = nativeCanvas,
                cx = cx,
                cy = cy,
                radius = radius,
                paint = gradientPaint,
                lineBuffer = lineBuffer,
                rotationRad = baseAngle
            )
        }
    }
}

/**
 * Animated two-row visual rule illustration showing:
 * - Yellow snowflake + Blue flame -> red cross (different colors cannot be caught)
 * - Blue snowflake + Blue flame -> green checkmark (matching colors can be caught)
 */
@Composable
fun SeasonalRulesVisualGuide(
    contentColor: Color,
    surfaceColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val animationsEnabled = LocalAnimationsEnabled.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var animTimeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isResumed, animationsEnabled) {
        if (!animationsEnabled) {
            animTimeSec = 0f
            return@LaunchedEffect
        }
        if (!isResumed) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    animTimeSec += dt
                }
                lastNanos = frameNanos
            }
        }
    }

    val lineBuffer = remember { FloatArray(SNOWFLAKE_LINE_BUFFER_SIZE) }
    val flakePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val outerFlamePath = remember { Path() }
    val innerFlamePath = remember { Path() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SeasonalRuleRow(
            snowflakeColor = GameColor.YELLOW.color,
            flameColor = GameColor.WHITE.color,
            isMatch = false,
            contentColor = contentColor,
            surfaceColor = surfaceColor,
            borderColor = borderColor,
            animTimeProvider = { animTimeSec },
            lineBuffer = lineBuffer,
            flakePaint = flakePaint,
            outerFlamePath = outerFlamePath,
            innerFlamePath = innerFlamePath
        )
        SeasonalRuleRow(
            snowflakeColor = GameColor.BLUE.color,
            flameColor = GameColor.BLUE.color,
            isMatch = true,
            contentColor = contentColor,
            surfaceColor = surfaceColor,
            borderColor = borderColor,
            animTimeProvider = { animTimeSec },
            lineBuffer = lineBuffer,
            flakePaint = flakePaint,
            outerFlamePath = outerFlamePath,
            innerFlamePath = innerFlamePath
        )
    }
}

@Composable
private fun SeasonalRuleRow(
    snowflakeColor: Color,
    flameColor: Color,
    isMatch: Boolean,
    contentColor: Color,
    surfaceColor: Color,
    borderColor: Color,
    animTimeProvider: () -> Float,
    lineBuffer: FloatArray,
    flakePaint: Paint,
    outerFlamePath: Path,
    innerFlamePath: Path
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(surfaceColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Canvas(modifier = Modifier.size(28.dp)) {
            val t = animTimeProvider()
            val swayX = if (isMatch) 0f else sin(t * 4.2f) * 2.dp.toPx()
            val bobY = if (isMatch) sin(t * 3.0f) * 2.dp.toPx() else 0f
            val cx = size.width * 0.5f + swayX
            val cy = size.height * 0.5f + bobY
            val r = size.minDimension * 0.40f
            drawCircle(
                color = snowflakeColor.copy(alpha = 0.22f),
                radius = r * 1.15f,
                center = Offset(cx, cy)
            )
            drawIntoCanvas { canvas ->
                drawCrystallineSnowflake(
                    canvas = canvas.nativeCanvas,
                    cx = cx,
                    cy = cy,
                    radius = r,
                    color = snowflakeColor,
                    paint = flakePaint,
                    lineBuffer = lineBuffer,
                    rotationRad = t * 0.6f
                )
            }
            drawCircle(
                color = Color.White.copy(alpha = 0.85f),
                radius = r * 0.14f,
                center = Offset(cx, cy)
            )
        }

        Text(
            text = "+",
            color = contentColor.copy(alpha = 0.7f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )

        Canvas(modifier = Modifier.size(32.dp)) {
            val t = animTimeProvider()
            val fx = size.width * 0.5f
            val fy = size.height * 0.5f
            val r = size.minDimension * 0.31f
            val flickerA = sin(t * 7.2f)
            val flickerB = sin(t * 11.4f + 1.0f)

            val isWhiteFlame = flameColor == GameColor.WHITE.color
            val glowCol = if (isWhiteFlame) Color(0xFFB3E5FC) else flameColor
            val glowAlpha = if (isWhiteFlame) 0.36f else 0.26f
            val coreCol = if (isWhiteFlame) {
                Color(0xFFE1F5FE).copy(alpha = 0.92f)
            } else {
                Color.White.copy(alpha = 0.88f)
            }

            drawCircle(
                color = glowCol.copy(alpha = glowAlpha),
                radius = r * 1.48f,
                center = Offset(fx, fy)
            )

            val tipX = fx + flickerA * r * 0.10f
            val tipY = fy - r * (1.06f + 0.08f * flickerB)
            val baseY = fy + r * 0.96f
            val halfW = r * (0.78f + 0.04f * flickerA)

            outerFlamePath.reset()
            outerFlamePath.moveTo(fx, baseY)
            outerFlamePath.cubicTo(
                fx - halfW * 1.14f, baseY - r * 0.10f,
                fx - halfW * 0.92f, fy - r * 0.25f,
                tipX, tipY
            )
            outerFlamePath.cubicTo(
                fx + halfW * 0.92f, fy - r * 0.25f,
                fx + halfW * 1.14f, baseY - r * 0.10f,
                fx, baseY
            )
            outerFlamePath.close()
            drawPath(path = outerFlamePath, color = flameColor)

            val coreTipX = fx + flickerB * r * 0.05f
            val coreTipY = fy - r * (0.34f + 0.06f * flickerA)
            val coreBaseY = fy + r * 0.72f
            val coreHalfW = r * 0.38f
            innerFlamePath.reset()
            innerFlamePath.moveTo(fx, coreBaseY)
            innerFlamePath.cubicTo(
                fx - coreHalfW * 1.12f, coreBaseY - r * 0.06f,
                fx - coreHalfW * 0.85f, fy + r * 0.05f,
                coreTipX, coreTipY
            )
            innerFlamePath.cubicTo(
                fx + coreHalfW * 0.85f, fy + r * 0.05f,
                fx + coreHalfW * 1.12f, coreBaseY - r * 0.06f,
                fx, coreBaseY
            )
            innerFlamePath.close()
            drawPath(path = innerFlamePath, color = coreCol)
        }

        Text(
            text = "=",
            color = contentColor.copy(alpha = 0.7f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )

        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (isMatch) Color(0xFF43A047) else Color(0xFFEF5350)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isMatch) Icons.Outlined.Check else Icons.Outlined.Close,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * Dialog shown on single-tap of the seasonal snowflake icon in Favorites.
 * Lets the user either launch the mini-game or hide the snowflake back to the default star.
 */
@Composable
fun SeasonalSnowflakeIntroDialog(
    bestScore: Int,
    accentColor: AccentColor,
    buttonTextColor: PrimaryTextColor,
    popupTheme: PopupTheme,
    primaryTextColor: PrimaryTextColor,
    showShadows: Boolean,
    onPlay: () -> Unit,
    onHide: () -> Unit,
    onDismiss: () -> Unit
) {
    val dialogShape = RoundedCornerShape(20.dp)
    AppModalDialog(
        onDismissRequest = onDismiss,
        usePlatformDefaultWidth = false
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .widthIn(max = 360.dp)
                .clip(dialogShape)
                .background(popupTheme.solidBackgroundColor)
                .border(1.dp, popupTheme.borderColor, dialogShape)
                .padding(24.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ShimmeringSnowflakeIcon(
                        size = 32.dp,
                        isAnimating = true,
                        showShadows = showShadows,
                        primaryTextColor = primaryTextColor
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.seasonal_game_title),
                            color = popupTheme.contentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        if (bestScore > 0) {
                            Text(
                                text = stringResource(R.string.seasonal_settings_best, bestScore),
                                color = accentColor.color,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SeasonalRulesVisualGuide(
                        contentColor = popupTheme.contentColor,
                        surfaceColor = popupTheme.contentColor.copy(alpha = 0.06f),
                        borderColor = popupTheme.borderColor
                    )
                    Text(
                        text = stringResource(R.string.seasonal_intro_desc),
                        color = popupTheme.secondaryContentColor,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            onHide()
                            onDismiss()
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.seasonal_action_dont_show),
                            color = popupTheme.secondaryContentColor
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onDismiss()
                            onPlay()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor.color),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.seasonal_action_play),
                            color = buttonTextColor.color,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Long-press popup menu for the seasonal snowflake icon in Favorites,
 * mirroring Cyclauncher's HistoryActionMenu style.
 */
@Composable
fun FavoritesSeasonalActionMenu(
    offset: Offset,
    handSide: HandSide,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    popupTheme: PopupTheme,
    showShadows: Boolean,
    onDismiss: () -> Unit,
    onEditFavorites: () -> Unit,
    onPlay: () -> Unit,
    onHide: () -> Unit
) {
    val menuWidth = 250.dp
    val popupOffset = rememberClampedPopupOffset(
        offset = offset,
        menuWidth = menuWidth,
        menuHeight = (60 + 3 * 48).dp
    )

    Popup(
        offset = popupOffset,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Box(
            modifier = Modifier
                .width(menuWidth)
                .clip(RoundedCornerShape(16.dp))
                .background(popupTheme.backgroundColor)
                .border(1.dp, popupTheme.borderColor, RoundedCornerShape(16.dp))
                .padding(vertical = 8.dp)
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    ShimmeringSnowflakeIcon(
                        size = 20.dp,
                        isAnimating = true,
                        showShadows = showShadows,
                        primaryTextColor = primaryTextColor
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.seasonal_favorites_menu_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = popupTheme.contentColor,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                SeasonalMenuItem(
                    text = stringResource(R.string.seasonal_favorites_edit),
                    icon = Icons.Outlined.Edit,
                    accentColor = accentColor,
                    popupTheme = popupTheme,
                    handSide = handSide,
                    onClick = {
                        onDismiss()
                        onEditFavorites()
                    }
                )

                SeasonalMenuItem(
                    text = stringResource(R.string.seasonal_action_play),
                    icon = Icons.Outlined.SportsEsports,
                    accentColor = accentColor,
                    popupTheme = popupTheme,
                    handSide = handSide,
                    onClick = {
                        onDismiss()
                        onPlay()
                    }
                )

                SeasonalMenuItem(
                    text = stringResource(R.string.seasonal_action_hide),
                    icon = Icons.Outlined.VisibilityOff,
                    accentColor = accentColor,
                    popupTheme = popupTheme,
                    handSide = handSide,
                    onClick = {
                        onDismiss()
                        onHide()
                    }
                )
            }
        }
    }
}

@Composable
private fun SeasonalMenuItem(
    text: String,
    icon: ImageVector,
    accentColor: AccentColor,
    popupTheme: PopupTheme,
    handSide: HandSide,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (handSide == HandSide.LEFT) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor.color,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = text,
                color = popupTheme.contentColor,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        } else {
            Text(
                text = text,
                color = popupTheme.contentColor,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor.color,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Compact settings card at the bottom of SettingsScreen so users can always launch
 * the mini-game even after hiding the home-screen snowflake icon.
 */
@Composable
fun SeasonalGameSettingsCard(
    bestScore: Int,
    isSnowflakeHidden: Boolean,
    isActive: Boolean,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    popupTheme: PopupTheme,
    showShadows: Boolean,
    shadow: androidx.compose.ui.graphics.Shadow?,
    onRestoreSnowflake: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardInteraction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(popupTheme.solidBackgroundColor)
            .border(1.dp, popupTheme.borderColor, RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = cardInteraction,
                indication = null,
                onClick = onPlayClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accentColor.color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                ShimmeringSnowflakeIcon(
                    size = 24.dp,
                    isAnimating = isActive,
                    showShadows = showShadows,
                    primaryTextColor = primaryTextColor
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                TouchMarqueeText(
                    text = stringResource(R.string.seasonal_game_title),
                    color = primaryTextColor.color,
                    style = TextStyle(
                        shadow = shadow,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    interactionSource = cardInteraction
                )
                TouchMarqueeText(
                    text = if (bestScore > 0) {
                        stringResource(R.string.seasonal_settings_best, bestScore)
                    } else {
                        stringResource(R.string.seasonal_settings_subtitle)
                    },
                    color = primaryTextColor.color.copy(alpha = 0.65f),
                    style = TextStyle(
                        shadow = shadow,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    interactionSource = cardInteraction
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isSnowflakeHidden) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(popupTheme.contentColor.copy(alpha = 0.08f))
                        .border(1.dp, popupTheme.borderColor, CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onRestoreSnowflake()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = stringResource(R.string.seasonal_action_restore),
                        tint = primaryTextColor.color,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accentColor.color.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = stringResource(R.string.seasonal_action_play),
                    tint = accentColor.color,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
