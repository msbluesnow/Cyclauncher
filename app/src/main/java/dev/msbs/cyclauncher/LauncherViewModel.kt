package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.data.AppActionsManager
import dev.msbs.cyclauncher.data.AppColorManager
import dev.msbs.cyclauncher.model.AppColorBucket
import dev.msbs.cyclauncher.utils.getSafeStorageContext
import dev.msbs.cyclauncher.utils.isUserUnlockedSafe
import dev.msbs.cyclauncher.data.AutoTagsPreview
import dev.msbs.cyclauncher.data.TagsBackupPreview
import dev.msbs.cyclauncher.model.AppInfo
import dev.msbs.cyclauncher.model.ProfileType
import dev.msbs.cyclauncher.model.FavoriteItem
import dev.msbs.cyclauncher.model.HighlightSection
import dev.msbs.cyclauncher.model.Tag
import dev.msbs.cyclauncher.icons.IconPackInfo
import dev.msbs.cyclauncher.icons.IconPackManager
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.PopupTheme
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor

import android.app.Application
import android.app.WallpaperColors
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.SharedPreferences
import android.content.pm.LauncherApps
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

/** Preference key for hand side preference */
const val PREF_HAND_SIDE = "pref_hand_side"

/** Configuration for an embedded widget on HighlightScreen */
data class HighlightWidgetConfig(
    val id: Int,
    val heightDp: Int = 160,
    val widthFraction: Float = 1.0f
)

/** Configuration for dual-widget compartment on SearchScreen */
data class SearchWidgetsConfig(
    val leftWidgetId: Int? = null,
    val rightWidgetId: Int? = null,
    val splitRatio: Float = 0.5f
)

/**
 * Size and position of the side search widget within its area.
 * [heightDp] null means fill the available height; offsets are fractions (0..1) of the free space.
 */
data class SideSearchWidgetLayout(
    val heightDp: Int? = null,
    val widthFraction: Float = 1.0f,
    val offsetX: Float = 0.5f,
    val offsetY: Float = 0.5f
)

/**
 * Configuration for dual widget slots (top and bottom) in side areas.
 * When only one widget is configured, it occupies the entire height.
 * When both are configured, they share the height according to [splitRatio].
 */
data class SideDualWidgetConfig(
    val topWidgetId: Int? = null,
    val bottomWidgetId: Int? = null,
    val splitRatio: Float = 0.5f,
    val layout: SideSearchWidgetLayout = SideSearchWidgetLayout()
)

/**
 * Represents the user's preferred hand orientation for the launcher UI layout.
 */
enum class HandSide { LEFT, RIGHT }

/**
 * Represents the application search layout/method preference.
 */
enum class SearchMethod { WHEEL, SIDE_ALPHABET, TEXT }

/**
 * Content to display above the alphabet grid in the side search layout.
 */
enum class SideAlphabetSlotMode { HISTORY, WIDGET, DISABLED }

/**
 * Main ViewModel for the launcher, exposing state, settings, search, and app actions.
 */
