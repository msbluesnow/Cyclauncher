package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.data.AutoTagsPreview
import dev.msbs.cyclauncher.data.TagsBackupPreview
import dev.msbs.cyclauncher.model.AppInfo
import dev.msbs.cyclauncher.model.AppShortcut
import dev.msbs.cyclauncher.model.ProfileType
import dev.msbs.cyclauncher.model.ShortcutKey
import dev.msbs.cyclauncher.model.Tag
import dev.msbs.cyclauncher.shortcuts.ShortcutHelper
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.PopupTheme
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor
import dev.msbs.cyclauncher.ui.components.AppActionMenu
import dev.msbs.cyclauncher.ui.components.RenameDialog
import dev.msbs.cyclauncher.ui.components.TagEditDialog
import dev.msbs.cyclauncher.ui.components.TagSelectionDialog
import dev.msbs.cyclauncher.ui.components.ScreenScrim
import dev.msbs.cyclauncher.ui.components.TutorialOverlay
import dev.msbs.cyclauncher.ui.components.clearWidgetPreviewBitmapCache
import dev.msbs.cyclauncher.seasonal.SeasonalWinterPrefs
import dev.msbs.cyclauncher.seasonal.WinterFlameGameOverlay
import dev.msbs.cyclauncher.ui.screens.HighlightScreen
import dev.msbs.cyclauncher.ui.screens.MainMenuScreen
import dev.msbs.cyclauncher.ui.screens.SearchScreen
import dev.msbs.cyclauncher.ui.screens.SettingsScreen
import dev.msbs.cyclauncher.utils.LocaleUtils
import dev.msbs.cyclauncher.utils.isUserUnlockedSafe

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.togetherWith
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * Main activity of Cyclauncher, managing edge-to-edge layout, receivers, and navigation pagers.
 */
