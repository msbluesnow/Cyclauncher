package dev.msbs.cyclauncher.ui.screens

import dev.msbs.cyclauncher.model.HighlightSwipe
import dev.msbs.cyclauncher.LauncherViewModel
import dev.msbs.cyclauncher.HandSide
import dev.msbs.cyclauncher.seasonal.FavoritesSeasonalActionMenu
import dev.msbs.cyclauncher.seasonal.SeasonalSnowflakeIntroDialog
import dev.msbs.cyclauncher.seasonal.SeasonalWinterPrefs
import dev.msbs.cyclauncher.seasonal.ShimmeringSnowflakeIcon
import dev.msbs.cyclauncher.model.AppInfo
import dev.msbs.cyclauncher.model.FavoriteItem
import dev.msbs.cyclauncher.model.Tag
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor
import dev.msbs.cyclauncher.ui.theme.LocalShadowSettings
import dev.msbs.cyclauncher.ui.components.AppListItemWithIcon
import dev.msbs.cyclauncher.ui.components.AppIconItem
import dev.msbs.cyclauncher.ui.components.TagFolderIcon
import dev.msbs.cyclauncher.ui.components.TagFolderActionMenu
import dev.msbs.cyclauncher.ui.components.TagSectionActionMenu
import dev.msbs.cyclauncher.ui.components.TagSortPopup
import dev.msbs.cyclauncher.ui.components.TagFolderItem
import dev.msbs.cyclauncher.ui.components.TagFolderPopup
import dev.msbs.cyclauncher.ui.components.HistoryActionMenu
import dev.msbs.cyclauncher.ui.components.rememberAppIconPainter
import dev.msbs.cyclauncher.ui.components.SwipeDownQuickActionsOverlay
import dev.msbs.cyclauncher.ui.components.SwipeDownOverlayState
import dev.msbs.cyclauncher.ui.components.SwipeDownTarget
import dev.msbs.cyclauncher.ui.components.resolveSwipeDownTarget
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.stringResource
import dev.msbs.cyclauncher.R
import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import dev.msbs.cyclauncher.ui.theme.LocalAnimationsEnabled
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HistoryToggleOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.LayoutDirection

/**
 * Main launcher home screen displaying favorite apps and recent launch history.
 */