class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val safeContext = application.getSafeStorageContext()
    private val prefs: SharedPreferences by lazy {
        safeContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
    }
    private val prefsExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "LauncherPrefsThread").apply { isDaemon = true }
    }
    @Volatile
    private var isCleared = false

    private fun editPrefs(action: SharedPreferences.Editor.() -> Unit) {
        if (isCleared || prefsExecutor.isShutdown) return
        try {
            prefsExecutor.execute {
                try {
                    val editor = prefs.edit()
                    editor.action()
                    editor.apply()
                } catch (_: Exception) {}
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // ViewModel already cleared
        }
    }

    /**
     * Flushes all queued preferences and storage writes synchronously to disk before process exit/relaunch.
     */
    fun flushPendingPersistence() {
        if (!isCleared && !prefsExecutor.isShutdown) {
            try {
                val future = prefsExecutor.submit {
                    try { prefs.edit().commit() } catch (_: Exception) {}
                }
                future.get(2L, java.util.concurrent.TimeUnit.SECONDS)
            } catch (_: Exception) {
                try { prefs.edit().commit() } catch (_: Exception) {}
            }
        } else {
            try { prefs.edit().commit() } catch (_: Exception) {}
        }
        actionsManager.flushPendingWrites()
        appColorManager.flushPendingWrites()
    }

    private val actionsManager = AppActionsManager(safeContext)
    private val appColorManager = AppColorManager(safeContext)

    val appColors: StateFlow<Map<String, AppColorBucket>> = appColorManager.appColors

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    
    private val _selectedLetter = MutableStateFlow<Char?>(null)
    val selectedLetter: StateFlow<Char?> = _selectedLetter

    private val _selectedColor = MutableStateFlow<AppColorBucket?>(null)
    val selectedColor: StateFlow<AppColorBucket?> = _selectedColor

    private val _searchListAlignment = MutableStateFlow(TextAlign.Start)
    val searchListAlignment: StateFlow<TextAlign> = _searchListAlignment

    private val _handSide = MutableStateFlow(HandSide.LEFT)
    val handSide: StateFlow<HandSide> = _handSide

    private val _accentColor = MutableStateFlow(AccentColor.SKY)
    val accentColor: StateFlow<AccentColor> = _accentColor

    private val _primaryTextColor = MutableStateFlow(PrimaryTextColor.WHITE)
    val primaryTextColor: StateFlow<PrimaryTextColor> = _primaryTextColor

    private val _buttonTextColor = MutableStateFlow(PrimaryTextColor.BLACK)
    val buttonTextColor: StateFlow<PrimaryTextColor> = _buttonTextColor

    private val _popupTheme = MutableStateFlow(PopupTheme.DARK)
    val popupTheme: StateFlow<PopupTheme> = _popupTheme

    private val _showShadows = MutableStateFlow(true)
    val showShadows: StateFlow<Boolean> = _showShadows

    private val _shadowColor = MutableStateFlow(PrimaryTextColor.BLACK)
    val shadowColor: StateFlow<PrimaryTextColor> = _shadowColor

    private val _hideStatusBar = MutableStateFlow(false)
    val hideStatusBar: StateFlow<Boolean> = _hideStatusBar

    private val _showSearchWidgets = MutableStateFlow(true)
    val showSearchWidgets: StateFlow<Boolean> = _showSearchWidgets

    private val _showSearchHistory = MutableStateFlow(true)
    val showSearchHistory: StateFlow<Boolean> = _showSearchHistory

    private val _sideAlphabetSlotMode = MutableStateFlow(SideAlphabetSlotMode.HISTORY)
    val sideAlphabetSlotMode: StateFlow<SideAlphabetSlotMode> = _sideAlphabetSlotMode.asStateFlow()

    private val _sideAlphabetWidgetsConfig = MutableStateFlow(SideDualWidgetConfig())
    val sideAlphabetWidgetsConfig: StateFlow<SideDualWidgetConfig> = _sideAlphabetWidgetsConfig.asStateFlow()

    private val _sideAlphabetWidgetId = MutableStateFlow<Int?>(null)
    val sideAlphabetWidgetId: StateFlow<Int?> = _sideAlphabetWidgetId.asStateFlow()

    private val _animationsEnabled = MutableStateFlow(true)
    val animationsEnabled: StateFlow<Boolean> = _animationsEnabled

    private val _screenScrimAlpha = MutableStateFlow(0f)
    val screenScrimAlpha: StateFlow<Float> = _screenScrimAlpha

    private val _screenScrimIsDark = MutableStateFlow(true)
    val screenScrimIsDark: StateFlow<Boolean> = _screenScrimIsDark

    private val _capsuleAlpha = MutableStateFlow(0f)
    val capsuleAlpha: StateFlow<Float> = _capsuleAlpha

    private val _capsuleIsDark = MutableStateFlow(true)
    val capsuleIsDark: StateFlow<Boolean> = _capsuleIsDark

    private val _popupAlpha = MutableStateFlow(0.81f)
    val popupAlpha: StateFlow<Float> = _popupAlpha

    private val _marqueeEnabled = MutableStateFlow(true)
    val marqueeEnabled: StateFlow<Boolean> = _marqueeEnabled

    private val _hapticFeedbackEnabled = MutableStateFlow(true)
    val hapticFeedbackEnabled: StateFlow<Boolean> = _hapticFeedbackEnabled

    private val _monochromeHistory = MutableStateFlow(false)
    val monochromeHistory: StateFlow<Boolean> = _monochromeHistory

    private val _monochromeTags = MutableStateFlow(false)
    val monochromeTags: StateFlow<Boolean> = _monochromeTags

    private val _showTagsArea = MutableStateFlow(true)
    val showTagsArea: StateFlow<Boolean> = _showTagsArea

    private val _showHistoryArea = MutableStateFlow(true)
    val showHistoryArea: StateFlow<Boolean> = _showHistoryArea

    private val _showKeepAndroidOpenDays = MutableStateFlow(true)
    val showKeepAndroidOpenDays: StateFlow<Boolean> = _showKeepAndroidOpenDays

    private val _isWallpaperDark = MutableStateFlow(
        (safeContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    )
    val isWallpaperDark: StateFlow<Boolean> = _isWallpaperDark

    private val _searchMethod = MutableStateFlow(SearchMethod.SIDE_ALPHABET)
    val searchMethod: StateFlow<SearchMethod> = _searchMethod

    private var lastAlphabetSearchMethod: SearchMethod = SearchMethod.SIDE_ALPHABET

    private val _sideAlphabetButtonYRatio = MutableStateFlow(0.23f)
    val sideAlphabetButtonYRatio: StateFlow<Float> = _sideAlphabetButtonYRatio

    private val _isTempTextSearch = MutableStateFlow(false)
    val isTempTextSearch: StateFlow<Boolean> = _isTempTextSearch

    private val _isTextSearchMode = MutableStateFlow(false)
    val isTextSearchMode: StateFlow<Boolean> = _isTextSearchMode

    private val _searchText = MutableStateFlow("")
    val searchText: StateFlow<String> = _searchText

    val tags: StateFlow<List<Tag>> = actionsManager.tags
    val appTags: StateFlow<Map<String, List<String>>> = actionsManager.appTags
    val tagAppOrders: StateFlow<Map<String, List<String>>> = actionsManager.tagAppOrders

    private val _autoTagsPreview = MutableStateFlow<AutoTagsPreview?>(null)
    val autoTagsPreview: StateFlow<AutoTagsPreview?> = _autoTagsPreview

    private val _selectedIconPack = MutableStateFlow<String?>(null)
    val selectedIconPack: StateFlow<String?> = _selectedIconPack

    private val _systemIconPackPackage = MutableStateFlow<String?>(null)
    val systemIconPackPackage: StateFlow<String?> = _systemIconPackPackage

    private val _installedIconPacks = MutableStateFlow<List<IconPackInfo>>(emptyList())
    val installedIconPacks: StateFlow<List<IconPackInfo>> = _installedIconPacks

    private val _iconPackVersion = MutableStateFlow(0L)
    val iconPackVersion: StateFlow<Long> = _iconPackVersion

    private val _isPrivateSpaceLocked = MutableStateFlow(true)
    val isPrivateSpaceLocked: StateFlow<Boolean> = _isPrivateSpaceLocked

    private val _privateSpaceUser = MutableStateFlow<UserHandle?>(null)
    val privateSpaceUser: StateFlow<UserHandle?> = _privateSpaceUser

    private var iconPackLoadJob: Job? = null
    private val wallpaperRefreshLock = Any()
    private var wallpaperRefreshJob: Job? = null
    private var wallpaperRefreshRetryingJob: Job? = null
    @Volatile
    private var hasResolvedWallpaperColors: Boolean = false
    private var prewarmJob: Job? = null
    private var privateLoadJob: Job? = null
    private val workLoadJobs = mutableMapOf<UserHandle, Job>()
    private val profileJobsLock = Any()

    @Volatile
    private var widgetHostDeleter: ((Int) -> Unit)? = null
    private val widgetProviderMap = java.util.concurrent.ConcurrentHashMap<Int, Pair<String, UserHandle>>()

    @Volatile
    private var lastLoadedLocale: String? = null

    fun setWidgetHostDeleter(deleter: ((Int) -> Unit)?) {
        widgetHostDeleter = deleter
    }

    fun trackWidgetProvider(widgetId: Int, info: AppWidgetProviderInfo?) {
        if (info == null) return
        val pkg = info.provider?.packageName ?: return
        val profile = try { info.profile } catch (_: Throwable) { null } ?: Process.myUserHandle()
        widgetProviderMap[widgetId] = pkg to profile
    }

    fun onLocaleChangedIfNeeded(config: Configuration) {
        val currentLocale = try {
            config.locales.toLanguageTags()
        } catch (_: Throwable) {
            Locale.getDefault().toLanguageTag()
        }
        if (lastLoadedLocale != null && lastLoadedLocale != currentLocale) {
            lastLoadedLocale = currentLocale
            invalidateWidgetGroupsCache()
            refreshApps(force = true)
        }
    }

    private val unlockLock = Any()
    private val startedWhileLocked = !application.isUserUnlockedSafe()
    private var userUnlockedHandled = false

    fun onUserUnlockedIfNeeded(application: Application = getApplication()) {
        if (startedWhileLocked && !userUnlockedHandled && application.isUserUnlockedSafe()) {
            onUserUnlocked(application)
        }
    }

    private fun computeIconPackColorVersion(packageName: String?): Long {
        val effectivePkg = packageName?.takeIf { it.isNotBlank() }
            ?: IconPackManager.activePackageName
            ?: return 0L
        val updateTime = try {
            safeContext.packageManager.getPackageInfoCompat(effectivePkg)?.lastUpdateTime ?: 0L
        } catch (_: Throwable) {
            0L
        }
        var hash = 1125899906842597L
        for (ch in effectivePkg) {
            hash = 31L * hash + ch.code
        }
        hash = 31L * hash + updateTime
        return if (hash == -1L || hash == 0L) 1L else hash
    }

    /**
     * Atomically handles Direct Boot unlock (ACTION_USER_UNLOCKED):
     * retries CE->DE migration, reloads persisted user data/colors/settings,
     * reloads the active icon pack with full package visibility, clears Coil cache,
     * and forces a full app list refresh.
     */
    fun onUserUnlocked(application: Application = getApplication()) {
        if (!application.isUserUnlockedSafe()) return
        synchronized(unlockLock) {
            if (userUnlockedHandled) return
            userUnlockedHandled = true
        }
        iconPackLoadJob?.cancel()
        iconPackLoadJob = viewModelScope.launch(Dispatchers.IO) {
            application.getSafeStorageContext()
            actionsManager.reloadFromPrefs()
            appColorManager.reloadFromPrefs()
            withContext(Dispatchers.Main) {
                reloadSettingsInternal(reloadIconPack = false)
                refreshDynamicWallpaperColor(application, allowRetry = true)
            }
            val savedIconPack = prefs.safeGetString("icon_pack_package", null)?.takeIf { it.isNotBlank() }
            _selectedIconPack.value = savedIconPack
            _systemIconPackPackage.value = IconPackManager.getSystemIconPackPackage(safeContext)
            _installedIconPacks.value = IconPackManager.getInstalledIconPacks(safeContext)
            IconPackManager.loadIconPack(safeContext, savedIconPack, forceReload = true)
            try {
                val imageLoader = coil3.SingletonImageLoader.get(application)
                imageLoader.memoryCache?.clear()
            } catch (_: Exception) {}
            _iconPackVersion.value = _iconPackVersion.value + 1L
            refreshApps(force = true)
        }
    }

    fun lockPrivateSpace() {
        val user = _privateSpaceUser.value ?: return
        val userManager = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val requested = userManager?.requestQuietModeEnabled(true, user) ?: false
                if (requested) {
                    onProfileAvailabilityChanged(user, isAvailable = false, forceState = true)
                }
            }
        } catch (_: Throwable) {}
    }

    fun unlockPrivateSpace() {
        val user = _privateSpaceUser.value ?: return
        val userManager = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val immediate = userManager?.requestQuietModeEnabled(false, user) ?: false
                if (immediate) {
                    onProfileAvailabilityChanged(user, isAvailable = true)
                }
            }
        } catch (_: Throwable) {}
    }

    fun onProfileAvailabilityChanged(user: UserHandle, isAvailable: Boolean, forceState: Boolean = false) {
        val profileType = ProfileType.fromUserHandle(safeContext, user)
        val userManager = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
        val effectiveAvailable = if (forceState) {
            isAvailable
        } else if (userManager != null) {
            try {
                !userManager.isQuietModeEnabled(user)
            } catch (_: Throwable) {
                isAvailable
            }
        } else {
            isAvailable
        }

        if (profileType == ProfileType.PRIVATE) {
            _privateSpaceUser.value = user
            _isPrivateSpaceLocked.value = !effectiveAvailable
            if (!effectiveAvailable) {
                prewarmJob?.cancel()
                synchronized(profileJobsLock) {
                    privateLoadJob?.cancel()
                    privateLoadJob = null
                }
                synchronized(cacheLock) {
                    privateAppsCache = emptyList()
                }
                updateCombinedApps()
                invalidateWidgetGroupsCache()
                try {
                    val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                    val serial = try { userManager?.getSerialNumberForUser(user) ?: -1L } catch (_: Exception) { -1L }
                    val suffixes = mutableListOf(user.hashCode().toString())
                    if (serial >= 0L) {
                        suffixes.add(serial.toString())
                    }
                    dev.msbs.cyclauncher.coil.AppIconFetcher.evictProfileIcons(imageLoader, suffixes)
                } catch (_: Exception) {}
            } else {
                synchronized(profileJobsLock) {
                    privateLoadJob?.cancel()
                    privateLoadJob = viewModelScope.launch(Dispatchers.IO) {
                        val loaded = loadAppsForProfile(user, ProfileType.PRIVATE)
                        if (!isActive || _isPrivateSpaceLocked.value) return@launch
                        synchronized(cacheLock) {
                            privateAppsCache = loaded
                        }
                        updateCombinedApps()
                        invalidateWidgetGroupsCache()
                        val keysToPrewarm = loaded.map { it.componentKey }
                        prewarmIcons(keysToPrewarm)
                        appColorManager.indexApps(
                            scope = viewModelScope,
                            apps = loaded,
                            iconPackVersion = computeIconPackColorVersion(_selectedIconPack.value),
                            pruneMissing = false
                        )
                    }
                }
            }
        } else if (profileType == ProfileType.WORK) {
            if (!effectiveAvailable) {
                synchronized(profileJobsLock) {
                    workLoadJobs.remove(user)?.cancel()
                }
                synchronized(cacheLock) {
                    workAppsCache.remove(user)
                }
                updateCombinedApps()
                invalidateWidgetGroupsCache()
            } else {
                synchronized(profileJobsLock) {
                    workLoadJobs[user]?.cancel()
                    workLoadJobs[user] = viewModelScope.launch(Dispatchers.IO) {
                        val loaded = loadAppsForProfile(user, ProfileType.WORK)
                        if (!isActive) return@launch
                        val stillQuiet = try { userManager?.isQuietModeEnabled(user) == true } catch (_: Throwable) { false }
                        if (stillQuiet) return@launch
                        synchronized(cacheLock) {
                            workAppsCache[user] = loaded
                        }
                        updateCombinedApps()
                        invalidateWidgetGroupsCache()
                        appColorManager.indexApps(
                            scope = viewModelScope,
                            apps = loaded,
                            iconPackVersion = computeIconPackColorVersion(_selectedIconPack.value),
                            pruneMissing = false
                        )
                    }
                }
            }
        }
    }

    fun checkProfileStateAsync(onStateChanged: (() -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val userManager = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager ?: return@launch
                val privateUser = _privateSpaceUser.value
                if (privateUser != null) {
                    val isQuiet = userManager.isQuietModeEnabled(privateUser)
                    if (isQuiet != _isPrivateSpaceLocked.value) {
                        onProfileAvailabilityChanged(privateUser, isAvailable = !isQuiet)
                        onStateChanged?.invoke()
                    }
                } else if (Build.VERSION.SDK_INT >= 35) {
                    val profiles = userManager.userProfiles
                    val privateHandle = profiles.firstOrNull { ProfileType.fromUserHandle(safeContext, it) == ProfileType.PRIVATE }
                    if (privateHandle != null) {
                        val isQuiet = userManager.isQuietModeEnabled(privateHandle)
                        onProfileAvailabilityChanged(privateHandle, isAvailable = !isQuiet)
                        onStateChanged?.invoke()
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    fun installAppInPrivateSpace(packageName: String? = null) {
        val user = _privateSpaceUser.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val launcherApps = safeContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return@launch
            val pm = safeContext.packageManager

            try {
                val privateApps = launcherApps.getActivityList(null, user)
                val privateMarketApp = privateApps.firstOrNull { info ->
                    val pkg = info.componentName.packageName.lowercase(Locale.ROOT)
                    pkg.contains("vending") || pkg.contains("fdroid") || pkg.contains("aurora") ||
                        pkg.contains("store") || pkg.contains("market") || pkg.contains("appgallery")
                }

                if (!packageName.isNullOrBlank()) {
                    var launchedDetail = false
                    if (Build.VERSION.SDK_INT >= 35) {
                        try {
                            val marketSender = launcherApps.getAppMarketActivityIntent(packageName, user)
                            if (marketSender != null) {
                                marketSender.sendIntent(safeContext, 0, null, null, null)
                                launchedDetail = true
                            }
                        } catch (_: Throwable) {}
                    }
                    if (!launchedDetail) {
                        if (privateMarketApp != null) {
                            launcherApps.startMainActivity(privateMarketApp.componentName, user, null, null)
                        } else {
                            launcherApps.startMainActivity(
                                ComponentName("com.android.vending", "com.google.android.finsky.main.MainActivity"),
                                user,
                                null,
                                null
                            )
                        }
                    }
                } else if (privateMarketApp != null) {
                    launcherApps.startMainActivity(privateMarketApp.componentName, user, null, null)
                } else {
                    var launched = false
                    if (Build.VERSION.SDK_INT >= 35) {
                        try {
                            val marketSender = launcherApps.getAppMarketActivityIntent(null, user)
                            if (marketSender != null) {
                                marketSender.sendIntent(safeContext, 0, null, null, null)
                                launched = true
                            }
                        } catch (_: Throwable) {}
                    }
                    if (!launched) {
                        val marketIntent = Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_APP_MARKET)
                        }
                        val resolvedList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            pm.queryIntentActivities(marketIntent, PackageManager.ResolveInfoFlags.of(0L))
                        } else {
                            @Suppress("DEPRECATION")
                            pm.queryIntentActivities(marketIntent, 0)
                        }
                        for (res in resolvedList) {
                            val comp = ComponentName(res.activityInfo.packageName, res.activityInfo.name)
                            try {
                                launcherApps.startMainActivity(comp, user, null, null)
                                launched = true
                                break
                            } catch (_: Exception) {}
                        }
                    }
                    if (!launched) {
                        val settingsIntent = Intent(android.provider.Settings.ACTION_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        safeContext.startActivity(settingsIntent)
                        showToastRes(R.string.toast_private_space_no_store)
                    }
                }
            } catch (e: Exception) {
                showToastRes(R.string.toast_private_space_store_failed, e.message ?: "")
            }
        }
    }

    private val _resetRequest = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val resetRequest = _resetRequest.asSharedFlow()

    private val _historyScrollToBottomTrigger = MutableStateFlow(0L)
    val historyScrollToBottomTrigger: StateFlow<Long> = _historyScrollToBottomTrigger

    fun requestReset() {
        _autoTagsPreview.value = null
        _tagsBackupPreview.value = null
        if (_isTempTextSearch.value) {
            _isTempTextSearch.value = false
            _isTextSearchMode.value = (_searchMethod.value == SearchMethod.TEXT)
        }
        _searchText.value = ""
        _historyScrollToBottomTrigger.value = System.currentTimeMillis()
        _resetRequest.tryEmit(Unit)
    }

    fun requestHistoryScrollToBottom() {
        _historyScrollToBottomTrigger.value = System.currentTimeMillis()
    }

    val apps: StateFlow<List<AppInfo>> = combine(_apps, actionsManager.customLabels, actionsManager.customCharMappings) { all, customLabels, customMappings ->
        val mapped = all.map { app ->
            val customLabel = customLabels[app.componentKey]
            if (customLabel == null) {
                val searchChar = mapToSearchChar(app.firstSymbol, customMappings)
                if (app.searchChar != searchChar) {
                    app.copy(searchChar = searchChar)
                } else {
                    app
                }
            } else {
                val symbol = extractFirstSymbol(customLabel)
                val searchChar = mapToSearchChar(symbol, customMappings)
                if (app.label != customLabel || app.searchChar != searchChar) {
                    app.copy(label = customLabel, searchChar = searchChar, firstSymbol = symbol)
                } else {
                    app
                }
            }
        }
        if (customLabels.isNotEmpty()) mapped.sortedBy { it.normalizedLabel } else mapped
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val privateSpaceApps: StateFlow<List<AppInfo>> = apps.map { list ->
        list.filter { it.profileType == ProfileType.PRIVATE }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val workProfileApps: StateFlow<List<AppInfo>> = apps.map { list ->
        list.filter { it.profileType == ProfileType.WORK }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val personalApps: Flow<List<AppInfo>> = apps.map { list ->
        list.filter { it.profileType == ProfileType.PERSONAL }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    private val alphabetBuckets: StateFlow<Map<Char, List<AppInfo>>> = apps.map { all ->
        all.groupBy { it.searchChar }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    private val colorBuckets: StateFlow<Map<AppColorBucket, List<AppInfo>>> = combine(apps, appColors) { allApps, colorsMap ->
        allApps.groupBy { colorsMap[it.componentKey] ?: AppColorBucket.MONOCHROME }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    val filteredApps: StateFlow<List<AppInfo>> = combine(
        alphabetBuckets,
        colorBuckets,
        _selectedLetter,
        _selectedColor
    ) { alphaBuckets, cBuckets, letter, color ->
        when {
            letter != null -> alphaBuckets[letter] ?: emptyList()
            color != null -> cBuckets[color] ?: emptyList()
            else -> emptyList()
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val favorites: StateFlow<List<String>> = actionsManager.favorites

    val historyApps: StateFlow<List<AppInfo>> = combine(apps, actionsManager.history) { all, ids ->
        val appMap = all.associateBy { it.componentKey }
        ids.mapNotNull { id -> appMap[id] }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val searchHistoryApps: StateFlow<List<AppInfo>> = combine(apps, actionsManager.searchHistory, actionsManager.recentlyUpdated) { all, ids, updated ->
        val appMap = all.associateBy { it.componentKey }
        ids.filter { id -> !updated.contains(id) && !updated.contains(id.substringBefore('/')) }
            .mapNotNull { id -> appMap[id] }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val recentlyUpdatedApps: StateFlow<Set<String>> = actionsManager.recentlyUpdated

    val todayActivity: StateFlow<Pair<List<AppInfo>, List<AppInfo>>> = combine(personalApps, actionsManager.recentlyUpdated) { personalList, recentlyUpdatedKeys ->
        val recentThreshold = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        val installs = mutableListOf<AppInfo>()
        val updates = mutableListOf<AppInfo>()

        for (app in personalList) {
            val firstInstall = app.firstInstallTime
            val lastUpdate = app.lastUpdateTime
            if (firstInstall == 0L && lastUpdate == 0L) continue

            val isMarkedRecentlyUpdated = recentlyUpdatedKeys.contains(app.componentKey) ||
                    recentlyUpdatedKeys.contains(app.packageName)

            // Fresh install: installed within last 24h or marked as unlaunched fresh install
            val isNewInstall = (firstInstall >= recentThreshold && lastUpdate - firstInstall < 60000L) ||
                    (isMarkedRecentlyUpdated && lastUpdate - firstInstall < 60000L)

            // Updated: lastUpdate is within 24h (or marked in recentlyUpdated), and distinctly after firstInstall
            val isRecentUpdate = (lastUpdate > firstInstall + 60000L) &&
                    (lastUpdate >= recentThreshold || isMarkedRecentlyUpdated)

            if (isNewInstall) {
                installs.add(app)
            } else if (isRecentUpdate) {
                updates.add(app)
            }
        }

        val sortedInstalls = installs.sortedByDescending { it.lastUpdateTime }
        val sortedUpdates = updates.sortedByDescending { it.lastUpdateTime }

        Pair(sortedInstalls, sortedUpdates)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Pair(emptyList(), emptyList()))

    val untaggedApps: StateFlow<List<AppInfo>> = combine(apps, tags, appTags) { allApps, allTags, allAppTags ->
        val validTagIds = allTags.map { it.id }.toSet()
        allApps.filter { app ->
            val tagIds = allAppTags[app.componentKey]
                ?: (if (app.profileType == ProfileType.PERSONAL) allAppTags[app.packageName] else null)
                ?: emptyList()
            tagIds.none { it in validTagIds }
        }.sortedBy { it.normalizedLabel }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _highlightWidgets = MutableStateFlow<List<HighlightWidgetConfig>>(emptyList())
    val highlightWidgets: StateFlow<List<HighlightWidgetConfig>> = _highlightWidgets

    private fun loadHighlightWidgets(): List<HighlightWidgetConfig> {
        val jsonStr = prefs.getString("highlight_widgets_v2", null)
            ?: prefs.getString("highlight_widgets", "[]") ?: "[]"
        return try {
            val jsonArray = JSONArray(jsonStr)
            val list = mutableListOf<HighlightWidgetConfig>()
            for (i in 0 until jsonArray.length()) {
                val item = jsonArray.get(i)
                if (item is JSONObject) {
                    val id = item.getInt("id")
                    val height = item.optInt("heightDp", 160)
                    val width = item.optDouble("widthFraction", 1.0).toFloat()
                    list.add(HighlightWidgetConfig(id, height, width))
                } else if (item is Number) {
                    list.add(HighlightWidgetConfig(item.toInt(), 160, 1.0f))
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveHighlightWidgets(configs: List<HighlightWidgetConfig>) {
        val jsonArray = JSONArray()
        configs.forEach { config ->
            val obj = JSONObject().apply {
                put("id", config.id)
                put("heightDp", config.heightDp)
                put("widthFraction", config.widthFraction.toDouble())
            }
            jsonArray.put(obj)
        }
        editPrefs {
            putString("highlight_widgets_v2", jsonArray.toString())
        }
    }

    fun addHighlightWidget(widgetId: Int, initialHeightDp: Int = 160, initialWidthFraction: Float = 1.0f) {
        val current = _highlightWidgets.value.toMutableList()
        if (current.none { it.id == widgetId }) {
            current.add(HighlightWidgetConfig(widgetId, initialHeightDp, initialWidthFraction))
            _highlightWidgets.value = current
            saveHighlightWidgets(current)
        }
    }

    fun updateHighlightWidgetSize(widgetId: Int, heightDp: Int, widthFraction: Float) {
        val current = _highlightWidgets.value.toMutableList()
        val index = current.indexOfFirst { it.id == widgetId }
        if (index != -1) {
            current[index] = current[index].copy(heightDp = heightDp, widthFraction = widthFraction)
            _highlightWidgets.value = current
            saveHighlightWidgets(current)
        }
    }

    fun removeHighlightWidget(widgetId: Int) {
        val current = _highlightWidgets.value.toMutableList()
        if (current.removeAll { it.id == widgetId }) {
            _highlightWidgets.value = current
            saveHighlightWidgets(current)
        }
    }

    fun moveHighlightWidgetUp(widgetId: Int) = moveHighlightWidget(widgetId, -1)

    fun moveHighlightWidgetDown(widgetId: Int) = moveHighlightWidget(widgetId, 1)

    private fun moveHighlightWidget(widgetId: Int, offset: Int) {
        val current = _highlightWidgets.value.toMutableList()
        val index = current.indexOfFirst { it.id == widgetId }
        val targetIndex = index + offset
        if (index != -1 && targetIndex in current.indices) {
            java.util.Collections.swap(current, index, targetIndex)
            _highlightWidgets.value = current
            saveHighlightWidgets(current)
        }
    }

    private val _highlightSectionOrder = MutableStateFlow<List<HighlightSection>>(HighlightSection.values().toList())
    val highlightSectionOrder: StateFlow<List<HighlightSection>> = _highlightSectionOrder.asStateFlow()

    private fun loadHighlightSectionOrder(): List<HighlightSection> {
        val saved = prefs.getString("highlight_section_order", null)
        val defaultList = HighlightSection.values().toList()
        if (!saved.isNullOrBlank()) {
            val savedList = saved.split(",")
                .mapNotNull { name ->
                    try { HighlightSection.valueOf(name.trim()) } catch (_: Exception) { null }
                }
            val missing = defaultList.filter { it !in savedList }
            return savedList + missing
        }
        return defaultList
    }

    fun setHighlightSectionVisibleOrder(
        section: HighlightSection,
        targetVisibleIndex: Int,
        currentVisibleSections: List<HighlightSection>
    ) {
        val visibleList = currentVisibleSections.toMutableList()
        val curIndex = visibleList.indexOf(section)
        if (curIndex == -1) return
        val clampedIndex = targetVisibleIndex.coerceIn(0, visibleList.size - 1)
        if (curIndex == clampedIndex) return
        visibleList.removeAt(curIndex)
        visibleList.add(clampedIndex, section)

        val fullOrder = _highlightSectionOrder.value.toMutableList()
        val nonVisible = fullOrder.filter { it !in visibleList }
        val newFullOrder = visibleList + nonVisible

        _highlightSectionOrder.value = newFullOrder
        editPrefs {
            putString("highlight_section_order", newFullOrder.joinToString(",") { it.name })
        }
    }

    private val _searchWidgetsConfig = MutableStateFlow<SearchWidgetsConfig>(SearchWidgetsConfig())
    val searchWidgetsConfig: StateFlow<SearchWidgetsConfig> = _searchWidgetsConfig.asStateFlow()

    private fun loadSearchWidgetsConfig(): SearchWidgetsConfig = SearchWidgetsConfig(
        leftWidgetId = prefs.getNullableInt("search_widget_left_id"),
        rightWidgetId = prefs.getNullableInt("search_widget_right_id"),
        splitRatio = prefs.safeGetFloat("search_widget_split_ratio", 0.5f).coerceIn(0.15f, 0.85f)
    )

    private fun saveSearchWidgetsConfig(config: SearchWidgetsConfig) {
        editPrefs {
            putNullableInt("search_widget_left_id", config.leftWidgetId)
            putNullableInt("search_widget_right_id", config.rightWidgetId)
            putFloat("search_widget_split_ratio", config.splitRatio)
        }
    }

    fun setSearchWidget(isLeft: Boolean, widgetId: Int?) {
        val current = _searchWidgetsConfig.value
        val updated = if (isLeft) current.copy(leftWidgetId = widgetId) else current.copy(rightWidgetId = widgetId)
        _searchWidgetsConfig.value = updated
        saveSearchWidgetsConfig(updated)
    }

    fun updateSearchWidgetSplitRatio(ratio: Float) {
        val clamped = ratio.coerceIn(0.15f, 0.85f)
        val current = _searchWidgetsConfig.value
        if (current.splitRatio != clamped) {
            val updated = current.copy(splitRatio = clamped)
            _searchWidgetsConfig.value = updated
            saveSearchWidgetsConfig(updated)
        }
    }

    fun removeSearchWidget(isLeft: Boolean) {
        setSearchWidget(isLeft, null)
    }

    private val _sideSearchWidgetsConfig = MutableStateFlow(SideDualWidgetConfig())
    val sideSearchWidgetsConfig: StateFlow<SideDualWidgetConfig> = _sideSearchWidgetsConfig.asStateFlow()

    private val _sideSearchWidgetId = MutableStateFlow<Int?>(null)
    val sideSearchWidgetId: StateFlow<Int?> = _sideSearchWidgetId.asStateFlow()

    private val _sideSearchWidgetLayout = MutableStateFlow(SideSearchWidgetLayout())
    val sideSearchWidgetLayout: StateFlow<SideSearchWidgetLayout> = _sideSearchWidgetLayout.asStateFlow()

    private fun loadSideDualWidgetConfig(prefix: String, legacyIdKey: String): SideDualWidgetConfig {
        val topId = prefs.getNullableInt("${prefix}_top_id") ?: prefs.getNullableInt(legacyIdKey)
        val bottomId = prefs.getNullableInt("${prefix}_bottom_id")
        val splitRatio = prefs.safeGetFloat("${prefix}_split_ratio", 0.5f).coerceIn(0.15f, 0.85f)
        val layout = SideSearchWidgetLayout(
            heightDp = prefs.getNullableInt("${prefix}_height"),
            widthFraction = prefs.safeGetFloat("${prefix}_width_fraction", 1.0f).coerceIn(0.25f, 1.0f),
            offsetX = prefs.safeGetFloat("${prefix}_offset_x", 0.5f).coerceIn(0f, 1f),
            offsetY = prefs.safeGetFloat("${prefix}_offset_y", 0.5f).coerceIn(0f, 1f)
        )
        return SideDualWidgetConfig(
            topWidgetId = topId,
            bottomWidgetId = bottomId,
            splitRatio = splitRatio,
            layout = layout
        )
    }

    private fun saveSideDualWidgetConfig(prefix: String, legacyIdKey: String, config: SideDualWidgetConfig) {
        editPrefs {
            putNullableInt("${prefix}_top_id", config.topWidgetId)
            putNullableInt(legacyIdKey, config.topWidgetId ?: config.bottomWidgetId)
            putNullableInt("${prefix}_bottom_id", config.bottomWidgetId)
            putFloat("${prefix}_split_ratio", config.splitRatio)
            putNullableInt("${prefix}_height", config.layout.heightDp)
            putFloat("${prefix}_width_fraction", config.layout.widthFraction)
            putFloat("${prefix}_offset_x", config.layout.offsetX)
            putFloat("${prefix}_offset_y", config.layout.offsetY)
        }
    }

    private fun updateSideDualWidgetConfig(
        configFlow: MutableStateFlow<SideDualWidgetConfig>,
        primaryIdFlow: MutableStateFlow<Int?>,
        layoutFlow: MutableStateFlow<SideSearchWidgetLayout>?,
        prefix: String,
        legacyIdKey: String,
        updatePrimaryId: Boolean = false,
        updateLayout: Boolean = false,
        transform: (SideDualWidgetConfig) -> SideDualWidgetConfig
    ) {
        val updated = transform(configFlow.value)
        configFlow.value = updated
        if (updatePrimaryId) {
            primaryIdFlow.value = updated.topWidgetId ?: updated.bottomWidgetId
        }
        if (updateLayout && layoutFlow != null) {
            layoutFlow.value = updated.layout
        }
        saveSideDualWidgetConfig(prefix, legacyIdKey, updated)
    }

    private fun SideDualWidgetConfig.withAssignedSlot(isTop: Boolean, widgetId: Int?): SideDualWidgetConfig =
        if (isTop) {
            if (widgetId == null) {
                copy(topWidgetId = bottomWidgetId, bottomWidgetId = null, splitRatio = 0.5f)
            } else {
                copy(topWidgetId = widgetId)
            }
        } else {
            if (widgetId == null) {
                copy(bottomWidgetId = null, splitRatio = 0.5f)
            } else if (topWidgetId == null) {
                copy(topWidgetId = widgetId, bottomWidgetId = null, splitRatio = 0.5f)
            } else {
                copy(bottomWidgetId = widgetId)
            }
        }

    private fun SideDualWidgetConfig.withoutSlot(isTop: Boolean): SideDualWidgetConfig =
        if (isTop) {
            copy(topWidgetId = bottomWidgetId, bottomWidgetId = null, splitRatio = 0.5f)
        } else {
            copy(bottomWidgetId = null, splitRatio = 0.5f)
        }

    private fun SideDualWidgetConfig.withSwappedSlots(): SideDualWidgetConfig = copy(
        topWidgetId = bottomWidgetId,
        bottomWidgetId = topWidgetId,
        splitRatio = (1f - splitRatio).coerceIn(0.15f, 0.85f)
    )

    private fun SideDualWidgetConfig.withLayoutSize(heightDp: Int?, widthFraction: Float): SideDualWidgetConfig =
        copy(
            layout = layout.copy(
                heightDp = heightDp,
                widthFraction = widthFraction.coerceIn(0.25f, 1.0f)
            )
        )

    private fun SideDualWidgetConfig.withLayoutOffset(offsetX: Float, offsetY: Float): SideDualWidgetConfig =
        copy(
            layout = layout.copy(
                offsetX = offsetX.coerceIn(0f, 1f),
                offsetY = offsetY.coerceIn(0f, 1f)
            )
        )

    private fun SideDualWidgetConfig.withResetLayout(): SideDualWidgetConfig =
        copy(splitRatio = 0.5f, layout = SideSearchWidgetLayout())

    private fun loadSideSearchWidgetsConfig(): SideDualWidgetConfig =
        loadSideDualWidgetConfig("side_search_widget", "side_search_widget_id")

    private fun mutateSideSearchWidgetsConfig(
        updatePrimaryId: Boolean = false,
        updateLayout: Boolean = false,
        transform: (SideDualWidgetConfig) -> SideDualWidgetConfig
    ) = updateSideDualWidgetConfig(
        configFlow = _sideSearchWidgetsConfig,
        primaryIdFlow = _sideSearchWidgetId,
        layoutFlow = _sideSearchWidgetLayout,
        prefix = "side_search_widget",
        legacyIdKey = "side_search_widget_id",
        updatePrimaryId = updatePrimaryId,
        updateLayout = updateLayout,
        transform = transform
    )

    fun setSideSearchWidget(isTop: Boolean, widgetId: Int?) =
        mutateSideSearchWidgetsConfig(updatePrimaryId = true) { it.withAssignedSlot(isTop, widgetId) }

    fun setSideSearchWidget(widgetId: Int?) {
        setSideSearchWidget(true, widgetId)
    }

    fun removeSideSearchWidget(isTop: Boolean) =
        mutateSideSearchWidgetsConfig(updatePrimaryId = true) { it.withoutSlot(isTop) }

    fun removeSideSearchWidget() =
        mutateSideSearchWidgetsConfig(updatePrimaryId = true) {
            it.copy(topWidgetId = null, bottomWidgetId = null, splitRatio = 0.5f)
        }

    fun updateSideSearchWidgetSplitRatio(ratio: Float) =
        mutateSideSearchWidgetsConfig { it.copy(splitRatio = ratio.coerceIn(0.15f, 0.85f)) }

    fun swapSideSearchWidgets() =
        mutateSideSearchWidgetsConfig(updatePrimaryId = true) { it.withSwappedSlots() }

    fun updateSideSearchWidgetSize(heightDp: Int?, widthFraction: Float) =
        mutateSideSearchWidgetsConfig(updateLayout = true) { it.withLayoutSize(heightDp, widthFraction) }

    fun updateSideSearchWidgetOffset(offsetX: Float, offsetY: Float) =
        mutateSideSearchWidgetsConfig(updateLayout = true) { it.withLayoutOffset(offsetX, offsetY) }

    fun resetSideSearchWidgetLayout() =
        mutateSideSearchWidgetsConfig(updateLayout = true) { it.withResetLayout() }

    private fun loadSideAlphabetSlotMode(): SideAlphabetSlotMode {
        val raw = prefs.safeGetString("side_alphabet_slot_mode", null)
        if (raw != null) {
            return try { SideAlphabetSlotMode.valueOf(raw) } catch (_: Exception) { SideAlphabetSlotMode.HISTORY }
        }
        if (prefs.contains("show_search_history")) {
            return if (prefs.safeGetBoolean("show_search_history", true)) SideAlphabetSlotMode.HISTORY else SideAlphabetSlotMode.DISABLED
        }
        return SideAlphabetSlotMode.HISTORY
    }

    fun setSideAlphabetSlotMode(mode: SideAlphabetSlotMode) {
        _sideAlphabetSlotMode.value = mode
        _showSearchHistory.value = (mode == SideAlphabetSlotMode.HISTORY)
        editPrefs {
            putString("side_alphabet_slot_mode", mode.name)
            putBoolean("show_search_history", mode == SideAlphabetSlotMode.HISTORY)
        }
    }

    private fun loadSideAlphabetWidgetsConfig(): SideDualWidgetConfig =
        loadSideDualWidgetConfig("side_alphabet_widget", "side_alphabet_widget_id")

    private fun mutateSideAlphabetWidgetsConfig(
        updatePrimaryId: Boolean = false,
        transform: (SideDualWidgetConfig) -> SideDualWidgetConfig
    ) = updateSideDualWidgetConfig(
        configFlow = _sideAlphabetWidgetsConfig,
        primaryIdFlow = _sideAlphabetWidgetId,
        layoutFlow = null,
        prefix = "side_alphabet_widget",
        legacyIdKey = "side_alphabet_widget_id",
        updatePrimaryId = updatePrimaryId,
        updateLayout = false,
        transform = transform
    )

    fun setSideAlphabetWidget(isTop: Boolean, widgetId: Int?) =
        mutateSideAlphabetWidgetsConfig(updatePrimaryId = true) { it.withAssignedSlot(isTop, widgetId) }

    fun setSideAlphabetWidget(widgetId: Int?) {
        setSideAlphabetWidget(true, widgetId)
    }

    fun removeSideAlphabetWidget(isTop: Boolean) =
        mutateSideAlphabetWidgetsConfig(updatePrimaryId = true) { it.withoutSlot(isTop) }

    fun removeSideAlphabetWidget() =
        mutateSideAlphabetWidgetsConfig(updatePrimaryId = true) {
            it.copy(topWidgetId = null, bottomWidgetId = null, splitRatio = 0.5f)
        }

    fun updateSideAlphabetWidgetSplitRatio(ratio: Float) =
        mutateSideAlphabetWidgetsConfig { it.copy(splitRatio = ratio.coerceIn(0.15f, 0.85f)) }

    fun swapSideAlphabetWidgets() =
        mutateSideAlphabetWidgetsConfig(updatePrimaryId = true) { it.withSwappedSlots() }

    fun updateSideAlphabetWidgetSize(heightDp: Int?, widthFraction: Float) =
        mutateSideAlphabetWidgetsConfig { it.withLayoutSize(heightDp, widthFraction) }

    fun updateSideAlphabetWidgetOffset(offsetX: Float, offsetY: Float) =
        mutateSideAlphabetWidgetsConfig { it.withLayoutOffset(offsetX, offsetY) }

    fun resetSideAlphabetWidgetLayout() =
        mutateSideAlphabetWidgetsConfig { it.withResetLayout() }

    private val tagToAppsFlow: StateFlow<Map<String, List<AppInfo>>> = combine(
        apps,
        appTags
    ) { allApps, allAppTags ->
        if (allApps.isEmpty() || allAppTags.isEmpty()) return@combine emptyMap()
        val map = mutableMapOf<String, MutableList<AppInfo>>()
        allApps.forEach { app ->
            val tagIds = allAppTags[app.componentKey]
                ?: (if (app.profileType == ProfileType.PERSONAL) allAppTags[app.packageName] else null)
                ?: emptyList()
            tagIds.forEach { tagId ->
                map.getOrPut(tagId) { mutableListOf() }.add(app)
            }
        }
        map
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    val favoriteItems: StateFlow<List<FavoriteItem>> = combine(
        apps,
        tags,
        tagToAppsFlow,
        tagAppOrders,
        actionsManager.favorites
    ) { allApps, allTags, tagToAppsMap, allTagOrders, ids ->
        if (allApps.isEmpty()) return@combine emptyList()
        val appMap = allApps.associateBy { it.componentKey }
        val tagMap = allTags.associateBy { it.id }
        ids.mapNotNull { id ->
            if (id.startsWith("tag:")) {
                val tagId = id.removePrefix("tag:")
                val tag = tagMap[tagId] ?: return@mapNotNull null
                val taggedApps = tagToAppsMap[tag.id] ?: emptyList()
                val orderedApps = orderTagApps(taggedApps, allTagOrders[tag.id])
                FavoriteItem.TagFolder(tag, orderedApps)
            } else {
                val app = appMap[id] ?: return@mapNotNull null
                FavoriteItem.App(app)
            }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val favoriteApps: StateFlow<List<AppInfo>> = favoriteItems.map { items ->
        items.mapNotNull { (it as? FavoriteItem.App)?.appInfo }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val textFilteredApps: StateFlow<List<AppInfo>> = combine(apps, _searchText) { all, query ->
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) all
        else all.filter { it.normalizedLabel.contains(trimmed) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val popularTagsWithApps: StateFlow<List<Pair<Tag, List<AppInfo>>>> = combine(
        tags,
        tagToAppsFlow,
        tagAppOrders,
        favoriteItems
    ) { allTags, tagToAppsMap, allTagOrders, favItems ->
        val favoritedTagIds = favItems.mapNotNull { (it as? FavoriteItem.TagFolder)?.tag?.id }.toSet()
        allTags
            .filter { tag -> tag.id !in favoritedTagIds }
            .map { tag ->
                val taggedApps = tagToAppsMap[tag.id] ?: emptyList()
                val orderedApps = orderTagApps(taggedApps, allTagOrders[tag.id])
                tag to orderedApps
            }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _showTutorial = MutableStateFlow(false)
    val showTutorial: StateFlow<Boolean> = _showTutorial

    private val _tutorialStep = MutableStateFlow(0)
    val tutorialStep: StateFlow<Int> = _tutorialStep

    init {
        reloadSettingsInternal(reloadIconPack = false)

        val isTutorialCompleted = prefs.safeGetBoolean("is_tutorial_completed", false)
        if (!isTutorialCompleted) {
            _showTutorial.value = true
            _tutorialStep.value = 0
        }

        val savedIconPack = prefs.safeGetString("icon_pack_package", null)?.takeIf { it.isNotBlank() }
        _selectedIconPack.value = savedIconPack
        iconPackLoadJob = viewModelScope.launch(Dispatchers.IO) {
            _systemIconPackPackage.value = IconPackManager.getSystemIconPackPackage(safeContext)
            _installedIconPacks.value = IconPackManager.getInstalledIconPacks(safeContext)
            IconPackManager.loadIconPack(safeContext, savedIconPack)
            if (IconPackManager.activePackageName != null) {
                try {
                    val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                    imageLoader.memoryCache?.clear()
                } catch (_: Exception) {}
                _iconPackVersion.value = _iconPackVersion.value + 1L
                val currentApps = _apps.value
                if (currentApps.isNotEmpty() && safeContext.isUserUnlockedSafe()) {
                    appColorManager.indexApps(viewModelScope, currentApps, computeIconPackColorVersion(savedIconPack))
                }
            }
        }

        loadInstalledApps()
        refreshDynamicWallpaperColor(getApplication(), allowRetry = true)
        _searchListAlignment.value = if (_handSide.value == HandSide.LEFT) TextAlign.Start else TextAlign.End
    }

    fun reloadSettings() {
        reloadSettingsInternal(reloadIconPack = true)
    }

    private fun reloadSettingsInternal(reloadIconPack: Boolean) {
        val savedHand = prefs.safeGetString("hand_side", HandSide.LEFT.name) ?: HandSide.LEFT.name
        _handSide.value = try { HandSide.valueOf(savedHand) } catch (e: Exception) { HandSide.LEFT }
        _searchListAlignment.value = if (_handSide.value == HandSide.LEFT) TextAlign.Start else TextAlign.End
        
        val savedColor = prefs.safeGetString("accent_color", AccentColor.SKY.name) ?: AccentColor.SKY.name
        if (savedColor == "WALLPAPER") {
            val cachedTheme = AccentColor.getCachedWallpaperTheme()
                ?: AccentColor.loadPersistedWallpaperTheme(safeContext)
            if (cachedTheme != null) {
                _isWallpaperDark.value = cachedTheme.isDark
                _accentColor.value = AccentColor.wallpaperFromColor(cachedTheme.accentColor)
            } else if (!_accentColor.value.isDynamicWallpaper) {
                _accentColor.value = AccentColor.fromName(savedColor, null)
            }
        } else {
            _accentColor.value = AccentColor.fromName(savedColor, null)
        }
        
        val savedTextColor = prefs.safeGetString("primary_text_color", PrimaryTextColor.WHITE.name) ?: PrimaryTextColor.WHITE.name
        _primaryTextColor.value = PrimaryTextColor.fromName(savedTextColor)

        val savedButtonTextColor = prefs.safeGetString("button_text_color", PrimaryTextColor.BLACK.name) ?: PrimaryTextColor.BLACK.name
        _buttonTextColor.value = PrimaryTextColor.fromName(savedButtonTextColor)

        val savedPopupTheme = prefs.safeGetString("popup_theme", PopupTheme.DARK.name) ?: PopupTheme.DARK.name
        _popupTheme.value = PopupTheme.fromName(savedPopupTheme)
        
        if (!prefs.contains("show_shadows")) {
            _showShadows.value = true 
        } else {
            _showShadows.value = prefs.safeGetBoolean("show_shadows", true)
        }

        val savedShadowColor = prefs.safeGetString("shadow_color", PrimaryTextColor.BLACK.name) ?: PrimaryTextColor.BLACK.name
        _shadowColor.value = PrimaryTextColor.fromName(savedShadowColor)

        _hideStatusBar.value = prefs.safeGetBoolean("hide_status_bar", false)
        _showSearchWidgets.value = prefs.safeGetBoolean("show_search_widgets", true)
        _showSearchHistory.value = prefs.safeGetBoolean("show_search_history", true)
        _animationsEnabled.value = prefs.safeGetBoolean("animations_enabled", true)
        _marqueeEnabled.value = prefs.safeGetBoolean("marquee_enabled", true)
        _screenScrimAlpha.value = prefs.safeGetFloat("screen_scrim_alpha", 0f).coerceIn(0f, 1f)
        _capsuleAlpha.value = prefs.safeGetFloat("capsule_alpha", 0f).coerceIn(0f, 1f)
        val defaultDark = _primaryTextColor.value != PrimaryTextColor.BLACK
        _screenScrimIsDark.value = prefs.safeGetBoolean("screen_scrim_is_dark", defaultDark)
        _capsuleIsDark.value = prefs.safeGetBoolean("capsule_is_dark", defaultDark)
        _popupAlpha.value = prefs.safeGetFloat("popup_alpha", 0.81f).coerceIn(0f, 1f)
        _hapticFeedbackEnabled.value = prefs.safeGetBoolean("haptic_feedback_enabled", true)
        _monochromeHistory.value = prefs.safeGetBoolean("monochrome_history", false)
        _monochromeTags.value = prefs.safeGetBoolean("monochrome_tags", false)
        _showTagsArea.value = prefs.safeGetBoolean("show_tags_area", true)
        _showHistoryArea.value = prefs.safeGetBoolean("show_history_area", true)
        _showKeepAndroidOpenDays.value = prefs.safeGetBoolean("show_keep_android_open_days", true)

        val savedSearchMethod = prefs.safeGetString("search_method", SearchMethod.SIDE_ALPHABET.name) ?: SearchMethod.SIDE_ALPHABET.name
        val initialMethod = try { SearchMethod.valueOf(savedSearchMethod) } catch (e: Exception) { SearchMethod.SIDE_ALPHABET }
        _searchMethod.value = initialMethod
        _isTempTextSearch.value = false
        _isTextSearchMode.value = (initialMethod == SearchMethod.TEXT)

        val savedLastAlphabet = prefs.safeGetString("last_alphabet_search_method", SearchMethod.SIDE_ALPHABET.name) ?: SearchMethod.SIDE_ALPHABET.name
        val initialLastAlphabet = try { SearchMethod.valueOf(savedLastAlphabet) } catch (e: Exception) { SearchMethod.SIDE_ALPHABET }
        lastAlphabetSearchMethod = if (initialLastAlphabet == SearchMethod.TEXT) SearchMethod.SIDE_ALPHABET else initialLastAlphabet

        _sideAlphabetSlotMode.value = loadSideAlphabetSlotMode()
        _sideAlphabetButtonYRatio.value = prefs.safeGetFloat("side_alphabet_button_y_ratio", 0.23f).coerceIn(0.05f, 0.85f)
        _highlightSectionOrder.value = loadHighlightSectionOrder()
        _highlightWidgets.value = loadHighlightWidgets()
        _searchWidgetsConfig.value = loadSearchWidgetsConfig()
        _sideSearchWidgetsConfig.value = loadSideSearchWidgetsConfig()
        _sideSearchWidgetId.value = _sideSearchWidgetsConfig.value.topWidgetId ?: _sideSearchWidgetsConfig.value.bottomWidgetId
        _sideSearchWidgetLayout.value = _sideSearchWidgetsConfig.value.layout
        _sideAlphabetWidgetsConfig.value = loadSideAlphabetWidgetsConfig()
        _sideAlphabetWidgetId.value = _sideAlphabetWidgetsConfig.value.topWidgetId ?: _sideAlphabetWidgetsConfig.value.bottomWidgetId

        val savedIconPack = prefs.safeGetString("icon_pack_package", null)?.takeIf { it.isNotBlank() }
        if (reloadIconPack && savedIconPack != _selectedIconPack.value) {
            _selectedIconPack.value = savedIconPack
            iconPackLoadJob?.cancel()
            iconPackLoadJob = viewModelScope.launch(Dispatchers.IO) {
                _systemIconPackPackage.value = IconPackManager.getSystemIconPackPackage(safeContext)
                _installedIconPacks.value = IconPackManager.getInstalledIconPacks(safeContext)
                IconPackManager.loadIconPack(safeContext, savedIconPack, forceReload = true)
                try {
                    val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                    imageLoader.memoryCache?.clear()
                } catch (_: Exception) {}
                _iconPackVersion.value = _iconPackVersion.value + 1L
                val currentApps = _apps.value
                if (currentApps.isNotEmpty() && safeContext.isUserUnlockedSafe()) {
                    appColorManager.indexApps(viewModelScope, currentApps, computeIconPackColorVersion(savedIconPack))
                }
            }
        }
        invalidateWidgetGroupsCache()
    }

    fun startTutorial() {
        _tutorialStep.value = 0
        _showTutorial.value = true
    }

    fun setTutorialStep(step: Int) {
        _tutorialStep.value = step.coerceIn(0, 7)
    }

    fun nextTutorialStep() {
        if (_tutorialStep.value < 7) {
            _tutorialStep.value += 1
        } else {
            completeTutorial()
        }
    }

    fun completeTutorial() {
        _showTutorial.value = false
        _tutorialStep.value = 0
        editPrefs { putBoolean("is_tutorial_completed", true) }
    }

    fun setSelectedLetter(letter: Char?) {
        _selectedLetter.value = letter
        if (letter != null) {
            _selectedColor.value = null
        }
    }

    fun setSelectedColor(color: AppColorBucket?) {
        _selectedColor.value = color
        if (color != null) {
            _selectedLetter.value = null
        }
    }

    fun resetSearchFilters() {
        _selectedLetter.value = null
        _selectedColor.value = null
        _searchText.value = ""
        exitTempTextSearch()
    }

    fun setSideAlphabetButtonYRatio(ratio: Float) {
        val clamped = ratio.coerceIn(0.05f, 0.85f)
        _sideAlphabetButtonYRatio.value = clamped
        editPrefs { putFloat("side_alphabet_button_y_ratio", clamped) }
    }

    fun setSearchMethod(method: SearchMethod) {
        _searchMethod.value = method
        _isTempTextSearch.value = false
        if (method != SearchMethod.TEXT) {
            lastAlphabetSearchMethod = method
        }
        _isTextSearchMode.value = (method == SearchMethod.TEXT)
        if (method != SearchMethod.TEXT) {
            _searchText.value = ""
        }
        editPrefs {
            putString("search_method", method.name)
            putString("last_alphabet_search_method", lastAlphabetSearchMethod.name)
        }
    }

    fun exitTempTextSearch() {
        if (_isTempTextSearch.value) {
            _isTempTextSearch.value = false
            _isTextSearchMode.value = (_searchMethod.value == SearchMethod.TEXT)
            _searchText.value = ""
        }
    }

    fun toggleTextSearchMode() {
        if (_searchMethod.value == SearchMethod.TEXT) {
            setSearchMethod(lastAlphabetSearchMethod)
        } else {
            val next = !_isTempTextSearch.value
            _isTempTextSearch.value = next
            _isTextSearchMode.value = next
            if (!next) {
                _searchText.value = ""
            }
        }
    }

    fun setSearchText(text: String) { _searchText.value = text }

    fun setHandSide(side: HandSide) {
        _handSide.value = side
        _searchListAlignment.value = if (side == HandSide.LEFT) TextAlign.Start else TextAlign.End
        editPrefs { putString("hand_side", side.name) }
    }

    fun setHideStatusBar(hide: Boolean) {
        _hideStatusBar.value = hide
        editPrefs { putBoolean("hide_status_bar", hide) }
    }

    fun setShowSearchWidgets(show: Boolean) {
        _showSearchWidgets.value = show
        editPrefs { putBoolean("show_search_widgets", show) }
    }


    fun setAnimationsEnabled(enabled: Boolean) {
        _animationsEnabled.value = enabled
        editPrefs { putBoolean("animations_enabled", enabled) }
    }

    fun setCapsuleAlpha(alpha: Float, persist: Boolean = true) {
        val clamped = alpha.coerceIn(0f, 1f)
        _capsuleAlpha.value = clamped
        if (persist) {
            editPrefs { putFloat("capsule_alpha", clamped) }
        }
    }

    fun setScreenScrimAlpha(alpha: Float, persist: Boolean = true) {
        val clamped = alpha.coerceIn(0f, 1f)
        _screenScrimAlpha.value = clamped
        if (persist) {
            editPrefs { putFloat("screen_scrim_alpha", clamped) }
        }
    }

    fun setScreenScrimIsDark(isDark: Boolean) {
        _screenScrimIsDark.value = isDark
        editPrefs { putBoolean("screen_scrim_is_dark", isDark) }
    }

    fun setCapsuleIsDark(isDark: Boolean) {
        _capsuleIsDark.value = isDark
        editPrefs { putBoolean("capsule_is_dark", isDark) }
    }

    fun setPopupAlpha(alpha: Float, persist: Boolean = true) {
        val clamped = alpha.coerceIn(0f, 1f)
        _popupAlpha.value = clamped
        if (persist) {
            editPrefs { putFloat("popup_alpha", clamped) }
        }
    }

    fun setMarqueeEnabled(enabled: Boolean) {
        _marqueeEnabled.value = enabled
        editPrefs { putBoolean("marquee_enabled", enabled) }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        _hapticFeedbackEnabled.value = enabled
        editPrefs { putBoolean("haptic_feedback_enabled", enabled) }
    }

    fun setMonochromeHistory(enabled: Boolean) {
        _monochromeHistory.value = enabled
        editPrefs { putBoolean("monochrome_history", enabled) }
    }

    /** Shows or hides the popular tags area on the main screen. */
    fun setShowTagsArea(enabled: Boolean) {
        _showTagsArea.value = enabled
        editPrefs { putBoolean("show_tags_area", enabled) }
    }

    /** Shows or hides the history area on the main screen. Recording is unaffected. */
    fun setShowHistoryArea(enabled: Boolean) {
        _showHistoryArea.value = enabled
        editPrefs { putBoolean("show_history_area", enabled) }
    }

    fun setMonochromeTags(enabled: Boolean) {
        _monochromeTags.value = enabled
        editPrefs { putBoolean("monochrome_tags", enabled) }
    }

    fun setShowKeepAndroidOpenDays(show: Boolean) {
        _showKeepAndroidOpenDays.value = show
        editPrefs { putBoolean("show_keep_android_open_days", show) }
    }

    fun setAccentColor(color: AccentColor) {
        _accentColor.value = color
        editPrefs { putString("accent_color", color.name) }
        if (color.isDynamicWallpaper) {
            refreshDynamicWallpaperColor(getApplication())
        }
    }

    private fun applyResolvedWallpaperTheme(theme: AccentColor.Companion.WallpaperTheme) {
        if (_isWallpaperDark.value != theme.isDark) {
            _isWallpaperDark.value = theme.isDark
        }
        _accentColor.update { current ->
            if (current.isDynamicWallpaper && current.color != theme.accentColor) {
                AccentColor.wallpaperFromColor(theme.accentColor)
            } else {
                current
            }
        }
    }

    fun refreshDynamicWallpaperColor(
        context: Context,
        cachedColors: WallpaperColors? = null,
        allowRetry: Boolean = false
    ) {
        val appContext = context.applicationContext ?: getApplication<Application>()
        synchronized(wallpaperRefreshLock) {
            val wasRetrying = wallpaperRefreshRetryingJob?.isActive == true
            val shouldRetry = allowRetry ||
                (cachedColors == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && (!hasResolvedWallpaperColors || wasRetrying))

            wallpaperRefreshJob?.cancel()
            wallpaperRefreshJob = viewModelScope.launch(Dispatchers.IO) {
                val thisJob = coroutineContext[Job]
                try {
                    val initialTheme = AccentColor.resolveWallpaperTheme(appContext, cachedColors)
                    val isUnlockedNow = appContext.isUserUnlockedSafe()
                    if (initialTheme.hasWallpaperColors) {
                        if (isUnlockedNow) {
                            hasResolvedWallpaperColors = true
                        }
                        applyResolvedWallpaperTheme(initialTheme)
                        return@launch
                    }

                    if (!isUnlockedNow || !shouldRetry) {
                        if (isUnlockedNow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            AccentColor.commitSettledWallpaperTheme(appContext, initialTheme)
                        }
                        applyResolvedWallpaperTheme(initialTheme)
                        return@launch
                    }

                    synchronized(wallpaperRefreshLock) {
                        wallpaperRefreshRetryingJob = thisJob
                    }

                    if (AccentColor.loadPersistedWallpaperTheme(appContext) == null) {
                        applyResolvedWallpaperTheme(initialTheme)
                    }

                    var latestTheme = initialTheme
                    for (waitMs in longArrayOf(500L, 1200L, 2500L)) {
                        delay(waitMs)
                        latestTheme = AccentColor.resolveWallpaperTheme(appContext, null)
                        if (latestTheme.hasWallpaperColors) {
                            if (appContext.isUserUnlockedSafe()) {
                                hasResolvedWallpaperColors = true
                            }
                            applyResolvedWallpaperTheme(latestTheme)
                            return@launch
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && appContext.isUserUnlockedSafe()) {
                        AccentColor.commitSettledWallpaperTheme(appContext, latestTheme)
                    }
                    applyResolvedWallpaperTheme(latestTheme)
                } finally {
                    synchronized(wallpaperRefreshLock) {
                        if (wallpaperRefreshRetryingJob === thisJob) {
                            wallpaperRefreshRetryingJob = null
                        }
                    }
                }
            }
        }
    }

    fun setPrimaryTextColor(color: PrimaryTextColor) {
        _primaryTextColor.value = color
        editPrefs { putString("primary_text_color", color.name) }
        val isDarkDefault = color != PrimaryTextColor.BLACK
        if (!prefs.contains("screen_scrim_is_dark")) {
            _screenScrimIsDark.value = isDarkDefault
        }
        if (!prefs.contains("capsule_is_dark")) {
            _capsuleIsDark.value = isDarkDefault
        }
    }

    fun setButtonTextColor(color: PrimaryTextColor) {
        _buttonTextColor.value = color
        editPrefs { putString("button_text_color", color.name) }
    }

    fun setPopupTheme(theme: PopupTheme) {
        _popupTheme.value = theme
        editPrefs { putString("popup_theme", theme.name) }
    }

    fun setShowShadows(enabled: Boolean) {
        _showShadows.value = enabled
        editPrefs { putBoolean("show_shadows", enabled) }
    }

    fun setShadowColor(color: PrimaryTextColor) {
        _shadowColor.value = color
        editPrefs { putString("shadow_color", color.name) }
    }

    fun setIconPack(packageName: String?) {
        val newPackage = packageName?.takeIf { it.isNotBlank() }
        if (_selectedIconPack.value == newPackage) return
        _selectedIconPack.value = newPackage
        editPrefs {
            if (newPackage != null) putString("icon_pack_package", newPackage)
            else remove("icon_pack_package")
        }
        iconPackLoadJob?.cancel()
        iconPackLoadJob = viewModelScope.launch {
            IconPackManager.loadIconPack(safeContext, newPackage)
            try {
                val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                imageLoader.memoryCache?.clear()
            } catch (_: Exception) {}
            _iconPackVersion.value = _iconPackVersion.value + 1L
            val currentApps = _apps.value
            if (currentApps.isNotEmpty()) {
                appColorManager.indexApps(viewModelScope, currentApps, computeIconPackColorVersion(newPackage))
            }
        }
    }

    fun reloadInstalledIconPacks() {
        viewModelScope.launch(Dispatchers.IO) {
            _systemIconPackPackage.value = IconPackManager.getSystemIconPackPackage(safeContext)
            val packs = IconPackManager.getInstalledIconPacks(safeContext)
            _installedIconPacks.value = packs
            val active = _selectedIconPack.value
            if (active != null && packs.none { it.packageName == active }) {
                withContext(Dispatchers.Main) {
                    setIconPack(null)
                }
            }
        }
    }

    fun logAppLaunch(componentKey: String) {
        actionsManager.logAppLaunch(componentKey)
    }

    fun toggleFavorite(componentKey: String) {
        actionsManager.toggleFavorite(componentKey)
    }

    fun reorderFavorites(fromIndex: Int, toIndex: Int) {
        val items = favoriteItems.value
        if (fromIndex in items.indices && toIndex in items.indices && fromIndex != toIndex) {
            val fromKey = items[fromIndex].key
            val toKey = items[toIndex].key
            actionsManager.reorderFavoritesByKeys(fromKey, toKey)
        }
    }

    fun reorderFavoritesByKeys(fromKey: String, toKey: String) {
        actionsManager.reorderFavoritesByKeys(fromKey, toKey)
    }

    fun reorderAppInTag(tagId: String, fromIndex: Int, toIndex: Int, currentApps: List<AppInfo>) {
        actionsManager.reorderAppInTag(tagId, fromIndex, toIndex, currentApps)
    }

    fun updateTagAppOrder(tagId: String, orderedKeys: List<String>) {
        actionsManager.updateTagAppOrder(tagId, orderedKeys)
    }

    fun reorderTags(fromIndex: Int, toIndex: Int) {
        actionsManager.reorderTags(fromIndex, toIndex)
    }

    fun reorderTagById(fromTagId: String, toTagId: String) {
        actionsManager.reorderTagById(fromTagId, toTagId)
    }

    fun sortTagsByName(ascending: Boolean = true) {
        actionsManager.sortTagsByName(ascending)
    }

    fun sortTagsByAppCount(ascending: Boolean = false) {
        actionsManager.sortTagsByAppCount(ascending)
    }
    
    val isHistoryPaused: StateFlow<Boolean> = actionsManager.isHistoryPaused

    fun toggleHistoryPaused() {
        actionsManager.toggleHistoryPaused()
    }

    fun clearHistory() {
        actionsManager.clearHistory()
    }

    fun removeFromHistory(componentKey: String) {
        actionsManager.removeFromHistory(componentKey)
    }


    fun removeFromSearchHistory(componentKey: String) {
        actionsManager.removeFromSearchHistory(componentKey)
    }

    fun clearSearchHistory() {
        actionsManager.clearSearchHistory()
    }

    fun renameApp(componentKey: String, newLabel: String) {
        actionsManager.renameApp(componentKey, newLabel)
    }

    fun createTag(tag: Tag) = actionsManager.createTag(tag)
    fun updateTag(tag: Tag) = actionsManager.updateTag(tag)
    fun deleteTag(tagId: String) = actionsManager.deleteTag(tagId)
    fun toggleTagForApp(componentKey: String, tagId: String) = actionsManager.toggleTagForApp(componentKey, tagId)

    val isAppsLoading: Boolean
        get() = loadAppsJob?.isActive == true

    val hasLoadedApps: Boolean
        get() = _apps.value.isNotEmpty()

    fun refreshApps(force: Boolean = false) {
        if (!force && loadAppsJob?.isActive == true) {
            return
        }
        loadInstalledApps()
    }

    fun uninstallApp(packageName: String) {
        try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.fromParts("package", packageName, null)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            getApplication<Application>().startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(getApplication(), getApplication<Application>().getString(R.string.toast_uninstaller_failed), Toast.LENGTH_SHORT).show()
        }
    }

    fun isFavorite(componentKey: String): Boolean = actionsManager.isFavorite(componentKey)

    private val _isDefaultLauncher = MutableStateFlow(
        prefs.getBoolean("is_default_launcher", false)
    )
    val isDefaultLauncherState: StateFlow<Boolean> = _isDefaultLauncher

    fun isDefaultLauncher(): Boolean = _isDefaultLauncher.value

    fun updateDefaultLauncherStatus(onResult: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val isDefault = checkIsDefaultLauncher(getApplication())
            if (safeContext.isUserUnlockedSafe()) {
                editPrefs { putBoolean("is_default_launcher", isDefault) }
            }
            if (_isDefaultLauncher.value != isDefault) {
                _isDefaultLauncher.value = isDefault
            }
            if (onResult != null) {
                withContext(Dispatchers.Main) {
                    onResult.invoke(isDefault)
                }
            }
        }
    }

    private fun checkIsDefaultLauncher(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) }
        val resolveInfo = context.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        if (resolveInfo?.activityInfo?.packageName == context.packageName) {
            return true
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(android.app.role.RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
                if (roleManager.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                    return true
                }
            }
        }
        return false
    }

    fun getDefaultLauncherPackage(): String? {
        val context = getApplication<Application>()
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) }
        val resolveInfo = context.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        val pkg = resolveInfo?.activityInfo?.packageName
        return if (pkg != context.packageName) pkg else null
    }

    fun exitToSystemHome(context: Context) {
        val defaultPkg = getDefaultLauncherPackage()
        if (defaultPkg != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(defaultPkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(launchIntent)
                    return
                } catch (e: Exception) {
                }
            }
        }

        try {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(homeIntent)
            return
        } catch (e: Exception) {
        }

        val activity = context as? android.app.Activity
        if (activity != null) {
            if (!activity.moveTaskToBack(true)) {
                activity.finish()
            }
        }
    }

    fun openDefaultLauncherSettings(context: Context) {
        val activity = context as? android.app.Activity
        fun tryStart(intent: Intent): Boolean {
            if (activity == null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                (activity ?: context).startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        if (tryStart(Intent(android.provider.Settings.ACTION_HOME_SETTINGS))) return

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            try {
                val roleManager = context.getSystemService(android.app.role.RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) {
                    if (tryStart(roleManager.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME))) return
                }
            } catch (_: Exception) {
            }
        }

        tryStart(Intent(android.provider.Settings.ACTION_SETTINGS))
    }

    fun openSupportPage() = openUrl("https://web.tribute.tg/e/1dW")
    fun openGitHubPage() = openUrl("https://github.com/msbluesnow/Cyclauncher")
    fun openDiscordPage() = openUrl("https://discord.gg/Zw4EBe92Qn")
    fun openKeepAndroidOpenPage() = openUrl("https://keepandroidopen.org/")

    private fun openUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            getApplication<Application>().startActivity(intent)
        } catch (_: Exception) {}
    }

    private fun showToast(message: String) {
        viewModelScope.launch(Dispatchers.Main) {
            Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showToastRes(resId: Int, vararg formatArgs: Any) {
        viewModelScope.launch(Dispatchers.Main) {
            val app = getApplication<Application>()
            val msg = app.getString(resId, *formatArgs)
            Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
        }
    }

    fun exportAppNamesJson(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val list = apps.value
                actionsManager.exportAppNamesToUri(uri, list)
                showToastRes(R.string.toast_exported_apps, list.size)
            } catch (e: Exception) {
                showToastRes(R.string.toast_export_failed, e.message ?: "")
            }
        }
    }

    fun exportAppNamesText(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val list = apps.value
                actionsManager.exportAppNamesToUriAsText(uri, list)
                showToastRes(R.string.toast_exported_apps, list.size)
            } catch (e: Exception) {
                showToastRes(R.string.toast_export_failed, e.message ?: "")
            }
        }
    }

    fun importAppNamesPreview(uri: Uri, onResult: (labelCount: Int, favCount: Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = actionsManager.importAppNamesFromUri(uri, apps.value)
                if (result.labels.isNotEmpty()) {
                    actionsManager.applyAppLabels(result.labels)
                }
                if (result.favorites.isNotEmpty()) {
                    actionsManager.importFavorites(result.favorites)
                }
                withContext(Dispatchers.Main) {
                    onResult(result.labels.size, result.favorites.size)
                }
            } catch (e: Exception) {
                showToastRes(R.string.toast_import_failed, e.message ?: "")
            }
        }
    }

    fun loadAutoTagsPreview(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val preview = actionsManager.parseAutoTags(uri, apps.value)
                withContext(Dispatchers.Main) {
                    _autoTagsPreview.value = preview
                }
            } catch (e: Exception) {
                showToastRes(R.string.toast_parse_tags_failed, e.message ?: "")
            }
        }
    }

    fun applyAutoTags() {
        _autoTagsPreview.value?.let { preview ->
            actionsManager.applyAutoTags(preview)
            _autoTagsPreview.value = null
        }
    }

    fun dismissAutoTagsPreview() {
        _autoTagsPreview.value = null
    }

    private val _tagsBackupPreview = MutableStateFlow<TagsBackupPreview?>(null)
    val tagsBackupPreview: StateFlow<TagsBackupPreview?> = _tagsBackupPreview

    fun exportTagsBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val list = apps.value
                actionsManager.exportTagsBackupToUri(uri, list)
                showToastRes(R.string.toast_backup_exported, tags.value.size, list.size)
            } catch (e: Exception) {
                showToastRes(R.string.toast_export_failed, e.message ?: "")
            }
        }
    }

    fun loadTagsBackupPreview(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val preview = actionsManager.parseTagsBackup(uri)
                withContext(Dispatchers.Main) {
                    _tagsBackupPreview.value = preview
                }
            } catch (e: Exception) {
                showToastRes(R.string.toast_parse_tags_file_failed, e.message ?: "")
            }
        }
    }

    fun applyTagsBackup() {
        _tagsBackupPreview.value?.let { preview ->
            actionsManager.applyTagsBackup(preview, apps.value)
            reloadSettings()
            refreshDynamicWallpaperColor(safeContext)
            _tagsBackupPreview.value = null
        }
    }

    fun dismissTagsBackupPreview() {
        _tagsBackupPreview.value = null
    }

    val customCharMappings: StateFlow<Map<String, Char>> = actionsManager.customCharMappings

    fun addOrUpdateCharMapping(symbol: String, targetChar: Char) {
        actionsManager.addOrUpdateCharMapping(symbol, targetChar)
    }

    fun addCharMappings(mappings: Map<String, Char>) {
        actionsManager.addCharMappings(mappings)
    }

    fun removeCharMapping(symbol: String) {
        actionsManager.removeCharMapping(symbol)
    }

    fun resetCharMappings() {
        actionsManager.resetCharMappings()
    }

    fun exportCharMappingsJson(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val count = customCharMappings.value.size
                actionsManager.exportCharMappingsToUri(uri)
                showToastRes(R.string.toast_exported_mappings, count)
            } catch (e: Exception) {
                showToastRes(R.string.toast_export_failed, e.message ?: "")
            }
        }
    }

    fun importCharMappingsJson(uri: Uri, merge: Boolean = true, onResult: (Result<Int>) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val count = actionsManager.importCharMappingsFromUri(uri, merge)
                withContext(Dispatchers.Main) {
                    onResult(Result.success(count))
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onResult(Result.failure(e))
                }
            }
        }
    }

    private val breakIterator = object : ThreadLocal<java.text.BreakIterator>() {
        override fun initialValue(): java.text.BreakIterator = java.text.BreakIterator.getCharacterInstance()
    }

    private fun isPlainNonCombiningChar(c: Char): Boolean {
        if (c in ' '..'~') return true
        if (Character.isSurrogate(c)) return false
        if (c in '\uFE00'..'\uFE0F') return false
        val type = Character.getType(c).toByte()
        return type != Character.NON_SPACING_MARK &&
            type != Character.COMBINING_SPACING_MARK &&
            type != Character.ENCLOSING_MARK &&
            type != Character.FORMAT
    }

    /**
     * Extracts the first symbol or character from a string using BreakIterator.
     */
    fun extractFirstSymbol(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length == 1) return trimmed
        val firstChar = trimmed[0]
        // Fast path: standard ASCII / Latin / Cyrillic single character not followed by a combining mark, variation selector, or keycap
        if ((firstChar in 'a'..'z' || firstChar in 'A'..'Z' || firstChar in '0'..'9' ||
                firstChar in '\u0400'..'\u04FF') &&
            isPlainNonCombiningChar(trimmed[1])
        ) {
            return trimmed.substring(0, 1)
        }
        val iterator = breakIterator.get() ?: java.text.BreakIterator.getCharacterInstance()
        iterator.setText(trimmed)
        val end = iterator.next()
        return if (end != java.text.BreakIterator.DONE) trimmed.substring(0, end) else trimmed.take(1)
    }

    /**
     * Maps a symbol to an alphabet index ('A'..'Z' or '#'), checking custom mappings first.
     */
    fun mapToSearchChar(symbol: String, customMappings: Map<String, Char> = actionsManager.customCharMappings.value): Char {
        if (symbol.isEmpty()) return '#'

        customMappings[symbol]?.let { return it }
        customMappings[symbol.uppercase(Locale.ROOT)]?.let { return it }
        customMappings[symbol.lowercase(Locale.ROOT)]?.let { return it }

        if (symbol.length == 1) {
            val char = symbol[0]
            val mapped = when (char.uppercaseChar()) {
                'А' -> 'A'; 'Б' -> 'B'; 'В' -> 'V'; 'Г' -> 'G'; 'Д' -> 'D'
                'Е', 'Ё', 'Э' -> 'E'; 'Ж' -> 'J'; 'З' -> 'Z'; 'И', 'Й', 'Ы' -> 'I'
                'К' -> 'K'; 'Л' -> 'L'; 'М' -> 'M'; 'Н' -> 'N'; 'О' -> 'O'
                'П' -> 'P'; 'Р' -> 'R'; 'С' -> 'S'; 'Т' -> 'T'; 'У' -> 'U'
                'Ф' -> 'F'; 'Х' -> 'H'; 'Ц' -> 'C'; 'Ч' -> 'C'; 'Ш', 'Щ' -> 'S'
                'Ю' -> 'U'; 'Я' -> 'Y'
                else -> char.uppercaseChar()
            }
            return if (mapped in 'A'..'Z') mapped else '#'
        }

        return '#'
    }

    private val pendingPackagesToProcess = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var packageEventsJob: kotlinx.coroutines.Job? = null

    private fun scheduleDebouncedPackageRefresh(packageName: String? = null) {
        if (packageName != null) {
            pendingPackagesToProcess.add(packageName)
        }
        packageEventsJob?.cancel()
        packageEventsJob = viewModelScope.launch(Dispatchers.IO) {
            delay(350L)
            val packages = mutableListOf<String>()
            val iterator = pendingPackagesToProcess.iterator()
            while (iterator.hasNext()) {
                packages.add(iterator.next())
                iterator.remove()
            }

            if (packages.isNotEmpty()) {
                val pm = getApplication<Application>().packageManager
                val prevUpdateTimes = actionsManager.loadAppUpdateTimes()
                for (pkg in packages) {
                    val pInfo = pm.getPackageInfoCompat(pkg)
                    val launchIntent = pm.getLaunchIntentForPackage(pkg)
                    val component = launchIntent?.component
                    if (component != null && pInfo != null) {
                        val compKey = "${component.packageName}/${component.className}"
                        val prevTime = prevUpdateTimes[pkg]
                        val lastUpdate = pInfo.lastUpdateTime
                        if (prevTime == null || lastUpdate > prevTime) {
                            actionsManager.onAppInstalledOrUpdated(compKey)
                        }
                    }
                }
            }
            val activePack = _selectedIconPack.value ?: IconPackManager.activePackageName
            val activePackUpdated = activePack != null && packages.contains(activePack)
            if (!activePack.isNullOrEmpty()) {
                IconPackManager.loadIconPack(safeContext, activePack, forceReload = true)
                if (activePackUpdated) {
                    try {
                        val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                        imageLoader.memoryCache?.clear()
                    } catch (_: Exception) {}
                    _iconPackVersion.value = _iconPackVersion.value + 1L
                }
            }
            reloadInstalledIconPacks()
            loadInstalledApps()
        }
    }

    fun refreshWidgetProviderMapAsync() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshWidgetProviderMap()
        }
    }

    private fun refreshWidgetProviderMap() {
        if (!safeContext.isUserUnlockedSafe()) return
        try {
            val manager = AppWidgetManager.getInstance(safeContext) ?: return
            val allIds = buildList {
                _highlightWidgets.value.forEach { add(it.id) }
                _searchWidgetsConfig.value.leftWidgetId?.let { add(it) }
                _searchWidgetsConfig.value.rightWidgetId?.let { add(it) }
                _sideSearchWidgetsConfig.value.topWidgetId?.let { add(it) }
                _sideSearchWidgetsConfig.value.bottomWidgetId?.let { add(it) }
                _sideAlphabetWidgetsConfig.value.topWidgetId?.let { add(it) }
                _sideAlphabetWidgetsConfig.value.bottomWidgetId?.let { add(it) }
            }
            val activeIdSet = allIds.toHashSet()
            widgetProviderMap.keys.removeAll { it !in activeIdSet }
            for (id in allIds) {
                val info = try { manager.getAppWidgetInfo(id) } catch (_: Exception) { null }
                if (info != null) {
                    trackWidgetProvider(id, info)
                }
            }
        } catch (_: Throwable) {}
    }

    private fun hasAnyLockedSecondaryProfile(): Boolean {
        val um = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager ?: return false
        val myUser = Process.myUserHandle()
        return try {
            um.userProfiles.any { profile ->
                profile != myUser && try { um.isQuietModeEnabled(profile) } catch (_: Throwable) { false }
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun cleanupOrphanedWidgetsForPackage(packageName: String, user: UserHandle) {
        if (!safeContext.isUserUnlockedSafe()) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val manager = AppWidgetManager.getInstance(safeContext) ?: return@launch
                val anyLockedSecondary = hasAnyLockedSecondaryProfile()

                fun shouldPurgeWidgetId(id: Int): Boolean {
                    val info = try { manager.getAppWidgetInfo(id) } catch (_: Exception) { null }
                    if (info != null) {
                        val infoPkg = info.provider?.packageName
                        val infoProfile = try { info.profile } catch (_: Throwable) { null } ?: Process.myUserHandle()
                        return infoPkg == packageName && infoProfile == user
                    }
                    val tracked = widgetProviderMap[id]
                    if (tracked != null) {
                        return tracked.first == packageName && tracked.second == user
                    }
                    // If no secondary profile is locked and user is unlocked, null provider info means dead/uninstalled widget
                    return !anyLockedSecondary
                }

                val deleteIds = mutableListOf<Int>()

                val highlightToRemove = _highlightWidgets.value.map { it.id }.filter(::shouldPurgeWidgetId)
                if (highlightToRemove.isNotEmpty()) {
                    highlightToRemove.forEach { id ->
                        removeHighlightWidget(id)
                        deleteIds.add(id)
                    }
                }

                val searchCfg = _searchWidgetsConfig.value
                searchCfg.leftWidgetId?.takeIf(::shouldPurgeWidgetId)?.let { id ->
                    removeSearchWidget(true)
                    deleteIds.add(id)
                }
                searchCfg.rightWidgetId?.takeIf(::shouldPurgeWidgetId)?.let { id ->
                    removeSearchWidget(false)
                    deleteIds.add(id)
                }

                val sideSearchCfg = _sideSearchWidgetsConfig.value
                val purgeSideSearchBottom = sideSearchCfg.bottomWidgetId?.takeIf(::shouldPurgeWidgetId)
                val purgeSideSearchTop = sideSearchCfg.topWidgetId?.takeIf(::shouldPurgeWidgetId)
                if (purgeSideSearchBottom != null) {
                    removeSideSearchWidget(false)
                    deleteIds.add(purgeSideSearchBottom)
                }
                if (purgeSideSearchTop != null) {
                    removeSideSearchWidget(true)
                    deleteIds.add(purgeSideSearchTop)
                }

                val sideAlphaCfg = _sideAlphabetWidgetsConfig.value
                val purgeSideAlphaBottom = sideAlphaCfg.bottomWidgetId?.takeIf(::shouldPurgeWidgetId)
                val purgeSideAlphaTop = sideAlphaCfg.topWidgetId?.takeIf(::shouldPurgeWidgetId)
                if (purgeSideAlphaBottom != null) {
                    removeSideAlphabetWidget(false)
                    deleteIds.add(purgeSideAlphaBottom)
                }
                if (purgeSideAlphaTop != null) {
                    removeSideAlphabetWidget(true)
                    deleteIds.add(purgeSideAlphaTop)
                }

                if (deleteIds.isNotEmpty()) {
                    val deleter = widgetHostDeleter
                    for (id in deleteIds.distinct()) {
                        widgetProviderMap.remove(id)
                        try { deleter?.invoke(id) } catch (_: Exception) {}
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    fun onPackageRemoved(packageName: String, user: UserHandle = Process.myUserHandle()) {
        invalidateIconCache(packageName)
        invalidateWidgetGroupsCache()
        cleanupOrphanedWidgetsForPackage(packageName, user)
        if (packageName == IconPackManager.activePackageName) {
            IconPackManager.onPackageRemoved(packageName)
            _selectedIconPack.value = null
            editPrefs { remove("icon_pack_package") }
            appColorManager.invalidateCache()
            _iconPackVersion.value = _iconPackVersion.value + 1L
        } else {
            IconPackManager.onAppRemoved(packageName)
        }
        actionsManager.onPackageRemoved(packageName, user)
        if (user != Process.myUserHandle()) {
            val um = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
            val isQuiet = try { um?.isQuietModeEnabled(user) ?: false } catch (_: Throwable) { false }
            onProfileAvailabilityChanged(user, isAvailable = !isQuiet)
            return
        }
        scheduleDebouncedPackageRefresh()
    }

    fun onPackageAddedOrUpdated(packageName: String, user: UserHandle = Process.myUserHandle()) {
        invalidateIconCache(packageName)
        invalidateWidgetGroupsCache()
        if (user != Process.myUserHandle()) {
            val um = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
            val isQuiet = try { um?.isQuietModeEnabled(user) ?: false } catch (_: Throwable) { false }
            onProfileAvailabilityChanged(user, isAvailable = !isQuiet)
            return
        }
        scheduleDebouncedPackageRefresh(packageName)
    }

    fun invalidateAllIconCaches() {
        dev.msbs.cyclauncher.coil.IconEpochManager.clear()
        dev.msbs.cyclauncher.icons.IconShapeHelper.invalidateCache()
        appColorManager.invalidateCache()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                dev.msbs.cyclauncher.icons.IconShapeHelper.preload(safeContext)
            } catch (_: Exception) {}
        }
        try {
            val imageLoader = coil3.SingletonImageLoader.get(getApplication())
            imageLoader.memoryCache?.clear()
        } catch (_: Exception) {}
        _iconPackVersion.value = _iconPackVersion.value + 1L
        reloadInstalledIconPacks()
        loadInstalledApps()
    }

    private fun invalidateIconCache(packageName: String) {
        dev.msbs.cyclauncher.coil.IconEpochManager.incrementEpoch(packageName)
        try {
            val imageLoader = coil3.SingletonImageLoader.get(getApplication())
            imageLoader.memoryCache?.let { memoryCache ->
                val slashPrefix = "appicon:$packageName/"
                val colonPrefix = "appicon:$packageName:"
                val hashPrefix = "appicon:$packageName#"
                val keysToRemove = memoryCache.keys.filter { cacheKey ->
                    val keyStr = cacheKey.key
                    keyStr.startsWith(slashPrefix) ||
                        keyStr.startsWith(colonPrefix) ||
                        keyStr.startsWith(hashPrefix)
                }
                keysToRemove.forEach { memoryCache.remove(it) }
            }
        } catch (_: Exception) {}
    }

    private val cacheLock = Any()
    @Volatile
    private var personalAppsCache: List<AppInfo> = emptyList()
    private val workAppsCache: MutableMap<UserHandle, List<AppInfo>> = mutableMapOf()
    @Volatile
    private var privateAppsCache: List<AppInfo> = emptyList()

    private fun updateCombinedApps() {
        val combined = synchronized(cacheLock) {
            val workApps = workAppsCache.values.flatten()
            (personalAppsCache + workApps + privateAppsCache)
                .distinctBy { it.componentKey }
                .sortedBy { it.normalizedLabel }
        }
        _apps.value = combined
    }

    private fun loadAppsForProfile(profile: UserHandle, profileType: ProfileType): List<AppInfo> {
        val launcherApps = safeContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return emptyList()
        val userManager = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
        val myUser = Process.myUserHandle()
        val pm = safeContext.packageManager
        val result = mutableListOf<AppInfo>()

        val userSerialNumber = if (profile == myUser) {
            -1L
        } else {
            try { userManager?.getSerialNumberForUser(profile) ?: -1L } catch (_: Throwable) { -1L }
        }
        if (profile != myUser && userSerialNumber >= 0L) {
            actionsManager.migrateProfileKeys("#${profile.hashCode()}", "#$userSerialNumber")
        }

        try {
            val activityList = launcherApps.getActivityList(null, profile)
            val packageInfoMap = if (profile == myUser) {
                pm.getInstalledPackagesCompat().associateBy { it.packageName }
            } else {
                emptyMap()
            }
            val customMappings = actionsManager.customCharMappings.value
            val profileSuffix = if (userSerialNumber >= 0L) "#$userSerialNumber" else "#${profile.hashCode()}"
            for (info in activityList) {
                val pkgName = info.componentName.packageName
                if (profile != myUser && pkgName == safeContext.packageName) continue
                val actName = info.componentName.className
                val label = try { info.label.toString().trim().ifEmpty { pkgName } } catch (_: Exception) { pkgName }
                val compKey = if (profile == myUser) "$pkgName/$actName" else "$pkgName/$actName$profileSuffix"
                val firstSymbol = extractFirstSymbol(label)
                val pInfo = packageInfoMap[pkgName]
                val firstInstall = pInfo?.firstInstallTime ?: info.firstInstallTime
                val lastUpdate = pInfo?.lastUpdateTime ?: firstInstall
                result.add(
                    AppInfo(
                        label = label,
                        packageName = pkgName,
                        activityName = actName,
                        iconKey = compKey,
                        searchChar = mapToSearchChar(firstSymbol, customMappings),
                        userHandle = profile,
                        userSerialNumber = userSerialNumber,
                        profileType = profileType,
                        firstInstallTime = firstInstall,
                        lastUpdateTime = lastUpdate,
                        firstSymbol = firstSymbol
                    )
                )
            }
        } catch (_: Throwable) {}
        return result
    }

    private var loadAppsJob: kotlinx.coroutines.Job? = null

    @Volatile
    private var _cachedWidgetGroups: List<dev.msbs.cyclauncher.ui.components.AppWidgetGroup>? = null

    suspend fun getWidgetGroups(): List<dev.msbs.cyclauncher.ui.components.AppWidgetGroup> = withContext(Dispatchers.IO) {
        _cachedWidgetGroups?.let { return@withContext it }
        val loaded = dev.msbs.cyclauncher.ui.components.discoverAppWidgetGroups(safeContext, _apps.value)
        _cachedWidgetGroups = loaded
        loaded
    }

    fun invalidateWidgetGroupsCache() {
        _cachedWidgetGroups = null
    }

    private fun loadInstalledApps() {
        loadAppsJob?.cancel()
        loadAppsJob = viewModelScope.launch(Dispatchers.IO) {
            val context = safeContext
            lastLoadedLocale = try {
                getApplication<Application>().resources.configuration.locales.toLanguageTags()
            } catch (_: Throwable) {
                Locale.getDefault().toLanguageTag()
            }
            val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
            val myUser = Process.myUserHandle()
            val profiles = try { userManager?.userProfiles ?: listOf(myUser) } catch (_: Throwable) { listOf(myUser) }

            dev.msbs.cyclauncher.coil.AppIconFetcher.updateUserProfiles(profiles, userManager)

            var foundPrivateUser: UserHandle? = null
            var privateLocked = true

            val newPersonalApps = loadAppsForProfile(myUser, ProfileType.PERSONAL).toMutableList()

            // Fallback for personal apps if launcherApps was empty
            if (newPersonalApps.isEmpty()) {
                val pm = context.packageManager
                val packageInfoMap = pm.getInstalledPackagesCompat().associateBy { it.packageName }
                val mainIntent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
                val resolvedInfos = pm.queryIntentActivities(mainIntent, 0)
                    .distinctBy { "${it.activityInfo.packageName}/${it.activityInfo.name}" }

                for (info in resolvedInfos) {
                    val pkgName = info.activityInfo.packageName
                    val actName = info.activityInfo.name
                    val label = try { info.loadLabel(pm).toString().trim().ifEmpty { pkgName } } catch (_: Exception) { pkgName }
                    val firstSymbol = extractFirstSymbol(label)
                    val pInfo = packageInfoMap[pkgName] ?: pm.getPackageInfoCompat(pkgName)
                    val firstInstall = pInfo?.firstInstallTime ?: 0L
                    val lastUpdate = pInfo?.lastUpdateTime ?: 0L
                    newPersonalApps.add(
                        AppInfo(
                            label = label,
                            packageName = pkgName,
                            activityName = actName,
                            iconKey = "$pkgName/$actName",
                            searchChar = mapToSearchChar(firstSymbol, actionsManager.customCharMappings.value),
                            userHandle = myUser,
                            userSerialNumber = -1L,
                            profileType = ProfileType.PERSONAL,
                            firstInstallTime = firstInstall,
                            lastUpdateTime = lastUpdate,
                            firstSymbol = firstSymbol
                        )
                    )
                }
            }

            val newWorkAppsMap = mutableMapOf<UserHandle, List<AppInfo>>()
            var newPrivateApps = emptyList<AppInfo>()

            for (profile in profiles) {
                if (profile == myUser) continue
                val profileType = ProfileType.fromUserHandle(context, profile)
                val isQuiet = try { userManager?.isQuietModeEnabled(profile) ?: false } catch (_: Throwable) { false }

                if (profileType == ProfileType.PRIVATE) {
                    foundPrivateUser = profile
                    privateLocked = isQuiet
                    if (!isQuiet) {
                        newPrivateApps = loadAppsForProfile(profile, ProfileType.PRIVATE)
                    }
                } else if (profileType == ProfileType.WORK) {
                    if (!isQuiet) {
                        newWorkAppsMap[profile] = loadAppsForProfile(profile, ProfileType.WORK)
                    }
                }
            }

            synchronized(cacheLock) {
                personalAppsCache = newPersonalApps
                workAppsCache.clear()
                workAppsCache.putAll(newWorkAppsMap)
                privateAppsCache = newPrivateApps
            }

            _privateSpaceUser.value = foundPrivateUser
            _isPrivateSpaceLocked.value = privateLocked

            updateCombinedApps()
            invalidateWidgetGroupsCache()
            refreshWidgetProviderMap()

            val keysToPrewarm = (actionsManager.favorites.value + actionsManager.history.value).distinct()
            prewarmIcons(keysToPrewarm)

            // Wait for any in-flight icon pack parse before indexing colors so stock icons
            // are never committed under the icon pack's version hash (SEAM-07)
            val pendingIconPackJob = iconPackLoadJob
            if (pendingIconPackJob != null && pendingIconPackJob !== coroutineContext[Job]) {
                try { pendingIconPackJob.join() } catch (_: Throwable) {}
            }
            val currentAppsSnapshot = _apps.value
            if (currentAppsSnapshot.isNotEmpty() && safeContext.isUserUnlockedSafe()) {
                appColorManager.indexApps(
                    viewModelScope,
                    currentAppsSnapshot,
                    computeIconPackColorVersion(_selectedIconPack.value)
                )
            }

            // Skip update-time diffing and DE writes during Direct Boot (when only ~5 Direct Boot apps are visible)
            if (safeContext.isUserUnlockedSafe()) {
                // In the background without blocking app list presentation, track update timestamps
                launch(Dispatchers.IO) {
                    val personalSnapshot = synchronized(cacheLock) { personalAppsCache }
                    val prevUpdateTimes = actionsManager.loadAppUpdateTimes()
                    val isFirstTimeTracking = prevUpdateTimes.isEmpty()
                    val currentUpdateTimes = mutableMapOf<String, Long>()
                    val newlyInstalledOrUpdated = mutableListOf<Pair<String, Long>>()

                    for (app in personalSnapshot) {
                        val pkgName = app.packageName
                        if (!currentUpdateTimes.containsKey(pkgName)) {
                            val updateTime = app.lastUpdateTime
                            if (updateTime > 0L) {
                                currentUpdateTimes[pkgName] = updateTime
                            }
                        }
                    }

                    if (!isFirstTimeTracking) {
                        for (app in personalSnapshot) {
                            val pkgName = app.packageName
                            val compKey = app.componentKey
                            val updateTime = currentUpdateTimes[pkgName] ?: 0L

                            if (updateTime > 0L) {
                                val prevTime = prevUpdateTimes[pkgName]
                                if (prevTime == null || updateTime > prevTime) {
                                    newlyInstalledOrUpdated.add(compKey to updateTime)
                                }
                            }
                        }

                        if (newlyInstalledOrUpdated.isNotEmpty()) {
                            val sortedKeys = newlyInstalledOrUpdated
                                .sortedBy { it.second }
                                .map { it.first }
                            actionsManager.onAppsInstalledOrUpdated(sortedKeys)
                        }
                    } else if (actionsManager.history.value.isEmpty()) {
                        val topRecent = personalSnapshot
                            .mapNotNull { app ->
                                val pkg = app.packageName
                                val time = currentUpdateTimes[pkg] ?: 0L
                                if (time > 0L) (app.componentKey to time) else null
                            }
                            .sortedBy { it.second }
                            .takeLast(5)
                            .map { it.first }
                        if (topRecent.isNotEmpty()) {
                            actionsManager.setInitialHistory(topRecent)
                        }
                    }

                    actionsManager.saveAppUpdateTimes(currentUpdateTimes)
                }
            }
        }
    }

    /**
     * Prewarms icons for currently active favorites and recent history items,
     * strictly filtered against unlocked loaded apps so locked Private Space icons are never fetched.
     */
    fun prewarmActiveIcons() {
        val unlockedKeys = _apps.value.mapTo(HashSet()) { it.componentKey }
        if (unlockedKeys.isEmpty()) return
        val keys = (actionsManager.favorites.value + actionsManager.history.value)
            .asSequence()
            .filter { !it.startsWith("tag:") && it in unlockedKeys }
            .distinct()
            .toList()
        prewarmIcons(keys)
    }

    /**
     * Preloads favorite and recent icons asynchronously on a low-priority background dispatcher
     * so that returning to the home screen has 0ms icon pop-in delay.
     * Strictly filters against currently unlocked [_apps] keys to prevent locked Private Space cache leaks.
     */
    fun prewarmIcons(componentKeys: Collection<String>) {
        if (componentKeys.isEmpty()) return
        val unlockedKeys = _apps.value.mapTo(HashSet()) { it.componentKey }
        if (unlockedKeys.isEmpty()) return
        val allowedKeys = componentKeys
            .asSequence()
            .filter { !it.startsWith("tag:") && it in unlockedKeys }
            .distinct()
            .take(40)
            .toList()
        if (allowedKeys.isEmpty()) return
        prewarmJob?.cancel()
        prewarmJob = viewModelScope.launch(Dispatchers.IO.limitedParallelism(2)) {
            try {
                val app = getApplication<Application>()
                val imageLoader = coil3.SingletonImageLoader.get(app)
                val density = app.resources.displayMetrics.density
                val px = (48 * density).roundToInt().coerceAtLeast(1)
                for (key in allowedKeys) {
                    if (!isActive) break
                    val request = coil3.request.ImageRequest.Builder(app)
                        .data(dev.msbs.cyclauncher.coil.AppIconKey(key))
                        .size(px)
                        .build()
                    imageLoader.enqueue(request)
                }
            } catch (_: Exception) {}
        }
    }

    override fun onCleared() {
        super.onCleared()
        isCleared = true
        widgetHostDeleter = null
        prefsExecutor.shutdown()
        actionsManager.shutdown()
    }
}

/**
 * Orders a list of [AppInfo] based on a custom persisted order list of component keys.
 * Newly assigned apps not present in [customOrder] are preserved and appended at the end.
 */
fun orderTagApps(apps: List<AppInfo>, customOrder: List<String>?): List<AppInfo> {
    if (customOrder.isNullOrEmpty()) return apps
    val orderMap = customOrder.withIndex().associate { it.value to it.index }
    return apps.sortedBy { orderMap[it.componentKey] ?: Int.MAX_VALUE }
}

private fun SharedPreferences.getNullableInt(key: String): Int? {
    if (!contains(key)) return null
    val parsed = try {
        getInt(key, -1)
    } catch (_: ClassCastException) {
        (all[key] as? String)?.toIntOrNull() ?: (all[key] as? Number)?.toInt() ?: -1
    }
    return parsed.takeIf { it != -1 }
}

private fun SharedPreferences.safeGetBoolean(key: String, default: Boolean): Boolean = try {
    getBoolean(key, default)
} catch (_: ClassCastException) {
    (all[key] as? String)?.lowercase()?.toBooleanStrictOrNull() ?: default
}

private fun SharedPreferences.safeGetFloat(key: String, default: Float): Float = try {
    getFloat(key, default)
} catch (_: ClassCastException) {
    (all[key] as? String)?.toFloatOrNull()?.takeIf { it.isFinite() }
        ?: (all[key] as? Number)?.toFloat()?.takeIf { it.isFinite() }
        ?: default
}

private fun SharedPreferences.safeGetString(key: String, default: String?): String? = try {
    getString(key, default)
} catch (_: ClassCastException) {
    all[key]?.toString() ?: default
}

private fun SharedPreferences.Editor.putNullableInt(key: String, value: Int?) {
    if (value != null) putInt(key, value) else remove(key)
}

private fun PackageManager.getInstalledPackagesCompat(): List<PackageInfo> = try {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        getInstalledPackages(0)
    }
} catch (_: Throwable) {
    emptyList()
}

private fun PackageManager.getPackageInfoCompat(packageName: String): PackageInfo? = try {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        getPackageInfo(packageName, 0)
    }
} catch (_: Throwable) {
    null
}