class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()
    private var upgradeNotice: android.app.AlertDialog? = null

    private var isDefaultLauncherCached = false
    private var isHighlightScreenActive = false
    private var wallpaperColorsListener: Any? = null
    private var launcherAppsHandlerThread: android.os.HandlerThread? = null
    private var launcherAppsCallback: android.content.pm.LauncherApps.Callback? = null
    private val appWidgetHostState = mutableStateOf<AppWidgetHost?>(null)
    private val appWidgetManagerState = mutableStateOf<AppWidgetManager?>(null)
    private val widgetUnlockGenerationState = mutableIntStateOf(0)
    private val appWidgetHost: AppWidgetHost?
        get() = appWidgetHostState.value
    private val appWidgetManager: AppWidgetManager?
        get() = appWidgetManagerState.value
    private var hideStatusBarRetryRunnable: Runnable? = null
    private var lastConfiguration: Configuration? = null

    companion object {
        private const val REQUEST_CONFIGURE_WIDGET_BASE = 2000
        private const val REQUEST_CONFIGURE_WIDGET_MAX = 2999
        private const val STATE_PENDING_WIDGET_CFG_CODES = "pending_widget_cfg_codes"
        private const val STATE_PENDING_WIDGET_CFG_IDS = "pending_widget_cfg_ids"
        private const val STATE_PENDING_WIDGET_CFG_RECONFIG = "pending_widget_cfg_reconfig"
        private const val PREF_ACKNOWLEDGED_VERSION = "versionCodeWarn"
    }

    private val overlayReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "android.intent.action.OVERLAY_CHANGED") {
                widgetUnlockGenerationState.intValue += 1
                clearWidgetPreviewBitmapCache()
                viewModel.invalidateAllIconCaches()
                viewModel.refreshDynamicWallpaperColor(this@MainActivity, immediateFallback = true)
            }
        }
    }

    private var winterActive by mutableStateOf(SeasonalWinterPrefs.isWithinSeasonalWindow())
    private var isWinterGameOpen by mutableStateOf(false)

    private fun refreshWinterSeason() {
        winterActive = SeasonalWinterPrefs.isWithinSeasonalWindow()
        if (!winterActive) isWinterGameOpen = false
    }

    private fun openWinterGame() {
        // A click can arrive before the date-change broadcast.
        refreshWinterSeason()
        if (winterActive) isWinterGameOpen = true
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            when (action) {
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED -> refreshWinterSeason()
                "android.intent.action.PROFILE_AVAILABLE",
                "android.intent.action.MANAGED_PROFILE_AVAILABLE" -> {
                    widgetUnlockGenerationState.intValue += 1
                    val user = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_USER, android.os.UserHandle::class.java)
                    if (user != null) {
                        viewModel.onProfileAvailabilityChanged(user, isAvailable = true)
                    } else {
                        viewModel.refreshApps(force = true)
                    }
                }
                "android.intent.action.PROFILE_UNAVAILABLE",
                "android.intent.action.MANAGED_PROFILE_UNAVAILABLE" -> {
                    widgetUnlockGenerationState.intValue += 1
                    val user = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_USER, android.os.UserHandle::class.java)
                    if (user != null) {
                        viewModel.onProfileAvailabilityChanged(user, isAvailable = false)
                    } else {
                        viewModel.refreshApps(force = true)
                    }
                }
                "android.intent.action.MANAGED_PROFILE_UNLOCKED" -> {
                    widgetUnlockGenerationState.intValue += 1
                    val user = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_USER, android.os.UserHandle::class.java)
                    if (user != null) {
                        viewModel.onProfileAvailabilityChanged(user, isAvailable = true)
                    } else {
                        viewModel.refreshApps(force = true)
                    }
                }
                "android.intent.action.MANAGED_PROFILE_ADDED",
                "android.intent.action.PROFILE_ADDED" -> {
                    widgetUnlockGenerationState.intValue += 1
                    viewModel.onProfileAddedOrRemoved()
                }
                "android.intent.action.MANAGED_PROFILE_REMOVED",
                "android.intent.action.PROFILE_REMOVED" -> {
                    widgetUnlockGenerationState.intValue += 1
                    val user = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_USER, android.os.UserHandle::class.java)
                    if (user != null) {
                        viewModel.onProfileRemoved(user)
                    } else {
                        viewModel.onProfileAddedOrRemoved()
                    }
                }
                Intent.ACTION_USER_UNLOCKED -> {
                    initAppWidgets()
                    registerWallpaperColorsListenerIfNeeded()
                    viewModel.onUserUnlocked(application)
                    viewModel.reconcilePinnedShortcutsAsync()
                }
                "android.intent.action.PROFILE_ACCESSIBLE",
                "android.intent.action.PROFILE_INACCESSIBLE" -> {
                    widgetUnlockGenerationState.intValue += 1
                    val user = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_USER, android.os.UserHandle::class.java)
                    if (user != null) {
                        viewModel.onProfileAvailabilityChanged(
                            user,
                            isAvailable = action == "android.intent.action.PROFILE_ACCESSIBLE"
                        )
                    } else {
                        viewModel.refreshApps(force = true)
                    }
                }
                Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE,
                Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE -> {
                    widgetUnlockGenerationState.intValue += 1
                    if (action == Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE) {
                        viewModel.ensureIconPackLoadedAsync()
                    }
                    viewModel.refreshApps(force = true)
                }
                "android.intent.action.THEME_CHANGED",
                "com.samsung.android.theme.SAMSUNG_THEME_CHANGED" -> {
                    widgetUnlockGenerationState.intValue += 1
                    clearWidgetPreviewBitmapCache()
                    viewModel.invalidateAllIconCaches()
                    viewModel.refreshDynamicWallpaperColor(this@MainActivity, immediateFallback = true)
                }
                "android.intent.action.WALLPAPER_CHANGED" -> {
                    viewModel.refreshDynamicWallpaperColor(this@MainActivity, allowRetry = true)
                }
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleUtils.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        savedInstanceState?.let { state ->
            val codes = state.getIntArray(STATE_PENDING_WIDGET_CFG_CODES)
            val ids = state.getIntArray(STATE_PENDING_WIDGET_CFG_IDS)
            val reconfigFlags = state.getBooleanArray(STATE_PENDING_WIDGET_CFG_RECONFIG)
            if (codes != null && ids != null) {
                val count = minOf(codes.size, ids.size)
                for (i in 0 until count) {
                    val code = codes[i]
                    val id = ids[i]
                    configureRequestCodeToWidgetId[code] = id
                    if (reconfigFlags != null && i < reconfigFlags.size && reconfigFlags[i]) {
                        pendingWidgetReconfigureIds.add(id)
                    }
                }
            }
        }

        lastConfiguration = Configuration(resources.configuration)
        viewModel.onLocaleChangedIfNeeded(resources.configuration)
        viewModel.setWidgetHostDeleter { widgetId ->
            try {
                appWidgetHost?.deleteAppWidgetId(widgetId)
            } catch (_: Exception) {}
        }

        initAppWidgetsIfUnlocked()

        isDefaultLauncherCached = viewModel.isDefaultLauncher()
        val onBackPressedCallback = object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!isDefaultLauncherCached) {
                    if (!moveTaskToBack(true)) {
                        viewModel.exitToSystemHome(this@MainActivity)
                    }
                } else {
                    viewModel.requestReset()
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, onBackPressedCallback)
        
        val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
        if (launcherApps != null) {
            val thread = android.os.HandlerThread("LauncherAppsCallbackThread").apply { start() }
            launcherAppsHandlerThread = thread
            val handler = android.os.Handler(thread.looper)
            val callback = ShortcutHelper.createLauncherAppsCallback(
                onPackageAdded = { packageName, user ->
                    clearWidgetPreviewBitmapCache()
                    viewModel.onPackageAddedOrUpdated(packageName, user)
                },
                onPackageChanged = { packageName, user ->
                    clearWidgetPreviewBitmapCache()
                    viewModel.onPackageAddedOrUpdated(packageName, user)
                },
                onPackageRemoved = { packageName, user ->
                    clearWidgetPreviewBitmapCache()
                    viewModel.onPackageRemoved(packageName, user)
                },
                onPackagesAvailable = { _, user, _ ->
                    if (user != android.os.Process.myUserHandle()) {
                        mainHandler.post { widgetUnlockGenerationState.intValue += 1 }
                        viewModel.onProfileAvailabilityChanged(user, isAvailable = true)
                    } else {
                        viewModel.ensureIconPackLoadedAsync()
                        viewModel.refreshApps(force = true)
                    }
                },
                onPackagesUnavailable = { _, user, replacing ->
                    if (!replacing) {
                        if (user != android.os.Process.myUserHandle()) {
                            mainHandler.post { widgetUnlockGenerationState.intValue += 1 }
                            viewModel.onProfileAvailabilityChanged(user, isAvailable = false)
                        } else {
                            viewModel.refreshApps(force = true)
                        }
                    }
                },
                onShortcutsChanged = { packageName, user ->
                    viewModel.onShortcutsChanged(packageName, user)
                }
            )
            launcherAppsCallback = callback
            launcherApps.registerCallback(callback, handler)
        }

        val systemFilter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_USER_UNLOCKED)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE)
            addAction("android.intent.action.THEME_CHANGED")
            addAction("com.samsung.android.theme.SAMSUNG_THEME_CHANGED")
            addAction("android.intent.action.WALLPAPER_CHANGED")
            addAction("android.intent.action.PROFILE_AVAILABLE")
            addAction("android.intent.action.PROFILE_UNAVAILABLE")
            addAction("android.intent.action.PROFILE_ACCESSIBLE")
            addAction("android.intent.action.PROFILE_INACCESSIBLE")
            addAction("android.intent.action.PROFILE_ADDED")
            addAction("android.intent.action.PROFILE_REMOVED")
            addAction("android.intent.action.MANAGED_PROFILE_AVAILABLE")
            addAction("android.intent.action.MANAGED_PROFILE_UNAVAILABLE")
            addAction("android.intent.action.MANAGED_PROFILE_UNLOCKED")
            addAction("android.intent.action.MANAGED_PROFILE_ADDED")
            addAction("android.intent.action.MANAGED_PROFILE_REMOVED")
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            systemReceiver,
            systemFilter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val overlayFilter = IntentFilter("android.intent.action.OVERLAY_CHANGED").apply {
            addDataScheme("package")
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            overlayReceiver,
            overlayFilter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
        
        registerWallpaperColorsListenerIfNeeded()

        applySystemBarStyle(computeIsDarkBackdrop())

        try {
            showKeepAndroidOpenNoticeIfNeeded()
        } catch (_: Exception) {
            // An unavailable preference store or dialog window must not prevent launcher startup.
            android.util.Log.w("Cyclauncher", "Could not show the Keep Android Open notice")
        }

        setContent {
            CyclauncherTheme {
                LauncherCompositionLocals(viewModel) {
                    LaunchedEffect(Unit) {
                        SeasonalWinterPrefs.ensureInitialized(applicationContext)
                    }

                    StatusBarController(
                        viewModel = viewModel,
                        forceDarkBackdrop = isWinterGameOpen,
                        onUpdateStatusBar = ::updateStatusBarVisibility,
                        onApplySystemBarStyle = ::applySystemBarStyle
                    )

                    LaunchedEffect(Unit) {
                        viewModel.pendingLanguageChange.collect { lang ->
                            LocaleUtils.setAppLanguage(this@MainActivity, lang)
                        }
                    }

                    val animationsEnabled = dev.msbs.cyclauncher.ui.theme.LocalAnimationsEnabled.current
                    val horizontalPagerState = rememberPagerState { 2 }
                    val verticalPagerState = rememberPagerState { 2 }
                    val scope = rememberCoroutineScope()
                    val fastAnimSpec = remember { tween<Float>(durationMillis = 200, easing = FastOutSlowInEasing) }
                    val slideAnimSpec = remember { tween<androidx.compose.ui.unit.IntOffset>(durationMillis = 180, easing = FastOutSlowInEasing) }

                    val actionMenuState by viewModel.actionMenuState.collectAsState()
                    var showRenameDialogFor by remember { mutableStateOf<AppInfo?>(null) }
                    var showTagDialogFor by remember { mutableStateOf<AppInfo?>(null) }
                    var tagToEditForDialog by remember { mutableStateOf<Tag?>(null) }
                    var isHighlightScreenVisible by remember { mutableStateOf(false) }

                    val dismissTransientDialogs = {
                        viewModel.dismissActionMenu()
                        showRenameDialogFor = null
                        showTagDialogFor = null
                        tagToEditForDialog = null
                        viewModel.dismissImportPreviews()
                    }

                    LaunchedEffect(Unit) {
                        viewModel.resetRequest.collect {
                            dismissTransientDialogs()
                            isHighlightScreenVisible = false
                            isWinterGameOpen = false
                            if (horizontalPagerState.currentPage != 0 ||
                                horizontalPagerState.targetPage != 0 ||
                                horizontalPagerState.currentPageOffsetFraction != 0f
                            ) {
                                horizontalPagerState.scrollToPage(0)
                            }
                            if (verticalPagerState.currentPage != 0 ||
                                verticalPagerState.targetPage != 0 ||
                                verticalPagerState.currentPageOffsetFraction != 0f
                            ) {
                                verticalPagerState.scrollToPage(0)
                            }
                        }
                    }

                    BackHandler(enabled = isWinterGameOpen) {
                        isWinterGameOpen = false
                    }

                    BackHandler(enabled = isHighlightScreenVisible && !isWinterGameOpen) {
                        isHighlightScreenVisible = false
                    }

                    TutorialResetEffect(
                        viewModel = viewModel,
                        horizontalPagerState = horizontalPagerState,
                        verticalPagerState = verticalPagerState,
                        onHideHighlight = { isHighlightScreenVisible = false }
                    )

                    val isOnMainScreen by remember {
                        derivedStateOf {
                            horizontalPagerState.currentPage == 0 &&
                            verticalPagerState.currentPage == 0 &&
                            horizontalPagerState.targetPage == 0 &&
                            verticalPagerState.targetPage == 0 &&
                            !isHighlightScreenVisible &&
                            !isWinterGameOpen
                        }
                    }

                    val isSettingsActive by remember {
                        derivedStateOf {
                            horizontalPagerState.currentPage == 1 || horizontalPagerState.targetPage == 1
                        }
                    }
                    val isSearchActive by remember {
                        derivedStateOf {
                            horizontalPagerState.currentPage == 0 &&
                            (verticalPagerState.currentPage == 1 || verticalPagerState.targetPage == 1)
                        }
                    }

                    val shouldListenWidgets by remember {
                        derivedStateOf { isHighlightScreenVisible || isSearchActive }
                    }

                    LaunchedEffect(isSettingsActive) {
                        if (!isSettingsActive) viewModel.dismissImportPreviews()
                    }

                    LaunchedEffect(isSearchActive) {
                        if (!isSearchActive) {
                            viewModel.resetSearchFilters()
                        }
                    }

                    LaunchedEffect(verticalPagerState.currentPage, horizontalPagerState.currentPage, isHighlightScreenVisible) {
                        val currentSource = viewModel.actionMenuState.value?.source ?: "none"
                        val isMenuDismissNeeded = when (currentSource) {
                            "search" -> verticalPagerState.currentPage != 1 || horizontalPagerState.currentPage != 0 || isHighlightScreenVisible
                            "highlight" -> !isHighlightScreenVisible || horizontalPagerState.currentPage != 0 || verticalPagerState.currentPage != 0
                            else -> verticalPagerState.currentPage != 0 || horizontalPagerState.currentPage != 0 || isHighlightScreenVisible
                        }
                        if (isMenuDismissNeeded) {
                            dismissTransientDialogs()
                        }
                    }

                    val currentHost = appWidgetHostState.value
                    val currentManager = appWidgetManagerState.value
                    val widgetUnlockGeneration = widgetUnlockGenerationState.intValue

                    LaunchedEffect(shouldListenWidgets, currentHost, widgetUnlockGeneration) {
                        isHighlightScreenActive = shouldListenWidgets
                        if (shouldListenWidgets) {
                            if (isHighlightScreenVisible) {
                                dismissTransientDialogs()
                            }
                            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                                try { currentHost?.startListening() } catch (_: Exception) {}
                            }
                        } else {
                            try { currentHost?.stopListening() } catch (_: Exception) {}
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = Color.Transparent
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { alpha = if (isWinterGameOpen) 0f else 1f }
                            ) {
                                ScreenScrimLayer(viewModel = viewModel)

                                HorizontalPager(
                                    state = horizontalPagerState,
                                    modifier = Modifier.fillMaxSize(),
                                    beyondViewportPageCount = 0,
                                    userScrollEnabled = false
                                ) { hIndex ->
                                if (hIndex == 0) {
                                    VerticalPager(
                                        state = verticalPagerState,
                                        modifier = Modifier.fillMaxSize(),
                                        beyondViewportPageCount = 1,
                                        userScrollEnabled = false
                                    ) { vIndex ->
                                        if (vIndex == 0) {
                                            val isActionMenuOpen = actionMenuState != null || showRenameDialogFor != null || showTagDialogFor != null || tagToEditForDialog != null
                                            androidx.compose.animation.AnimatedContent(
                                                targetState = isHighlightScreenVisible,
                                                transitionSpec = {
                                                    if (animationsEnabled) {
                                                        val direction = if (targetState == (viewModel.handSide.value == HandSide.RIGHT)) 1 else -1
                                                        (androidx.compose.animation.slideInHorizontally(
                                                            initialOffsetX = { fullWidth -> direction * fullWidth },
                                                            animationSpec = slideAnimSpec
                                                        ) + androidx.compose.animation.fadeIn(animationSpec = androidx.compose.animation.core.tween<Float>(150)))
                                                        .togetherWith(
                                                            androidx.compose.animation.slideOutHorizontally(
                                                                targetOffsetX = { fullWidth -> -direction * fullWidth },
                                                                animationSpec = slideAnimSpec
                                                            ) + androidx.compose.animation.fadeOut(animationSpec = androidx.compose.animation.core.tween<Float>(150))
                                                        )
                                                    } else {
                                                        androidx.compose.animation.ContentTransform(
                                                            targetContentEnter = androidx.compose.animation.EnterTransition.None,
                                                            initialContentExit = androidx.compose.animation.ExitTransition.None,
                                                            sizeTransform = null
                                                        )
                                                    }
                                                },
                                                label = "MainHighlightScreenTransition"
                                            ) { showHighlight ->
                                                if (showHighlight) {
                                                    HighlightScreen(
                                                        viewModel = viewModel,
                                                        appWidgetHost = currentHost,
                                                        appWidgetManager = currentManager,
                                                        widgetUnlockGeneration = widgetUnlockGeneration,
                                                        onClose = { isHighlightScreenVisible = false },
                                                        onAppClick = ::openApp,
                                                        onConfigureWidget = ::startWidgetConfiguration,
                                                        onAppLongClick = { app, offset ->
                                                            viewModel.openActionMenu(app, offset, "highlight")
                                                        }
                                                    )
                                                } else {
                                                    MainMenuScreen(
                                                        viewModel = viewModel,
                                                        isActive = isOnMainScreen,
                                                        isActionMenuOpen = isActionMenuOpen,
                                                        onAppClick = ::openApp,
                                                        onAppLongClick = { app, offset ->
                                                            viewModel.openActionMenu(app, offset, "history_or_favorites")
                                                        },
                                                        onSwipeUp = {
                                                            scope.launch { verticalPagerState.scrollToPageCompat(1, animationsEnabled, fastAnimSpec) }
                                                        },
                                                        onSwipeDown = { requestPanel(quickSettings = false) },
                                                        onOpenQuickSettings = { requestPanel(quickSettings = true) },
                                                        onSettingsClick = {
                                                            scope.launch { horizontalPagerState.scrollToPageCompat(1, animationsEnabled, fastAnimSpec) }
                                                        },
                                                        onOpenHighlightScreen = {
                                                            isHighlightScreenVisible = true
                                                        },
                                                        onEditTag = { tag -> tagToEditForDialog = tag },
                                                        winterActive = winterActive,
                                                        onOpenWinterGame = ::openWinterGame
                                                    )
                                                }
                                            }
                                        } else {
                                            SearchScreen(
                                                viewModel = viewModel,
                                                enabled = isSearchActive,
                                                appWidgetHost = currentHost,
                                                appWidgetManager = currentManager,
                                                widgetUnlockGeneration = widgetUnlockGeneration,
                                                onConfigureWidget = ::startWidgetConfiguration,
                                                onBackToMain = {
                                                    scope.launch { verticalPagerState.scrollToPageCompat(0, animationsEnabled, fastAnimSpec) }
                                                },
                                                onAppClick = { appKey ->
                                                    viewModel.setSelectedLetter(null)
                                                    openApp(appKey)
                                                },
                                                onAppLongClick = { app, offset ->
                                                    viewModel.openActionMenu(app, offset, "search")
                                                }
                                            )
                                        }
                                    }
                                } else {
                                    SettingsScreen(
                                        viewModel = viewModel,
                                        enabled = isSettingsActive && !isWinterGameOpen,
                                        onBack = {
                                            viewModel.dismissImportPreviews()
                                            scope.launch { horizontalPagerState.scrollToPageCompat(0, animationsEnabled, fastAnimSpec) }
                                        },
                                        winterActive = winterActive,
                                        onOpenWinterGame = ::openWinterGame
                                    )
                                }
                            }
                            }

                            if (isWinterGameOpen) {
                                val gameHandSide by viewModel.handSide.collectAsState()
                                val gameAccentColor by viewModel.accentColor.collectAsState()
                                val gameButtonTextColor by viewModel.buttonTextColor.collectAsState()
                                WinterFlameGameOverlay(
                                    handSide = gameHandSide,
                                    accentColor = gameAccentColor,
                                    buttonTextColor = gameButtonTextColor,
                                    onClose = { isWinterGameOpen = false }
                                )
                            }

                            LauncherDialogOverlays(
                                viewModel = viewModel,
                                actionMenuState = actionMenuState,
                                showRenameDialogFor = showRenameDialogFor,
                                showTagDialogFor = showTagDialogFor,
                                tagToEditForDialog = tagToEditForDialog,
                                onDismissActionMenu = { viewModel.dismissActionMenu() },
                                onRequestRename = { showRenameDialogFor = it },
                                onRequestTags = { showTagDialogFor = it },
                                onDismissRename = { showRenameDialogFor = null },
                                onDismissTagDialog = { showTagDialogFor = null },
                                onDismissTagEdit = { tagToEditForDialog = null },
                                onUninstallApp = ::uninstallApp,
                                onOpenAppInfo = ::openAppInfo,
                                onOpenParentApp = ::openParentApp,
                                onLaunchShortcut = ::launchContextualShortcut
                            )

                            TutorialOverlay(
                                viewModel = viewModel,
                                onNavigateToSearch = {
                                    scope.launch { verticalPagerState.scrollToPageCompat(1, animationsEnabled, fastAnimSpec) }
                                },
                                onNavigateToMain = {
                                    scope.launch { verticalPagerState.scrollToPageCompat(0, animationsEnabled, fastAnimSpec) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun showKeepAndroidOpenNoticeIfNeeded() {
        if (!isUserUnlockedSafe()) return

        // Keep FreeDroidWarn's default preferences and acknowledgement key across upgrades.
        val prefs = getSharedPreferences("${packageName}_preferences", MODE_PRIVATE)
        val info = packageManager.getPackageInfo(packageName, 0)
        val version = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info).toInt()
        if (version <= prefs.getInt(PREF_ACKNOWLEDGED_VERSION, 0)) return

        upgradeNotice = android.app.AlertDialog.Builder(this)
            .setTitle(R.string.kao_title)
            .setMessage(R.string.kao_banner_summary)
            .setNegativeButton(R.string.kao_learn_more) { _, _ -> viewModel.openKeepAndroidOpenPage() }
            .setNeutralButton(R.string.kao_solutions) { _, _ -> viewModel.openFreeDroidWarnSolutions() }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                prefs.edit().putInt(PREF_ACKNOWLEDGED_VERSION, version).apply()
            }
            .setOnDismissListener { upgradeNotice = null }
            .show()
    }

    private fun registerWallpaperColorsListenerIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && wallpaperColorsListener == null) {
            val wpManager = getSystemService(android.app.WallpaperManager::class.java)
            val listener = android.app.WallpaperManager.OnColorsChangedListener { colors, which ->
                if (!isUserUnlockedSafe()) return@OnColorsChangedListener
                val isSystemWallpaper = (which and android.app.WallpaperManager.FLAG_SYSTEM) != 0
                if (!isSystemWallpaper) return@OnColorsChangedListener
                viewModel.refreshDynamicWallpaperColor(
                    context = this@MainActivity,
                    cachedColors = colors,
                    allowRetry = colors == null
                )
            }
            try {
                wpManager?.addOnColorsChangedListener(listener, android.os.Handler(android.os.Looper.getMainLooper()))
                wallpaperColorsListener = listener
            } catch (_: Exception) {}
        }
    }

    private fun initAppWidgetsIfUnlocked() {
        if (isUserUnlockedSafe()) {
            initAppWidgets()
        }
    }

    private fun initAppWidgets() {
        try {
            if (appWidgetHostState.value == null) {
                val appCtx = applicationContext
                val host = dev.msbs.cyclauncher.widget.LauncherAppWidgetHost(appCtx, 1024)
                val manager = AppWidgetManager.getInstance(appCtx)
                appWidgetHostState.value = host
                appWidgetManagerState.value = manager
            }
            viewModel.refreshWidgetProviderMapAsync()
            if (isHighlightScreenActive && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                try {
                    appWidgetHostState.value?.startListening()
                } catch (_: Exception) {}
            }
            widgetUnlockGenerationState.intValue += 1
        } catch (_: Exception) {}
    }

    override fun onStart() {
        super.onStart()
        if (isHighlightScreenActive) {
            try {
                appWidgetHost?.startListening()
            } catch (_: Exception) {}
        }
    }

    override fun onPause() {
        super.onPause()
        if (pendingProfileLaunchComponent != null) {
            pendingProfileLaunchWasPaused = true
        }
        hideStatusBarRetryRunnable?.let {
            window.decorView.removeCallbacks(it)
            hideStatusBarRetryRunnable = null
        }
    }

    override fun onStop() {
        super.onStop()
        clearPendingProfileLaunch()
        try {
            appWidgetHost?.stopListening()
        } catch (_: Exception) {}
    }

    private var pendingProfileLaunchComponent: android.content.ComponentName? = null
    private var pendingProfileLaunchUser: android.os.UserHandle? = null
    private var pendingProfileLaunchTimeMs: Long = 0L
    private var pendingProfileLaunchRetried: Boolean = false
    private var pendingProfileLaunchWasPaused: Boolean = false
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var retryLaunchRunnable: Runnable? = null

    private fun clearPendingProfileLaunch() {
        retryLaunchRunnable?.let { mainHandler.removeCallbacks(it) }
        retryLaunchRunnable = null
        pendingProfileLaunchComponent = null
        pendingProfileLaunchUser = null
        pendingProfileLaunchTimeMs = 0L
        pendingProfileLaunchRetried = false
        pendingProfileLaunchWasPaused = false
    }

    private fun executeProfileLaunchRetry() {
        retryLaunchRunnable = null
        val comp = pendingProfileLaunchComponent
        val user = pendingProfileLaunchUser
        pendingProfileLaunchComponent = null
        pendingProfileLaunchUser = null
        if (comp != null && user != null && !isFinishing && !isDestroyed &&
            lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        ) {
            val decor = window.decorView
            val width = decor.width.coerceAtLeast(1)
            val height = decor.height.coerceAtLeast(1)
            val optionsBundle = try {
                android.app.ActivityOptions.makeClipRevealAnimation(decor, width / 2, height / 2, width, height).toBundle()
            } catch (_: Exception) {
                null
            }
            try {
                val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
                launcherApps?.startMainActivity(comp, user, null, optionsBundle)
            } catch (_: Exception) {}
        }
    }

    private val pendingWidgetConfigureCallbacks = mutableMapOf<Int, (Boolean) -> Unit>()
    private val configureRequestCodeToWidgetId = mutableMapOf<Int, Int>()
    private val pendingWidgetReconfigureIds = mutableSetOf<Int>()
    private var nextConfigureRequestCode = REQUEST_CONFIGURE_WIDGET_BASE

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (configureRequestCodeToWidgetId.isNotEmpty()) {
            val entries = configureRequestCodeToWidgetId.entries.toList()
            outState.putIntArray(STATE_PENDING_WIDGET_CFG_CODES, IntArray(entries.size) { entries[it].key })
            outState.putIntArray(STATE_PENDING_WIDGET_CFG_IDS, IntArray(entries.size) { entries[it].value })
            outState.putBooleanArray(
                STATE_PENDING_WIDGET_CFG_RECONFIG,
                BooleanArray(entries.size) { entries[it].value in pendingWidgetReconfigureIds }
            )
        }
    }

    private fun allocateConfigureRequestCode(): Int {
        val span = REQUEST_CONFIGURE_WIDGET_MAX - REQUEST_CONFIGURE_WIDGET_BASE + 1
        repeat(span) {
            val candidate = nextConfigureRequestCode
            nextConfigureRequestCode = if (candidate >= REQUEST_CONFIGURE_WIDGET_MAX) {
                REQUEST_CONFIGURE_WIDGET_BASE
            } else {
                candidate + 1
            }
            if (!configureRequestCodeToWidgetId.containsKey(candidate)) {
                return candidate
            }
        }
        return REQUEST_CONFIGURE_WIDGET_BASE
    }

    private fun cancelPendingWidgetConfigurations() {
        val pending = pendingWidgetConfigureCallbacks.values.toList()
        pendingWidgetConfigureCallbacks.clear()
        configureRequestCodeToWidgetId.clear()
        pendingWidgetReconfigureIds.clear()
        pending.forEach { callback ->
            try {
                callback(false)
            } catch (_: Exception) {}
        }
    }

    fun startWidgetConfiguration(widgetId: Int, isReconfigure: Boolean, options: Bundle? = null, callback: (Boolean) -> Unit) {
        val host = appWidgetHost ?: run {
            callback(false)
            return
        }
        // Clean up any stale entry for the same widgetId before registering a new one
        configureRequestCodeToWidgetId.entries.removeAll { it.value == widgetId }
        pendingWidgetReconfigureIds.remove(widgetId)
        pendingWidgetConfigureCallbacks.remove(widgetId)?.let { stale ->
            try { stale(false) } catch (_: Exception) {}
        }
        val requestCode = allocateConfigureRequestCode()
        pendingWidgetConfigureCallbacks[widgetId] = callback
        configureRequestCodeToWidgetId[requestCode] = widgetId
        if (isReconfigure) {
            pendingWidgetReconfigureIds.add(widgetId)
        }
        try {
            host.startAppWidgetConfigureActivityForResult(
                this,
                widgetId,
                0,
                requestCode,
                options
            )
        } catch (_: Exception) {
            configureRequestCodeToWidgetId.remove(requestCode)
            pendingWidgetConfigureCallbacks.remove(widgetId)
            pendingWidgetReconfigureIds.remove(widgetId)
            callback(false)
        }
    }

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode in REQUEST_CONFIGURE_WIDGET_BASE..REQUEST_CONFIGURE_WIDGET_MAX) {
            val widgetId = configureRequestCodeToWidgetId.remove(requestCode)
            if (widgetId != null) {
                val isReconfigure = pendingWidgetReconfigureIds.remove(widgetId)
                val callback = pendingWidgetConfigureCallbacks.remove(widgetId)
                if (callback != null) {
                    callback.invoke(resultCode == Activity.RESULT_OK)
                } else if (!isReconfigure) {
                    try {
                        appWidgetHost?.deleteAppWidgetId(widgetId)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshWinterSeason()
        if (appWidgetHost == null && isUserUnlockedSafe()) {
            initAppWidgets()
        }
        viewModel.onUserUnlockedIfNeeded(application)
        if (isUserUnlockedSafe()) {
            viewModel.ensureIconPackLoadedAsync()
        }
        if (pendingProfileLaunchComponent != null && pendingProfileLaunchWasPaused && !pendingProfileLaunchRetried) {
            val elapsed = android.os.SystemClock.elapsedRealtime() - pendingProfileLaunchTimeMs
            val targetUser = pendingProfileLaunchUser
            val userManager = getSystemService(Context.USER_SERVICE) as? android.os.UserManager
            val isStillQuiet = targetUser != null && try {
                userManager?.isQuietModeEnabled(targetUser) == true
            } catch (_: Throwable) {
                false
            }
            if (elapsed in 0L..600L && !isStillQuiet) {
                pendingProfileLaunchRetried = true
                retryLaunchRunnable?.let { mainHandler.removeCallbacks(it) }
                val runnable = Runnable { executeProfileLaunchRetry() }
                retryLaunchRunnable = runnable
                mainHandler.postDelayed(runnable, 100L)
            } else {
                clearPendingProfileLaunch()
            }
        }
        registerWallpaperColorsListenerIfNeeded()
        viewModel.refreshDynamicWallpaperColor(this)
        val shouldHideStatusBar = viewModel.hideStatusBar.value
        updateStatusBarVisibility(shouldHideStatusBar)
        scheduleDelayedStatusBarUpdate(shouldHideStatusBar)
        viewModel.updateDefaultLauncherStatus { isDefault ->
            val changed = isDefaultLauncherCached != isDefault
            isDefaultLauncherCached = isDefault
            if (changed) {
                viewModel.refreshApps()
            }
        }
        if (!viewModel.hasLoadedApps) {
            if (!viewModel.isAppsLoading) {
                viewModel.refreshApps()
            }
        } else {
            viewModel.checkProfileStateAsync {
                mainHandler.post { widgetUnlockGenerationState.intValue += 1 }
            }
            viewModel.prewarmActiveIcons()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val shouldHideStatusBar = viewModel.hideStatusBar.value
            updateStatusBarVisibility(shouldHideStatusBar)
            scheduleDelayedStatusBarUpdate(shouldHideStatusBar)
        }
    }

    @SuppressLint("InlinedApi")
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val prevConfig = lastConfiguration
        val diff = prevConfig?.diff(newConfig) ?: -1
        lastConfiguration = Configuration(newConfig)

        val uiModeChanged = diff == -1 || (diff and ActivityInfo.CONFIG_UI_MODE) != 0
        val assetsChanged = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (diff == -1 || (diff and ActivityInfo.CONFIG_ASSETS_PATHS) != 0)
        if (uiModeChanged) {
            applySystemBarStyle(computeIsDarkBackdrop())
            val shouldHideStatusBar = viewModel.hideStatusBar.value
            updateStatusBarVisibility(shouldHideStatusBar)
            scheduleDelayedStatusBarUpdate(shouldHideStatusBar)
        }
        if (uiModeChanged || assetsChanged) {
            viewModel.refreshDynamicWallpaperColor(this, immediateFallback = true)
        }

        if (diff == -1 || (diff and ActivityInfo.CONFIG_LOCALE) != 0) {
            viewModel.onLocaleChangedIfNeeded(newConfig)
        }

        val iconCacheMask = ActivityInfo.CONFIG_UI_MODE or
            ActivityInfo.CONFIG_DENSITY or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ActivityInfo.CONFIG_ASSETS_PATHS else 0
        if (diff == -1 || (diff and iconCacheMask) != 0) {
            clearWidgetPreviewBitmapCache()
            viewModel.invalidateAllIconCaches()
        }

        val widgetConfigMask = ActivityInfo.CONFIG_UI_MODE or
            ActivityInfo.CONFIG_DENSITY or
            ActivityInfo.CONFIG_FONT_SCALE or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ActivityInfo.CONFIG_ASSETS_PATHS else 0
        if (appWidgetHost != null && (diff == -1 || (diff and widgetConfigMask) != 0)) {
            widgetUnlockGenerationState.intValue += 1
        }
    }

    override fun onDestroy() {
        upgradeNotice?.dismiss()
        viewModel.setWidgetHostDeleter(null)
        if (!isChangingConfigurations) {
            cancelPendingWidgetConfigurations()
        }
        clearPendingProfileLaunch()
        hideStatusBarRetryRunnable?.let {
            window.decorView.removeCallbacks(it)
            hideStatusBarRetryRunnable = null
        }
        try {
            unregisterReceiver(overlayReceiver)
        } catch (_: Exception) {}
        try {
            unregisterReceiver(systemReceiver)
        } catch (_: Exception) {}
        launcherAppsCallback?.let { cb ->
            val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
            try {
                launcherApps?.unregisterCallback(cb)
            } catch (_: Exception) {}
            launcherAppsCallback = null
        }
        launcherAppsHandlerThread?.quitSafely()
        launcherAppsHandlerThread = null
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1 && wallpaperColorsListener != null) {
            val wpManager = getSystemService(android.app.WallpaperManager::class.java)
            try {
                (wallpaperColorsListener as? android.app.WallpaperManager.OnColorsChangedListener)?.let {
                    wpManager?.removeOnColorsChangedListener(it)
                }
            } catch (_: Exception) {}
            wallpaperColorsListener = null
        }
        try {
            appWidgetHost?.stopListening()
        } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        clearPendingProfileLaunch()
        cancelPendingWidgetConfigurations()
        setIntent(intent)
        viewModel.requestReset()
    }

    private fun createLaunchOptionsBundle(): Bundle? {
        val decor = window.decorView
        val width = decor.width.coerceAtLeast(1)
        val height = decor.height.coerceAtLeast(1)
        return try {
            android.app.ActivityOptions.makeClipRevealAnimation(decor, width / 2, height / 2, width, height).toBundle()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Checks if [targetUser] is a secondary profile currently in quiet mode or locked.
     * If so, requests quiet-mode disable (API 28+ when quiet), shows
     * [R.string.toast_shortcut_profile_paused], and returns `true` so callers can abort early.
     */
    private fun promptIfSecondaryProfileUnavailable(targetUser: android.os.UserHandle): Boolean {
        if (targetUser == android.os.Process.myUserHandle()) return false
        val um = getSystemService(Context.USER_SERVICE) as? android.os.UserManager
        val isQuiet = try { um?.isQuietModeEnabled(targetUser) == true } catch (_: Throwable) { false }
        if (isQuiet) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try { um?.requestQuietModeEnabled(false, targetUser) } catch (_: Throwable) {}
            }
            Toast.makeText(this, getString(R.string.toast_shortcut_profile_paused), Toast.LENGTH_SHORT).show()
            return true
        }
        val isUnlocked = try { um?.isUserUnlocked(targetUser) != false } catch (_: Throwable) { false }
        if (!isUnlocked) {
            Toast.makeText(this, getString(R.string.toast_shortcut_profile_paused), Toast.LENGTH_SHORT).show()
            return true
        }
        return false
    }

    private fun openShortcutByKey(shortcutKey: String) {
        clearPendingProfileLaunch()
        if (!isUserUnlockedSafe()) {
            Toast.makeText(this, getString(R.string.toast_shortcut_unlock_device), Toast.LENGTH_SHORT).show()
            return
        }
        val parsed = ShortcutKey.parse(shortcutKey)
        if (parsed == null) {
            Toast.makeText(this, getString(R.string.toast_shortcut_unavailable), Toast.LENGTH_SHORT).show()
            return
        }
        val record = viewModel.getPinnedShortcut(shortcutKey)
        val projectedApp = viewModel.apps.value.find { it.componentKey == shortcutKey }
        val profileType = record?.profileType ?: projectedApp?.profileType
        val targetUser = if (profileType == ProfileType.PRIVATE && viewModel.isPrivateSpaceLocked.value) {
            null
        } else {
            projectedApp?.userHandle
                ?: viewModel.resolveUserHandleForShortcut(parsed.userSerialNumber, profileType)
        }
        if (targetUser == null) {
            Toast.makeText(this, getString(R.string.toast_shortcut_unavailable), Toast.LENGTH_SHORT).show()
            return
        }
        if (promptIfSecondaryProfileUnavailable(targetUser)) return

        val isEnabled = record?.isEnabled ?: projectedApp?.isEnabled ?: true
        if (!isEnabled) {
            val disabledMsg = record?.disabledMessage?.takeIf { it.isNotBlank() }
                ?: projectedApp?.disabledMessage?.takeIf { it.isNotBlank() }
                ?: getString(R.string.toast_shortcut_disabled)
            Toast.makeText(this, disabledMsg, Toast.LENGTH_SHORT).show()
            return
        }

        val launched = ShortcutHelper.startShortcut(
            context = this,
            packageName = parsed.packageName,
            shortcutId = parsed.shortcutId,
            userHandle = targetUser,
            sourceBounds = null,
            startActivityOptions = createLaunchOptionsBundle()
        )
        if (launched) {
            viewModel.resetSearchFilters()
            viewModel.logAppLaunch(shortcutKey)
            viewModel.requestHistoryScrollToBottom()
        } else {
            Toast.makeText(this, getString(R.string.toast_shortcut_unavailable), Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchContextualShortcut(shortcut: AppShortcut) {
        clearPendingProfileLaunch()
        if (!isUserUnlockedSafe()) {
            Toast.makeText(this, getString(R.string.toast_shortcut_unlock_device), Toast.LENGTH_SHORT).show()
            return
        }
        val targetUser = if (shortcut.profileType == ProfileType.PRIVATE && viewModel.isPrivateSpaceLocked.value) {
            null
        } else {
            viewModel.resolveUserHandleForShortcut(shortcut.userSerialNumber, shortcut.profileType)
        }
        if (targetUser == null) {
            Toast.makeText(this, getString(R.string.toast_shortcut_unavailable), Toast.LENGTH_SHORT).show()
            return
        }
        if (promptIfSecondaryProfileUnavailable(targetUser)) return

        val launched = ShortcutHelper.startShortcut(
            context = this,
            packageName = shortcut.packageName,
            shortcutId = shortcut.shortcutId,
            userHandle = targetUser,
            sourceBounds = null,
            startActivityOptions = createLaunchOptionsBundle()
        )
        if (launched) {
            viewModel.resetSearchFilters()
            if (viewModel.getPinnedShortcut(shortcut.shortcutKey) != null) {
                viewModel.logAppLaunch(shortcut.shortcutKey)
                viewModel.requestHistoryScrollToBottom()
            }
        } else {
            Toast.makeText(this, getString(R.string.toast_shortcut_unavailable), Toast.LENGTH_SHORT).show()
        }
    }

    private fun resolveAppComponentName(app: AppInfo): android.content.ComponentName? {
        if (app.activityName.isNotBlank()) {
            return android.content.ComponentName(app.packageName, app.activityName)
        }
        val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
        val activities = try {
            launcherApps?.getActivityList(app.packageName, app.userHandle).orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val preferred = app.parentActivityName?.takeIf { it.isNotBlank() }
        val resolvedFromOs = if (preferred != null) {
            activities.firstOrNull { it.componentName.className == preferred }?.componentName
        } else {
            null
        } ?: activities.firstOrNull()?.componentName
        if (resolvedFromOs != null) return resolvedFromOs
        return preferred?.let { android.content.ComponentName(app.packageName, it) }
    }

    private fun openParentApp(app: AppInfo) {
        if (promptIfSecondaryProfileUnavailable(app.userHandle)) return
        val componentName = resolveAppComponentName(app)
        if (componentName != null) {
            val baseKey = "${componentName.packageName}/${componentName.className}"
            val parentKey = if (app.userHandle == android.os.Process.myUserHandle()) {
                baseKey
            } else {
                val serial = ShortcutHelper.resolveUserSerial(this, app.userHandle)
                val suffix = if (serial >= 0L) serial.toString() else app.userHandle.hashCode().toString()
                "$baseKey#$suffix"
            }
            openApp(parentKey)
        } else if (app.userHandle == android.os.Process.myUserHandle()) {
            openApp(app.packageName)
        } else {
            Toast.makeText(this, getString(R.string.toast_open_profile_app_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun openApp(componentKey: String) {
        if (ShortcutKey.isShortcutKey(componentKey)) {
            openShortcutByKey(componentKey)
            return
        }
        clearPendingProfileLaunch()
        viewModel.resetSearchFilters()
        viewModel.logAppLaunch(componentKey)
        viewModel.requestHistoryScrollToBottom()

        val optionsBundle = createLaunchOptionsBundle()

        val parts = componentKey.substringBefore('#').split("/")
        if (parts.size == 2) {
            val packageName = parts[0]
            val activityName = parts[1]
            val componentName = android.content.ComponentName(packageName, activityName)

            val app = viewModel.apps.value.find { it.componentKey == componentKey }
            val userHandle = app?.userHandle ?: run {
                val profileIdPart = componentKey.substringAfter('#', "")
                if (profileIdPart.isNotEmpty()) {
                    val um = getSystemService(Context.USER_SERVICE) as? android.os.UserManager
                    val serialVal = profileIdPart.toLongOrNull()
                    val bySerial = if (serialVal != null) {
                        try { um?.getUserForSerialNumber(serialVal) } catch (_: Exception) { null }
                    } else null
                    val hashVal = profileIdPart.toIntOrNull()
                    bySerial
                        ?: (if (hashVal != null) um?.userProfiles?.find { it.hashCode() == hashVal } else null)
                        ?: android.os.Process.myUserHandle()
                } else {
                    android.os.Process.myUserHandle()
                }
            }

            val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
            val launched = try {
                if (launcherApps != null) {
                    if (userHandle != android.os.Process.myUserHandle()) {
                        pendingProfileLaunchComponent = componentName
                        pendingProfileLaunchUser = userHandle
                        pendingProfileLaunchTimeMs = android.os.SystemClock.elapsedRealtime()
                        pendingProfileLaunchRetried = false
                        pendingProfileLaunchWasPaused = false
                    }
                    launcherApps.startMainActivity(componentName, userHandle, null, optionsBundle)
                    true
                } else false
            } catch (_: Exception) {
                clearPendingProfileLaunch()
                false
            }

            if (!launched) {
                if (userHandle == android.os.Process.myUserHandle()) {
                    try {
                        val intent = Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_LAUNCHER)
                            component = componentName
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                        }
                        startActivity(intent, optionsBundle)
                    } catch (_: Exception) {
                        try {
                            packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
                                startActivity(intent, optionsBundle)
                            } ?: run {
                                Toast.makeText(this, getString(R.string.toast_open_app_failed), Toast.LENGTH_SHORT).show()
                            }
                        } catch (_: Exception) {
                            Toast.makeText(this, getString(R.string.toast_open_app_failed), Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    Toast.makeText(this, getString(R.string.toast_open_profile_app_failed), Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            try {
                packageManager.getLaunchIntentForPackage(componentKey)?.let { intent ->
                    startActivity(intent, optionsBundle)
                } ?: run {
                    Toast.makeText(this, getString(R.string.toast_open_app_failed), Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(this, getString(R.string.toast_open_app_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun uninstallApp(app: AppInfo) {
        try {
            val uninstallIntent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.fromParts("package", app.packageName, null)
                if (app.userHandle != android.os.Process.myUserHandle()) {
                    putExtra(Intent.EXTRA_USER, app.userHandle)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            Toast.makeText(this, getString(R.string.toast_opening_uninstaller), Toast.LENGTH_SHORT).show()
            startActivity(uninstallIntent)
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.toast_uninstaller_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppInfo(app: AppInfo) {
        if (promptIfSecondaryProfileUnavailable(app.userHandle)) return
        try {
            val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
            if (launcherApps != null) {
                val componentName = resolveAppComponentName(app)
                if (componentName != null) {
                    launcherApps.startAppDetailsActivity(componentName, app.userHandle, null, null)
                    return
                }
            }
        } catch (_: Exception) {}

        if (app.userHandle == android.os.Process.myUserHandle()) {
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", app.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this, getString(R.string.toast_open_app_info_failed), Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, getString(R.string.toast_open_app_info_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private val statusBar by lazy {
        @SuppressLint("WrongConstant")
        val service = runCatching { getSystemService("statusbar") }.getOrNull()
        service
    }
    private val notificationsMethod by lazy {
        runCatching { statusBar?.javaClass?.getMethod("expandNotificationsPanel") }.getOrNull()
    }
    private val quickSettingsMethod by lazy {
        runCatching { statusBar?.javaClass?.getMethod("expandSettingsPanel") }.getOrNull()
    }
    private var nextPanelHintAt = 0L

    /**
     * Best effort only. These existing non-SDK methods have no visibility callback and can
     * silently do nothing. Neither a broadcast nor Internet settings is an equivalent fallback.
     */
    private fun requestPanel(quickSettings: Boolean) {
        val method = if (quickSettings) quickSettingsMethod else notificationsMethod
        if (method != null && runCatching { method.invoke(statusBar) }.isSuccess) return

        val now = android.os.SystemClock.elapsedRealtime()
        if (now >= nextPanelHintAt) {
            nextPanelHintAt = now + 10_000L
            Toast.makeText(this, R.string.panel_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun computeIsDarkBackdrop(
        isWallpaperDark: Boolean = viewModel.isWallpaperDark.value,
        screenScrimAlpha: Float = viewModel.screenScrimAlpha.value,
        screenScrimIsDark: Boolean = viewModel.screenScrimIsDark.value
    ): Boolean {
        return if (screenScrimAlpha >= 0.45f) screenScrimIsDark else isWallpaperDark
    }

    private fun applySystemBarStyle(isDarkBackdrop: Boolean) {
        if (isDarkBackdrop) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                ),
                navigationBarStyle = SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT
                )
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    private fun updateStatusBarVisibility(hide: Boolean) {
        if (!hide) {
            hideStatusBarRetryRunnable?.let {
                window.decorView.removeCallbacks(it)
                hideStatusBarRetryRunnable = null
            }
        }
        val decorView = window.decorView
        decorView.post {
            if (!isFinishing && !isDestroyed) {
                val insetsController = androidx.core.view.WindowCompat.getInsetsController(window, decorView)
                if (hide) {
                    insetsController.systemBarsBehavior =
                        androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
                } else {
                    insetsController.systemBarsBehavior =
                        androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                    insetsController.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
                }
            }
        }
    }

    private fun scheduleDelayedStatusBarUpdate(hide: Boolean) {
        hideStatusBarRetryRunnable?.let {
            window.decorView.removeCallbacks(it)
            hideStatusBarRetryRunnable = null
        }
        if (!hide) return
        val runnable = Runnable {
            hideStatusBarRetryRunnable = null
            if (!isFinishing && !isDestroyed && viewModel.hideStatusBar.value) {
                updateStatusBarVisibility(true)
            }
        }
        hideStatusBarRetryRunnable = runnable
        window.decorView.postDelayed(runnable, 350L)
    }
}

@Composable
private fun CyclauncherTheme(content: @Composable () -> Unit) {
    MaterialTheme { content() }
}

@Composable
private fun TagPreviewItemRow(
    color: Color,
    name: String,
    contentColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            name,
            color = contentColor,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun BaseLauncherConfirmDialog(
    title: String,
    confirmButtonText: String,
    accentColor: AccentColor,
    buttonTextColor: PrimaryTextColor = PrimaryTextColor.BLACK,
    popupTheme: PopupTheme = PopupTheme.DARK,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val dialogShape = RoundedCornerShape(20.dp)
    AlertDialog(
        onDismissRequest = { if (enabled) onDismiss() },
        modifier = Modifier.border(1.dp, popupTheme.borderColor, dialogShape),
        tonalElevation = 0.dp,
        title = {
            Text(
                title,
                color = accentColor.color,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(content = content)
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor.color,
                    contentColor = buttonTextColor.color
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(confirmButtonText, color = buttonTextColor.color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = enabled,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(stringResource(R.string.common_cancel), color = popupTheme.secondaryContentColor)
            }
        },
        containerColor = popupTheme.solidBackgroundColor,
        textContentColor = popupTheme.contentColor,
        shape = dialogShape
    )
}

@Composable
private fun AutoTagsConfirmDialog(
    preview: AutoTagsPreview,
    accentColor: AccentColor,
    buttonTextColor: PrimaryTextColor = PrimaryTextColor.BLACK,
    popupTheme: PopupTheme = PopupTheme.DARK,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    BaseLauncherConfirmDialog(
        title = stringResource(R.string.dialog_auto_tags_title),
        confirmButtonText = stringResource(R.string.dialog_auto_tags_confirm),
        accentColor = accentColor,
        buttonTextColor = buttonTextColor,
        popupTheme = popupTheme,
        onConfirm = onConfirm,
        onDismiss = onDismiss
    ) {
        Text(
            stringResource(R.string.dialog_auto_tags_summary, preview.matchedAppsCount, preview.tags.size),
            color = popupTheme.contentColor.copy(alpha = 0.85f),
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .verticalScroll(rememberScrollState())
        ) {
            preview.tags.forEach { tagInfo ->
                TagPreviewItemRow(color = tagInfo.color, name = tagInfo.name, contentColor = popupTheme.contentColor)
            }
        }
        if (preview.unmatchedAppPackages.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.dialog_auto_tags_unmatched, preview.unmatchedAppPackages.size),
                color = popupTheme.secondaryContentColor,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun TagsBackupConfirmDialog(
    preview: TagsBackupPreview,
    restoring: Boolean,
    accentColor: AccentColor,
    buttonTextColor: PrimaryTextColor = PrimaryTextColor.BLACK,
    popupTheme: PopupTheme = PopupTheme.DARK,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val newTagsLabel = stringResource(R.string.dialog_backup_new_tags, preview.newTags.size)
    val existingTagsLabel = stringResource(R.string.dialog_backup_existing_tags, preview.existingTagCount)
    val assignmentsLabel = stringResource(R.string.dialog_backup_assignments, preview.assignmentCount)
    val customLabelsLabel = stringResource(R.string.dialog_backup_custom_labels, preview.customLabels.size)
    val favoritesLabel = stringResource(R.string.dialog_backup_favorites, preview.favorites.size)
    val pinnedShortcutsLabel = stringResource(R.string.dialog_backup_pinned_shortcuts, preview.pinnedShortcuts.size)
    val settingsLabel = stringResource(R.string.dialog_backup_settings, preview.settings.size)
    val charMappingsLabel = stringResource(R.string.dialog_backup_char_mappings, preview.customCharMappings.size)

    BaseLauncherConfirmDialog(
        title = stringResource(R.string.dialog_backup_import_title),
        enabled = !restoring,
        confirmButtonText = stringResource(R.string.dialog_backup_import_confirm),
        accentColor = accentColor,
        buttonTextColor = buttonTextColor,
        popupTheme = popupTheme,
        onConfirm = onConfirm,
        onDismiss = onDismiss
    ) {
        Text(
            buildString {
                if (preview.newTags.isNotEmpty() || preview.existingTagCount > 0 || preview.assignmentCount > 0) {
                    append(newTagsLabel)
                    append("\n").append(existingTagsLabel)
                    append("\n").append(assignmentsLabel)
                }
                if (preview.customLabels.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(customLabelsLabel)
                }
                if (preview.favorites.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(favoritesLabel)
                }
                if (preview.pinnedShortcuts.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(pinnedShortcutsLabel)
                }
                if (preview.settings.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(settingsLabel)
                }
                if (preview.customCharMappings.isNotEmpty()) {
                    if (isNotEmpty()) append("\n")
                    append(charMappingsLabel)
                }
            },
            color = popupTheme.contentColor.copy(alpha = 0.85f),
            fontSize = 14.sp
        )
        if (preview.newTags.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                preview.newTags.take(12).forEach { tagInfo ->
                    TagPreviewItemRow(color = tagInfo.color, name = tagInfo.name, contentColor = popupTheme.contentColor)
                }
            }
            if (preview.newTags.size > 12) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    stringResource(R.string.dialog_backup_more_tags, preview.newTags.size - 12),
                    color = popupTheme.secondaryContentColor,
                    fontSize = 11.sp
                )
            }
        }
    }
}

private suspend fun androidx.compose.foundation.pager.PagerState.scrollToPageCompat(
    page: Int,
    animated: Boolean,
    animationSpec: androidx.compose.animation.core.AnimationSpec<Float>
) {
    if (animated) animateScrollToPage(page, animationSpec = animationSpec) else scrollToPage(page)
}

@Composable
private fun LauncherCompositionLocals(
    viewModel: LauncherViewModel,
    content: @Composable () -> Unit
) {
    val animationsEnabled by viewModel.animationsEnabled.collectAsState()
    val marqueeEnabled by viewModel.marqueeEnabled.collectAsState()
    val capsuleAlpha by viewModel.capsuleAlpha.collectAsState()
    val capsuleIsDark by viewModel.capsuleIsDark.collectAsState()
    val popupAlpha by viewModel.popupAlpha.collectAsState()
    val popupTheme by viewModel.popupTheme.collectAsState()
    val hapticFeedbackEnabled by viewModel.hapticFeedbackEnabled.collectAsState()
    val showShadows by viewModel.showShadows.collectAsState()
    val shadowColorOverride by viewModel.shadowColor.collectAsState()
    val iconPackVersion by viewModel.iconPackVersion.collectAsState()

    val currentHaptic = LocalHapticFeedback.current
    val customHaptic = remember(hapticFeedbackEnabled, currentHaptic) {
        object : androidx.compose.ui.hapticfeedback.HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (hapticFeedbackEnabled) {
                    currentHaptic.performHapticFeedback(hapticFeedbackType)
                }
            }
        }
    }
    val shadowSettings = remember(showShadows, shadowColorOverride) {
        dev.msbs.cyclauncher.ui.theme.ShadowSettings(showShadows, shadowColorOverride)
    }

    CompositionLocalProvider(
        LocalHapticFeedback provides customHaptic,
        dev.msbs.cyclauncher.ui.theme.LocalShadowSettings provides shadowSettings,
        dev.msbs.cyclauncher.ui.theme.LocalAnimationsEnabled provides animationsEnabled,
        dev.msbs.cyclauncher.ui.theme.LocalMarqueeEnabled provides marqueeEnabled,
        dev.msbs.cyclauncher.ui.theme.LocalCapsuleAlpha provides capsuleAlpha,
        dev.msbs.cyclauncher.ui.theme.LocalCapsuleIsDark provides capsuleIsDark,
        dev.msbs.cyclauncher.ui.theme.LocalPopupTheme provides popupTheme,
        dev.msbs.cyclauncher.ui.theme.LocalPopupAlpha provides popupAlpha,
        dev.msbs.cyclauncher.ui.theme.LocalIconPackVersion provides iconPackVersion,
        content = content
    )
}

@Composable
private fun StatusBarController(
    viewModel: LauncherViewModel,
    forceDarkBackdrop: Boolean = false,
    onUpdateStatusBar: (Boolean) -> Unit,
    onApplySystemBarStyle: (Boolean) -> Unit
) {
    val hideStatusBar by viewModel.hideStatusBar.collectAsState()
    val isWallpaperDark by viewModel.isWallpaperDark.collectAsState()
    val screenScrimAlpha by viewModel.screenScrimAlpha.collectAsState()
    val screenScrimIsDark by viewModel.screenScrimIsDark.collectAsState()
    val isDarkBackdrop = if (forceDarkBackdrop) {
        true
    } else if (screenScrimAlpha >= 0.45f) {
        screenScrimIsDark
    } else {
        isWallpaperDark
    }
    val currentHideStatusBar by rememberUpdatedState(hideStatusBar)
    val currentOnUpdate by rememberUpdatedState(onUpdateStatusBar)
    val currentOnApplyStyle by rememberUpdatedState(onApplySystemBarStyle)
    LaunchedEffect(hideStatusBar) {
        currentOnUpdate(hideStatusBar)
    }
    LaunchedEffect(isDarkBackdrop) {
        currentOnApplyStyle(isDarkBackdrop)
        if (currentHideStatusBar) {
            currentOnUpdate(true)
        }
    }
}

@Composable
private fun ScreenScrimLayer(viewModel: LauncherViewModel) {
    val screenScrimAlpha by viewModel.screenScrimAlpha.collectAsState()
    val screenScrimIsDark by viewModel.screenScrimIsDark.collectAsState()
    ScreenScrim(alpha = screenScrimAlpha, isDark = screenScrimIsDark) {}
}

@Composable
private fun TutorialResetEffect(
    viewModel: LauncherViewModel,
    horizontalPagerState: androidx.compose.foundation.pager.PagerState,
    verticalPagerState: androidx.compose.foundation.pager.PagerState,
    onHideHighlight: () -> Unit
) {
    val showTutorial by viewModel.showTutorial.collectAsState()
    val currentOnHideHighlight by rememberUpdatedState(onHideHighlight)
    LaunchedEffect(showTutorial) {
        if (showTutorial) {
            horizontalPagerState.scrollToPage(0)
            verticalPagerState.scrollToPage(0)
            currentOnHideHighlight()
        }
    }
}

@Composable
private fun LauncherDialogOverlays(
    viewModel: LauncherViewModel,
    actionMenuState: ActionMenuUiState?,
    showRenameDialogFor: AppInfo?,
    showTagDialogFor: AppInfo?,
    tagToEditForDialog: Tag?,
    onDismissActionMenu: () -> Unit,
    onRequestRename: (AppInfo) -> Unit,
    onRequestTags: (AppInfo) -> Unit,
    onDismissRename: () -> Unit,
    onDismissTagDialog: () -> Unit,
    onDismissTagEdit: () -> Unit,
    onUninstallApp: (AppInfo) -> Unit,
    onOpenAppInfo: (AppInfo) -> Unit,
    onOpenParentApp: (AppInfo) -> Unit,
    onLaunchShortcut: (AppShortcut) -> Unit
) {
    val autoTagsPreview by viewModel.autoTagsPreview.collectAsState()
    val tagsBackupPreview by viewModel.tagsBackupPreview.collectAsState()

    val hasAnyOverlay = actionMenuState != null ||
        showRenameDialogFor != null ||
        showTagDialogFor != null ||
        tagToEditForDialog != null ||
        autoTagsPreview != null ||
        tagsBackupPreview != null

    if (!hasAnyOverlay) return

    ActiveLauncherDialogOverlays(
        viewModel = viewModel,
        actionMenuState = actionMenuState,
        showRenameDialogFor = showRenameDialogFor,
        showTagDialogFor = showTagDialogFor,
        tagToEditForDialog = tagToEditForDialog,
        autoTagsPreview = autoTagsPreview,
        tagsBackupPreview = tagsBackupPreview,
        onDismissActionMenu = onDismissActionMenu,
        onRequestRename = onRequestRename,
        onRequestTags = onRequestTags,
        onDismissRename = onDismissRename,
        onDismissTagDialog = onDismissTagDialog,
        onDismissTagEdit = onDismissTagEdit,
        onUninstallApp = onUninstallApp,
        onOpenAppInfo = onOpenAppInfo,
        onOpenParentApp = onOpenParentApp,
        onLaunchShortcut = onLaunchShortcut
    )
}

/** Drop a secondary-profile overlay as soon as its app or shortcut leaves the visible list. */
@Composable
private fun isOverlayVisible(viewModel: LauncherViewModel, app: AppInfo, dismiss: () -> Unit): Boolean {
    if (app.profileType == ProfileType.PERSONAL) return true
    val visible by viewModel.apps.collectAsState()
    if (visible.any { it.userHandle == app.userHandle && it.componentKey == app.componentKey }) return true
    LaunchedEffect(app) { dismiss() }
    return false
}

@Composable
private fun ActiveLauncherDialogOverlays(
    viewModel: LauncherViewModel,
    actionMenuState: ActionMenuUiState?,
    showRenameDialogFor: AppInfo?,
    showTagDialogFor: AppInfo?,
    tagToEditForDialog: Tag?,
    autoTagsPreview: AutoTagsPreview?,
    tagsBackupPreview: TagsBackupPreview?,
    onDismissActionMenu: () -> Unit,
    onRequestRename: (AppInfo) -> Unit,
    onRequestTags: (AppInfo) -> Unit,
    onDismissRename: () -> Unit,
    onDismissTagDialog: () -> Unit,
    onDismissTagEdit: () -> Unit,
    onUninstallApp: (AppInfo) -> Unit,
    onOpenAppInfo: (AppInfo) -> Unit,
    onOpenParentApp: (AppInfo) -> Unit,
    onLaunchShortcut: (AppShortcut) -> Unit
) {
    val accentColor by viewModel.accentColor.collectAsState()
    val buttonTextColor by viewModel.buttonTextColor.collectAsState()
    val handSide by viewModel.handSide.collectAsState()
    val compactAppMenu by viewModel.compactAppMenu.collectAsState()
    val pinnedShortcutKeys by viewModel.pinnedShortcutKeys.collectAsState()
    val popupTheme = dev.msbs.cyclauncher.ui.theme.LocalPopupTheme.current

    actionMenuState?.let { menuState ->
        val app = menuState.app
        if (!isOverlayVisible(viewModel, app, onDismissActionMenu)) return@let
        val componentKey = app.componentKey
        AppActionMenu(
            app = app,
            isFavorite = viewModel.isFavorite(componentKey),
            offset = menuState.offset,
            onDismiss = onDismissActionMenu,
            onToggleFavorite = { viewModel.toggleFavorite(componentKey) },
            onUninstall = { onUninstallApp(app) },
            onInfo = { onOpenAppInfo(app) },
            onRename = { onRequestRename(app) },
            onTagsClick = { onRequestTags(app) },
            contextualShortcuts = menuState.contextualShortcuts,
            pinnedShortcutKeys = pinnedShortcutKeys,
            onShortcutClick = onLaunchShortcut,
            onTogglePinShortcut = { shortcut -> viewModel.togglePinShortcut(shortcut) },
            onOpenParentApp = { onOpenParentApp(app) },
            onUnpinShortcut = { viewModel.unpinShortcut(componentKey) },
            handSide = handSide,
            accentColor = accentColor,
            popupTheme = popupTheme,
            isCompact = compactAppMenu
        )
    }

    showRenameDialogFor?.let { app ->
        if (!isOverlayVisible(viewModel, app, onDismissRename)) return@let
        RenameDialog(
            initialValue = app.label,
            accentColor = accentColor,
            buttonTextColor = buttonTextColor,
            popupTheme = popupTheme,
            onDismiss = onDismissRename,
            onConfirm = { newName ->
                viewModel.renameApp(app.componentKey, newName)
                onDismissRename()
            }
        )
    }

    showTagDialogFor?.let { app ->
        if (!isOverlayVisible(viewModel, app, onDismissTagDialog)) return@let
        val allTags by viewModel.tags.collectAsState()
        val appTagsMap by viewModel.appTags.collectAsState()
        val key = app.componentKey
        TagSelectionDialog(
            app = app,
            allTags = allTags,
            assignedTagIds = appTagsMap[key]
                ?: (if (app.profileType == dev.msbs.cyclauncher.model.ProfileType.PERSONAL && !app.isPinnedShortcut) appTagsMap[app.packageName] else null)
                ?: emptyList(),
            onToggleTag = { tagId -> viewModel.toggleTagForApp(key, tagId) },
            onCreateTag = { name, color, emoji -> viewModel.createTag(Tag(name = name, color = color, emoji = emoji)) },
            onUpdateTag = { tag -> viewModel.updateTag(tag) },
            onDeleteTag = { tagId -> viewModel.deleteTag(tagId) },
            onDismiss = onDismissTagDialog,
            accentColor = accentColor,
            buttonTextColor = buttonTextColor,
            popupTheme = popupTheme
        )
    }

    tagToEditForDialog?.let { tag ->
        TagEditDialog(
            tag = tag,
            onDismiss = onDismissTagEdit,
            onConfirm = { name, color, emoji ->
                viewModel.updateTag(tag.copy(name = name, color = color, emoji = emoji))
                onDismissTagEdit()
            },
            onDelete = {
                viewModel.deleteTag(tag.id)
                onDismissTagEdit()
            },
            accentColor = accentColor,
            buttonTextColor = buttonTextColor,
            popupTheme = popupTheme
        )
    }

    autoTagsPreview?.let { preview ->
        AutoTagsConfirmDialog(
            preview = preview,
            accentColor = accentColor,
            buttonTextColor = buttonTextColor,
            popupTheme = popupTheme,
            onConfirm = { viewModel.applyAutoTags(preview) },
            onDismiss = { if (viewModel.autoTagsPreview.value === preview) viewModel.dismissImportPreviews() }
        )
    }

    tagsBackupPreview?.let { preview ->
        val restoring by viewModel.restoringBackup.collectAsState()
        TagsBackupConfirmDialog(
            restoring = restoring,
            preview = preview,
            accentColor = accentColor,
            buttonTextColor = buttonTextColor,
            popupTheme = popupTheme,
            onConfirm = { viewModel.applyTagsBackup(preview) },
            onDismiss = { if (viewModel.tagsBackupPreview.value === preview) viewModel.dismissImportPreviews() }
        )
    }
}
