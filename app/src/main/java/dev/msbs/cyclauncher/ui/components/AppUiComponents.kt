package dev.msbs.cyclauncher.ui.components

import dev.msbs.cyclauncher.coil.ShortcutIconKey
import dev.msbs.cyclauncher.model.AppInfo
import dev.msbs.cyclauncher.model.ShortcutKey
import dev.msbs.cyclauncher.HandSide
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor
import dev.msbs.cyclauncher.ui.theme.LocalShadowSettings
import dev.msbs.cyclauncher.ui.theme.ShadowSettings
import dev.msbs.cyclauncher.ui.theme.LocalIconPackVersion
import dev.msbs.cyclauncher.ui.theme.LocalMarqueeEnabled
import dev.msbs.cyclauncher.ui.theme.LocalAnimationsEnabled
import dev.msbs.cyclauncher.ui.theme.LocalPopupTheme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.Image
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.rememberAsyncImagePainter
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import kotlin.math.roundToInt

/**
 * Single-line text component with marquee animation that automatically restarts upon touch begin (ACTION_DOWN).
 * When text fits within its available width, it renders statically without animation.
 * When touched (even before a tap or click is completed), the marquee animation immediately starts/restarts.
 * Can also observe an optional parent [interactionSource] (e.g. from a Button or Card) so touching anywhere
 * on the parent element triggers the marquee.
 */
@Composable
fun TouchMarqueeText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    iterations: Int = 3,
    initialDelayMillis: Int = 1200,
    repeatDelayMillis: Int = 1200,
    velocity: Dp = 35.dp,
    spacing: MarqueeSpacing = MarqueeSpacing(24.dp),
    interactionSource: InteractionSource? = null,
    enabled: Boolean = LocalMarqueeEnabled.current
) {
    if (!enabled) {
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            textAlign = textAlign,
            letterSpacing = letterSpacing,
            lineHeight = lineHeight,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            modifier = modifier
        )
        return
    }

    var restartTrigger by remember { mutableIntStateOf(0) }

    interactionSource?.let { source ->
        LaunchedEffect(source) {
            source.interactions.collect { interaction ->
                if (interaction is PressInteraction.Press) {
                    restartTrigger++
                }
            }
        }
    }

    val touchModifier = if (interactionSource == null) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.changedToDown() }) {
                        restartTrigger++
                    }
                }
            }
        }
    } else Modifier

    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        textAlign = textAlign,
        letterSpacing = letterSpacing,
        lineHeight = lineHeight,
        style = style,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .basicMarquee(
                iterations = iterations,
                animationMode = MarqueeAnimationMode.Immediately,
                repeatDelayMillis = repeatDelayMillis,
                initialDelayMillis = if (restartTrigger == 0) initialDelayMillis else restartTrigger % 2,
                spacing = spacing,
                velocity = velocity
            )
            .then(touchModifier)
    )
}

/**
 * Text component that automatically scales down font size to prevent horizontal visual overflow.
 * Computes the optimal font size in a single pass using [rememberTextMeasurer] to eliminate
 * multi-pass recompositions, transparent frame flickers, and layout thrashing.
 */
@Composable
fun AutoResizingText(
    text: String,
    targetFontSize: Int,
    textAlign: TextAlign,
    modifier: Modifier = Modifier,
    primaryTextColor: PrimaryTextColor = PrimaryTextColor.WHITE,
    showShadows: Boolean = false
) {
    val shadowSettings = LocalShadowSettings.current
    val shadow = primaryTextColor.getShadow(showShadows || shadowSettings.showShadows, shadowSettings.shadowColorOverride)
    val textStyle = MaterialTheme.typography.bodyLarge.copy(shadow = shadow)
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current

    BoxWithConstraints(modifier = modifier) {
        val maxPx = constraints.maxWidth.toFloat()
        val maxFontSize = targetFontSize.sp
        val minFontSize = 10.sp

        val optimalFontSize = remember(text, textStyle, maxPx, targetFontSize, density, configuration) {
            if (maxPx <= 0f || maxPx.isInfinite() || text.isEmpty()) {
                maxFontSize
            } else {
                // First check if targetFontSize fits comfortably
                val initialMeasure = textMeasurer.measure(
                    text = text,
                    style = textStyle.copy(fontSize = maxFontSize),
                    maxLines = 1,
                    softWrap = false
                )
                if (initialMeasure.size.width <= maxPx) {
                    maxFontSize
                } else {
                    // Binary search for optimal font size that fits maxPx
                    var low = minFontSize.value
                    var high = maxFontSize.value
                    var best = minFontSize.value
                    for (i in 0 until 6) {
                        val mid = (low + high) / 2f
                        val measured = textMeasurer.measure(
                            text = text,
                            style = textStyle.copy(fontSize = mid.sp),
                            maxLines = 1,
                            softWrap = false
                        )
                        if (measured.size.width <= maxPx) {
                            best = mid
                            low = mid
                        } else {
                            high = mid
                        }
                    }
                    best.sp
                }
            }
        }

        Text(
            text = text,
            color = primaryTextColor.color,
            modifier = Modifier.fillMaxWidth(),
            textAlign = textAlign,
            fontSize = optimalFontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            style = textStyle
        )
    }
}