@Composable
fun MainMenuScreen(
    viewModel: LauncherViewModel,
    isActive: Boolean,
    isActionMenuOpen: Boolean = false,
    onAppClick: (String) -> Unit,
    onAppLongClick: (AppInfo, Offset) -> Unit,
    onSwipeUp: () -> Unit,
    onSwipeDown: () -> Unit,
    onOpenQuickSettings: () -> Unit = {},
    onSettingsClick: () -> Unit,
    onOpenHighlightScreen: () -> Unit = {},
    onEditTag: (Tag) -> Unit = {},
    winterActive: Boolean,
    onOpenWinterGame: () -> Unit = {}
) {
    val favoriteItems by viewModel.favoriteItems.collectAsState()
    val history by viewModel.historyApps.collectAsState()
    val handSide by viewModel.handSide.collectAsState()
    val invertHighlightsSwipe by viewModel.invertHighlightsSwipe.collectAsState()
    val highlightSwipe = HighlightSwipe.forHand(handSide, invertHighlightsSwipe)
    val showShadows by viewModel.showShadows.collectAsState()
    val accentColor by viewModel.accentColor.collectAsState()
    val primaryTextColor by viewModel.primaryTextColor.collectAsState()
    val popupTheme by viewModel.popupTheme.collectAsState()
    val isHistoryPaused by viewModel.isHistoryPaused.collectAsState()
    val recentlyUpdatedApps by viewModel.recentlyUpdatedApps.collectAsState()
    val monochromeHistory by viewModel.monochromeHistory.collectAsState()
    val monochromeTags by viewModel.monochromeTags.collectAsState()
    val showTagsArea by viewModel.showTagsArea.collectAsState()
    val showHistoryArea by viewModel.showHistoryArea.collectAsState()
    val buttonTextColor by viewModel.buttonTextColor.collectAsState()
    val context = LocalContext.current
    val isSnowflakeHidden by SeasonalWinterPrefs.isSnowflakeHidden.collectAsState()
    val bestWinterScore by SeasonalWinterPrefs.bestScore.collectAsState()
    val showSeasonalSnowflake = SeasonalWinterPrefs.shouldShowHomeSnowflake(
        isHidden = isSnowflakeHidden, winterActive = winterActive
    )
    val historyColorFilter = remember(monochromeHistory, primaryTextColor) {
        if (monochromeHistory) {
            androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }
            )
        } else null
    }
    var isReorderMode by remember { mutableStateOf(false) }
    var isHistoryEditMode by remember { mutableStateOf(false) }
    var isTagFolderReorderMode by remember { mutableStateOf(false) }
    var selectedTagForPopup by remember { mutableStateOf<Triple<Tag, List<AppInfo>, Offset>?>(null) }
    var selectedTagForMenu by remember { mutableStateOf<Triple<Tag, List<AppInfo>, Offset>?>(null) }
    var selectedTagSectionMenuOffset by remember { mutableStateOf<Offset?>(null) }
    var selectedTagSortPopupOffset by remember { mutableStateOf<Offset?>(null) }
    var selectedHistoryMenuOffset by remember { mutableStateOf<Offset?>(null) }
    var selectedFavoritesMenuOffset by remember { mutableStateOf<Offset?>(null) }
    var showSeasonalIntroDialog by remember { mutableStateOf(false) }
    var isTagPopupEditMode by remember { mutableStateOf(false) }
    var swipeDownOverlayState by remember { mutableStateOf<SwipeDownOverlayState?>(null) }

    val popularTagsWithApps by viewModel.popularTagsWithApps.collectAsState()

    BackHandler(enabled = isReorderMode || isHistoryEditMode || isTagFolderReorderMode) {
        isReorderMode = false
        isHistoryEditMode = false
        isTagFolderReorderMode = false
    }

    LaunchedEffect(showSeasonalSnowflake) {
        if (!showSeasonalSnowflake) {
            selectedFavoritesMenuOffset = null
            showSeasonalIntroDialog = false
        }
    }

    LaunchedEffect(isActive) {
        if (!isActive) {
            isReorderMode = false
            isHistoryEditMode = false
            isTagFolderReorderMode = false
            selectedTagForPopup = null
            selectedTagForMenu = null
            selectedTagSectionMenuOffset = null
            selectedTagSortPopupOffset = null
            selectedHistoryMenuOffset = null
            selectedFavoritesMenuOffset = null
            showSeasonalIntroDialog = false
            isTagPopupEditMode = false
            swipeDownOverlayState = null
        }
    }

    LaunchedEffect(isActionMenuOpen) {
        if (isActionMenuOpen) {
            isReorderMode = false
            isHistoryEditMode = false
            isTagFolderReorderMode = false
            selectedTagForPopup = null
            selectedTagForMenu = null
            selectedTagSectionMenuOffset = null
            selectedTagSortPopupOffset = null
            selectedHistoryMenuOffset = null
            selectedFavoritesMenuOffset = null
            showSeasonalIntroDialog = false
            isTagPopupEditMode = false
            swipeDownOverlayState = null
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE ||
                event == androidx.lifecycle.Lifecycle.Event.ON_STOP ||
                event == androidx.lifecycle.Lifecycle.Event.ON_RESUME
            ) {
                isReorderMode = false
                isHistoryEditMode = false
                isTagFolderReorderMode = false
                selectedTagForPopup = null
                selectedTagForMenu = null
                selectedTagSectionMenuOffset = null
                selectedTagSortPopupOffset = null
                selectedHistoryMenuOffset = null
                selectedFavoritesMenuOffset = null
                showSeasonalIntroDialog = false
                isTagPopupEditMode = false
                swipeDownOverlayState = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.resetRequest.collect {
            isReorderMode = false
            isHistoryEditMode = false
            isTagFolderReorderMode = false
            selectedTagForPopup = null
            selectedTagForMenu = null
            selectedTagSectionMenuOffset = null
            selectedTagSortPopupOffset = null
            selectedHistoryMenuOffset = null
            selectedFavoritesMenuOffset = null
            showSeasonalIntroDialog = false
            isTagPopupEditMode = false
            swipeDownOverlayState = null
        }
    }

    var lastItemActionTime by remember { mutableLongStateOf(0L) }
    val markItemAction = { lastItemActionTime = System.currentTimeMillis() }

    val handleAppClick: (String) -> Unit = { key ->
        if (!isActionMenuOpen) {
            markItemAction()
            onAppClick(key)
        }
    }

    val handleAppLongClick: (AppInfo, Offset) -> Unit = { app, offset ->
        markItemAction()
        isReorderMode = false
        isHistoryEditMode = false
        isTagFolderReorderMode = false
        selectedTagForPopup = null
        selectedTagForMenu = null
        selectedTagSectionMenuOffset = null
        selectedTagSortPopupOffset = null
        selectedHistoryMenuOffset = null
        isTagPopupEditMode = false
        onAppLongClick(app, offset)
    }

    val handleTagFolderClick: (Tag, List<AppInfo>, Offset) -> Unit = { tag, taggedApps, offset ->
        if (!isActionMenuOpen) {
            markItemAction()
            selectedTagForMenu = null
            selectedTagSectionMenuOffset = null
            selectedTagSortPopupOffset = null
            selectedHistoryMenuOffset = null
            isTagPopupEditMode = false
            selectedTagForPopup = Triple(tag, taggedApps, offset)
        }
    }

    val handleTagFolderLongClick: (Tag, List<AppInfo>, Offset) -> Unit = { tag, taggedApps, offset ->
        if (!isActionMenuOpen) {
            markItemAction()
            selectedTagForPopup = null
            selectedTagSectionMenuOffset = null
            selectedTagSortPopupOffset = null
            selectedHistoryMenuOffset = null
            isTagPopupEditMode = false
            isReorderMode = false
            isHistoryEditMode = false
            isTagFolderReorderMode = false
            selectedTagForMenu = Triple(tag, taggedApps, offset)
        }
    }

    val isAnyEditMode =
        isReorderMode || isHistoryEditMode || isTagFolderReorderMode || selectedTagForPopup != null || selectedTagForMenu != null || selectedTagSectionMenuOffset != null || selectedTagSortPopupOffset != null || selectedHistoryMenuOffset != null || selectedFavoritesMenuOffset != null || showSeasonalIntroDialog
    val currentOnSettingsClick by rememberUpdatedState(onSettingsClick)
    val currentOnSwipeDown by rememberUpdatedState(onSwipeDown)
    val currentOnOpenQuickSettings by rememberUpdatedState(onOpenQuickSettings)
    val currentOnOpenHighlightScreen by rememberUpdatedState(onOpenHighlightScreen)

    val density = LocalDensity.current
    val swipeHighlightThresholdPx = remember(density) { density.run { 55.dp.toPx() } }
    val currentSwipeHighlightThresholdPx by rememberUpdatedState(swipeHighlightThresholdPx)

    val safeOnSettingsClick: () -> Unit = {
        if (isActive && !isActionMenuOpen && !isAnyEditMode && System.currentTimeMillis() - lastItemActionTime > 400L) {
            currentOnSettingsClick()
        }
    }
    val currentSafeOnSettingsClick by rememberUpdatedState(safeOnSettingsClick)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(isActive, isAnyEditMode, isActionMenuOpen, handSide, highlightSwipe) {
                if (!isActive || isAnyEditMode || isActionMenuOpen) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(pass = PointerEventPass.Initial, requireUnconsumed = false)
                    val startX = down.position.x
                    val screenWidth = size.width.toFloat()
                    val isCenterStart = startX in (screenWidth * 0.20f)..(screenWidth * 0.80f)

                    var isDragY = false
                    var isHorizontalDrag = false
                    var isHighlightTriggered = false
                    var totalDragY = 0f
                    var totalDragX = 0f
                    var isLongPressHandled = false

                    val timeoutMillis = viewConfiguration.longPressTimeoutMillis

                    val downInFinal = awaitPointerEvent(pass = PointerEventPass.Final)
                    val isChildTarget = downInFinal.changes.firstOrNull { it.id == down.id }?.isConsumed == true

                    val dragOrTimeout = withTimeoutOrNull(timeoutMillis) {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break

                            val positionChange = change.positionChange()
                            totalDragY += positionChange.y
                            totalDragX += positionChange.x

                            if (!isHorizontalDrag && kotlin.math.abs(totalDragY) > viewConfiguration.touchSlop &&
                                kotlin.math.abs(totalDragY) > kotlin.math.abs(totalDragX) * 1.2f
                            ) {
                                isDragY = true
                                return@withTimeoutOrNull true
                            }

                            if (!isDragY && kotlin.math.abs(totalDragX) > viewConfiguration.touchSlop &&
                                kotlin.math.abs(totalDragX) > kotlin.math.abs(totalDragY) * 1.2f
                            ) {
                                isHorizontalDrag = true
                                return@withTimeoutOrNull true
                            }
                        }
                        false
                    }

                    if (!isChildTarget && dragOrTimeout == null && !isDragY && !isHorizontalDrag) {
                        currentSafeOnSettingsClick()
                        isLongPressHandled = true
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                            if (!event.changes.any { it.pressed }) break
                        }
                    }

                    if (!isLongPressHandled) {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                break
                            }

                            val positionChange = change.positionChange()
                            totalDragY += positionChange.y
                            totalDragX += positionChange.x

                            if (!isDragY && !isHorizontalDrag) {
                                if (kotlin.math.abs(totalDragY) > viewConfiguration.touchSlop &&
                                    kotlin.math.abs(totalDragY) > kotlin.math.abs(totalDragX) * 1.2f
                                ) {
                                    isDragY = true
                                } else if (kotlin.math.abs(totalDragX) > viewConfiguration.touchSlop &&
                                    kotlin.math.abs(totalDragX) > kotlin.math.abs(totalDragY) * 1.2f
                                ) {
                                    isHorizontalDrag = true
                                }
                            }

                            if (isHorizontalDrag && isCenterStart && !isHighlightTriggered) {
                                val thresholdPx = currentSwipeHighlightThresholdPx
                                if (highlightSwipe.matches(totalDragX, thresholdPx)) {
                                    isHighlightTriggered = true
                                    change.consume()
                                    currentOnOpenHighlightScreen()
                                }
                            }

                            if (isHighlightTriggered) {
                                change.consume()
                            }
                        }
                    }
                }
            }
    ) {

        Row(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            val favoritesWeight = 1f
            val historyWeight = 1.6f

            val renderFavorites: @Composable (Modifier) -> Unit = { modifier ->
                FavoritesSection(
                    modifier = modifier,
                    favorites = favoriteItems,
                    handSide = handSide,
                    accentColor = accentColor,
                    primaryTextColor = primaryTextColor,
                    showShadows = showShadows,
                    isReorderMode = isReorderMode,
                    monochromeTags = monochromeTags,
                    setReorderMode = {
                        markItemAction()
                        isReorderMode = it
                    },
                    onReorder = { from, to -> viewModel.reorderFavorites(from, to) },
                    onReorderKeys = { fromKey, toKey -> viewModel.reorderFavoritesByKeys(fromKey, toKey) },
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onAppClick = handleAppClick,
                    onAppLongClick = handleAppLongClick,
                    onTagFolderClick = handleTagFolderClick,
                    onTagFolderLongClick = handleTagFolderLongClick,
                    onSwipeUp = onSwipeUp,
                    onSwipeDown = onSwipeDown,
                    onOpenQuickSettings = onOpenQuickSettings,
                    onStartSwipeDownOverlay = { anchor ->
                        swipeDownOverlayState = SwipeDownOverlayState(
                            anchorPosition = anchor,
                            currentPosition = anchor,
                            handSide = handSide,
                            selectedTarget = SwipeDownTarget.NOTIFICATIONS
                        )
                    },
                    onUpdateSwipeDownOverlay = { current, target ->
                        if (swipeDownOverlayState?.selectedTarget != target) {
                            swipeDownOverlayState = swipeDownOverlayState?.copy(
                                selectedTarget = target
                            )
                        }
                    },
                    onEndSwipeDownOverlay = { target ->
                        swipeDownOverlayState = null
                        when (target) {
                            SwipeDownTarget.NOTIFICATIONS -> currentOnSwipeDown()
                            SwipeDownTarget.QUICK_SETTINGS -> currentOnOpenQuickSettings()
                        }
                    },
                    onCancelSwipeDownOverlay = {
                        swipeDownOverlayState = null
                    },
                    onSettingsClick = safeOnSettingsClick,
                    isActive = isActive,
                    isActionMenuOpen = isActionMenuOpen || isAnyEditMode,
                    showSeasonalSnowflake = showSeasonalSnowflake,
                    onSnowflakeTap = {
                        markItemAction()
                        selectedFavoritesMenuOffset = null
                        showSeasonalIntroDialog = true
                    },
                    onSnowflakeLongPress = { offset ->
                        markItemAction()
                        showSeasonalIntroDialog = false
                        selectedFavoritesMenuOffset = offset
                    }
                )
            }

            val renderHistory: @Composable (Modifier) -> Unit = { modifier ->
                HistorySection(
                    showTagsArea = showTagsArea,
                    showHistoryArea = showHistoryArea,
                    viewModel = viewModel,
                    modifier = modifier,
                    history = history,
                    popularTags = popularTagsWithApps,
                    recentlyUpdatedApps = recentlyUpdatedApps,
                    monochromeTags = monochromeTags,
                    handSide = handSide,
                    primaryTextColor = primaryTextColor,
                    showShadows = showShadows,
                    accentColor = accentColor,
                    colorFilter = historyColorFilter,
                    isHistoryPaused = isHistoryPaused,
                    isHistoryEditMode = isHistoryEditMode,
                    setHistoryEditMode = {
                        markItemAction()
                        isHistoryEditMode = it
                    },
                    isTagFolderReorderMode = isTagFolderReorderMode,
                    setTagFolderReorderMode = {
                        markItemAction()
                        isTagFolderReorderMode = it
                    },
                    onReorderTagById = { fromTagId, toTagId ->
                        viewModel.reorderTagById(fromTagId, toTagId)
                    },
                    onRemoveFromHistory = { viewModel.removeFromHistory(it) },
                    onHistoryIconClick = { offset ->
                        markItemAction()
                        selectedTagForMenu = null
                        selectedTagForPopup = null
                        selectedTagSectionMenuOffset = null
                        selectedHistoryMenuOffset = offset
                    },
                    onTagSectionIconClick = { offset ->
                        markItemAction()
                        selectedTagForMenu = null
                        selectedTagForPopup = null
                        selectedHistoryMenuOffset = null
                        selectedTagSectionMenuOffset = offset
                    },
                    onAppClick = handleAppClick,
                    onAppLongClick = handleAppLongClick,
                    onTagFolderClick = handleTagFolderClick,
                    onTagFolderLongClick = handleTagFolderLongClick,
                    onSettingsClick = safeOnSettingsClick,
                    isActive = isActive
                )
            }

            if (handSide == HandSide.LEFT) {
                renderFavorites(Modifier.weight(favoritesWeight))
                Spacer(modifier = Modifier.width(16.dp))
                renderHistory(Modifier.weight(historyWeight))
            } else {
                renderHistory(Modifier.weight(historyWeight))
                Spacer(modifier = Modifier.width(16.dp))
                renderFavorites(Modifier.weight(favoritesWeight))
            }
        }

        selectedHistoryMenuOffset?.let { offset ->
            HistoryActionMenu(
                isHistoryPaused = isHistoryPaused,
                hasHistoryItems = history.isNotEmpty(),
                offset = offset,
                onDismiss = { selectedHistoryMenuOffset = null },
                onEditHistory = {
                    selectedHistoryMenuOffset = null
                    isHistoryEditMode = true
                },
                onTogglePause = {
                    selectedHistoryMenuOffset = null
                    viewModel.toggleHistoryPaused()
                },
                onClearHistory = {
                    selectedHistoryMenuOffset = null
                    viewModel.clearHistory()
                },
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                popupTheme = popupTheme
            )
        }

        selectedFavoritesMenuOffset?.takeIf { showSeasonalSnowflake }?.let { offset ->
            FavoritesSeasonalActionMenu(
                offset = offset,
                handSide = handSide,
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                popupTheme = popupTheme,
                showShadows = showShadows,
                onDismiss = { selectedFavoritesMenuOffset = null },
                onEditFavorites = {
                    selectedFavoritesMenuOffset = null
                    markItemAction()
                    isReorderMode = true
                },
                onPlay = {
                    selectedFavoritesMenuOffset = null
                    onOpenWinterGame()
                },
                onHide = {
                    selectedFavoritesMenuOffset = null
                    SeasonalWinterPrefs.setSnowflakeHidden(context, true)
                }
            )
        }

        if (showSeasonalSnowflake && showSeasonalIntroDialog) {
            SeasonalSnowflakeIntroDialog(
                bestScore = bestWinterScore,
                accentColor = accentColor,
                buttonTextColor = buttonTextColor,
                popupTheme = popupTheme,
                primaryTextColor = primaryTextColor,
                showShadows = showShadows,
                onPlay = onOpenWinterGame,
                onHide = { SeasonalWinterPrefs.setSnowflakeHidden(context, true) },
                onDismiss = { showSeasonalIntroDialog = false }
            )
        }

        selectedTagForMenu?.let { (tag, taggedApps, offset) ->
            val tags by viewModel.tags.collectAsState()
            val currentTag = tags.find { it.id == tag.id } ?: tag
            TagFolderActionMenu(
                tag = currentTag,
                isFavorite = viewModel.isFavorite("tag:${currentTag.id}"),
                offset = offset,
                onDismiss = { selectedTagForMenu = null },
                onEditTag = {
                    selectedTagForMenu = null
                    onEditTag(currentTag)
                },
                onReorder = {
                    selectedTagForMenu = null
                    isTagPopupEditMode = true
                    selectedTagForPopup = Triple(currentTag, taggedApps, offset)
                },
                onToggleFavorite = {
                    selectedTagForMenu = null
                    viewModel.toggleFavorite("tag:${currentTag.id}")
                },
                onDeleteTag = {
                    selectedTagForMenu = null
                    if (selectedTagForPopup?.first?.id == currentTag.id) {
                        selectedTagForPopup = null
                        isTagPopupEditMode = false
                    }
                    viewModel.deleteTag(currentTag.id)
                },
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                popupTheme = popupTheme
            )
        }

        selectedTagSectionMenuOffset?.let { offset ->
            TagSectionActionMenu(
                offset = offset,
                onDismiss = { selectedTagSectionMenuOffset = null },
                onReorderFolders = {
                    selectedTagSectionMenuOffset = null
                    isTagFolderReorderMode = true
                },
                onOpenSortMenu = {
                    val curOffset = offset
                    selectedTagSectionMenuOffset = null
                    selectedTagSortPopupOffset = curOffset
                },
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                popupTheme = popupTheme
            )
        }

        selectedTagSortPopupOffset?.let { offset ->
            TagSortPopup(
                offset = offset,
                onDismiss = { selectedTagSortPopupOffset = null },
                onSortByNameAsc = {
                    selectedTagSortPopupOffset = null
                    viewModel.sortTagsByName(true)
                },
                onSortByNameDesc = {
                    selectedTagSortPopupOffset = null
                    viewModel.sortTagsByName(false)
                },
                onSortByAppCountDesc = {
                    selectedTagSortPopupOffset = null
                    viewModel.sortTagsByAppCount(false)
                },
                onSortByAppCountAsc = {
                    selectedTagSortPopupOffset = null
                    viewModel.sortTagsByAppCount(true)
                },
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                popupTheme = popupTheme
            )
        }

        selectedTagForPopup?.let { (tag, _, offset) ->
            val tags by viewModel.tags.collectAsState()
            val appTags by viewModel.appTags.collectAsState()
            val tagAppOrders by viewModel.tagAppOrders.collectAsState()
            val apps by viewModel.apps.collectAsState()
            val currentTag = tags.find { it.id == tag.id } ?: tag
            val currentTaggedApps = remember(tags, appTags, tagAppOrders, apps, currentTag.id) {
                val rawApps = apps.filter { app ->
                    val tagIds = appTags[app.componentKey]
                        ?: (if (app.profileType == dev.msbs.cyclauncher.model.ProfileType.PERSONAL && !app.isPinnedShortcut) appTags[app.packageName] else null)
                        ?: emptyList()
                    tagIds.contains(currentTag.id)
                }
                dev.msbs.cyclauncher.orderTagApps(rawApps, tagAppOrders[currentTag.id])
            }

            TagFolderPopup(
                tag = currentTag,
                apps = currentTaggedApps,
                offset = offset,
                isEditMode = isTagPopupEditMode,
                handSide = handSide,
                onAppClick = onAppClick,
                onAppLongClick = onAppLongClick,
                onRemoveAppFromTag = { tagId, componentKey ->
                    viewModel.toggleTagForApp(componentKey, tagId)
                },
                onSaveOrder = { orderedKeys ->
                    viewModel.updateTagAppOrder(currentTag.id, orderedKeys)
                },
                onEditTag = { tagToEdit ->
                    selectedTagForPopup = null
                    onEditTag(tagToEdit)
                },
                onExitEditMode = { isTagPopupEditMode = false },
                onDismiss = {
                    selectedTagForPopup = null
                    isTagPopupEditMode = false
                },
                primaryTextColor = primaryTextColor,
                showShadows = showShadows,
                accentColor = accentColor,
                popupTheme = popupTheme
            )
        }

        swipeDownOverlayState?.let { overlayState ->
            SwipeDownQuickActionsOverlay(
                state = overlayState,
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                popupTheme = popupTheme,
                onDismiss = { swipeDownOverlayState = null }
            )
        }
    }
}

