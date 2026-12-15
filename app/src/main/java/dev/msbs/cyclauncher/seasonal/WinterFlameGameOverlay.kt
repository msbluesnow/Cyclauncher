package dev.msbs.cyclauncher.seasonal

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.SweepGradient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.msbs.cyclauncher.HandSide
import dev.msbs.cyclauncher.R
import dev.msbs.cyclauncher.ui.components.ScreenScrim
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.LocalAnimationsEnabled
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor
import kotlin.math.sin

private val SlowMoIceColor = Color(0xFF81D4FA)

/**
 * Full-screen minimalist Winter Flame mini-game overlay rendered directly over the live wallpaper
 * with an 81% dark scrim. All gameplay entities are pooled and drawn in a single Compose [Canvas].
 */
@Composable
fun WinterFlameGameOverlay(
    handSide: HandSide,
    accentColor: AccentColor,
    buttonTextColor: PrimaryTextColor,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val bestScore by SeasonalWinterPrefs.bestScore.collectAsState()
    val engine = remember { WinterFlameGameEngine() }

    var phaseState by remember { mutableStateOf(engine.phase) }
    var scoreState by remember { mutableIntStateOf(engine.score) }
    var livesState by remember { mutableIntStateOf(engine.lives) }
    var gameOverReason by remember { mutableStateOf(engine.gameOverReason) }
    var isNewBest by remember { mutableStateOf(false) }
    var frameTick by remember { mutableIntStateOf(0) }

    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    isResumed = false
                    if (engine.phase == GamePhase.PLAYING) {
                        engine.pause()
                        phaseState = engine.phase
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        if (engine.phase == GamePhase.PLAYING) {
            engine.pause()
            phaseState = engine.phase
        } else {
            onClose()
        }
    }

    val statusTopPx = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
    val navBottomPx = with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() }

    fun syncUiFromEngine() {
        if (phaseState != engine.phase) phaseState = engine.phase
        if (scoreState != engine.score) scoreState = engine.score
        if (livesState != engine.lives) livesState = engine.lives
        if (gameOverReason != engine.gameOverReason) gameOverReason = engine.gameOverReason
    }

    LaunchedEffect(isResumed, phaseState) {
        if (!isResumed || phaseState == GamePhase.PAUSED) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            var keepRunning = true
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val events = engine.step(dt)
                    if (events.caughtMatch) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    if (events.caughtRainbow) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    if (events.missedMatch) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    if (events.gameOver) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        isNewBest = SeasonalWinterPrefs.recordScore(context, engine.score)
                    }
                    syncUiFromEngine()
                    frameTick++
                    if (engine.phase == GamePhase.GAME_OVER && !engine.hasActiveVisualEffects()) {
                        keepRunning = false
                    }
                }
                lastNanos = frameNanos
            }
            if (!keepRunning) break
        }
    }

    // Pre-allocated drawing objects (zero per-frame allocations)
    val outerFlamePath = remember { Path() }
    val innerFlamePath = remember { Path() }
    val normalFlakePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val rainbowPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val haloPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val rainbowFlakeMatrix = remember { Matrix() }
    val rainbowRingMatrix = remember { Matrix() }
    val snowflakeLineBuffer = remember { FloatArray(SNOWFLAKE_LINE_BUFFER_SIZE) }
    val slowMoStroke = remember(density) { Stroke(width = with(density) { 6.dp.toPx() }) }
    val rainbowFlakeShader = remember {
        SweepGradient(0f, 0f, SEASONAL_RAINBOW_COLORS, null)
    }
    val rainbowRingShaders = remember(engine.pulseRings.size) {
        Array(engine.pulseRings.size) {
            SweepGradient(0f, 0f, SEASONAL_RAINBOW_COLORS, null)
        }
    }
    val ringPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
    }

    ScreenScrim(
        alpha = 0.81f,
        isDark = true,
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                engine.configureBounds(
                    width = size.width.toFloat(),
                    height = size.height.toFloat(),
                    density = density.density,
                    topInset = statusTopPx,
                    bottomInset = navBottomPx
                )
            }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        // Gameplay Canvas (relative sliding so finger placement never teleports the flame)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        down.consume()
                        var lastX = down.position.x
                        if (engine.phase == GamePhase.READY) {
                            isNewBest = false
                            engine.startFromReady()
                            syncUiFromEngine()
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            change.consume()
                            val dx = change.position.x - lastX
                            lastX = change.position.x
                            if (engine.phase == GamePhase.PLAYING && dx != 0f) {
                                engine.shiftFlameTargetByPx(dx * 1.15f)
                            }
                        }
                    }
                }
        ) {
            // Read frameTick so only Canvas invalidates at 60/120fps without recomposing overlays
            @Suppress("UNUSED_VARIABLE")
            val tick = frameTick
            val t = engine.animTimeSec

            // 1. Subtle icy rim glow + top progress bar when rainbow slow-mo is active (0 recompositions)
            if (engine.slowMoRemainingSec > 0f && engine.phase == GamePhase.PLAYING) {
                val slowFrac = (engine.slowMoRemainingSec / WinterFlameGameEngine.SLOW_MO_DURATION_SEC)
                    .coerceIn(0f, 1f)
                drawRect(
                    color = SlowMoIceColor.copy(alpha = slowFrac * 0.24f),
                    style = slowMoStroke
                )
                val barW = size.width * 0.45f
                val barH = 3.dp.toPx()
                val barX = (size.width - barW) * 0.5f
                val barY = statusTopPx + 14.dp.toPx()
                val barCorner = CornerRadius(barH * 0.5f, barH * 0.5f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.14f),
                    topLeft = Offset(barX, barY),
                    size = Size(barW, barH),
                    cornerRadius = barCorner
                )
                drawRoundRect(
                    color = SlowMoIceColor,
                    topLeft = Offset(barX, barY),
                    size = Size(barW * slowFrac, barH),
                    cornerRadius = barCorner
                )
            }

            // 2. Missed matching snowflake bottom flash
            if (engine.missFlashAlpha > 0f) {
                val r = 74.dp.toPx()
                drawCircle(
                    color = engine.missFlashColor.copy(alpha = engine.missFlashAlpha * 0.34f),
                    radius = r,
                    center = Offset(engine.missFlashX, size.height)
                )
            }

            // 3. Expanding color-change / rainbow pulse rings around the flame (zero Stroke allocations)
            val rings = engine.pulseRings
            drawIntoCanvas { canvas ->
                val nativeCanvas = canvas.nativeCanvas
                for (i in rings.indices) {
                    val ring = rings[i]
                    if (!ring.active) continue
                    val p = ring.progress.coerceIn(0f, 1f)
                    val eased = 1f - (1f - p) * (1f - p)
                    val radius = engine.flameRadiusPx * 0.9f + eased * ring.maxRadiusPx
                    val alpha = (1f - p) * 0.65f
                    if (ring.isRainbow) {
                        val shader = rainbowRingShaders[i]
                        rainbowRingMatrix.setRotate(t * 210f)
                        rainbowRingMatrix.postTranslate(ring.x, ring.y)
                        shader.setLocalMatrix(rainbowRingMatrix)
                        ringPaint.shader = shader
                        ringPaint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
                        ringPaint.strokeWidth = (4.5f * (1f - p * 0.5f)).dp.toPx()
                        nativeCanvas.drawCircle(ring.x, ring.y, radius, ringPaint)
                    } else {
                        ringPaint.shader = null
                        ringPaint.color = ring.color.copy(alpha = alpha).toArgb()
                        ringPaint.strokeWidth = (3.5f * (1f - p * 0.5f)).dp.toPx()
                        nativeCanvas.drawCircle(ring.x, ring.y, radius, ringPaint)
                    }
                }
            }

            // 4. Falling Snowflakes (single batched Canvas pass)
            val flakes = engine.snowflakes
            val whiteCoreRainbow = Color.White.copy(alpha = 0.92f).toArgb()
            val whiteCoreNormal = Color.White.copy(alpha = 0.85f).toArgb()
            val whiteHaloRainbow = Color.White.copy(alpha = 0.14f).toArgb()
            drawIntoCanvas { canvas ->
                val nativeCanvas = canvas.nativeCanvas
                for (i in flakes.indices) {
                    val flake = flakes[i]
                    if (!flake.active) continue

                    if (flake.isRainbow) {
                        val pulse = 1f + 0.08f * sin(t * 6f)
                        haloPaint.color = whiteHaloRainbow
                        nativeCanvas.drawCircle(flake.x, flake.y, flake.radiusPx * 1.45f * pulse, haloPaint)

                        rainbowFlakeMatrix.setRotate(t * 140f)
                        rainbowFlakeMatrix.postTranslate(flake.x, flake.y)
                        rainbowFlakeShader.setLocalMatrix(rainbowFlakeMatrix)
                        rainbowPaint.shader = rainbowFlakeShader
                        rainbowPaint.alpha = 255
                        drawCrystallineSnowflake(
                            canvas = nativeCanvas,
                            cx = flake.x,
                            cy = flake.y,
                            radius = flake.radiusPx,
                            paint = rainbowPaint,
                            lineBuffer = snowflakeLineBuffer,
                            rotationRad = flake.rotationRad
                        )
                        haloPaint.color = whiteCoreRainbow
                        nativeCanvas.drawCircle(flake.x, flake.y, flake.radiusPx * 0.15f, haloPaint)
                    } else {
                        val flakeColor = flake.color.color
                        haloPaint.color = flakeColor.copy(alpha = 0.22f).toArgb()
                        nativeCanvas.drawCircle(flake.x, flake.y, flake.radiusPx * 1.18f, haloPaint)

                        drawCrystallineSnowflake(
                            canvas = nativeCanvas,
                            cx = flake.x,
                            cy = flake.y,
                            radius = flake.radiusPx,
                            color = flakeColor,
                            paint = normalFlakePaint,
                            lineBuffer = snowflakeLineBuffer,
                            rotationRad = flake.rotationRad
                        )
                        haloPaint.color = whiteCoreNormal
                        nativeCanvas.drawCircle(flake.x, flake.y, flake.radiusPx * 0.13f, haloPaint)
                    }
                }
            }

            // 5. Minimalist flickering flame at the bottom
            if (engine.widthPx > 0f && engine.phase != GamePhase.GAME_OVER) {
                val shakeOffsetX = if (engine.flameShakeSec > 0f) {
                    sin(t * 58f) * 6.dp.toPx() * (engine.flameShakeSec / 0.28f)
                } else {
                    0f
                }
                val fx = engine.flameX + shakeOffsetX
                val fy = engine.flameY
                val r = engine.flameRadiusPx
                val isWhiteFlame = engine.flameColor == GameColor.WHITE
                val flameCol = engine.flameColor.color
                val glowCol = if (isWhiteFlame) Color(0xFFB3E5FC) else flameCol
                val coreCol = if (isWhiteFlame) {
                    Color(0xFFE1F5FE).copy(alpha = 0.92f)
                } else {
                    Color.White.copy(alpha = 0.86f)
                }

                val flickerA = if (animationsEnabled) sin(t * 7.4f) else 0f
                val flickerB = if (animationsEnabled) sin(t * 11.8f + 1.1f) else 0f
                val leanPx = (engine.flameVelocityX * -0.015f).coerceIn(-r * 0.36f, r * 0.36f)
                val tipX = fx + leanPx + flickerA * r * 0.09f
                val tipY = fy - r * (1.06f + 0.08f * flickerB)
                val baseY = fy + r * 0.96f
                val halfW = r * (0.78f + 0.04f * flickerA)

                // Single main halo circle enclosing the entire flame (0 allocations)
                drawCircle(
                    color = glowCol.copy(alpha = if (isWhiteFlame) 0.30f else 0.26f),
                    radius = r * 1.48f,
                    center = Offset(fx, fy)
                )

                // Outer teardrop flame silhouette (contained inside the main halo circle)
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
                drawPath(path = outerFlamePath, color = flameCol)

                // Warm luminous inner core
                val coreTipX = fx + leanPx * 0.42f + flickerB * r * 0.05f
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
                drawPath(
                    path = innerFlamePath,
                    color = coreCol
                )
            }

            // 6. Spark Particles
            val parts = engine.particles
            for (i in parts.indices) {
                val p = parts[i]
                if (!p.active) continue
                val lifeFrac = (p.life / p.maxLife).coerceIn(0f, 1f)
                drawCircle(
                    color = p.color.copy(alpha = lifeFrac * 0.92f),
                    radius = p.radiusPx * (0.45f + 0.55f * lifeFrac),
                    center = Offset(p.x, p.y)
                )
            }
        }

        // State Cards (READY / PAUSED / GAME OVER)
        when (phaseState) {
            GamePhase.READY -> {
                SeasonalOverlayCard(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(bottom = 84.dp)
                ) {
                    ShimmeringSnowflakeIcon(
                        size = 38.dp,
                        isAnimating = true,
                        showShadows = false,
                        primaryTextColor = PrimaryTextColor.WHITE
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.seasonal_game_title),
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SeasonalRulesVisualGuide(
                        contentColor = Color.White,
                        surfaceColor = Color.White.copy(alpha = 0.06f),
                        borderColor = Color.White.copy(alpha = 0.12f)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.seasonal_ready_rules),
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            isNewBest = false
                            engine.startNewGame()
                            syncUiFromEngine()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor.color),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = buttonTextColor.color,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.seasonal_game_start),
                            color = buttonTextColor.color,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            GamePhase.PAUSED -> {
                SeasonalOverlayCard(modifier = Modifier.align(Alignment.Center)) {
                    Text(
                        text = stringResource(R.string.seasonal_game_paused_title),
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = {
                            engine.resume()
                            syncUiFromEngine()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor.color),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = buttonTextColor.color,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.seasonal_game_resume),
                            color = buttonTextColor.color,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.seasonal_game_exit),
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }
            }

            GamePhase.GAME_OVER -> {
                SeasonalOverlayCard(modifier = Modifier.align(Alignment.Center)) {
                    Text(
                        text = stringResource(R.string.seasonal_game_over_title),
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = when (gameOverReason) {
                            GameOverReason.WRONG_COLOR -> stringResource(R.string.seasonal_game_over_wrong_color)
                            GameOverReason.OUT_OF_LIVES -> stringResource(R.string.seasonal_game_over_no_lives)
                            GameOverReason.NONE -> ""
                        },
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = scoreState.toString(),
                        color = accentColor.color,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (isNewBest) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.seasonal_new_best),
                            color = Color(0xFFFDD835),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else if (bestScore > 0) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.seasonal_hud_best, bestScore),
                            color = Color.White.copy(alpha = 0.62f),
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            isNewBest = false
                            engine.startNewGame()
                            syncUiFromEngine()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor.color),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RestartAlt,
                            contentDescription = null,
                            tint = buttonTextColor.color,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.seasonal_game_play_again),
                            color = buttonTextColor.color,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.seasonal_game_exit),
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }
            }

            GamePhase.PLAYING -> {}
        }

        // Bottom bar: Pause on the active hand side, Score + Lives centered under the flame, Close on the opposite side
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .align(Alignment.BottomCenter)
        ) {
            Box(modifier = Modifier.align(Alignment.CenterStart)) {
                if (handSide == HandSide.LEFT) {
                    if (phaseState == GamePhase.PLAYING) {
                        HudCircleButton(
                            icon = Icons.Outlined.Pause,
                            contentDescription = stringResource(R.string.seasonal_game_pause),
                            onClick = {
                                engine.pause()
                                syncUiFromEngine()
                            }
                        )
                    }
                } else {
                    HudCircleButton(
                        icon = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.seasonal_game_exit),
                        onClick = onClose
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(
                    text = scoreState.toString(),
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                if (bestScore > 0) {
                    Text(
                        text = stringResource(R.string.seasonal_hud_best, bestScore),
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    val slotCount = maxOf(WinterFlameGameEngine.DEFAULT_LIVES, livesState)
                    for (idx in 0 until slotCount) {
                        MiniFlameLifeIcon(alive = idx < livesState)
                    }
                }
            }

            Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                if (handSide == HandSide.LEFT) {
                    HudCircleButton(
                        icon = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.seasonal_game_exit),
                        onClick = onClose
                    )
                } else if (phaseState == GamePhase.PLAYING) {
                    HudCircleButton(
                        icon = Icons.Outlined.Pause,
                        contentDescription = stringResource(R.string.seasonal_game_pause),
                        onClick = {
                            engine.pause()
                            syncUiFromEngine()
                        }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun MiniFlameLifeIcon(
    alive: Boolean,
    modifier: Modifier = Modifier
) {
    val flamePath = remember { Path() }
    val fillColor = if (alive) Color(0xFFFFB74D) else Color.White.copy(alpha = 0.22f)
    Canvas(modifier = modifier.size(width = 12.dp, height = 15.dp)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        flamePath.reset()
        flamePath.moveTo(cx, h * 0.94f)
        flamePath.cubicTo(0f, h * 0.86f, w * 0.06f, h * 0.40f, cx, h * 0.04f)
        flamePath.cubicTo(w * 0.94f, h * 0.40f, w, h * 0.86f, cx, h * 0.94f)
        flamePath.close()
        drawPath(path = flamePath, color = fillColor)
    }
}

@Composable
private fun HudCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun SeasonalOverlayCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val consumeTouch = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .fillMaxWidth(0.80f)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF101318).copy(alpha = 0.92f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = consumeTouch,
                indication = null,
                onClick = {}
            )
            .padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        content()
    }
}