/**
 * Title text component that adaptively shrinks its font size to prevent overlapping
 * with header action icons (e.g. back buttons) and ensure the entire title fits on a single line.
 */
@Composable
fun AdaptiveHeaderTitle(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
    color: Color = Color.Unspecified,
    minFontSize: TextUnit = 14.sp,
    maxFontSize: TextUnit = if (style.fontSize != TextUnit.Unspecified && style.fontSize.value > 0f) style.fontSize else 28.sp,
    textAlign: TextAlign = TextAlign.Center
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val maxPx = constraints.maxWidth.toFloat()

        val optimalFontSize = remember(text, style, maxPx, minFontSize, maxFontSize, density, configuration) {
            if (maxPx <= 0f || text.isEmpty()) {
                maxFontSize
            } else {
                val minVal = minFontSize.value
                val maxVal = maxFontSize.value
                // First check if maxFontSize fits comfortably
                val maxMeasure = textMeasurer.measure(
                    text = text,
                    style = style.copy(fontSize = maxFontSize),
                    maxLines = 1,
                    softWrap = false
                )
                if (maxMeasure.size.width <= maxPx) {
                    maxFontSize
                } else {
                    // Binary search for the largest font size that fits maxPx
                    var low = minVal
                    var high = maxVal
                    var best = minVal
                    for (i in 0 until 8) {
                        val mid = (low + high) / 2f
                        val measured = textMeasurer.measure(
                            text = text,
                            style = style.copy(fontSize = mid.sp),
                            maxLines = 1,
                            softWrap = false
                        )
                        if (measured.size.width <= maxPx) {
                            best = mid
                            low = mid
                        } else {
                            high = mid
                        }
                    }
                    best.sp
                }
            }
        }

        TouchMarqueeText(
            text = text,
            color = color,
            style = style.copy(fontSize = optimalFontSize),
            textAlign = textAlign
        )
    }
}

/**
 * Universal top bar for Cyclauncher screens with adaptive hand-side back arrow
 * and auto-resizing, non-overlapping centered title text.
 */
@Composable
fun ScreenTopBar(
    title: String,
    handSide: HandSide,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    showShadows: Boolean,
    shadowColorOverride: PrimaryTextColor? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shadow = primaryTextColor.getShadow(showShadows, shadowColorOverride)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        val backIcon = when (handSide) {
            HandSide.RIGHT -> Icons.AutoMirrored.Outlined.ArrowForward
            HandSide.LEFT -> Icons.AutoMirrored.Outlined.ArrowBack
        }
        val buttonAlignment = if (handSide == HandSide.RIGHT) Alignment.CenterEnd else Alignment.CenterStart

        IconButton(
            onClick = onBack,
            modifier = Modifier.align(buttonAlignment)
        ) {
            Box {
                if (showShadows) {
                    val shadowOffset = 1.dp
                    Icon(
                        imageVector = backIcon,
                        contentDescription = null,
                        tint = primaryTextColor.getShadowColor(shadowColorOverride),
                        modifier = Modifier
                            .size(24.dp)
                            .offset(x = shadowOffset, y = shadowOffset)
                    )
                }
                Icon(
                    imageVector = backIcon,
                    contentDescription = "Back",
                    tint = accentColor.color,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        AdaptiveHeaderTitle(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Bold,
                shadow = shadow
            ),
            color = accentColor.color,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = 52.dp)
        )
    }
}

/**
 * Loads an app or app shortcut icon asynchronously via Coil.
 */