/**
 * Section displaying recent app history and popular tag folders.
 */
@Composable
private fun HistorySection(
    viewModel: LauncherViewModel,
    modifier: Modifier,
    history: List<AppInfo>,
    popularTags: List<Pair<Tag, List<AppInfo>>>,
    recentlyUpdatedApps: Set<String>,
    monochromeTags: Boolean = false,
    showTagsArea: Boolean = true,
    showHistoryArea: Boolean = true,
    handSide: HandSide,
    primaryTextColor: PrimaryTextColor,
    showShadows: Boolean,
    accentColor: AccentColor,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
    isHistoryPaused: Boolean,
    isHistoryEditMode: Boolean,
    setHistoryEditMode: (Boolean) -> Unit,
    isTagFolderReorderMode: Boolean = false,
    setTagFolderReorderMode: (Boolean) -> Unit = {},
    onReorderTagById: (String, String) -> Unit = { _, _ -> },
    onRemoveFromHistory: (String) -> Unit,
    onHistoryIconClick: (Offset) -> Unit,
    onTagSectionIconClick: (Offset) -> Unit = {},
    onAppClick: (String) -> Unit,
    onAppLongClick: (AppInfo, Offset) -> Unit,
    onTagFolderClick: (Tag, List<AppInfo>, Offset) -> Unit,
    onTagFolderLongClick: (Tag, List<AppInfo>, Offset) -> Unit,
    onSettingsClick: () -> Unit,
    isActive: Boolean
) {
    val listState = rememberLazyListState()
    val tagGridState = rememberLazyGridState()
    val currentOnSettingsClick by rememberUpdatedState(onSettingsClick)
    var isHistoryShiftedUp by remember { mutableStateOf(false) }
    val scrollTrigger by viewModel.historyScrollToBottomTrigger.collectAsState()
    val viewConfiguration = LocalViewConfiguration.current

    LaunchedEffect(scrollTrigger, isActive) {
        if (isActive) {
            isHistoryShiftedUp = false
            setHistoryEditMode(false)
            setTagFolderReorderMode(false)
            if (showHistoryArea && history.isNotEmpty() && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) {
                listState.scrollToItem(0)
            }
            if (showTagsArea && popularTags.isNotEmpty() && (tagGridState.firstVisibleItemIndex != 0 || tagGridState.firstVisibleItemScrollOffset != 0)) {
                tagGridState.scrollToItem(0)
            }
        }
    }

    LaunchedEffect(showTagsArea, showHistoryArea, popularTags.isEmpty()) {
        isHistoryShiftedUp = false
        if (!showHistoryArea) setHistoryEditMode(false)
        if (!showTagsArea || popularTags.isEmpty()) setTagFolderReorderMode(false)
    }

    LaunchedEffect(history.isEmpty()) {
        if (history.isEmpty()) {
            setHistoryEditMode(false)
        }
    }

    val sectionHorizontalAlignment = if (handSide == HandSide.RIGHT) Alignment.End else Alignment.Start

    @Composable
    fun ColumnScope.TagsBlock(hasHistoryArea: Boolean = true) {
        TagsContentBlock(
            gridState = tagGridState,
            popularTags = popularTags,
            handSide = handSide,
            primaryTextColor = primaryTextColor,
            showShadows = showShadows,
            accentColor = accentColor,
            monochromeTags = monochromeTags,
            isReorderMode = isTagFolderReorderMode,
            setReorderMode = setTagFolderReorderMode,
            onReorderTagById = onReorderTagById,
            onTagSectionIconClick = onTagSectionIconClick,
            onSettingsClick = currentOnSettingsClick,
            onTagFolderClick = onTagFolderClick,
            onTagFolderLongClick = onTagFolderLongClick,
            showHistoryArea = hasHistoryArea
        )
    }

    @Composable
    fun ColumnScope.HistoryBlock() {
        HistoryContentBlock(
            listState = listState,
            history = history,
            recentlyUpdatedApps = recentlyUpdatedApps,
            handSide = handSide,
            primaryTextColor = primaryTextColor,
            showShadows = showShadows,
            accentColor = accentColor,
            colorFilter = colorFilter,
            isHistoryPaused = isHistoryPaused,
            isHistoryEditMode = isHistoryEditMode,
            setHistoryEditMode = setHistoryEditMode,
            onRemoveFromHistory = onRemoveFromHistory,
            onHistoryIconClick = onHistoryIconClick,
            onSettingsClick = currentOnSettingsClick,
            onAppClick = onAppClick,
            onAppLongClick = onAppLongClick
        )
    }

    Column(
        modifier = modifier.fillMaxHeight(),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = sectionHorizontalAlignment
    ) {
        when {
            !showTagsArea && !showHistoryArea -> Unit
            !showHistoryArea -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = sectionHorizontalAlignment
                ) {
                    TagsBlock(hasHistoryArea = false)
                }
            }
            !showTagsArea || popularTags.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = sectionHorizontalAlignment
                ) {
                    HistoryBlock()
                }
            }
            isHistoryShiftedUp -> {
                Column(
                    modifier = Modifier
                        .fillMaxHeight(0.5f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.Top,
                    horizontalAlignment = sectionHorizontalAlignment
                ) {
                    HistoryBlock()
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .sectionBottomGestures(
                            isAtEdge = { tagGridState.firstVisibleItemIndex == 0 && tagGridState.firstVisibleItemScrollOffset == 0 },
                            isEditMode = isHistoryEditMode || isTagFolderReorderMode,
                            touchSlop = viewConfiguration.touchSlop,
                            onSwipeUp = { isHistoryShiftedUp = false }
                        ),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = sectionHorizontalAlignment
                ) {
                    TagsBlock()
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxHeight(0.5f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.Top,
                    horizontalAlignment = sectionHorizontalAlignment
                ) {
                    TagsBlock()
                }

                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth()
                        .sectionBottomGestures(
                            isAtEdge = { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 },
                            isEditMode = isHistoryEditMode || isTagFolderReorderMode,
                            touchSlop = viewConfiguration.touchSlop,
                            onSwipeUp = { isHistoryShiftedUp = true }
                        ),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = sectionHorizontalAlignment
                ) {
                    HistoryBlock()
                }
            }
        }
    }
}

