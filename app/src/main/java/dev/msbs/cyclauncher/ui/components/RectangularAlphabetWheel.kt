package dev.msbs.cyclauncher.ui.components

import dev.msbs.cyclauncher.model.AppInfo
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor
import dev.msbs.cyclauncher.ui.theme.capsuleBorderColor
import dev.msbs.cyclauncher.ui.theme.LocalShadowSettings
import dev.msbs.cyclauncher.ui.theme.LocalAnimationsEnabled

import android.graphics.Paint
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full character set displayed on the rectangular alphabet wheel ('#' followed by 'A'..'Z').
 */
val ALPHABET_WHEEL_CHARS: List<Char> = listOf('#') + ('A'..'Z').toList()

/**
 * Interactive rectangular alphabet wheel displaying letters A-Z and '#' with drag-to-scroll selection.
 */
@Composable
fun RectangularAlphabetWheel(
    scrollOffset: Animatable<Float, AnimationVector1D>,
    onLetterSelected: (Char) -> Unit,
    apps: List<AppInfo>,
    onAppClick: (String) -> Unit,
    onAppLongClick: (String, Offset) -> Unit = { _, _ -> },
    selectedLetter: Char? = null,
    accentColor: AccentColor = AccentColor.SKY,
    primaryTextColor: PrimaryTextColor = PrimaryTextColor.WHITE,
    showShadows: Boolean = true,
    modifier: Modifier = Modifier
) {
    val alphabet = ALPHABET_WHEEL_CHARS
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    
    val currentOnLetterSelected by rememberUpdatedState(onLetterSelected)
    
    var wheelPosition by remember { mutableStateOf(Offset.Zero) }
    var userHasInteracted by remember { mutableStateOf(false) }
    var isTapAnimating by remember { mutableStateOf(false) }
    var tapJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var lastEmittedLetter by remember { mutableStateOf(selectedLetter) }

    LaunchedEffect(selectedLetter) {
        userHasInteracted = (selectedLetter != null)
        lastEmittedLetter = selectedLetter
    }

    BoxWithConstraints(modifier = modifier) {
        val baseWidth = 360.dp
        val scaleFactor = ((maxWidth / baseWidth).coerceIn(0.7f, 1.2f)) * 0.93f
        
        val stepSize = 34.dp * scaleFactor
        val fontSize = 16.sp * scaleFactor.toDouble()
        val s = with(density) { stepSize.toPx() }
        val offsetDist = with(density) { 4.dp.toPx() * scaleFactor }
        
        val floatIndex by remember {
            derivedStateOf {
                val count = alphabet.size
                val raw = ((scrollOffset.value % count) + count) % count
                raw.coerceIn(0f, count - 0.0001f)
            }
        }

        val activeIndex by remember {
            derivedStateOf { floatIndex.roundToInt() % alphabet.size }
        }

        LaunchedEffect(activeIndex, isTapAnimating) {
            val candidate = alphabet[activeIndex]
            if (!isTapAnimating && (userHasInteracted || selectedLetter != null) && candidate != lastEmittedLetter) {
                lastEmittedLetter = candidate
                currentOnLetterSelected(candidate)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }

        fun getRectPosition(i: Int): Offset {
            val normalized = Math.floorMod(i, 27)
            return when {
                normalized < 10 -> Offset(normalized * s, 0f)
                normalized < 14 -> Offset(9 * s, (normalized - 9) * s)
                normalized < 23 -> Offset((22 - normalized) * s, 4 * s)
                normalized < 26 -> Offset(0f, (26 - normalized) * s)
                else -> Offset(-s, 0f)
            }
        }

        fun getIndicatorPoint(i: Int): Offset {
            val normalized = Math.floorMod(i, 27)
            val pos = getRectPosition(normalized)
            val c = s / 2f
            val cx = pos.x + c
            val cy = pos.y + c
            
            return when {
                normalized < 10 -> Offset(cx, -offsetDist)
                normalized < 14 -> Offset(9 * s + s + offsetDist, cy)
                normalized < 23 -> Offset(cx, 4 * s + s + offsetDist)
                normalized < 26 -> Offset(-offsetDist, cy)
                else -> Offset(cx, -offsetDist)
            }
        }

        val segmentDistances = remember(density, s, offsetDist) {
            val o = offsetDist
            val hLeft = -s + with(density) { (10.dp * scaleFactor).toPx() }
            val rX = 10 * s + o
            val bY = 5 * s + o
            val lX = -o
            val tY = -o

            FloatArray(27) { i ->
                when (i) {
                    in 0..8 -> s
                    9 -> (rX - getIndicatorPoint(9).x) + (getIndicatorPoint(10).y - tY)
                    in 10..12 -> s
                    13 -> (bY - getIndicatorPoint(13).y) + (rX - getIndicatorPoint(14).x)
                    in 14..21 -> s
                    22 -> (getIndicatorPoint(22).x - lX) + (bY - getIndicatorPoint(23).y)
                    23, 24 -> s
                    25 -> (getIndicatorPoint(25).x - hLeft) + (getIndicatorPoint(25).y - tY) + (getIndicatorPoint(26).x - hLeft)
                    26 -> (getIndicatorPoint(0).x - getIndicatorPoint(26).x)
                    else -> 0f
                }
            }
        }
        
        val cumulativeDistances = remember(segmentDistances) {
            val arr = FloatArray(28)
            var sum = 0f
            for (i in 0..26) {
                arr[i] = sum
                sum += segmentDistances[i]
            }
            arr[27] = sum
            arr
        }

        val indicatorPath = remember(density, s, offsetDist) {
            Path().apply {
                val tY = -offsetDist
                val rX = 10 * s + offsetDist
                val bY = 5 * s + offsetDist
                val lX = -offsetDist
                val hLeft = -s + with(density) { (10.dp * scaleFactor).toPx() }

                moveTo(getIndicatorPoint(0).x, tY)
                for (i in 1..9) lineTo(getIndicatorPoint(i).x, tY)
                lineTo(rX, tY)
                for (i in 10..13) lineTo(rX, getIndicatorPoint(i).y)
                lineTo(rX, bY)
                for (i in 14..22) lineTo(getIndicatorPoint(i).x, bY)
                lineTo(lX, bY)
                for (i in 23..25) lineTo(lX, getIndicatorPoint(i).y)
                
                lineTo(hLeft, getIndicatorPoint(25).y)
                lineTo(hLeft, tY)
                lineTo(getIndicatorPoint(26).x, tY)
                close()
            }
        }

        val pathMeasure = remember(indicatorPath) { PathMeasure().apply { setPath(indicatorPath, false) } }
        val totalLength = pathMeasure.length

        val animationsEnabled = LocalAnimationsEnabled.current
        val currentHandleDragStart by rememberUpdatedState {
            tapJob?.cancel()
            isTapAnimating = false
            if (!userHasInteracted) {
                userHasInteracted = true
                val candidate = alphabet[activeIndex]
                lastEmittedLetter = candidate
                currentOnLetterSelected(candidate)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(stepSize * 10.5f, stepSize * 5 + 40.dp)
                .onGloballyPositioned { wheelPosition = it.positionInRoot() }
                .alphabetWheelDragGesture(
                    scrollOffset = scrollOffset,
                    density = density,
                    stepSize = stepSize,
                    animationsEnabled = animationsEnabled,
                    onDragStart = { currentHandleDragStart() }
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(stepSize * 10, stepSize * 5)
                    .graphicsLayer { translationX = s / 2f }
                    .drawWithCache {
                        val paint = Paint().apply {
                            isAntiAlias = true
                            style = Paint.Style.STROKE
                            strokeCap = Paint.Cap.BUTT
                            strokeJoin = Paint.Join.MITER
                        }
                        val segmentPath = Path()

                        onDrawBehind {
                            if (selectedLetter == null) return@onDrawBehind

                            val lower = floatIndex.toInt()
                            val progress = floatIndex - lower
                            
                            val totalDistRef = cumulativeDistances[27]
                            val rawDist = (cumulativeDistances[lower] + progress * segmentDistances[lower])
                            val scale = totalLength / totalDistRef
                            
                            val currentDist = (rawDist * scale) % totalLength
                            
                            val halfLen = (stepSize * 0.4f).toPx()
                            segmentPath.reset()
                            
                            val start = currentDist - halfLen
                            val end = currentDist + halfLen
                            
                            if (start < 0) {
                                pathMeasure.getSegment(start + totalLength, totalLength, segmentPath, true)
                                pathMeasure.getSegment(0f, end, segmentPath, true)
                            } else if (end > totalLength) {
                                pathMeasure.getSegment(start, totalLength, segmentPath, true)
                                pathMeasure.getSegment(0f, end - totalLength, segmentPath, true)
                            } else {
                                pathMeasure.getSegment(start, end, segmentPath, true)
                            }

                            drawIntoCanvas { canvas ->
                                val nativeCanvas = canvas.nativeCanvas
                                paint.color = accentColor.color.toArgb()
                                paint.strokeWidth = with(density) { 4.dp.toPx() * scaleFactor }
                                nativeCanvas.drawPath(segmentPath.asAndroidPath(), paint)
                                
                                val centerPos = pathMeasure.getPosition(currentDist)
                                paint.style = Paint.Style.FILL
                                nativeCanvas.drawCircle(centerPos.x, centerPos.y, with(density) { 2.dp.toPx() * scaleFactor }, paint)
                                paint.style = Paint.Style.STROKE
                            }
                        }
                    }
            ) {
                alphabet.forEachIndexed { index, letter ->
                    AlphabetLetterItem(
                        letter = letter,
                        index = index,
                        selectedLetter = selectedLetter,
                        floatIndexProvider = { floatIndex },
                        stepSize = stepSize,
                        fontSize = fontSize,
                        accentColor = accentColor,
                        primaryTextColor = primaryTextColor,
                        showShadows = showShadows,
                        pos = getRectPosition(index),
                        onClick = {
                            userHasInteracted = true
                            lastEmittedLetter = letter
                            currentOnLetterSelected(letter)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            tapJob?.cancel()
                            val count = alphabet.size
                            val current = scrollOffset.value
                            val currentMod = ((current % count) + count) % count
                            var delta = index.toFloat() - currentMod
                            if (delta > count / 2f) delta -= count
                            else if (delta < -count / 2f) delta += count
                            val target = current + delta
                            isTapAnimating = true
                            val job = scope.launch {
                                try {
                                    if (animationsEnabled) {
                                        scrollOffset.animateTo(
                                            targetValue = target,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioLowBouncy,
                                                stiffness = Spring.StiffnessLow
                                            )
                                        )
                                    } else {
                                        scrollOffset.snapTo(target)
                                    }
                                } finally {
                                    if (tapJob === coroutineContext[kotlinx.coroutines.Job]) {
                                        isTapAnimating = false
                                    }
                                }
                            }
                            tapJob = job
                        }
                    )
                }

                AppsGrid(
                    apps = apps,
                    s = s,
                    density = density,
                    wheelPosition = wheelPosition,
                    stepSize = stepSize,
                    onAppClick = onAppClick,
                    onAppLongClick = onAppLongClick,
                    scaleFactor = scaleFactor,
                    primaryTextColor = primaryTextColor
                )
            }
        }
    }
}

/**
 * Grid of app icons centered inside the rectangular alphabet wheel.
 */
@Composable
fun AppsGrid(
    apps: List<AppInfo>,
    s: Float,
    density: Density,
    wheelPosition: Offset,
    stepSize: Dp,
    onAppClick: (String) -> Unit,
    onAppLongClick: (String, Offset) -> Unit,
    scaleFactor: Float,
    primaryTextColor: PrimaryTextColor = PrimaryTextColor.WHITE
) {
    val displayApps = apps.take(20)
    if (displayApps.isEmpty()) return

    val currentOnAppClick by rememberUpdatedState(onAppClick)
    val currentOnAppLongClick by rememberUpdatedState(onAppLongClick)

    val dynamicSize = (when {
        displayApps.size <= 4 -> 48.dp
        displayApps.size <= 8 -> 40.dp
        displayApps.size <= 12 -> 34.dp
        else -> 28.dp
    }) * scaleFactor

    val dynamicSizePx = with(density) { dynamicSize.toPx() }
    val spacingPx = with(density) { 4.dp.toPx() * scaleFactor }
    val maxWidthPx = 10 * s
    val maxCols = ((maxWidthPx - 2 * s) / (dynamicSizePx + spacingPx)).toInt().coerceAtLeast(1)
    val rowsNeeded = (displayApps.size + maxCols - 1) / maxCols
    val totalBlockHeightPx = rowsNeeded * dynamicSizePx + (rowsNeeded - 1).coerceAtLeast(0) * spacingPx

    val letterHeightPx = with(density) { (22.sp * scaleFactor.toDouble()).toPx() }
    val innerTopY = letterHeightPx
    val innerBottomY = 4 * s
    val availableHeight = innerBottomY - innerTopY
    val startYPx = innerTopY + (availableHeight - totalBlockHeightPx) / 2f

    val context = androidx.compose.ui.platform.LocalContext.current
    val iconPackVersion = dev.msbs.cyclauncher.ui.theme.LocalIconPackVersion.current
    val iconShape by produceState(
        initialValue = dev.msbs.cyclauncher.icons.IconShapeHelper.getCachedComposeShape()
            ?: dev.msbs.cyclauncher.icons.IconShapeHelper.defaultComposeShape,
        key1 = context,
        key2 = iconPackVersion
    ) {
        value = dev.msbs.cyclauncher.icons.IconShapeHelper.resolveComposeShapeAsync(context)
    }

    val outerWidthPx = with(density) { (stepSize * 10).toPx() }
    val outerHeightPx = with(density) { (stepSize * 5).toPx() }
    val paddingXPx = (outerWidthPx - 9 * s) / 2f
    val paddingYPx = (outerHeightPx - 4 * s) / 2f

    displayApps.forEachIndexed { index, app ->
        val row = index / maxCols
        val col = index % maxCols
        val itemsInThisRow = if (row < rowsNeeded - 1) maxCols else displayApps.size - (row * maxCols)
        val currentRowWidthPx = itemsInThisRow * dynamicSizePx + (itemsInThisRow - 1) * spacingPx
        val rowStartXPx = (10 * s - currentRowWidthPx) / 2f

        val x = rowStartXPx + col * (dynamicSizePx + spacingPx)
        val y = startYPx + row * (dynamicSizePx + spacingPx)

        val currentAnchorOffset by rememberUpdatedState(wheelPosition + Offset(paddingXPx + x, paddingYPx + y))

        val iconSizeDp = dynamicSize.value.toInt()
        val painter = rememberAppIconPainter(app.iconKey, iconSizeDp)

        Image(
            painter = painter,
            contentDescription = app.label,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = Modifier
                .size(dynamicSize)
                .graphicsLayer {
                    translationX = x
                    translationY = y
                    if (!app.isEnabled) alpha = 0.48f
                }
                .border(
                    width = 1.dp,
                    color = primaryTextColor.capsuleBorderColor(0.15f),
                    shape = iconShape
                )
                .pointerInput(app.componentKey) {
                    detectTapGestures(
                        onTap = { currentOnAppClick(app.componentKey) },
                        onLongPress = { offset ->
                            currentOnAppLongClick(app.componentKey, currentAnchorOffset + offset)
                        }
                    )
                }
        )
    }
}

/**
 * Individual alphabet letter item rendered on the path, featuring dynamic sizing
 * and glowing animations when closest to the active scroll index.
 */
@Composable
private fun AlphabetLetterItem(
    letter: Char,
    index: Int,
    selectedLetter: Char?,
    floatIndexProvider: () -> Float,
    stepSize: Dp,
    fontSize: androidx.compose.ui.unit.TextUnit,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor = PrimaryTextColor.WHITE,
    showShadows: Boolean = true,
    pos: Offset,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isExactState = remember {
        derivedStateOf {
            if (selectedLetter == null) return@derivedStateOf false
            val floatIndex = floatIndexProvider()
            val dist = abs(floatIndex - index).let { if (it > 13.5f) 27f - it else it }
            dist < 0.5f
        }
    }

    val density = LocalDensity.current
    val currentOnClick by rememberUpdatedState(onClick)
    val circleRadiusPx = remember(stepSize, density) { with(density) { (stepSize * 0.85f).toPx() / 2f } }
    val stroke1Dp = remember(density) { with(density) { Stroke(width = 1.dp.toPx()) } }

    Box(
        modifier = modifier
            .size(stepSize)
            .graphicsLayer {
                if (selectedLetter == null) {
                    translationX = pos.x
                    translationY = pos.y
                    scaleX = 1.0f
                    scaleY = 1.0f
                    this.alpha = 0.85f
                } else {
                    val floatIndex = floatIndexProvider()
                    val dist = abs(floatIndex - index).let { if (it > 13.5f) 27f - it else it }
                    val scale = (1.5f - (dist * 0.4f)).coerceIn(1.0f, 1.5f)
                    val alpha = (1.0f - (dist * 0.2f)).coerceIn(0.4f, 1.0f)
                    
                    translationX = pos.x
                    translationY = pos.y
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
            }
            .drawBehind {
                if (selectedLetter == null) return@drawBehind
                val floatIndex = floatIndexProvider()
                val dist = abs(floatIndex - index).let { if (it > 13.5f) 27f - it else it }
                val glowAlpha = (1f - dist * 2f).coerceIn(0f, 1f)
                
                if (glowAlpha > 0f) {
                    drawCircle(
                        color = accentColor.glowColor.copy(alpha = accentColor.glowColor.alpha * glowAlpha),
                        radius = circleRadiusPx
                    )
                    drawCircle(
                        color = accentColor.color.copy(alpha = 0.25f * glowAlpha),
                        radius = circleRadiusPx,
                        style = stroke1Dp
                    )
                }
            }
            .pointerInput(letter, index) {
                detectTapGestures(
                    onTap = { currentOnClick() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val isExact by isExactState
        val shadowSettings = LocalShadowSettings.current
        val outlineShadow = remember(primaryTextColor, showShadows, shadowSettings) {
            if (showShadows || shadowSettings.showShadows) {
                Shadow(
                    color = primaryTextColor.getShadowColor(shadowSettings.shadowColorOverride).copy(alpha = 0.9f),
                    offset = Offset.Zero,
                    blurRadius = 2.5f
                )
            } else null
        }
        
        val activeStyle = remember(fontSize) {
            TextStyle(
                fontSize = fontSize,
                fontWeight = FontWeight.Bold
            )
        }
        val inactiveStyle = remember(fontSize, outlineShadow) {
            TextStyle(
                fontSize = fontSize,
                fontWeight = FontWeight.Normal,
                shadow = outlineShadow
            )
        }

        Text(
            text = letter.toString(),
            color = if (isExact) accentColor.color else primaryTextColor.color,
            style = if (isExact) activeStyle else inactiveStyle
        )
    }
}

/**
 * Drag gesture modifier for scrolling the alphabet wheel with speed-adaptive deceleration.
 */
fun Modifier.alphabetWheelDragGesture(
    scrollOffset: Animatable<Float, AnimationVector1D>,
    density: Density,
    stepSize: Dp,
    animationsEnabled: Boolean = true,
    onDragStart: (() -> Unit)? = null
): Modifier = this.pointerInput(scrollOffset, density, stepSize, animationsEnabled) {
    val s = with(density) { stepSize.toPx() }
    val slowThresholdPxPerMs = with(density) { 600.dp.toPx() } / 1000f
    val fastThresholdPxPerMs = slowThresholdPxPerMs * 2.5f

    coroutineScope {
        while (true) {
            val dragChannel = kotlinx.coroutines.channels.Channel<Float>(kotlinx.coroutines.channels.Channel.CONFLATED)
            val dragJob = launch {
                for (pos in dragChannel) {
                    scrollOffset.snapTo(pos)
                }
            }

            awaitPointerEventScope {
                val down = awaitFirstDown()
                launch { scrollOffset.stop() }

                var position = scrollOffset.value
                var smoothedSpeedPxPerMs = 0f
                var lastEventTimeMs = down.uptimeMillis
                var dragTriggered = false

                verticalDrag(down.id) { change ->
                    if (!dragTriggered) {
                        dragTriggered = true
                        onDragStart?.invoke()
                    }
                    val dragAmount = change.positionChange().y
                    change.consume()

                    val currentTimeMs = change.uptimeMillis
                    val dtMs = (currentTimeMs - lastEventTimeMs).coerceAtLeast(1L)
                    lastEventTimeMs = currentTimeMs

                    val instantSpeedPxPerMs = abs(dragAmount) / dtMs.toFloat()
                    smoothedSpeedPxPerMs = smoothedSpeedPxPerMs * 0.7f + instantSpeedPxPerMs * 0.3f

                    val scaleFactor = when {
                        smoothedSpeedPxPerMs <= slowThresholdPxPerMs -> 1f / 6f
                        smoothedSpeedPxPerMs >= fastThresholdPxPerMs -> 1f
                        else -> {
                            val progress = (smoothedSpeedPxPerMs - slowThresholdPxPerMs) / (fastThresholdPxPerMs - slowThresholdPxPerMs)
                            (1f / 6f) + (1f - 1f / 6f) * progress
                        }
                    }

                    val deltaLetters = (dragAmount / (s * 1.2f)) * scaleFactor
                    position -= deltaLetters

                    dragChannel.trySend(position)
                }
            }

            dragChannel.close()
            dragJob.join()

            launch {
                if (animationsEnabled) {
                    scrollOffset.animateTo(
                        targetValue = scrollOffset.value.roundToInt().toFloat(),
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow
                        )
                    )
                } else {
                    scrollOffset.snapTo(scrollOffset.value.roundToInt().toFloat())
                }
            }
        }
    }
}