@Composable
fun rememberAppIconPainter(
    iconKey: String,
    sizeDp: Int = 48,
    includeShortcutBadge: Boolean = sizeDp > 22
): Painter {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val iconPackVersion = LocalIconPackVersion.current
    val isShortcut = ShortcutKey.isShortcutKey(iconKey)
    val pkgName = if (isShortcut) {
        ShortcutKey.parse(iconKey)?.packageName.orEmpty()
    } else {
        iconKey.substringBefore('/').substringBefore('#')
    }
    val epoch = dev.msbs.cyclauncher.coil.IconEpochManager.observeEpoch(pkgName)
    val clearVersion = dev.msbs.cyclauncher.coil.IconEpochManager.observeGlobalClearVersion()
    val shapeGen = dev.msbs.cyclauncher.icons.IconShapeHelper.shapeGeneration
    val packVersionKey = "${dev.msbs.cyclauncher.icons.IconPackManager.activePackageName.orEmpty()}@${dev.msbs.cyclauncher.icons.IconPackManager.packGeneration}"
    return rememberAsyncImagePainter(
        model = remember(iconKey, sizeDp, includeShortcutBadge, density, iconPackVersion, epoch, clearVersion, shapeGen, packVersionKey) {
            val px = with(density) { sizeDp.dp.roundToPx() }.coerceAtLeast(1)
            val requestData: Any = if (isShortcut) {
                ShortcutIconKey(
                    shortcutKey = iconKey,
                    includeBadge = includeShortcutBadge,
                    epoch = epoch,
                    iconPackVersionKey = packVersionKey,
                    shapeGeneration = shapeGen
                )
            } else {
                dev.msbs.cyclauncher.coil.AppIconKey(iconKey, epoch, packVersionKey, shapeGen)
            }
            ImageRequest.Builder(context)
                .data(requestData)
                .size(px)
                .diskCachePolicy(CachePolicy.DISABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .build()
        },
        filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium
    )
}

/**
 * Universal icon with optional drop shadow offset, taking settings from [LocalShadowSettings] by default.
 */
@Composable
fun ShadowedIcon(
    imageVector: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    size: androidx.compose.ui.unit.Dp? = null,
    showShadows: Boolean = LocalShadowSettings.current.showShadows,
    primaryTextColor: PrimaryTextColor = PrimaryTextColor.WHITE,
    shadowSettings: ShadowSettings = LocalShadowSettings.current,
    shadowColorOverride: PrimaryTextColor? = shadowSettings.shadowColorOverride,
    shadowAlpha: Float = 0.25f,
    offset: androidx.compose.ui.unit.Dp = 1.dp
) {
    val boxModifier = (if (size != null) modifier.size(size) else modifier)
        .defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
    Box(modifier = boxModifier, contentAlignment = Alignment.Center) {
        if (showShadows) {
            Icon(
                imageVector = imageVector,
                contentDescription = null,
                tint = primaryTextColor.getShadowColor(shadowColorOverride).copy(alpha = shadowAlpha * tint.alpha),
                modifier = Modifier
                    .matchParentSize()
                    .offset(offset, offset)
            )
        }
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.fillMaxSize()
        )
    }
}

private class ItemPositionRef {
    var position: Offset = Offset.Zero
}

/**
 * Computes a screen-clamped [IntOffset] for anchor-based popups so they never overflow display bounds.
 */
@Composable
fun rememberClampedPopupOffset(
    offset: Offset,
    menuWidth: Dp,
    menuHeight: Dp,
    edgePadding: Dp = 16.dp
): IntOffset {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    return remember(offset, menuWidth, menuHeight, edgePadding, configuration.screenWidthDp, configuration.screenHeightDp, density) {
        with(density) {
            val screenWidthPx = configuration.screenWidthDp.dp.toPx()
            val screenHeightPx = configuration.screenHeightDp.dp.toPx()
            val menuWidthPx = menuWidth.toPx()
            val menuHeightPx = menuHeight.toPx()
            val borderPx = edgePadding.toPx()

            val maxX = (screenWidthPx - menuWidthPx - borderPx).coerceAtLeast(borderPx)
            val maxY = (screenHeightPx - menuHeightPx - borderPx).coerceAtLeast(borderPx)
            IntOffset(
                offset.x.coerceIn(borderPx, maxX).roundToInt(),
                offset.y.coerceIn(borderPx, maxY).roundToInt()
            )
        }
    }
}

/**
 * Attaches root position tracking and tap/long-press gestures to an app item composable.
 */
internal fun Modifier.appItemGestures(
    key: Any?,
    onClick: () -> Unit,
    onLongClick: (Offset) -> Unit = {}
): Modifier = composed {
    val positionRef = remember { ItemPositionRef() }
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)

    this
        .onGloballyPositioned { positionRef.position = it.positionInRoot() }
        .pointerInput(key) {
            detectTapGestures(
                onTap = { currentOnClick() },
                onLongPress = { currentOnLongClick(positionRef.position + it) }
            )
        }
}