private fun Modifier.sectionBottomGestures(
    isAtEdge: () -> Boolean,
    isEditMode: Boolean,
    touchSlop: Float,
    onSwipeUp: () -> Unit
): Modifier = this
    .pointerInput(isEditMode) {
        if (isEditMode) return@pointerInput
        awaitEachGesture {
            awaitFirstDown(pass = PointerEventPass.Initial)
            val startedAtBottom = isAtEdge()
            var totalDragY = 0f
            var hasDraggedDown = false

            do {
                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: break
                if (change.pressed) {
                    val deltaY = change.positionChange().y
                    if (deltaY > 5f) {
                        hasDraggedDown = true
                    }
                    totalDragY += deltaY
                    if (kotlin.math.abs(totalDragY) > touchSlop) {
                        if (startedAtBottom && !hasDraggedDown && totalDragY < -18f) {
                            onSwipeUp()
                            change.consume()
                            break
                        }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }

@Composable
private fun ColumnScope.TagsContentBlock(
    gridState: LazyGridState,
    popularTags: List<Pair<Tag, List<AppInfo>>>,
    handSide: HandSide,
    primaryTextColor: PrimaryTextColor,
    showShadows: Boolean,
    accentColor: AccentColor,
    monochromeTags: Boolean = false,
    isReorderMode: Boolean = false,
    setReorderMode: (Boolean) -> Unit = {},
    onReorderTagById: (String, String) -> Unit = { _, _ -> },
    onTagSectionIconClick: (Offset) -> Unit = {},
    onSettingsClick: () -> Unit,
    onTagFolderClick: (Tag, List<AppInfo>, Offset) -> Unit,
    onTagFolderLongClick: (Tag, List<AppInfo>, Offset) -> Unit,
    showHistoryArea: Boolean = true
) {
    if (popularTags.isEmpty() && showHistoryArea) return

    val layoutDirection = if (handSide == HandSide.RIGHT) LayoutDirection.Rtl else LayoutDirection.Ltr
    val isRtl = handSide == HandSide.RIGHT
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val animationsEnabled = LocalAnimationsEnabled.current

    val shakeRotationState: State<Float>
    val shakeTranslationState: State<Float>
    if (isReorderMode && animationsEnabled) {
        val infiniteTransition = rememberInfiniteTransition(label = "tag_shake")
        shakeRotationState = infiniteTransition.animateFloat(
            initialValue = -3.5f,
            targetValue = 3.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 105, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "shake_rot"
        )
        shakeTranslationState = infiniteTransition.animateFloat(
            initialValue = -1.5f,
            targetValue = 1.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 125, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "shake_trans"
        )
    } else {
        shakeRotationState = remember { mutableFloatStateOf(0f) }
        shakeTranslationState = remember { mutableFloatStateOf(0f) }
    }

    var draggingTagId by remember { mutableStateOf<String?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var itemWidthPx by remember { mutableFloatStateOf(0f) }
    var itemHeightPx by remember { mutableFloatStateOf(0f) }

    val uniquePopularTags = remember(popularTags) { popularTags.distinctBy { it.first.id } }
    val localPopularTags = remember { mutableStateListOf<Pair<Tag, List<AppInfo>>>().apply { addAll(uniquePopularTags) } }
    var pendingExternalPopularTags by remember { mutableStateOf<List<Pair<Tag, List<AppInfo>>>?>(null) }
    LaunchedEffect(uniquePopularTags) {
        if (draggingTagId == null) {
            localPopularTags.clear()
            localPopularTags.addAll(uniquePopularTags)
            pendingExternalPopularTags = null
        } else {
            pendingExternalPopularTags = uniquePopularTags
        }
    }
    LaunchedEffect(draggingTagId) {
        if (draggingTagId == null) {
            pendingExternalPopularTags?.let { pending ->
                localPopularTags.clear()
                localPopularTags.addAll(pending)
                pendingExternalPopularTags = null
            }
        }
    }

    val currentOnReorderTagById by rememberUpdatedState(onReorderTagById)
    val currentOnTagSectionIconClick by rememberUpdatedState(onTagSectionIconClick)
    val currentSetReorderMode by rememberUpdatedState(setReorderMode)

    LaunchedEffect(isReorderMode) {
        if (!isReorderMode) {
            if (draggingTagId != null) {
                val restored = pendingExternalPopularTags ?: uniquePopularTags
                localPopularTags.clear()
                localPopularTags.addAll(restored)
                pendingExternalPopularTags = null
            }
            draggingTagId = null
            dragStartIndex = -1
            dragOffset = Offset.Zero
        }
    }

    val colSpacingPx = with(density) { 8.dp.toPx() }
    val rowSpacingPx = with(density) { 8.dp.toPx() }
    val currentIsRtl by rememberUpdatedState(isRtl)
    val currentColSpacingPx by rememberUpdatedState(colSpacingPx)
    val currentRowSpacingPx by rememberUpdatedState(rowSpacingPx)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .padding(bottom = 2.dp),
        horizontalAlignment = if (handSide == HandSide.RIGHT) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.Bottom
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = gridState,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                reverseLayout = true,
                userScrollEnabled = true
            ) {
                itemsIndexed(localPopularTags, key = { _, item -> item.first.id }) { index, (tag, taggedApps) ->
                    val isDraggingThis = draggingTagId == tag.id

                    val scale by animateFloatAsState(
                        targetValue = if (isDraggingThis) 1.15f else 1.0f,
                        animationSpec = if (animationsEnabled) spring() else snap(),
                        label = "tag_scale"
                    )
                    val alpha by animateFloatAsState(
                        targetValue = if (isDraggingThis) 0.82f else 1.0f,
                        animationSpec = if (animationsEnabled) spring() else snap(),
                        label = "tag_alpha"
                    )

                    val itemAnimModifier =
                        if (animationsEnabled && !isDraggingThis) Modifier.animateItem() else Modifier

                    val gestureModifier = if (isReorderMode) {
                        Modifier.pointerInput(tag.id, localPopularTags.size) {
                            detectDragGestures(
                                onDragStart = {
                                    if (draggingTagId == null || draggingTagId == tag.id) {
                                        draggingTagId = tag.id
                                        dragStartIndex = localPopularTags.indexOfFirst { it.first.id == tag.id }
                                        dragOffset = Offset.Zero
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    if (draggingTagId != tag.id) return@detectDragGestures
                                    change.consume()
                                    dragOffset += dragAmount

                                    if (itemWidthPx > 0f && itemHeightPx > 0f) {
                                        val colStep = itemWidthPx + currentColSpacingPx
                                        val rowStep = itemHeightPx + currentRowSpacingPx
                                        val activeIsRtl = currentIsRtl

                                        val effectiveDx = if (activeIsRtl) -dragOffset.x else dragOffset.x
                                        val effectiveDy = -dragOffset.y

                                        // 35% Hysteresis to prevent flickering near cell boundaries
                                        val colSteps = effectiveDx / colStep
                                        val hysteresisX = if (colSteps > 0) 0.35f else -0.35f
                                        val colDelta = (colSteps + hysteresisX).toInt()

                                        val rowSteps = effectiveDy / rowStep
                                        val hysteresisY = if (rowSteps > 0) 0.35f else -0.35f
                                        val rowDelta = (rowSteps + hysteresisY).toInt()

                                        val curIndex = localPopularTags.indexOfFirst { it.first.id == tag.id }
                                        if (curIndex != -1) {
                                            val curCol = curIndex % 3
                                            val curRow = curIndex / 3
                                            val maxRow = localPopularTags.lastIndex / 3
                                            val targetRow = (curRow + rowDelta).coerceIn(0, maxRow)
                                            val maxColInTargetRow =
                                                if (targetRow == maxRow) localPopularTags.lastIndex % 3 else 2
                                            val targetCol = (curCol + colDelta).coerceIn(0, maxColInTargetRow)
                                            val targetIndex =
                                                (targetRow * 3 + targetCol).coerceIn(0, localPopularTags.lastIndex)

                                            if (targetIndex != curIndex && targetIndex in localPopularTags.indices) {
                                                val actualColChange = (targetIndex % 3) - curCol
                                                val actualRowChange = (targetIndex / 3) - curRow

                                                val dxToSub =
                                                    if (activeIsRtl) -actualColChange * colStep else actualColChange * colStep
                                                val dyToSub = -actualRowChange * rowStep

                                                dragOffset = Offset(dragOffset.x - dxToSub, dragOffset.y - dyToSub)
                                                val moved = localPopularTags.removeAt(curIndex)
                                                localPopularTags.add(targetIndex, moved)
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        }
                                    }
                                },
                                onDragEnd = {
                                    if (draggingTagId == tag.id) {
                                        val finalIndex = localPopularTags.indexOfFirst { it.first.id == tag.id }
                                        if (dragStartIndex != -1 && finalIndex != -1 && finalIndex != dragStartIndex) {
                                            val targetIndex = if (finalIndex > dragStartIndex) finalIndex - 1 else finalIndex + 1
                                            val targetTagId = localPopularTags.getOrNull(targetIndex)?.first?.id
                                            if (targetTagId != null) {
                                                currentOnReorderTagById(tag.id, targetTagId)
                                            }
                                        }
                                        draggingTagId = null
                                        dragStartIndex = -1
                                        dragOffset = Offset.Zero
                                    }
                                },
                                onDragCancel = {
                                    if (draggingTagId == tag.id) {
                                        val finalIndex = localPopularTags.indexOfFirst { it.first.id == tag.id }
                                        if (dragStartIndex != -1 && finalIndex != -1 && finalIndex != dragStartIndex) {
                                            val targetIndex = if (finalIndex > dragStartIndex) finalIndex - 1 else finalIndex + 1
                                            val targetTagId = localPopularTags.getOrNull(targetIndex)?.first?.id
                                            if (targetTagId != null) {
                                                currentOnReorderTagById(tag.id, targetTagId)
                                            }
                                        }
                                        draggingTagId = null
                                        dragStartIndex = -1
                                        dragOffset = Offset.Zero
                                    }
                                }
                            )
                        }
                    } else {
                        Modifier
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(itemAnimModifier)
                            .zIndex(if (isDraggingThis) 10f else 1f)
                            .onGloballyPositioned { coordinates ->
                                if (coordinates.size.width > 0 && coordinates.size.height > 0) {
                                    val w = coordinates.size.width.toFloat()
                                    val h = coordinates.size.height.toFloat()
                                    if (itemWidthPx != w) itemWidthPx = w
                                    if (itemHeightPx != h) itemHeightPx = h
                                }
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                this.alpha = alpha
                                if (isDraggingThis) {
                                    translationX = dragOffset.x
                                    translationY = dragOffset.y
                                    rotationZ = 0f
                                } else if (isReorderMode) {
                                    val rot = shakeRotationState.value
                                    val trans = shakeTranslationState.value
                                    val signedTrans = if ((index / 2) % 2 == 0) trans else -trans
                                    rotationZ = if (index % 2 == 0) rot else -rot
                                    translationX = signedTrans
                                    translationY =
                                        if (index % 2 == 0) signedTrans * 0.4f else -signedTrans * 0.4f
                                }
                            }
                            .then(gestureModifier),
                        contentAlignment = Alignment.Center
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            TagFolderItem(
                                tag = tag,
                                apps = taggedApps,
                                onClick = { offset ->
                                    if (!isReorderMode) {
                                        onTagFolderClick(tag, taggedApps, offset)
                                    }
                                },
                                onLongClick = { offset ->
                                    if (!isReorderMode) {
                                        onTagFolderLongClick(tag, taggedApps, offset)
                                    }
                                },
                                primaryTextColor = primaryTextColor,
                                showShadows = showShadows,
                                monochromeTags = monochromeTags
                            )
                        }
                    }
                }
            }
        }

        if (popularTags.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (handSide == HandSide.RIGHT) Arrangement.End else Arrangement.Start,
            modifier = Modifier.fillMaxWidth()
        ) {
            val showPaddingOnLeft = handSide == HandSide.RIGHT
            val showPaddingOnRight = handSide == HandSide.LEFT

            if (showPaddingOnLeft) {
                Box(
                    modifier = Modifier.size(32.dp),
                    contentAlignment = Alignment.Center
                ) {}
                Spacer(modifier = Modifier.width(4.dp))
            }

            var tagIconPosition by remember { mutableStateOf(Offset.Zero) }

            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(44.dp)
                    .onGloballyPositioned { tagIconPosition = it.positionInRoot() }
                    .pointerInput(isReorderMode) {
                        detectTapGestures(
                            onLongPress = {
                                if (!isReorderMode) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnTagSectionIconClick(tagIconPosition + it)
                                }
                            },
                            onTap = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (isReorderMode) {
                                    currentSetReorderMode(false)
                                } else {
                                    currentOnTagSectionIconClick(tagIconPosition + it)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isReorderMode) {
                    Box(contentAlignment = Alignment.Center) {
                        if (showShadows) {
                            val shadowSettings = LocalShadowSettings.current
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                tint = primaryTextColor.getShadowColor(shadowSettings.shadowColorOverride),
                                modifier = Modifier
                                    .size(22.dp)
                                    .offset(1.dp, 1.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.main_exit_tag_reorder),
                            tint = accentColor.color,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        val tagIcon = Icons.Outlined.Folder
                        if (showShadows) {
                            val shadowSettings = LocalShadowSettings.current
                            Icon(
                                imageVector = tagIcon,
                                contentDescription = null,
                                tint = primaryTextColor.getShadowColor(shadowSettings.shadowColorOverride),
                                modifier = Modifier
                                    .size(22.dp)
                                    .offset(1.dp, 1.dp)
                            )
                        }
                        Icon(
                            imageVector = tagIcon,
                            contentDescription = stringResource(R.string.main_tag_folders),
                            tint = accentColor.color,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            if (showPaddingOnRight) {
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier.size(32.dp),
                    contentAlignment = Alignment.Center
                ) {}
            }
        }
    }
}

@Composable
private fun ColumnScope.HistoryContentBlock(
    listState: androidx.compose.foundation.lazy.LazyListState,
    history: List<AppInfo>,
    recentlyUpdatedApps: Set<String>,
    handSide: HandSide,
    primaryTextColor: PrimaryTextColor,
    showShadows: Boolean,
    accentColor: AccentColor,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
    isHistoryPaused: Boolean,
    isHistoryEditMode: Boolean,
    setHistoryEditMode: (Boolean) -> Unit,
    onRemoveFromHistory: (String) -> Unit,
    onHistoryIconClick: (Offset) -> Unit,
    onSettingsClick: () -> Unit,
    onAppClick: (String) -> Unit,
    onAppLongClick: (AppInfo, Offset) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val uniqueHistory = remember(history) { history.distinctBy { it.componentKey } }
    val currentOnHistoryIconClick by rememberUpdatedState(onHistoryIconClick)
    val currentSetHistoryEditMode by rememberUpdatedState(setHistoryEditMode)

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        modifier = Modifier
            .weight(1f, fill = false)
            .fillMaxWidth(),
        reverseLayout = true,
        userScrollEnabled = true
    ) {
        items(uniqueHistory, key = { it.componentKey }) { app ->
            val appKey = app.componentKey
            val isRecentlyUpdated =
                recentlyUpdatedApps.contains(appKey) ||
                (app.profileType == dev.msbs.cyclauncher.model.ProfileType.PERSONAL && recentlyUpdatedApps.contains(app.baseComponentKey))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (handSide == HandSide.RIGHT) Arrangement.End else Arrangement.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                val showMinusOnLeft = handSide == HandSide.RIGHT
                val showMinusOnRight = handSide == HandSide.LEFT

                if (showMinusOnLeft) {
                    Box(
                        modifier = Modifier.size(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isHistoryEditMode) {
                            IconButton(
                                onClick = { onRemoveFromHistory(appKey) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (showShadows) {
                                        val shadowSettings = LocalShadowSettings.current
                                        Icon(
                                            imageVector = Icons.Default.RemoveCircle,
                                            contentDescription = null,
                                            tint = primaryTextColor.getShadowColor(shadowSettings.shadowColorOverride),
                                            modifier = Modifier
                                                .size(24.dp)
                                                .offset(1.dp, 1.dp)
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.RemoveCircle,
                                        contentDescription = stringResource(R.string.main_remove_from_history),
                                        tint = Color.Red.copy(alpha = 0.8f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }

                AppListItemWithIcon(
                    app = app,
                    handSide = handSide,
                    iconSize = 48,
                    fontSize = 22,
                    modifier = Modifier.weight(1f),
                    isRecentlyUpdated = isRecentlyUpdated,
                    accentColor = accentColor,
                    colorFilter = colorFilter,
                    onClick = {
                        if (!isHistoryEditMode) {
                            onAppClick(appKey)
                        }
                    },
                    onLongClick = { offset ->
                        if (!isHistoryEditMode) {
                            onAppLongClick(app, offset)
                        }
                    },
                    primaryTextColor = primaryTextColor,
                    showShadows = showShadows
                )

                if (showMinusOnRight) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier.size(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isHistoryEditMode) {
                            IconButton(
                                onClick = { onRemoveFromHistory(appKey) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (showShadows) {
                                        val shadowSettings = LocalShadowSettings.current
                                        Icon(
                                            imageVector = Icons.Default.RemoveCircle,
                                            contentDescription = null,
                                            tint = primaryTextColor.getShadowColor(shadowSettings.shadowColorOverride),
                                            modifier = Modifier
                                                .size(24.dp)
                                                .offset(1.dp, 1.dp)
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.RemoveCircle,
                                        contentDescription = stringResource(R.string.main_remove_from_history),
                                        tint = Color.Red.copy(alpha = 0.8f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (handSide == HandSide.RIGHT) Arrangement.End else Arrangement.Start,
        modifier = Modifier.fillMaxWidth()
    ) {
        val showMinusOnLeft = handSide == HandSide.RIGHT
        val showMinusOnRight = handSide == HandSide.LEFT

        if (showMinusOnLeft) {
            Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center
            ) {}
            Spacer(modifier = Modifier.width(4.dp))
        }

        var historyIconPosition by remember { mutableStateOf(Offset.Zero) }

        Box(
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .size(44.dp)
                .onGloballyPositioned { historyIconPosition = it.positionInRoot() }
                .pointerInput(isHistoryEditMode) {
                    detectTapGestures(
                        onLongPress = {
                            if (!isHistoryEditMode) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnHistoryIconClick(historyIconPosition + it)
                            }
                        },
                        onTap = {
                            if (isHistoryEditMode) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentSetHistoryEditMode(false)
                            } else {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnHistoryIconClick(historyIconPosition + it)
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (isHistoryEditMode) {
                Box(contentAlignment = Alignment.Center) {
                    if (showShadows) {
                        val shadowSettings = LocalShadowSettings.current
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            tint = primaryTextColor.getShadowColor(shadowSettings.shadowColorOverride),
                            modifier = Modifier
                                .size(22.dp)
                                .offset(1.dp, 1.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.main_exit_history_edit),
                        tint = accentColor.color,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                Box(contentAlignment = Alignment.Center) {
                    val historyIcon = if (isHistoryPaused) Icons.Outlined.HistoryToggleOff else Icons.Outlined.History
                    if (showShadows) {
                        val shadowSettings = LocalShadowSettings.current
                        Icon(
                            imageVector = historyIcon,
                            contentDescription = null,
                            tint = primaryTextColor.getShadowColor(shadowSettings.shadowColorOverride),
                            modifier = Modifier
                                .size(22.dp)
                                .offset(1.dp, 1.dp)
                        )
                    }
                    Icon(
                        imageVector = historyIcon,
                        contentDescription = if (isHistoryPaused) stringResource(R.string.history_menu_paused) else stringResource(R.string.history_menu_title),
                        tint = if (isHistoryPaused) accentColor.color.copy(alpha = 0.5f) else accentColor.color,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        if (showMinusOnRight) {
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center
            ) {}
        }
    }
}

/**
 * Section displaying favorite apps and folders with drag-to-reorder support.
 */
@Composable
private fun FavoritesSection(
    modifier: Modifier,
    favorites: List<FavoriteItem>,
    handSide: HandSide,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    showShadows: Boolean,
    isReorderMode: Boolean,
    setReorderMode: (Boolean) -> Unit,
    onReorder: (Int, Int) -> Unit,
    onReorderKeys: ((String, String) -> Unit)? = null,
    onToggleFavorite: (String) -> Unit,
    onAppClick: (String) -> Unit,
    onAppLongClick: (AppInfo, Offset) -> Unit,
    onTagFolderClick: (Tag, List<AppInfo>, Offset) -> Unit,
    onTagFolderLongClick: (Tag, List<AppInfo>, Offset) -> Unit,
    onSwipeUp: () -> Unit,
    onSwipeDown: () -> Unit,
    onOpenQuickSettings: () -> Unit,
    onStartSwipeDownOverlay: (Offset) -> Unit,
    onUpdateSwipeDownOverlay: (Offset, SwipeDownTarget) -> Unit,
    onEndSwipeDownOverlay: (SwipeDownTarget) -> Unit,
    onCancelSwipeDownOverlay: () -> Unit,
    onSettingsClick: () -> Unit,
    isActive: Boolean,
    isActionMenuOpen: Boolean = false,
    monochromeFavorites: Boolean = false,
    monochromeTags: Boolean = false,
    showSeasonalSnowflake: Boolean = false,
    onSnowflakeTap: () -> Unit = {},
    onSnowflakeLongPress: (Offset) -> Unit = {}
) {
    val shadow = primaryTextColor.getShadow(showShadows, LocalShadowSettings.current.shadowColorOverride)
    val favoriteColorFilter = remember(monochromeFavorites) {
        if (monochromeFavorites) {
            androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }
            )
        } else null
    }

    val haptic = LocalHapticFeedback.current
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragVerticalOffset by remember { mutableFloatStateOf(0f) }
    var itemHeightPx by remember { mutableFloatStateOf(0f) }
    val favoritesListState = rememberLazyListState()

    val uniqueFavorites = remember(favorites) { favorites.distinctBy { it.key } }
    val localFavorites = remember { mutableStateListOf<FavoriteItem>().apply { addAll(uniqueFavorites) } }
    var pendingExternalFavorites by remember { mutableStateOf<List<FavoriteItem>?>(null) }
    LaunchedEffect(uniqueFavorites) {
        if (draggingKey == null) {
            localFavorites.clear()
            localFavorites.addAll(uniqueFavorites)
            pendingExternalFavorites = null
        } else {
            pendingExternalFavorites = uniqueFavorites
        }
    }
    LaunchedEffect(draggingKey) {
        if (draggingKey == null) {
            pendingExternalFavorites?.let { pending ->
                localFavorites.clear()
                localFavorites.addAll(pending)
                pendingExternalFavorites = null
            }
        }
    }

    val currentOnReorder by rememberUpdatedState(onReorder)
    val currentOnReorderKeys by rememberUpdatedState(onReorderKeys)
    val currentSetReorderMode by rememberUpdatedState(setReorderMode)
    LaunchedEffect(isReorderMode) {
        if (!isReorderMode) {
            if (draggingKey != null) {
                val restored = pendingExternalFavorites ?: uniqueFavorites
                localFavorites.clear()
                localFavorites.addAll(restored)
                pendingExternalFavorites = null
            }
            draggingKey = null
            dragStartIndex = -1
            dragVerticalOffset = 0f
        }
    }

    val currentOnSwipeUp by rememberUpdatedState(onSwipeUp)
    val currentOnSwipeDown by rememberUpdatedState(onSwipeDown)
    val currentOnStartSwipeDownOverlay by rememberUpdatedState(onStartSwipeDownOverlay)
    val currentOnUpdateSwipeDownOverlay by rememberUpdatedState(onUpdateSwipeDownOverlay)
    val currentOnEndSwipeDownOverlay by rememberUpdatedState(onEndSwipeDownOverlay)
    val currentOnCancelSwipeDownOverlay by rememberUpdatedState(onCancelSwipeDownOverlay)
    val currentIsActive by rememberUpdatedState(isActive)
    val viewConfiguration = LocalViewConfiguration.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current

    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val cardWidthPx = with(density) { 160.dp.toPx() }
    val screenMarginPx = with(density) { 16.dp.toPx() }
    val cancelDistancePx = with(density) { 80.dp.toPx() }
    val currentHandSide by rememberUpdatedState(handSide)
    val currentScreenWidthPx by rememberUpdatedState(screenWidthPx)
    val currentCardWidthPx by rememberUpdatedState(cardWidthPx)
    val currentScreenMarginPx by rememberUpdatedState(screenMarginPx)
    val currentCancelDistancePx by rememberUpdatedState(cancelDistancePx)

    var sectionPositionInRoot by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .onGloballyPositioned { coordinates ->
                sectionPositionInRoot = coordinates.positionInRoot()
            }
            .pointerInput(isReorderMode, isActive, isActionMenuOpen) {
                if (isReorderMode || !isActive || isActionMenuOpen) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(pass = PointerEventPass.Initial, requireUnconsumed = false)
                    var isDrag = false
                    var isHorizontalDrag = false
                    var isSwipeDownActive = false
                    var anchorRootPos = Offset.Zero
                    var lastCurrentTarget = SwipeDownTarget.NOTIFICATIONS
                    var totalDragY = 0f
                    var totalDragX = 0f
                    var lastDownChange = down

                    val timeoutMillis = viewConfiguration.longPressTimeoutMillis

                    try {
                        val dragOrTimeout = withTimeoutOrNull(timeoutMillis) {
                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                lastDownChange = change
                                if (!change.pressed) break

                                val positionChange = change.positionChange()
                                totalDragY += positionChange.y
                                totalDragX += positionChange.x

                                val canListScrollInDirection =
                                    (totalDragY > 0f && favoritesListState.canScrollForward) ||
                                        (totalDragY < 0f && favoritesListState.canScrollBackward)

                                if (kotlin.math.abs(totalDragY) > viewConfiguration.touchSlop && kotlin.math.abs(totalDragY) > kotlin.math.abs(
                                        totalDragX
                                    )
                                ) {
                                    if (canListScrollInDirection) {
                                        isHorizontalDrag = true
                                        return@withTimeoutOrNull false
                                    }
                                    if (totalDragY > 40f && totalDragY > kotlin.math.abs(totalDragX) * 1.2f) {
                                        isDrag = true
                                        isSwipeDownActive = true
                                        anchorRootPos = sectionPositionInRoot + change.position
                                        lastCurrentTarget = resolveSwipeDownTarget(
                                            anchorX = anchorRootPos.x,
                                            currentX = anchorRootPos.x,
                                            handSide = currentHandSide,
                                            screenWidthPx = currentScreenWidthPx,
                                            cardWidthPx = currentCardWidthPx,
                                            screenMarginPx = currentScreenMarginPx
                                        )
                                        currentOnStartSwipeDownOverlay(anchorRootPos)
                                        change.consume()
                                        return@withTimeoutOrNull true
                                    }
                                    isDrag = true
                                    change.consume()
                                    return@withTimeoutOrNull true
                                }
                                if (kotlin.math.abs(totalDragX) > viewConfiguration.touchSlop && kotlin.math.abs(totalDragX) > kotlin.math.abs(
                                        totalDragY
                                    ) * 1.2f
                                ) {
                                    isHorizontalDrag = true
                                    return@withTimeoutOrNull false
                                }
                            }
                            false
                        }

                        if (!lastDownChange.pressed) {
                            if (isSwipeDownActive) {
                                val currentRootPos = sectionPositionInRoot + lastDownChange.position
                                if (currentRootPos.y < anchorRootPos.y - currentCancelDistancePx) {
                                    currentOnCancelSwipeDownOverlay()
                                } else {
                                    currentOnEndSwipeDownOverlay(lastCurrentTarget)
                                }
                                isSwipeDownActive = false
                            } else if (!isHorizontalDrag && currentIsActive) {
                                val isVerticalSwipe = isDrag || (kotlin.math.abs(totalDragY) > viewConfiguration.touchSlop && kotlin.math.abs(totalDragY) > kotlin.math.abs(totalDragX))
                                if (isVerticalSwipe) {
                                    if (totalDragY < -40f) {
                                        currentOnSwipeUp()
                                    } else if (totalDragY > 40f) {
                                        currentOnSwipeDown()
                                    }
                                }
                            }
                        } else {
                            if (!isHorizontalDrag) {
                                while (true) {
                                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    val currentRootPos = sectionPositionInRoot + change.position

                                    if (!change.pressed) {
                                        if (isSwipeDownActive) {
                                            if (currentRootPos.y < anchorRootPos.y - currentCancelDistancePx) {
                                                currentOnCancelSwipeDownOverlay()
                                            } else {
                                                currentOnEndSwipeDownOverlay(lastCurrentTarget)
                                            }
                                            isSwipeDownActive = false
                                        } else if (currentIsActive) {
                                            val isVerticalSwipe = isDrag || (kotlin.math.abs(totalDragY) > viewConfiguration.touchSlop && kotlin.math.abs(totalDragY) > kotlin.math.abs(totalDragX))
                                            if (isVerticalSwipe) {
                                                if (totalDragY < -40f) {
                                                    currentOnSwipeUp()
                                                } else if (totalDragY > 40f) {
                                                    currentOnSwipeDown()
                                                }
                                            }
                                        }
                                        break
                                    }

                                    val positionChange = change.positionChange()
                                    totalDragY += positionChange.y
                                    totalDragX += positionChange.x

                                    if (!isSwipeDownActive) {
                                        val canListScrollInDirection =
                                            (totalDragY > 0f && favoritesListState.canScrollForward) ||
                                                (totalDragY < 0f && favoritesListState.canScrollBackward)
                                        if (kotlin.math.abs(totalDragY) > viewConfiguration.touchSlop && kotlin.math.abs(totalDragY) > kotlin.math.abs(totalDragX) && canListScrollInDirection) {
                                            isHorizontalDrag = true
                                            break
                                        } else if (totalDragY > 40f && totalDragY > kotlin.math.abs(totalDragX) * 1.2f) {
                                            isDrag = true
                                            isSwipeDownActive = true
                                            anchorRootPos = currentRootPos
                                            lastCurrentTarget = resolveSwipeDownTarget(
                                                anchorX = anchorRootPos.x,
                                                currentX = currentRootPos.x,
                                                handSide = currentHandSide,
                                                screenWidthPx = currentScreenWidthPx,
                                                cardWidthPx = currentCardWidthPx,
                                                screenMarginPx = currentScreenMarginPx
                                            )
                                            currentOnStartSwipeDownOverlay(anchorRootPos)
                                        } else if (!isDrag) {
                                            if (kotlin.math.abs(totalDragY) > viewConfiguration.touchSlop && kotlin.math.abs(
                                                    totalDragY
                                                ) > kotlin.math.abs(totalDragX)
                                            ) {
                                                isDrag = true
                                            } else if (kotlin.math.abs(totalDragX) > viewConfiguration.touchSlop && kotlin.math.abs(
                                                    totalDragX
                                                ) > kotlin.math.abs(totalDragY) * 1.2f
                                            ) {
                                                isHorizontalDrag = true
                                            }
                                        }
                                    } else {
                                        lastCurrentTarget = resolveSwipeDownTarget(
                                            anchorX = anchorRootPos.x,
                                            currentX = currentRootPos.x,
                                            handSide = currentHandSide,
                                            screenWidthPx = currentScreenWidthPx,
                                            cardWidthPx = currentCardWidthPx,
                                            screenMarginPx = currentScreenMarginPx
                                        )
                                        currentOnUpdateSwipeDownOverlay(currentRootPos, lastCurrentTarget)
                                    }

                                    if (isDrag || isSwipeDownActive) {
                                        change.consume()
                                    }
                                }
                            }
                        }
                    } finally {
                        if (isSwipeDownActive) {
                            isSwipeDownActive = false
                            currentOnCancelSwipeDownOverlay()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom
        ) {

            LazyColumn(
                state = favoritesListState,
                modifier = Modifier
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
                reverseLayout = true,
                userScrollEnabled = true
            ) {
                itemsIndexed(localFavorites, key = { _, item -> item.key }) { index, item ->
                    val itemKey = item.key
                    val isDraggingThis = draggingKey == itemKey

                    val animationsEnabled = LocalAnimationsEnabled.current
                    val scale by animateFloatAsState(
                        targetValue = if (isDraggingThis) 1.15f else 1.0f,
                        animationSpec = if (animationsEnabled) spring() else snap(),
                        label = "scale"
                    )
                    val alpha by animateFloatAsState(
                        targetValue = if (isDraggingThis) 0.8f else 1.0f,
                        animationSpec = if (animationsEnabled) spring() else snap(),
                        label = "alpha"
                    )

                    val density = LocalDensity.current
                    val fallbackItemHeightPx = with(density) { 48.dp.toPx() }
                    val spacingPx = with(density) { 12.dp.toPx() }
                    val currentFallbackItemHeightPx by rememberUpdatedState(fallbackItemHeightPx)
                    val currentSpacingPx by rememberUpdatedState(spacingPx)

                    val itemAnimModifier =
                        if (animationsEnabled && !isDraggingThis) Modifier.animateItem() else Modifier

                    val gestureModifier = if (isReorderMode) {
                        Modifier.pointerInput(itemKey, localFavorites.size) {
                            detectDragGestures(
                                onDragStart = {
                                    if (draggingKey == null || draggingKey == itemKey) {
                                        dragVerticalOffset = 0f
                                        draggingKey = itemKey
                                        dragStartIndex = localFavorites.indexOfFirst { it.key == itemKey }
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDragEnd = {
                                    if (draggingKey == itemKey) {
                                        val finalIndex = localFavorites.indexOfFirst { it.key == itemKey }
                                        if (dragStartIndex != -1 && finalIndex != -1 && finalIndex != dragStartIndex) {
                                            val targetIndex = if (finalIndex > dragStartIndex) finalIndex - 1 else finalIndex + 1
                                            val targetKey = localFavorites.getOrNull(targetIndex)?.key
                                            if (targetKey != null && currentOnReorderKeys != null) {
                                                currentOnReorderKeys?.invoke(itemKey, targetKey)
                                            } else {
                                                currentOnReorder(dragStartIndex, finalIndex)
                                            }
                                        }
                                        draggingKey = null
                                        dragStartIndex = -1
                                        dragVerticalOffset = 0f
                                    }
                                },
                                onDragCancel = {
                                    if (draggingKey == itemKey) {
                                        val finalIndex = localFavorites.indexOfFirst { it.key == itemKey }
                                        if (dragStartIndex != -1 && finalIndex != -1 && finalIndex != dragStartIndex) {
                                            val targetIndex = if (finalIndex > dragStartIndex) finalIndex - 1 else finalIndex + 1
                                            val targetKey = localFavorites.getOrNull(targetIndex)?.key
                                            if (targetKey != null && currentOnReorderKeys != null) {
                                                currentOnReorderKeys?.invoke(itemKey, targetKey)
                                            } else {
                                                currentOnReorder(dragStartIndex, finalIndex)
                                            }
                                        }
                                        draggingKey = null
                                        dragStartIndex = -1
                                        dragVerticalOffset = 0f
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    if (draggingKey != itemKey) return@detectDragGestures
                                    change.consume()
                                    dragVerticalOffset += dragAmount.y

                                    val stepHeight =
                                        (if (itemHeightPx > 0f) itemHeightPx else currentFallbackItemHeightPx) + currentSpacingPx
                                    val effectiveDy = -dragVerticalOffset

                                    // 35% Hysteresis to prevent flickering near item boundaries
                                    val rowSteps = effectiveDy / stepHeight
                                    val hysteresisY = if (rowSteps > 0) 0.35f else -0.35f
                                    val rowDelta = (rowSteps + hysteresisY).toInt()

                                    val curIndex = localFavorites.indexOfFirst { it.key == itemKey }
                                    if (curIndex != -1) {
                                        val targetIndex = (curIndex + rowDelta).coerceIn(0, localFavorites.lastIndex)
                                        if (targetIndex != curIndex) {
                                            val actualChange = targetIndex - curIndex
                                            val dyToSub = -actualChange * stepHeight
                                            dragVerticalOffset -= dyToSub
                                            val moved = localFavorites.removeAt(curIndex)
                                            localFavorites.add(targetIndex, moved)
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                }
                            )
                        }
                    } else Modifier

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .then(itemAnimModifier)
                            .onGloballyPositioned { coordinates ->
                                val h = coordinates.size.height.toFloat()
                                if (h > 0f && itemHeightPx != h) {
                                    itemHeightPx = h
                                }
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                this.alpha = alpha
                                if (isDraggingThis) {
                                    translationY = dragVerticalOffset
                                }
                            }
                            .then(gestureModifier),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            contentAlignment = Alignment.Center
                        ) {
                            when (item) {
                                is FavoriteItem.App -> {
                                    val currentAppItem by rememberUpdatedState(item)
                                    if (isReorderMode) {
                                        val painter = rememberAppIconPainter(item.appInfo.iconKey, 48)
                                        Image(
                                            painter = painter,
                                            contentDescription = item.appInfo.label,
                                            contentScale = ContentScale.Fit,
                                            colorFilter = favoriteColorFilter,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .graphicsLayer { if (!item.appInfo.isEnabled) this.alpha = 0.48f }
                                        )
                                    } else {
                                        AppIconItem(
                                            app = item.appInfo,
                                            colorFilter = favoriteColorFilter,
                                            onClick = { onAppClick(itemKey) },
                                            onLongClick = { offset -> onAppLongClick(currentAppItem.appInfo, offset) }
                                        )
                                    }
                                }

                                is FavoriteItem.Shortcut -> {
                                    val currentShortcutItem by rememberUpdatedState(item)
                                    if (isReorderMode) {
                                        val painter = rememberAppIconPainter(item.appInfo.iconKey, 48)
                                        Image(
                                            painter = painter,
                                            contentDescription = item.appInfo.label,
                                            contentScale = ContentScale.Fit,
                                            colorFilter = favoriteColorFilter,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .graphicsLayer { if (!item.appInfo.isEnabled) this.alpha = 0.48f }
                                        )
                                    } else {
                                        AppIconItem(
                                            app = item.appInfo,
                                            colorFilter = favoriteColorFilter,
                                            onClick = { onAppClick(itemKey) },
                                            onLongClick = { offset -> onAppLongClick(currentShortcutItem.appInfo, offset) }
                                        )
                                    }
                                }

                                is FavoriteItem.TagFolder -> {
                                    var folderPosition by remember { mutableStateOf(Offset.Zero) }
                                    val currentTagItem by rememberUpdatedState(item)
                                    val currentOnTagFolderClick by rememberUpdatedState(onTagFolderClick)
                                    val currentOnTagFolderLongClick by rememberUpdatedState(onTagFolderLongClick)

                                    val tagModifier = if (!isReorderMode) {
                                        Modifier
                                            .onGloballyPositioned { folderPosition = it.positionInRoot() }
                                            .pointerInput(itemKey) {
                                                detectTapGestures(
                                                    onTap = {
                                                        currentOnTagFolderClick(
                                                            currentTagItem.tag,
                                                            currentTagItem.apps,
                                                            folderPosition + it
                                                        )
                                                    },
                                                    onLongPress = {
                                                        currentOnTagFolderLongClick(
                                                            currentTagItem.tag,
                                                            currentTagItem.apps,
                                                            folderPosition + it
                                                        )
                                                    }
                                                )
                                            }
                                    } else {
                                        Modifier
                                    }

                                    TagFolderIcon(
                                        tag = item.tag,
                                        apps = item.apps,
                                        colorFilter = favoriteColorFilter,
                                        monochromeTags = monochromeTags,
                                        modifier = tagModifier
                                    )
                                }
                            }
                        }

                        val showMinusOnLeft = handSide == HandSide.LEFT

                        if (isReorderMode) {
                            val minusOffset = if (showMinusOnLeft) (-48).dp else 48.dp
                            IconButton(
                                onClick = { onToggleFavorite(itemKey) },
                                modifier = Modifier
                                    .offset(x = minusOffset)
                                    .size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (showShadows) {
                                        val shadowSettings = LocalShadowSettings.current
                                        Icon(
                                            imageVector = Icons.Default.RemoveCircle,
                                            contentDescription = null,
                                            tint = primaryTextColor.getShadowColor(shadowSettings.shadowColorOverride),
                                            modifier = Modifier
                                                .size(24.dp)
                                                .offset(1.dp, 1.dp)
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.RemoveCircle,
                                        contentDescription = stringResource(R.string.main_remove),
                                        tint = Color.Red.copy(alpha = 0.8f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            var favIconPosition by remember { mutableStateOf(Offset.Zero) }
            val currentOnSnowflakeTap by rememberUpdatedState(onSnowflakeTap)
            val currentOnSnowflakeLongPress by rememberUpdatedState(onSnowflakeLongPress)

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .onGloballyPositioned { favIconPosition = it.positionInRoot() }
                    .pointerInput(isReorderMode, showSeasonalSnowflake) {
                        detectTapGestures(
                            onLongPress = { localOffset ->
                                if (!isReorderMode) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (showSeasonalSnowflake) {
                                        currentOnSnowflakeLongPress(favIconPosition + localOffset)
                                    } else {
                                        currentSetReorderMode(true)
                                    }
                                }
                            },
                            onTap = {
                                if (isReorderMode) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentSetReorderMode(false)
                                } else if (showSeasonalSnowflake) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnSnowflakeTap()
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isReorderMode) {
                    Box(contentAlignment = Alignment.Center) {
                        if (showShadows) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                tint = primaryTextColor.getShadowColor(LocalShadowSettings.current.shadowColorOverride)
                                    .copy(alpha = 0.6f),
                                modifier = Modifier
                                    .size(24.dp)
                                    .offset(1.dp, 1.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.main_exit_edit_mode),
                            tint = accentColor.color,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                } else if (showSeasonalSnowflake) {
                    ShimmeringSnowflakeIcon(
                        size = 26.dp,
                        isAnimating = isActive && !isActionMenuOpen,
                        showShadows = showShadows,
                        primaryTextColor = primaryTextColor,
                        playLaunchSpin = true
                    )
                } else {
                    Text(
                        text = "★",
                        color = accentColor.color,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyLarge.copy(shadow = shadow)
                    )
                }
            }
        }
    }
}