/**
 * App icon with click and long-press gestures.
 * Icon bitmaps are already masked to the active system shape by AppIconFetcher.
 */
@Composable
fun AppIconItem(
    app: AppInfo,
    size: Int = 48,
    colorFilter: ColorFilter? = null,
    onClick: () -> Unit,
    onLongClick: (Offset) -> Unit = {}
) {
    val painter: Painter = rememberAppIconPainter(app.iconKey, size)

    Image(
        painter = painter,
        contentDescription = app.label,
        contentScale = ContentScale.Fit,
        colorFilter = colorFilter,
        modifier = Modifier
            .size(size.dp)
            .graphicsLayer { if (!app.isEnabled) alpha = 0.48f }
            .appItemGestures(app.componentKey, onClick, onLongClick)
    )
}

/**
 * Text-only app list item with auto-resizing label.
 */
@Composable
fun AppListItem(
    app: AppInfo, 
    onClick: () -> Unit,
    onLongClick: (Offset) -> Unit = {},
    textAlign: TextAlign = TextAlign.Center,
    primaryTextColor: PrimaryTextColor = PrimaryTextColor.WHITE,
    showShadows: Boolean = false
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { if (!app.isEnabled) alpha = 0.48f }
            .appItemGestures(app.componentKey, onClick, onLongClick)
            .padding(vertical = 12.dp, horizontal = 16.dp),
        contentAlignment = when(textAlign) {
            TextAlign.Start -> Alignment.CenterStart
            TextAlign.End -> Alignment.CenterEnd
            else -> Alignment.Center
        }
    ) {
        AutoResizingText(
            text = app.label,
            targetFontSize = 20,
            textAlign = textAlign,
            primaryTextColor = primaryTextColor,
            showShadows = showShadows
        )
    }
}

/**
 * App list item displaying an icon and text label with hand-side alignment and optional update indicator.
 */
@Composable
fun AppListItemWithIcon(
    app: AppInfo,
    handSide: HandSide,
    fontSize: Int = 18,
    iconSize: Int = 40,
    modifier: Modifier = Modifier,
    isRecentlyUpdated: Boolean = false,
    accentColor: AccentColor = AccentColor.SKY,
    colorFilter: ColorFilter? = null,
    onClick: () -> Unit,
    onLongClick: (Offset) -> Unit = {},
    primaryTextColor: PrimaryTextColor = PrimaryTextColor.WHITE,
    showShadows: Boolean = false
) {
    val painter: Painter = rememberAppIconPainter(app.iconKey, iconSize)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { if (!app.isEnabled) alpha = 0.48f }
            .appItemGestures(app.componentKey, onClick, onLongClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (handSide == HandSide.LEFT) Arrangement.Start else Arrangement.End
    ) {
        if (handSide == HandSide.LEFT) {
            Image(
                painter = painter,
                contentDescription = app.label,
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
                modifier = Modifier.size(iconSize.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
        }

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (handSide == HandSide.LEFT) Arrangement.Start else Arrangement.End
        ) {
            if (handSide == HandSide.RIGHT && isRecentlyUpdated) {
                RecentlyUpdatedBadge(accentColor, primaryTextColor, showShadows)
                Spacer(modifier = Modifier.width(6.dp))
            }
            AutoResizingText(
                text = app.label,
                targetFontSize = fontSize,
                textAlign = if (handSide == HandSide.LEFT) TextAlign.Start else TextAlign.End,
                modifier = Modifier.weight(1f, fill = false),
                primaryTextColor = primaryTextColor,
                showShadows = showShadows
            )
            if (handSide == HandSide.LEFT && isRecentlyUpdated) {
                Spacer(modifier = Modifier.width(6.dp))
                RecentlyUpdatedBadge(accentColor, primaryTextColor, showShadows)
            }
        }

        if (handSide == HandSide.RIGHT) {
            Spacer(modifier = Modifier.width(10.dp))
            Image(
                painter = painter,
                contentDescription = app.label,
                contentScale = ContentScale.Fit,
                colorFilter = colorFilter,
                modifier = Modifier.size(iconSize.dp)
            )
        }
    }
}

@Composable
private fun RecentlyUpdatedBadge(
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    showShadows: Boolean
) {
    val shadowSettings = LocalShadowSettings.current
    ShadowedIcon(
        imageVector = Icons.Outlined.Update,
        contentDescription = "Recently Updated",
        tint = accentColor.color,
        modifier = Modifier.size(16.dp),
        showShadows = showShadows || shadowSettings.showShadows,
        primaryTextColor = primaryTextColor,
        shadowSettings = shadowSettings
    )
}

/**
 * Custom PopupPositionProvider for instant dropdown menus when animations are disabled.
 * Positions the dropdown menu below or above the anchor bounds, clamped inside the window.
 */
object InstantDropdownMenuPositionProvider : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Rtl) {
            (anchorBounds.right - popupContentSize.width).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        } else {
            anchorBounds.left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        }

        val fitsBelow = anchorBounds.bottom + popupContentSize.height <= windowSize.height
        val y = if (fitsBelow) {
            anchorBounds.bottom
        } else {
            (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
        }

        return IntOffset(x, y)
    }
}

/**
 * DropdownMenu wrapper that respects [LocalAnimationsEnabled].
 * Plays standard Material 3 scale/fade transition when animations are enabled.
 * Appears and disappears instantaneously without transition when animations are disabled.
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    shape: Shape = RoundedCornerShape(14.dp),
    containerColor: Color = LocalPopupTheme.current.solidBackgroundColor,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 8.dp,
    border: BorderStroke? = null,
    animationsEnabled: Boolean = LocalAnimationsEnabled.current,
    content: @Composable ColumnScope.() -> Unit
) {
    if (animationsEnabled) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            offset = offset,
            scrollState = scrollState,
            properties = properties,
            shape = shape,
            containerColor = containerColor,
            tonalElevation = tonalElevation,
            shadowElevation = shadowElevation,
            border = border,
            content = content
        )
    } else {
        if (expanded) {
            Popup(
                onDismissRequest = onDismissRequest,
                popupPositionProvider = InstantDropdownMenuPositionProvider,
                properties = properties
            ) {
                Surface(
                    modifier = modifier,
                    shape = shape,
                    color = containerColor,
                    tonalElevation = tonalElevation,
                    shadowElevation = shadowElevation,
                    border = border
                ) {
                    Column(
                        modifier = Modifier
                            .padding(vertical = 8.dp)
                            .width(IntrinsicSize.Max)
                            .verticalScroll(scrollState),
                        content = content
                    )
                }
            }
        }
    }
}

/**
 * Modal dialog wrapper that respects [LocalAnimationsEnabled].
 * Uses standard platform [Dialog] when animations are enabled, and renders an instant
 * full-screen dimmed [Popup] (zero enter/exit window transitions) when animations are disabled.
 */
@Composable
fun AppModalDialog(
    onDismissRequest: () -> Unit,
    animationsEnabled: Boolean = LocalAnimationsEnabled.current,
    usePlatformDefaultWidth: Boolean = false,
    content: @Composable () -> Unit
) {
    if (animationsEnabled) {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = DialogProperties(usePlatformDefaultWidth = usePlatformDefaultWidth),
            content = content
        )
    } else {
        Popup(
            alignment = Alignment.Center,
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(
                focusable = true,
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
                clippingEnabled = false
            )
        ) {
            val backdropInteraction = remember { MutableInteractionSource() }
            val contentInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(
                        interactionSource = backdropInteraction,
                        indication = null,
                        onClick = onDismissRequest
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .clickable(
                            interactionSource = contentInteraction,
                            indication = null,
                            onClick = {}
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * Drives a hold-to-confirm progress fraction [0f..1f] using monotonic wall-clock elapsed time,
 * immune to OS MotionDurationScale=0f and LocalAnimationsEnabled=false.
 */
@Composable
fun rememberHoldToConfirmProgress(
    isPressed: Boolean,
    holdDurationMs: Long,
    enabled: Boolean = true,
    onConfirmed: () -> Unit
): State<Float> {
    val progress = remember { mutableFloatStateOf(0f) }
    val currentOnConfirmed by rememberUpdatedState(onConfirmed)

    LaunchedEffect(isPressed, enabled, holdDurationMs) {
        if (isPressed && enabled) {
            val startMs = android.os.SystemClock.elapsedRealtime()
            val duration = holdDurationMs.coerceAtLeast(1L)
            progress.floatValue = 0f
            while (true) {
                val elapsed = android.os.SystemClock.elapsedRealtime() - startMs
                val fraction = (elapsed.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                progress.floatValue = fraction
                if (fraction >= 1f) {
                    currentOnConfirmed()
                    break
                }
                kotlinx.coroutines.delay(16L)
            }
        } else {
            progress.floatValue = 0f
        }
    }
    return progress
}
