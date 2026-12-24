package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.model.HighlightSwipe
import dev.msbs.cyclauncher.data.ImportPreviewLoader
import dev.msbs.cyclauncher.data.AppActionsManager
import dev.msbs.cyclauncher.data.AppColorManager
import dev.msbs.cyclauncher.model.AppColorBucket
import dev.msbs.cyclauncher.utils.LocaleUtils
import dev.msbs.cyclauncher.utils.getSafeStorageContext
import dev.msbs.cyclauncher.utils.isUserUnlockedSafe
import dev.msbs.cyclauncher.data.AutoTagsPreview
import dev.msbs.cyclauncher.data.TagsBackupPreview
import dev.msbs.cyclauncher.model.AppInfo
import dev.msbs.cyclauncher.model.AppShortcut
import dev.msbs.cyclauncher.model.ProfileType
import dev.msbs.cyclauncher.model.isVisible
import dev.msbs.cyclauncher.model.selectPrewarmKeys
import dev.msbs.cyclauncher.model.FavoriteItem
import dev.msbs.cyclauncher.model.HighlightSection
import dev.msbs.cyclauncher.model.PinnedShortcutRecord
import dev.msbs.cyclauncher.model.ShortcutKey
import dev.msbs.cyclauncher.model.Tag
import dev.msbs.cyclauncher.model.canPersistShortcutPin
import dev.msbs.cyclauncher.shortcuts.ShortcutHelper
import dev.msbs.cyclauncher.icons.IconPackInfo
import dev.msbs.cyclauncher.icons.IconPackManager
import dev.msbs.cyclauncher.icons.shouldClearMissingIconPackSelection
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.PopupTheme
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor

import android.annotation.SuppressLint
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
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
 * Immutable UI snapshot for an open `AppActionMenu`, including pre-resolved contextual app shortcuts
 * so menu height never mutates while visible.
 */
@Immutable
data class ActionMenuUiState(
    val app: AppInfo,
    val offset: Offset,
    val source: String,
    val contextualShortcuts: List<AppShortcut> = emptyList()
)

/**
 * Main ViewModel for the launcher, exposing state, settings, search, and app actions.
 */
class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val safeContext = application.getSafeStorageContext()
    private val prefs: SharedPreferences by lazy {
        safeContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
    }
    private val cachePrefs: SharedPreferences by lazy {
        safeContext.getSharedPreferences("launcher_cache_prefs", Context.MODE_PRIVATE)
    }
    private val prefsExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "LauncherPrefsThread").apply { isDaemon = true }
    }
    private val prefsDispatcher = prefsExecutor.asCoroutineDispatcher()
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

    @SuppressLint("ApplySharedPref")
    private fun editPrefsCommit(action: SharedPreferences.Editor.() -> Unit) {
        if (isCleared || prefsExecutor.isShutdown) return
        try {
            prefsExecutor.execute {
                try {
                    val editor = prefs.edit()
                    editor.action()
                    editor.commit()
                } catch (_: Exception) {}
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // ViewModel already cleared
        }
    }

    /**
     * Flushes all queued preferences and storage writes synchronously to disk before process exit/relaunch.
     */
    @SuppressLint("ApplySharedPref")
    suspend fun flushPendingPersistence() {
        restoringBackup.first { !it }
        if (!isCleared && !prefsExecutor.isShutdown) {
            try {
                val future = prefsExecutor.submit {
                    try { prefs.edit(commit = true) {} } catch (_: Exception) {}
                    if (safeContext.isUserUnlockedSafe()) {
                        try { cachePrefs.edit(commit = true) {} } catch (_: Exception) {}
                    }
                }
                future.get(2L, java.util.concurrent.TimeUnit.SECONDS)
            } catch (_: Exception) {
                try { prefs.edit(commit = true) {} } catch (_: Exception) {}
                if (safeContext.isUserUnlockedSafe()) {
                    try { cachePrefs.edit(commit = true) {} } catch (_: Exception) {}
                }
            }
        } else {
            try { prefs.edit(commit = true) {} } catch (_: Exception) {}
            if (safeContext.isUserUnlockedSafe()) {
                try { cachePrefs.edit(commit = true) {} } catch (_: Exception) {}
            }
        }
        actionsManager.flushPendingWrites()
        appColorManager.flushPendingWrites()
    }

    private val actionsManager = AppActionsManager.getInstance(application)
    private val appColorManager = AppColorManager(safeContext)
    private val myUserSerial: Long by lazy {
        ShortcutHelper.resolveUserSerial(getShortcutServiceContext(), Process.myUserHandle()).coerceAtLeast(0L)
    }

    private fun getShortcutServiceContext(): Context {
        val app = getApplication<Application>()
        return if (app.isUserUnlockedSafe()) app else safeContext
    }

    val appColors: StateFlow<Map<String, AppColorBucket>> = appColorManager.appColors

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())

    private val _actionMenuState = MutableStateFlow<ActionMenuUiState?>(null)
    val actionMenuState: StateFlow<ActionMenuUiState?> = _actionMenuState.asStateFlow()

    val pinnedShortcuts: StateFlow<Map<String, PinnedShortcutRecord>> = actionsManager.pinnedShortcuts
    val pinnedShortcutKeys: StateFlow<Set<String>> = actionsManager.pinnedShortcuts
        .map { it.keys }
        .stateIn(viewModelScope, SharingStarted.Eagerly, actionsManager.pinnedShortcuts.value.keys)
    
    private val _selectedLetter = MutableStateFlow<Char?>(null)
    val selectedLetter: StateFlow<Char?> = _selectedLetter

    private val _selectedColor = MutableStateFlow<AppColorBucket?>(null)
    val selectedColor: StateFlow<AppColorBucket?> = _selectedColor

    private val _searchListAlignment = MutableStateFlow(TextAlign.Start)
    val searchListAlignment: StateFlow<TextAlign> = _searchListAlignment

    private val _handSide = MutableStateFlow(HandSide.LEFT)
    val handSide: StateFlow<HandSide> = _handSide

    private val _invertHighlightsSwipe = MutableStateFlow(false)
    val invertHighlightsSwipe = _invertHighlightsSwipe.asStateFlow()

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

    private val _compactAppMenu = MutableStateFlow(false)
    val compactAppMenu: StateFlow<Boolean> = _compactAppMenu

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

    private val _pendingLanguageChange = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val pendingLanguageChange: SharedFlow<String> = _pendingLanguageChange.asSharedFlow()

    private val _widgetLockStateVersion = MutableStateFlow(0)
    val widgetLockStateVersion: StateFlow<Int> = _widgetLockStateVersion.asStateFlow()

    private fun bumpWidgetLockStateVersion() {
        _widgetLockStateVersion.update { it + 1 }
    }

    private var iconPackLoadJob: Job? = null
    private var unlockJob: Job? = null
    @Volatile
    private var isUnlockIconPackLoading: Boolean = false
    private val wallpaperRefreshLock = Any()
    private var wallpaperRefreshJob: Job? = null
    private var wallpaperRefreshRetryingJob: Job? = null
    @Volatile
    private var wallpaperRefreshPendingRetry: Boolean = false
    @Volatile
    private var wallpaperRefreshPendingImmediateFallback: Boolean = false
    @Volatile
    private var hasResolvedWallpaperColors: Boolean = false
    @Volatile
    private var hasSettledWallpaperTheme: Boolean = false
    private var prewarmJob: Job? = null
    private var actionMenuJob: Job? = null
    private var reconcileShortcutsJob: Job? = null
    private var privateLoadJob: Job? = null
    private val workLoadJobs = mutableMapOf<UserHandle, Job>()
    private val profileJobsLock = Any()
    @Volatile
    private var profileStateGeneration: Long = 0L

    @Volatile
    private var widgetHostDeleter: ((Int) -> Unit)? = null
    private val widgetProviderMap = java.util.concurrent.ConcurrentHashMap<Int, Pair<String, Long>>()
    private val profileSerialCache = java.util.concurrent.ConcurrentHashMap<UserHandle, Long>()
    private val inFlightPinToggleKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var cachedHasLockedSecondaryProfile: Boolean = false
    private val unlockedSerials = MutableStateFlow<Set<Long>>(emptySet())
    @Volatile
    private var hasKnownPrivateSpace: Boolean = false

    @Volatile
    private var lastLoadedLocale: String? = null

    fun setWidgetHostDeleter(deleter: ((Int) -> Unit)?) {
        widgetHostDeleter = deleter
    }

    private fun getProfileSerial(user: UserHandle): Long {
        if (user == Process.myUserHandle()) return -1L
        profileSerialCache[user]?.let { return it }
        val serial = try {
            val um = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
            um?.getSerialNumberForUser(user) ?: -1L
        } catch (_: Throwable) {
            -1L
        }
        if (serial >= 0L) {
            profileSerialCache[user] = serial
        }
        return serial
    }

    private fun isProfileLockedOrQuiet(userManager: UserManager?, profile: UserHandle): Boolean {
        if (userManager == null) return true
        return try {
            userManager.isQuietModeEnabled(profile) || !userManager.isUserUnlocked(profile)
        } catch (_: RuntimeException) {
            // Access may have been revoked during the query.
            true
        }
    }

    private fun markKnownPrivateSpaceIfNeeded() {
        if (Build.VERSION.SDK_INT < 35) return
        if (!hasKnownPrivateSpace) {
            hasKnownPrivateSpace = true
            bumpWidgetLockStateVersion()
        }
        if (!safeContext.isUserUnlockedSafe()) return
        if (isCleared || prefsExecutor.isShutdown) return
        try {
            prefsExecutor.execute {
                if (!safeContext.isUserUnlockedSafe()) return@execute
                try {
                    if (!cachePrefs.getBoolean("has_known_private_space", false)) {
                        cachePrefs.edit { putBoolean("has_known_private_space", true) }
                    }
                } catch (_: Exception) {}
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {}
    }

    private fun loadWidgetProviderMapFromCache() {
        try {
            val savedKnownPrivate = cachePrefs.getBoolean("has_known_private_space", false)
            if (savedKnownPrivate && !hasKnownPrivateSpace) {
                hasKnownPrivateSpace = true
                bumpWidgetLockStateVersion()
            }
            val raw = cachePrefs.getString("widget_provider_map", null) ?: return
            val json = JSONObject(raw)
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val widgetId = key.toIntOrNull() ?: continue
                val value = json.optString(key, "")
                val sep = value.lastIndexOf('|')
                if (sep > 0 && sep < value.length - 1) {
                    val pkg = value.substring(0, sep)
                    val serial = value.substring(sep + 1).toLongOrNull() ?: continue
                    if (pkg.isNotEmpty()) {
                        widgetProviderMap[widgetId] = pkg to serial
                    }
                }
            }
        } catch (_: Exception) {}
    }

    private fun persistWidgetProviderMap() {
        if (!safeContext.isUserUnlockedSafe()) return
        if (isCleared || prefsExecutor.isShutdown) return
        val snapshot = widgetProviderMap.entries.map { it.key to it.value }
        try {
            prefsExecutor.execute {
                if (!safeContext.isUserUnlockedSafe()) return@execute
                try {
                    val json = JSONObject()
                    for ((id, entry) in snapshot) {
                        json.put(id.toString(), "${entry.first}|${entry.second}")
                    }
                    cachePrefs.edit { putString("widget_provider_map", json.toString()) }
                } catch (_: Exception) {}
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {}
    }

    private fun trackWidgetProviderInternal(widgetId: Int, info: AppWidgetProviderInfo?, persist: Boolean): Boolean {
        if (info == null) return false
        val pkg = info.provider?.packageName ?: return false
        val profile = try { info.profile } catch (_: Throwable) { null } ?: Process.myUserHandle()
        val serial = getProfileSerial(profile)
        val newEntry = pkg to serial
        val prev = widgetProviderMap.put(widgetId, newEntry)
        val changed = prev != newEntry
        if (changed && persist) {
            persistWidgetProviderMap()
        }
        return changed
    }

    fun trackWidgetProvider(widgetId: Int, info: AppWidgetProviderInfo?) {
        trackWidgetProviderInternal(widgetId, info, persist = true)
    }

    /**
     * Safe to call on the Main Thread / during Compose composition (zero secondary-profile Binder IPC).
     * Returns true when a widget's provider may currently be unavailable because the user or its profile is locked.
     */
    fun isWidgetPotentiallyLocked(widgetId: Int): Boolean {
        if (!safeContext.isUserUnlockedSafe()) return true
        val tracked = widgetProviderMap[widgetId]
        if (tracked != null) {
            val serial = tracked.second
            if (serial >= 0L) {
                if (serial !in unlockedSerials.value) return true
                val privateUser = _privateSpaceUser.value
                if (privateUser != null && _isPrivateSpaceLocked.value && profileSerialCache[privateUser] == serial) {
                    return true
                }
                return false
            }
            return false
        }
        val privateSpacePotentiallyLocked =
            Build.VERSION.SDK_INT >= 35 &&
                (_privateSpaceUser.value != null || hasKnownPrivateSpace) &&
                _isPrivateSpaceLocked.value
        return cachedHasLockedSecondaryProfile || privateSpacePotentiallyLocked
    }

    fun onLocaleChangedIfNeeded(config: Configuration) {
        val currentLocale = try {
            config.locales.toLanguageTags()
        } catch (_: Throwable) {
            Locale.getDefault().toLanguageTag()
        }
        if (lastLoadedLocale != null && lastLoadedLocale != currentLocale) {
            lastLoadedLocale = currentLocale
            ShortcutHelper.invalidateAllContextualCaches()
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
        synchronized(profileJobsLock) {
            loadAppsJob?.cancel()
            loadAppsJob = null
        }
        iconPackLoadJob?.cancel()
        iconPackLoadJob = null
        unlockJob?.cancel()
        unlockJob = viewModelScope.launch(Dispatchers.IO) {
            var completed = false
            try {
                application.getSafeStorageContext()
                loadWidgetProviderMapFromCache()
                bumpWidgetLockStateVersion()
                actionsManager.reloadFromPrefs()
                appColorManager.reloadFromPrefs()
                val migratedLang = LocaleUtils.getPersistedLanguageCode(safeContext)
                if (migratedLang.isNotBlank()) {
                    val currentLang = try {
                        getApplication<Application>().resources.configuration.locales[0]?.language
                    } catch (_: Throwable) {
                        Locale.getDefault().language
                    }
                    val targetLang = Locale.forLanguageTag(migratedLang).language
                    if (targetLang.isNotBlank() && !targetLang.equals(currentLang, ignoreCase = true)) {
                        _pendingLanguageChange.tryEmit(migratedLang)
                    }
                }
                withContext(Dispatchers.Main) {
                    reloadSettingsInternal(reloadIconPack = false)
                    refreshDynamicWallpaperColor(application, allowRetry = true)
                }
                isUnlockIconPackLoading = true
                try {
                    val savedIconPack = prefs.safeGetString("icon_pack_package", null)?.takeIf { it.isNotBlank() }
                    _selectedIconPack.value = savedIconPack
                    _systemIconPackPackage.value = IconPackManager.getSystemIconPackPackage(safeContext)
                    _installedIconPacks.value = IconPackManager.getInstalledIconPacks(safeContext)
                    loadIconPackWithBootRetry(savedIconPack, forceReload = true)
                    try {
                        val imageLoader = coil3.SingletonImageLoader.get(application)
                        imageLoader.memoryCache?.clear()
                    } catch (_: Exception) {}
                    _iconPackVersion.value = _iconPackVersion.value + 1L
                } finally {
                    isUnlockIconPackLoading = false
                }
                refreshApps(force = true)
                reconcilePinnedShortcutsAsync()
                completed = true
            } finally {
                if (!completed) {
                    synchronized(unlockLock) {
                        userUnlockedHandled = false
                    }
                }
            }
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

    private fun evictPrivateProfileData(user: UserHandle, userManager: UserManager?) {
        val serial = profileSerialCache[user] ?: try {
            userManager?.getSerialNumberForUser(user) ?: -1L
        } catch (_: Throwable) {
            -1L
        }
        val suffixes = mutableListOf(user.hashCode().toString())
        if (serial >= 0L) {
            suffixes.add(serial.toString())
            ShortcutHelper.invalidateContextualCacheForProfile(serial)
        }
        appColorManager.removeProfileKeys(suffixes)
        try {
            val app = getApplication<Application>()
            val imageLoader = coil3.SingletonImageLoader.get(app)
            dev.msbs.cyclauncher.coil.AppIconFetcher.evictProfileIcons(imageLoader, suffixes)
            ShortcutHelper.evictShortcutMemoryCacheByTokens(app, suffixes)
        } catch (_: Exception) {}
    }

    private fun evictWorkProfileData(user: UserHandle, userManager: UserManager?) {
        val serial = profileSerialCache[user] ?: try {
            userManager?.getSerialNumberForUser(user) ?: -1L
        } catch (_: Throwable) {
            -1L
        }
        val suffixes = mutableListOf(user.hashCode().toString())
        if (serial >= 0L) {
            suffixes.add(serial.toString())
            ShortcutHelper.invalidateContextualCacheForProfile(serial)
        }
        try {
            val app = getApplication<Application>()
            val imageLoader = coil3.SingletonImageLoader.get(app)
            dev.msbs.cyclauncher.coil.AppIconFetcher.evictProfileIcons(imageLoader, suffixes)
            ShortcutHelper.evictShortcutMemoryCacheByTokens(app, suffixes)
        } catch (_: Exception) {}
    }

    fun onProfileRemoved(user: UserHandle) {
        val serial = profileSerialCache.remove(user) ?: ShortcutHelper.resolveUserSerial(getShortcutServiceContext(), user)
        unlockedSerials.update { it - serial }
        onProfileAddedOrRemoved()
        if (user == Process.myUserHandle() || serial < 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            ShortcutHelper.clearOsPinRestrictionForProfile(serial)
            ShortcutHelper.invalidateContextualCacheForProfile(serial)
            actionsManager.removeProfileShortcuts(serial)
            val tokens = listOf(serial.toString(), user.hashCode().toString())
            appColorManager.removeProfileKeys(tokens)
            try {
                val app = getApplication<Application>()
                val imageLoader = coil3.SingletonImageLoader.get(app)
                dev.msbs.cyclauncher.coil.AppIconFetcher.evictProfileIcons(imageLoader, tokens)
                ShortcutHelper.evictShortcutMemoryCacheByTokens(app, tokens)
            } catch (_: Exception) {}
        }
    }

    private fun currentLoadedPackageNames(): Set<String> =
        _apps.value.asSequence().filter { !it.isPinnedShortcut }.map { it.packageName }.toHashSet()

    private suspend fun loadIconPackWithBootRetry(targetPackage: String?, forceReload: Boolean) {
        IconPackManager.loadIconPack(safeContext, targetPackage, forceReload = forceReload)
        if (targetPackage.isNullOrBlank() ||
            IconPackManager.activePackageName == targetPackage ||
            !safeContext.isUserUnlockedSafe()
        ) {
            return
        }
        for (waitMs in longArrayOf(500L, 1500L)) {
            delay(waitMs)
            if (!currentCoroutineContext().isActive) return
            if (_selectedIconPack.value != targetPackage ||
                IconPackManager.activePackageName == targetPackage ||
                !safeContext.isUserUnlockedSafe()
            ) {
                return
            }
            if (IconPackManager.isPackageConfirmedUninstalled(safeContext, targetPackage)) {
                return
            }
            IconPackManager.loadIconPack(safeContext, targetPackage, forceReload = true)
            if (IconPackManager.activePackageName == targetPackage) {
                return
            }
        }
    }

    private suspend fun reloadIconPackForSecondaryProfileChange() {
        val selectedPack = _selectedIconPack.value
        if (selectedPack == null && IconPackManager.activePackageName == null) return
        val genBefore = IconPackManager.packGeneration
        loadIconPackWithBootRetry(selectedPack, forceReload = true)
        if (IconPackManager.packGeneration != genBefore) {
            try {
                val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                imageLoader.memoryCache?.clear()
            } catch (_: Exception) {}
            _iconPackVersion.value = _iconPackVersion.value + 1L
        }
    }

    fun onProfileAddedOrRemoved() {
        synchronized(profileJobsLock) {
            profileStateGeneration += 1L
            privateLoadJob?.cancel()
            privateLoadJob = null
            workLoadJobs.values.forEach { it.cancel() }
            workLoadJobs.clear()
        }
        invalidateWidgetGroupsCache()
        refreshApps(force = true)
    }

    fun onProfileAvailabilityChanged(user: UserHandle, isAvailable: Boolean, forceState: Boolean = false) {
        val profileType = ProfileType.fromUserHandle(safeContext, user)
        val userManager = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
        val effectiveAvailable = if (forceState) isAvailable else !isProfileLockedOrQuiet(userManager, user)

        // A per-profile load invalidates the current full scan. Never strand the personal
        // list on cold start or cancel another profile's only outstanding unlock scan.
        fun needsFullScanLocked() = personalAppsCache.isEmpty() || loadAppsJob?.isCompleted == false ||
            (profileType != ProfileType.PRIVATE && privateLoadJob?.isCompleted == false) ||
            workLoadJobs.any { (handle, job) -> handle != user && !job.isCompleted }

        var restartScan = false
        if (profileType == ProfileType.PRIVATE) {
            markKnownPrivateSpaceIfNeeded()
            val prevLocked = _isPrivateSpaceLocked.value
            if (!effectiveAvailable) {
                prewarmJob?.cancel()
                synchronized(profileJobsLock) {
                    restartScan = needsFullScanLocked()
                    _isPrivateSpaceLocked.value = true
                    _privateSpaceUser.value = user
                    profileStateGeneration += 1L
                    loadAppsJob?.cancel()
                    loadAppsJob = null
                    privateLoadJob?.cancel()
                    privateLoadJob = null
                }
                cachedHasLockedSecondaryProfile = true
                profileSerialCache[user]?.let { serial ->
                    unlockedSerials.update { it - serial }
                }
                bumpWidgetLockStateVersion()
                synchronized(cacheLock) {
                    privateAppsCache = emptyList()
                }
                updateCombinedApps()
                invalidateWidgetGroupsCache()
                evictPrivateProfileData(user, userManager)
            } else {
                if (prevLocked) {
                    bumpWidgetLockStateVersion()
                }
                val eventGen: Long
                val jobToStart: Job
                synchronized(profileJobsLock) {
                    if (needsFullScanLocked()) {
                        refreshApps(force = true)
                        return
                    }
                    profileStateGeneration += 1L
                    eventGen = profileStateGeneration
                    _privateSpaceUser.value = user
                    _isPrivateSpaceLocked.value = false
                    privateLoadJob?.cancel()
                    val job = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                        if (!isActive || _isPrivateSpaceLocked.value || profileStateGeneration != eventGen) return@launch
                        reloadIconPackForSecondaryProfileChange()
                        if (!isActive || _isPrivateSpaceLocked.value || profileStateGeneration != eventGen) return@launch
                        val loaded = loadAppsForProfile(user, ProfileType.PRIVATE)
                        if (!isActive || _isPrivateSpaceLocked.value || profileStateGeneration != eventGen ||
                            isProfileLockedOrQuiet(userManager, user)
                        ) {
                            return@launch
                        }
                        synchronized(profileJobsLock) {
                            if (!isActive || profileStateGeneration != eventGen) return@launch
                            synchronized(cacheLock) { privateAppsCache = loaded }
                        }
                        refreshSecondaryProfileLockCache(userManager)
                        updateCombinedApps()
                        invalidateWidgetGroupsCache()
                        refreshWidgetProviderMap()
                        bumpWidgetLockStateVersion()
                        val privateShortcuts = buildUnlockedShortcutAppsForProfile(ProfileType.PRIVATE, user, loaded)
                        val keysToPrewarm = (loaded + privateShortcuts).map { it.componentKey }
                        prewarmIcons(keysToPrewarm)
                        appColorManager.indexApps(
                            scope = viewModelScope,
                            apps = loaded + privateShortcuts,
                            iconPackVersion = computeIconPackColorVersion(_selectedIconPack.value),
                            pruneMissing = false
                        )
                        reconcilePinnedShortcutsAsync()
                    }
                    privateLoadJob = job
                    jobToStart = job
                }
                jobToStart.start()
            }
        } else if (profileType == ProfileType.WORK) {
            if (!effectiveAvailable) {
                synchronized(profileJobsLock) {
                    restartScan = needsFullScanLocked()
                    profileStateGeneration += 1L
                    loadAppsJob?.cancel()
                    loadAppsJob = null
                    workLoadJobs.remove(user)?.cancel()
                }
                cachedHasLockedSecondaryProfile = true
                profileSerialCache[user]?.let { serial ->
                    unlockedSerials.update { it - serial }
                }
                bumpWidgetLockStateVersion()
                synchronized(cacheLock) {
                    workAppsCache.remove(user)
                }
                updateCombinedApps()
                invalidateWidgetGroupsCache()
                evictWorkProfileData(user, userManager)
            } else {
                val eventGen: Long
                val jobToStart: Job
                synchronized(profileJobsLock) {
                    if (needsFullScanLocked()) {
                        refreshApps(force = true)
                        return
                    }
                    profileStateGeneration += 1L
                    eventGen = profileStateGeneration
                    workLoadJobs[user]?.cancel()
                    val job = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                        if (!isActive || profileStateGeneration != eventGen) return@launch
                        reloadIconPackForSecondaryProfileChange()
                        if (!isActive || profileStateGeneration != eventGen) return@launch
                        val loaded = loadAppsForProfile(user, ProfileType.WORK)
                        if (!isActive || profileStateGeneration != eventGen ||
                            isProfileLockedOrQuiet(userManager, user)
                        ) {
                            return@launch
                        }
                        synchronized(profileJobsLock) {
                            if (!isActive || profileStateGeneration != eventGen) return@launch
                            synchronized(cacheLock) { workAppsCache[user] = loaded }
                        }
                        refreshSecondaryProfileLockCache(userManager)
                        updateCombinedApps()
                        invalidateWidgetGroupsCache()
                        refreshWidgetProviderMap()
                        bumpWidgetLockStateVersion()
                        val workShortcuts = buildUnlockedShortcutAppsForProfile(ProfileType.WORK, user, loaded)
                        appColorManager.indexApps(
                            scope = viewModelScope,
                            apps = loaded + workShortcuts,
                            iconPackVersion = computeIconPackColorVersion(_selectedIconPack.value),
                            pruneMissing = false
                        )
                        reconcilePinnedShortcutsAsync()
                    }
                    workLoadJobs[user] = job
                    jobToStart = job
                }
                jobToStart.start()
            }
        }
        if (restartScan) refreshApps(force = true)
    }

    fun checkProfileStateAsync(onStateChanged: (() -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val userManager = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager ?: return@launch
                val myUser = Process.myUserHandle()
                val profiles = try { userManager.userProfiles } catch (_: Throwable) { emptyList() }
                refreshSecondaryProfileLockCache(userManager)

                var stateChanged = false

                // 1. Inspect Private Space state (added, removed, locked, or unlocked)
                val foundPrivateHandle = profiles.firstOrNull {
                    it != myUser && ProfileType.fromUserHandle(safeContext, it) == ProfileType.PRIVATE
                }
                val prevPrivateUser = _privateSpaceUser.value
                if (prevPrivateUser != null && foundPrivateHandle == null) {
                    synchronized(profileJobsLock) {
                        profileStateGeneration += 1L
                        loadAppsJob?.cancel()
                        loadAppsJob = null
                        privateLoadJob?.cancel()
                        privateLoadJob = null
                    }
                    val wasUnlocked = !_isPrivateSpaceLocked.value
                    _privateSpaceUser.value = null
                    _isPrivateSpaceLocked.value = true
                    if (wasUnlocked) {
                        bumpWidgetLockStateVersion()
                    }
                    synchronized(cacheLock) {
                        privateAppsCache = emptyList()
                    }
                    updateCombinedApps()
                    invalidateWidgetGroupsCache()
                    evictPrivateProfileData(prevPrivateUser, userManager)
                    stateChanged = true
                } else if (foundPrivateHandle != null) {
                    markKnownPrivateSpaceIfNeeded()
                    val isLocked = isProfileLockedOrQuiet(userManager, foundPrivateHandle)
                    if (prevPrivateUser != foundPrivateHandle || isLocked != _isPrivateSpaceLocked.value) {
                        onProfileAvailabilityChanged(foundPrivateHandle, isAvailable = !isLocked)
                        stateChanged = true
                    }
                }

                // 2. Inspect Work Profiles (added, removed, quiet/locked, or unlocked)
                val currentWorkProfiles = profiles.filter {
                    it != myUser && ProfileType.fromUserHandle(safeContext, it) == ProfileType.WORK
                }.toSet()
                val cachedWorkUsers = synchronized(cacheLock) { workAppsCache.keys.toSet() }
                val removedWorkUsers = cachedWorkUsers - currentWorkProfiles
                if (removedWorkUsers.isNotEmpty()) {
                    synchronized(profileJobsLock) {
                        profileStateGeneration += 1L
                        for (removed in removedWorkUsers) {
                            workLoadJobs.remove(removed)?.cancel()
                        }
                    }
                    synchronized(cacheLock) {
                        for (removed in removedWorkUsers) {
                            workAppsCache.remove(removed)
                        }
                    }
                    updateCombinedApps()
                    invalidateWidgetGroupsCache()
                    for (removed in removedWorkUsers) {
                        evictWorkProfileData(removed, userManager)
                    }
                    stateChanged = true
                }
                for (workUser in currentWorkProfiles) {
                    val isLocked = isProfileLockedOrQuiet(userManager, workUser)
                    val isLoaded = workUser in cachedWorkUsers
                    if (isLocked && isLoaded) {
                        onProfileAvailabilityChanged(workUser, isAvailable = false)
                        stateChanged = true
                    } else if (!isLocked && !isLoaded) {
                        onProfileAvailabilityChanged(workUser, isAvailable = true)
                        stateChanged = true
                    }
                }

                if (stateChanged) {
                    onStateChanged?.invoke()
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
        dismissActionMenu()
        dismissImportPreviews()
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

    /**
     * Opens `AppActionMenu` for [app] at [offset], resolving contextual app shortcuts off the main thread
     * with an in-memory cache fast path and a bounded `45ms` pre-open IO timeout to prevent layout jumps.
     */
    fun openActionMenu(app: AppInfo, offset: Offset, source: String) {
        actionMenuJob?.cancel()
        actionMenuJob = null

        if (app.isPinnedShortcut) {
            _actionMenuState.value = ActionMenuUiState(
                app = app,
                offset = offset,
                source = source,
                contextualShortcuts = emptyList()
            )
            return
        }

        val shortcutContext = getShortcutServiceContext()
        val cached = ShortcutHelper.getCachedContextualShortcuts(
            context = shortcutContext,
            packageName = app.packageName,
            activityName = app.activityName,
            userHandle = app.userHandle
        )
        if (cached != null) {
            _actionMenuState.value = ActionMenuUiState(
                app = app,
                offset = offset,
                source = source,
                contextualShortcuts = cached
            )
            return
        }

        actionMenuJob = viewModelScope.launch(Dispatchers.Main.immediate) {
            val queryDeferred = viewModelScope.async(Dispatchers.IO) {
                ShortcutHelper.queryContextualShortcuts(
                    context = shortcutContext,
                    packageName = app.packageName,
                    activityName = app.activityName,
                    userHandle = app.userHandle
                )
            }
            val shortcuts = withTimeoutOrNull(45L) { queryDeferred.await() } ?: emptyList()
            if (isActive && (app.profileType == ProfileType.PERSONAL ||
                    apps.value.any { it.componentKey == app.componentKey && it.userHandle == app.userHandle })
            ) {
                _actionMenuState.value = ActionMenuUiState(
                    app = app,
                    offset = offset,
                    source = source,
                    contextualShortcuts = shortcuts
                )
            }
        }
    }

    fun dismissActionMenu() {
        actionMenuJob?.cancel()
        actionMenuJob = null
        _actionMenuState.value = null
    }

    fun getPinnedShortcut(shortcutKey: String): PinnedShortcutRecord? {
        return actionsManager.getPinnedShortcut(shortcutKey)
    }

    /**
     * Resolves the active [UserHandle] for a shortcut's [userSerialNumber] using live ViewModel
     * profile state first (without ever returning a locked Private Space handle) and falling back
     * to [ShortcutHelper.resolveUserHandleForSerial].
     */
    fun resolveUserHandleForShortcut(
        userSerialNumber: Long,
        profileType: ProfileType? = null
    ): UserHandle? {
        if (userSerialNumber < 0L) return null
        val shortcutContext = getShortcutServiceContext()
        val myUser = Process.myUserHandle()
        if (profileType == ProfileType.PERSONAL || userSerialNumber == myUserSerial) {
            return if (userSerialNumber == myUserSerial) myUser else null
        }

        val activePrivate = _privateSpaceUser.value
        if (activePrivate != null && !_isPrivateSpaceLocked.value) {
            val privateSerial = profileSerialCache[activePrivate]
                ?: ShortcutHelper.resolveUserSerial(shortcutContext, activePrivate).takeIf { it >= 0L }?.also {
                    profileSerialCache[activePrivate] = it
                }
            if (privateSerial == userSerialNumber) {
                return activePrivate
            }
        }

        if (profileType == ProfileType.PRIVATE) {
            if (_isPrivateSpaceLocked.value) return null
            val resolved = ShortcutHelper.resolveUserHandleForSerial(shortcutContext, userSerialNumber)
            return if (resolved != null && ProfileType.fromUserHandle(shortcutContext, resolved) == ProfileType.PRIVATE) {
                resolved
            } else {
                null
            }
        }

        for ((handle, serial) in profileSerialCache) {
            if (serial == userSerialNumber &&
                handle != activePrivate &&
                ProfileType.fromUserHandle(shortcutContext, handle) != ProfileType.PRIVATE
            ) {
                return handle
            }
        }

        val resolved = ShortcutHelper.resolveUserHandleForSerial(shortcutContext, userSerialNumber) ?: return null
        if (_isPrivateSpaceLocked.value && ProfileType.fromUserHandle(shortcutContext, resolved) == ProfileType.PRIVATE) {
            return null
        }
        return resolved
    }

    /**
     * Toggles the pinned state of a contextual [shortcut] in-place (used by the PushPin button inside `AppActionMenu`).
     */
    fun togglePinShortcut(shortcut: AppShortcut) {
        if (!inFlightPinToggleKeys.add(shortcut.shortcutKey)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (actionsManager.isPinnedShortcut(shortcut.shortcutKey)) {
                    unpinShortcutInternal(shortcut.shortcutKey)
                    return@launch
                }

                val shortcutContext = getShortcutServiceContext()
                val targetUser = resolveUserHandleForShortcut(shortcut.userSerialNumber, shortcut.profileType)
                if (targetUser == null ||
                    !ShortcutHelper.isProfileAvailableForShortcuts(shortcutContext, targetUser) ||
                    !ShortcutHelper.hasShortcutHostPermissionSafe(shortcutContext)
                ) {
                    showToastRes(R.string.toast_shortcut_pin_failed)
                    return@launch
                }

                val resolvedProfileType = ProfileType.fromUserHandle(shortcutContext, targetUser)
                if (resolvedProfileType == ProfileType.PRIVATE && _isPrivateSpaceLocked.value) {
                    showToastRes(R.string.toast_shortcut_pin_failed)
                    return@launch
                }
                if (targetUser != Process.myUserHandle() && shortcut.userSerialNumber >= 0L) {
                    profileSerialCache[targetUser] = shortcut.userSerialNumber
                }

                val existingIds = actionsManager.getPinnedShortcutIdsForPackage(shortcut.userSerialNumber, shortcut.packageName)
                val osSyncResult = ShortcutHelper.syncOsPinnedShortcutsForPackageWithResult(
                    context = shortcutContext,
                    packageName = shortcut.packageName,
                    userHandle = targetUser,
                    persistedDesiredIds = existingIds,
                    addedId = shortcut.shortcutId
                )

                val live = ShortcutHelper.queryShortcutMetadata(
                    context = shortcutContext,
                    packageName = shortcut.packageName,
                    shortcutId = shortcut.shortcutId,
                    userHandle = targetUser
                )
                val canPersist = canPersistShortcutPin(
                    osPinSucceeded = osSyncResult == ShortcutHelper.SyncOsPinResult.SUCCESS,
                    osPinRestrictedByPolicy = osSyncResult == ShortcutHelper.SyncOsPinResult.OS_POLICY_RESTRICTED,
                    profileType = resolvedProfileType,
                    hasLiveVerifiedShortcut = live != null,
                    isLiveShortcutEnabled = live?.isEnabled == true
                )
                if (!canPersist) {
                    showToastRes(R.string.toast_shortcut_pin_failed)
                    return@launch
                }

                val record = PinnedShortcutRecord(
                    shortcutKey = shortcut.shortcutKey,
                    packageName = shortcut.packageName,
                    shortcutId = shortcut.shortcutId,
                    userSerialNumber = shortcut.userSerialNumber,
                    profileType = resolvedProfileType,
                    shortLabel = live?.shortLabel ?: shortcut.shortLabel,
                    longLabel = live?.longLabel ?: shortcut.longLabel,
                    parentActivityName = live?.parentActivityName,
                    isEnabled = live?.isEnabled ?: true,
                    disabledMessage = live?.disabledMessage,
                    pinnedAtMillis = System.currentTimeMillis()
                )
                val persistResult = actionsManager.pinShortcutRecord(record, addToFavorites = true)

                val projected = projectSingleShortcutToAppInfo(
                    record = record,
                    installedApps = _apps.value,
                    customLabels = actionsManager.customLabels.value,
                    customMappings = actionsManager.customCharMappings.value,
                    resolvedUserHandle = targetUser
                )
                if (shortcutContext.isUserUnlockedSafe() &&
                    ShortcutHelper.isProfileAvailableForShortcuts(shortcutContext, targetUser) &&
                    !(record.profileType == ProfileType.PRIVATE && _isPrivateSpaceLocked.value)
                ) {
                    appColorManager.indexApps(
                        scope = viewModelScope,
                        apps = listOf(projected),
                        iconPackVersion = computeIconPackColorVersion(_selectedIconPack.value),
                        pruneMissing = false
                    )
                }
                prewarmIcons(listOf(record.shortcutKey))

                if (persistResult.favoritesFull) {
                    showToastRes(R.string.toast_shortcut_pinned_favorites_full, persistResult.displayLabel)
                } else {
                    showToastRes(R.string.toast_shortcut_pinned, persistResult.displayLabel)
                }
            } finally {
                inFlightPinToggleKeys.remove(shortcut.shortcutKey)
            }
        }
    }

    /**
     * Permanently unpins a shortcut from storage, Favorites, History, Tags, Colors, Coil cache,
     * and reconciles the OS pinned shortcut set for `(packageName, user)`.
     */
    fun unpinShortcut(shortcutKey: String) {
        viewModelScope.launch(Dispatchers.IO) {
            unpinShortcutInternal(shortcutKey)
        }
    }

    private fun unpinShortcutInternal(shortcutKey: String) {
        val displayLabel = actionsManager.customLabels.value[shortcutKey]?.takeIf { it.isNotBlank() }
            ?: actionsManager.getPinnedShortcut(shortcutKey)?.shortLabel
        val removed = actionsManager.unpinShortcutRecord(shortcutKey) ?: return

        appColorManager.removeKey(shortcutKey)
        ShortcutHelper.evictShortcutMemoryCache(getApplication(), shortcutKey = shortcutKey)

        val shortcutContext = getShortcutServiceContext()
        val remainingIds = actionsManager.getPinnedShortcutIdsForPackage(removed.userSerialNumber, removed.packageName)
        val targetUser = resolveUserHandleForShortcut(removed.userSerialNumber, removed.profileType)
        if (targetUser != null && !ShortcutHelper.isOsPinRestrictedForProfile(removed.userSerialNumber, removed.profileType)) {
            ShortcutHelper.syncOsPinnedShortcutsForPackageWithResult(
                context = shortcutContext,
                packageName = removed.packageName,
                userHandle = targetUser,
                persistedDesiredIds = remainingIds,
                removedId = removed.shortcutId
            )
        }

        showToastRes(R.string.toast_shortcut_unpinned, displayLabel ?: removed.shortLabel)
    }

    /**
     * Handles `LauncherApps.Callback.onShortcutsChanged` off-thread: invalidates caches, refreshes
     * live metadata for pinned shortcuts belonging to `(packageName, user)`, and re-indexes colors.
     */
    fun onShortcutsChanged(packageName: String, user: UserHandle) {
        viewModelScope.launch(Dispatchers.IO) {
            val shortcutContext = getShortcutServiceContext()
            val refreshed = ShortcutHelper.handleShortcutsChanged(
                context = shortcutContext,
                packageName = packageName,
                userHandle = user,
                actionsManager = actionsManager,
                appColorManager = appColorManager
            )
            if (refreshed && shortcutContext.isUserUnlockedSafe() && ShortcutHelper.isProfileAvailableForShortcuts(shortcutContext, user)) {
                val serial = ShortcutHelper.resolveUserSerial(shortcutContext, user)
                if (serial >= 0L) {
                    val records = actionsManager.getPinnedShortcutsForPackage(serial, packageName)
                    if (records.isNotEmpty()) {
                        val installed = _apps.value
                        val customLabels = actionsManager.customLabels.value
                        val customMappings = actionsManager.customCharMappings.value
                        val projected = records.map { rec ->
                            projectSingleShortcutToAppInfo(rec, installed, customLabels, customMappings, user)
                        }
                        appColorManager.indexApps(
                            scope = viewModelScope,
                            apps = projected,
                            iconPackVersion = computeIconPackColorVersion(_selectedIconPack.value),
                            pruneMissing = false
                        )
                    }
                }
            }
        }
    }

    /**
     * Reconciles all persisted pinned shortcuts against live OS state on `Dispatchers.IO`.
     */
    fun reconcilePinnedShortcutsAsync() {
        reconcileShortcutsJob?.cancel()
        reconcileShortcutsJob = viewModelScope.launch(Dispatchers.IO) {
            val shortcutContext = getShortcutServiceContext()
            if (!shortcutContext.isUserUnlockedSafe()) return@launch
            ShortcutHelper.reconcileAllPinnedShortcuts(
                context = shortcutContext,
                actionsManager = actionsManager,
                activePrivateUser = _privateSpaceUser.value,
                isPrivateSpaceLocked = _isPrivateSpaceLocked.value,
                onRemovedKeys = { removedKeys ->
                    appColorManager.removeKeys(removedKeys)
                    val app = getApplication<Application>()
                    for (key in removedKeys) {
                        ShortcutHelper.evictShortcutMemoryCache(app, shortcutKey = key)
                    }
                }
            )
        }
    }

    private fun projectSingleShortcutToAppInfo(
        record: PinnedShortcutRecord,
        installedApps: List<AppInfo>,
        customLabels: Map<String, String>,
        customMappings: Map<String, Char>,
        resolvedUserHandle: UserHandle
    ): AppInfo {
        val effectiveLabel = customLabels[record.shortcutKey]?.takeIf { it.isNotBlank() } ?: record.shortLabel
        val symbol = extractFirstSymbol(effectiveLabel)
        val searchChar = mapToSearchChar(symbol, customMappings)
        val parentAppLabel = installedApps.firstOrNull {
            !it.isPinnedShortcut && it.profileType == record.profileType && it.packageName == record.packageName
        }?.label ?: installedApps.firstOrNull {
            !it.isPinnedShortcut && it.packageName == record.packageName
        }?.label
        return AppInfo(
            label = effectiveLabel,
            packageName = record.packageName,
            activityName = "",
            iconKey = record.shortcutKey,
            searchChar = searchChar,
            userHandle = resolvedUserHandle,
            userSerialNumber = record.userSerialNumber,
            profileType = record.profileType,
            firstInstallTime = 0L,
            lastUpdateTime = 0L,
            firstSymbol = symbol,
            shortcutId = record.shortcutId,
            shortcutKey = record.shortcutKey,
            parentActivityName = record.parentActivityName,
            isEnabled = record.isEnabled,
            disabledMessage = record.disabledMessage,
            parentAppLabel = parentAppLabel
        )
    }

    private fun projectVisiblePinnedShortcuts(
        installedApps: List<AppInfo>,
        pinnedMap: Map<String, PinnedShortcutRecord>,
        isPrivateLocked: Boolean,
        privateUser: UserHandle?,
        customLabels: Map<String, String>,
        customMappings: Map<String, Char>,
        unlockedOnly: Boolean = false,
        availableSerials: Set<Long> = unlockedSerials.value
    ): List<AppInfo> {
        if (pinnedMap.isEmpty()) return emptyList()
        val myUser = Process.myUserHandle()
        val serialToUser = HashMap<Long, UserHandle>()
        serialToUser[myUserSerial] = myUser
        for ((handle, serial) in profileSerialCache) {
            if (serial >= 0L) serialToUser[serial] = handle
        }
        val parentLabelByProfilePkg = HashMap<Pair<ProfileType, String>, String>(installedApps.size)
        val parentLabelByPkg = HashMap<String, String>(installedApps.size)
        for (app in installedApps) {
            if (app.isPinnedShortcut) continue
            parentLabelByProfilePkg.putIfAbsent(app.profileType to app.packageName, app.label)
            parentLabelByPkg.putIfAbsent(app.packageName, app.label)
            if (app.userSerialNumber >= 0L) {
                serialToUser.putIfAbsent(app.userSerialNumber, app.userHandle)
            }
        }

        val shortcutContext = getShortcutServiceContext()
        val privateSerial = privateUser?.let { profileSerialCache[it] }
        val isPrimaryUnlocked = !unlockedOnly || shortcutContext.isUserUnlockedSafe()
        val projected = ArrayList<AppInfo>(pinnedMap.size)

        for (record in pinnedMap.values) {
            if (!record.profileType.isVisible(record.userSerialNumber, availableSerials, privateSerial, isPrivateLocked)) continue
            if (record.profileType == ProfileType.PERSONAL && !isPrimaryUnlocked) continue

            val resolvedUser = when (record.profileType) {
                ProfileType.PERSONAL -> myUser
                ProfileType.PRIVATE -> privateUser ?: continue
                ProfileType.WORK -> serialToUser[record.userSerialNumber]
                    ?: ShortcutHelper.resolveUserHandleForSerial(shortcutContext, record.userSerialNumber)
                    ?: continue
            }

            val effectiveLabel = customLabels[record.shortcutKey]?.takeIf { it.isNotBlank() } ?: record.shortLabel
            val symbol = extractFirstSymbol(effectiveLabel)
            val searchChar = mapToSearchChar(symbol, customMappings)
            val parentLabel = parentLabelByProfilePkg[record.profileType to record.packageName]
                ?: parentLabelByPkg[record.packageName]

            projected.add(
                AppInfo(
                    label = effectiveLabel,
                    packageName = record.packageName,
                    activityName = "",
                    iconKey = record.shortcutKey,
                    searchChar = searchChar,
                    userHandle = resolvedUser,
                    userSerialNumber = record.userSerialNumber,
                    profileType = record.profileType,
                    firstInstallTime = 0L,
                    lastUpdateTime = 0L,
                    firstSymbol = symbol,
                    shortcutId = record.shortcutId,
                    shortcutKey = record.shortcutKey,
                    parentActivityName = record.parentActivityName,
                    isEnabled = record.isEnabled,
                    disabledMessage = record.disabledMessage,
                    parentAppLabel = parentLabel
                )
            )
        }
        return projected
    }

    private fun buildUnlockedShortcutAppsForProfile(
        profileType: ProfileType,
        user: UserHandle,
        installedProfileApps: List<AppInfo>
    ): List<AppInfo> {
        val serial = profileSerialCache[user] ?: ShortcutHelper.resolveUserSerial(getShortcutServiceContext(), user)
        if (serial < 0L) return emptyList()
        val pinned = actionsManager.pinnedShortcuts.value
        if (pinned.isEmpty()) return emptyList()
        val customLabels = actionsManager.customLabels.value
        val customMappings = actionsManager.customCharMappings.value
        val result = mutableListOf<AppInfo>()
        for (record in pinned.values) {
            if (record.profileType == profileType && record.userSerialNumber == serial) {
                result.add(projectSingleShortcutToAppInfo(record, installedProfileApps, customLabels, customMappings, user))
            }
        }
        return result
    }

    private fun buildIndexableAppsSnapshot(installedApps: List<AppInfo>): List<AppInfo> {
        val shortcuts = projectVisiblePinnedShortcuts(
            installedApps = installedApps,
            pinnedMap = actionsManager.pinnedShortcuts.value,
            isPrivateLocked = _isPrivateSpaceLocked.value,
            privateUser = _privateSpaceUser.value,
            customLabels = actionsManager.customLabels.value,
            customMappings = actionsManager.customCharMappings.value,
            unlockedOnly = true
        )
        return if (shortcuts.isEmpty()) installedApps else installedApps + shortcuts
    }

    private data class AppsProjectionInputs(
        val installedApps: List<AppInfo>,
        val pinnedShortcuts: Map<String, PinnedShortcutRecord>,
        val isPrivateLocked: Boolean,
        val privateUser: UserHandle?,
        val availableSerials: Set<Long>
    )

    val apps: StateFlow<List<AppInfo>> = combine(
        combine(_apps, actionsManager.pinnedShortcuts, _isPrivateSpaceLocked, _privateSpaceUser, unlockedSerials) {
            installed, pinned, privLocked, privUser, available ->
            AppsProjectionInputs(installed, pinned, privLocked, privUser, available)
        },
        actionsManager.customLabels,
        actionsManager.customCharMappings
    ) { inputs, customLabels, customMappings ->
        val privateSerial = inputs.privateUser?.let { profileSerialCache[it] }
        val mappedInstalled = inputs.installedApps.mapNotNull { app ->
            if (!app.profileType.isVisible(app.userSerialNumber, inputs.availableSerials, privateSerial, inputs.isPrivateLocked)) {
                return@mapNotNull null
            }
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
        val visibleShortcuts = projectVisiblePinnedShortcuts(
            installedApps = mappedInstalled,
            pinnedMap = inputs.pinnedShortcuts,
            isPrivateLocked = inputs.isPrivateLocked,
            privateUser = inputs.privateUser,
            customLabels = customLabels,
            customMappings = customMappings,
            availableSerials = inputs.availableSerials
        )
        val combined = if (visibleShortcuts.isEmpty()) mappedInstalled else mappedInstalled + visibleShortcuts
        if (customLabels.isNotEmpty() || visibleShortcuts.isNotEmpty()) {
            combined.sortedBy { it.normalizedLabel }
        } else {
            combined
        }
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

    // Only the visible app snapshot changes the index. History, tag and favorite edits reuse it.
    private val appsByComponentKey = apps.map { all ->
        all.associateBy { it.componentKey }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    val historyApps: StateFlow<List<AppInfo>> = combine(appsByComponentKey, actionsManager.history) { appMap, ids ->
        ids.mapNotNull { id -> appMap[id] }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val searchHistoryApps: StateFlow<List<AppInfo>> = combine(
        appsByComponentKey, actionsManager.searchHistory, actionsManager.recentlyUpdated
    ) { appMap, ids, updated ->
        ids.filter { id -> !updated.contains(id) && !updated.contains(id.substringBefore('/')) }
            .mapNotNull { id -> appMap[id] }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val recentlyUpdatedApps: StateFlow<Set<String>> = actionsManager.recentlyUpdated

    val todayActivity: StateFlow<Pair<List<AppInfo>, List<AppInfo>>> = combine(personalApps, actionsManager.recentlyUpdated) { personalList, recentlyUpdatedKeys ->
        val recentThreshold = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        val installs = mutableListOf<AppInfo>()
        val updates = mutableListOf<AppInfo>()

        for (app in personalList) {
            if (app.isPinnedShortcut) continue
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
                ?: (if (app.profileType == ProfileType.PERSONAL && !app.isPinnedShortcut) allAppTags[app.packageName] else null)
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
            if (widgetProviderMap.remove(widgetId) != null) {
                persistWidgetProviderMap()
            }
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
        val saved = prefs.safeGetString("highlight_section_order", null)
        val defaultList = HighlightSection.values().toList()
        if (!saved.isNullOrBlank()) {
            val savedList = saved.split(",")
                .mapNotNull { name ->
                    try { HighlightSection.valueOf(name.trim()) } catch (_: Exception) { null }
                }
                .distinct()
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
        val previousId = if (isLeft) current.leftWidgetId else current.rightWidgetId
        val updated = if (isLeft) current.copy(leftWidgetId = widgetId) else current.copy(rightWidgetId = widgetId)
        _searchWidgetsConfig.value = updated
        saveSearchWidgetsConfig(updated)
        if (previousId != null && previousId != widgetId && widgetProviderMap.remove(previousId) != null) {
            persistWidgetProviderMap()
        }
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
        val previous = configFlow.value
        val updated = transform(previous)
        configFlow.value = updated
        if (updatePrimaryId) {
            primaryIdFlow.value = updated.topWidgetId ?: updated.bottomWidgetId
        }
        if (updateLayout && layoutFlow != null) {
            layoutFlow.value = updated.layout
        }
        saveSideDualWidgetConfig(prefix, legacyIdKey, updated)
        if (updatePrimaryId) {
            val newIds = setOfNotNull(updated.topWidgetId, updated.bottomWidgetId)
            var mapChanged = false
            listOfNotNull(previous.topWidgetId, previous.bottomWidgetId).forEach { oldId ->
                if (oldId !in newIds && widgetProviderMap.remove(oldId) != null) {
                    mapChanged = true
                }
            }
            if (mapChanged) {
                persistWidgetProviderMap()
            }
        }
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
                ?: (if (app.profileType == ProfileType.PERSONAL && !app.isPinnedShortcut) allAppTags[app.packageName] else null)
                ?: emptyList()
            tagIds.forEach { tagId ->
                map.getOrPut(tagId) { mutableListOf() }.add(app)
            }
        }
        map
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    val favoriteItems: StateFlow<List<FavoriteItem>> = combine(
        appsByComponentKey,
        tags,
        tagToAppsFlow,
        tagAppOrders,
        actionsManager.favorites
    ) { appMap, allTags, tagToAppsMap, allTagOrders, ids ->
        if (appMap.isEmpty()) return@combine emptyList()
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
                if (app.isPinnedShortcut) FavoriteItem.Shortcut(app) else FavoriteItem.App(app)
            }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val favoriteApps: StateFlow<List<AppInfo>> = favoriteItems.map { items ->
        items.mapNotNull { (it as? FavoriteItem.App)?.appInfo ?: (it as? FavoriteItem.Shortcut)?.appInfo }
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

    private fun initializeLauncher() {
        loadWidgetProviderMapFromCache()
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
            loadIconPackWithBootRetry(savedIconPack, forceReload = false)
            if (IconPackManager.activePackageName != null) {
                try {
                    val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                    imageLoader.memoryCache?.clear()
                } catch (_: Exception) {}
                _iconPackVersion.value = _iconPackVersion.value + 1L
                val currentApps = _apps.value
                if (currentApps.isNotEmpty() && safeContext.isUserUnlockedSafe()) {
                    appColorManager.indexApps(viewModelScope, buildIndexableAppsSnapshot(currentApps), computeIconPackColorVersion(savedIconPack))
                }
            }
        }

        var observedPinnedShortcutKeys = actionsManager.pinnedShortcuts.value.keys
        viewModelScope.launch(Dispatchers.IO) {
            actionsManager.pinnedShortcuts.collect { pinnedMap ->
                val currentKeys = pinnedMap.keys
                val addedKeys = currentKeys - observedPinnedShortcutKeys
                observedPinnedShortcutKeys = currentKeys
                if (addedKeys.isEmpty()) return@collect
                if (!safeContext.isUserUnlockedSafe() || isUnlockIconPackLoading) return@collect

                val pendingIconPackJob = iconPackLoadJob
                if (pendingIconPackJob != null && pendingIconPackJob.isActive) {
                    try { pendingIconPackJob.join() } catch (_: Throwable) {}
                }
                if (!isActive || !safeContext.isUserUnlockedSafe() || isUnlockIconPackLoading) return@collect

                val existingColors = appColorManager.appColors.value
                val newlyAddedMap = pinnedMap.filterKeys { key ->
                    key in addedKeys && !existingColors.containsKey(key)
                }
                if (newlyAddedMap.isEmpty()) return@collect

                if (newlyAddedMap.values.any {
                        it.profileType == ProfileType.WORK && it.userSerialNumber !in unlockedSerials.value
                    }
                ) {
                    refreshSecondaryProfileLockCache()
                }
                val toIndex = projectVisiblePinnedShortcuts(
                    installedApps = _apps.value,
                    pinnedMap = newlyAddedMap,
                    isPrivateLocked = _isPrivateSpaceLocked.value,
                    privateUser = _privateSpaceUser.value,
                    customLabels = actionsManager.customLabels.value,
                    customMappings = actionsManager.customCharMappings.value,
                    unlockedOnly = true
                )
                if (toIndex.isNotEmpty()) {
                    appColorManager.indexApps(
                        scope = viewModelScope,
                        apps = toIndex,
                        iconPackVersion = computeIconPackColorVersion(_selectedIconPack.value),
                        pruneMissing = false
                    )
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
        _invertHighlightsSwipe.value = prefs.safeGetBoolean(HighlightSwipe.INVERTED_KEY, false)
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
        _compactAppMenu.value = prefs.safeGetBoolean("compact_app_menu", false)
        _showKeepAndroidOpenDays.value = prefs.safeGetBoolean("show_keep_android_open_days", true)
        if (prefs.safeGetBoolean("is_tutorial_completed", false)) {
            _showTutorial.value = false
        }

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
                loadIconPackWithBootRetry(savedIconPack, forceReload = true)
                try {
                    val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                    imageLoader.memoryCache?.clear()
                } catch (_: Exception) {}
                _iconPackVersion.value = _iconPackVersion.value + 1L
                val currentApps = _apps.value
                if (currentApps.isNotEmpty() && safeContext.isUserUnlockedSafe()) {
                    appColorManager.indexApps(viewModelScope, buildIndexableAppsSnapshot(currentApps), computeIconPackColorVersion(savedIconPack))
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

    fun setInvertHighlightsSwipe(inverted: Boolean) {
        _invertHighlightsSwipe.value = inverted
        editPrefs { putBoolean(HighlightSwipe.INVERTED_KEY, inverted) }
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

    /** Toggles between expanded (default) and compact single-row icon layout for AppActionMenu. */
    fun setCompactAppMenu(enabled: Boolean) {
        _compactAppMenu.value = enabled
        editPrefs { putBoolean("compact_app_menu", enabled) }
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
        allowRetry: Boolean = false,
        immediateFallback: Boolean = false
    ) {
        val appContext = context.applicationContext ?: getApplication<Application>()
        val jobToStart: Job
        synchronized(wallpaperRefreshLock) {
            val wasRetrying = wallpaperRefreshPendingRetry || wallpaperRefreshRetryingJob?.isActive == true
            val shouldRetry = allowRetry ||
                (cachedColors == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && (!hasSettledWallpaperTheme || wasRetrying))
            val effectiveImmediateFallback = immediateFallback || wallpaperRefreshPendingImmediateFallback

            wallpaperRefreshJob?.cancel()
            wallpaperRefreshPendingRetry = shouldRetry
            wallpaperRefreshPendingImmediateFallback = effectiveImmediateFallback
            val newJob = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                val thisJob = coroutineContext[Job]
                fun isStillCurrent(): Boolean =
                    isActive && synchronized(wallpaperRefreshLock) { wallpaperRefreshJob === thisJob }

                fun applyThemeAndConsumeFallback(theme: AccentColor.Companion.WallpaperTheme) {
                    synchronized(wallpaperRefreshLock) {
                        if (wallpaperRefreshJob === thisJob) {
                            wallpaperRefreshPendingImmediateFallback = false
                        }
                    }
                    applyResolvedWallpaperTheme(theme)
                }

                try {
                    val initialTheme = AccentColor.resolveWallpaperTheme(appContext, cachedColors)
                    if (!isStillCurrent()) return@launch
                    val isUnlockedNow = appContext.isUserUnlockedSafe()
                    if (initialTheme.hasWallpaperColors) {
                        if (isUnlockedNow) {
                            hasResolvedWallpaperColors = true
                            hasSettledWallpaperTheme = true
                        }
                        applyThemeAndConsumeFallback(initialTheme)
                        return@launch
                    }

                    if (!isUnlockedNow || !shouldRetry) {
                        if (isUnlockedNow) {
                            AccentColor.commitSettledWallpaperTheme(appContext, initialTheme)
                            hasSettledWallpaperTheme = true
                        }
                        applyThemeAndConsumeFallback(initialTheme)
                        return@launch
                    }

                    synchronized(wallpaperRefreshLock) {
                        if (wallpaperRefreshJob !== thisJob) return@launch
                        wallpaperRefreshRetryingJob = thisJob
                    }

                    if (effectiveImmediateFallback || AccentColor.loadPersistedWallpaperTheme(appContext) == null) {
                        applyThemeAndConsumeFallback(initialTheme)
                    }

                    var latestTheme = initialTheme
                    for (waitMs in longArrayOf(500L, 1200L, 2500L)) {
                        delay(waitMs)
                        if (!isStillCurrent()) return@launch
                        latestTheme = AccentColor.resolveWallpaperTheme(appContext, null)
                        if (!isStillCurrent()) return@launch
                        if (latestTheme.hasWallpaperColors) {
                            if (appContext.isUserUnlockedSafe()) {
                                hasResolvedWallpaperColors = true
                                hasSettledWallpaperTheme = true
                            }
                            applyThemeAndConsumeFallback(latestTheme)
                            return@launch
                        }
                    }

                    if (!isStillCurrent()) return@launch
                    if (appContext.isUserUnlockedSafe()) {
                        AccentColor.commitSettledWallpaperTheme(appContext, latestTheme)
                        hasSettledWallpaperTheme = true
                    }
                    applyThemeAndConsumeFallback(latestTheme)
                } finally {
                    synchronized(wallpaperRefreshLock) {
                        if (wallpaperRefreshRetryingJob === thisJob) {
                            wallpaperRefreshRetryingJob = null
                        }
                        if (wallpaperRefreshJob === thisJob) {
                            wallpaperRefreshPendingRetry = false
                        }
                    }
                }
            }
            wallpaperRefreshJob = newJob
            jobToStart = newJob
        }
        jobToStart.start()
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
        val selectionChanged = _selectedIconPack.value != newPackage
        if (!selectionChanged &&
            (newPackage == null || !IconPackManager.needsReloadFor(
                desiredPackage = newPackage,
                currentLoadedPackages = currentLoadedPackageNames(),
                isUnlocked = safeContext.isUserUnlockedSafe()
            ))
        ) {
            return
        }
        if (selectionChanged) {
            _selectedIconPack.value = newPackage
            editPrefsCommit {
                if (newPackage != null) putString("icon_pack_package", newPackage)
                else remove("icon_pack_package")
            }
        }
        iconPackLoadJob?.cancel()
        iconPackLoadJob = viewModelScope.launch {
            IconPackManager.loadIconPack(safeContext, newPackage, forceReload = !selectionChanged)
            try {
                val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                imageLoader.memoryCache?.clear()
            } catch (_: Exception) {}
            _iconPackVersion.value = _iconPackVersion.value + 1L
            val currentApps = _apps.value
            if (currentApps.isNotEmpty() && safeContext.isUserUnlockedSafe()) {
                appColorManager.indexApps(viewModelScope, buildIndexableAppsSnapshot(currentApps), computeIconPackColorVersion(newPackage))
            }
        }
    }

    fun reloadInstalledIconPacks() {
        viewModelScope.launch(Dispatchers.IO) {
            val unlockedBefore = safeContext.isUserUnlockedSafe()
            val activeBefore = _selectedIconPack.value
            _systemIconPackPackage.value = IconPackManager.getSystemIconPackPackage(safeContext)
            val packs = IconPackManager.getInstalledIconPacks(safeContext)
            _installedIconPacks.value = packs
            val unlockedAfter = safeContext.isUserUnlockedSafe()
            val discoveredPackages = packs.mapTo(HashSet()) { it.packageName }
            val confirmedUninstalled = if (
                unlockedBefore &&
                unlockedAfter &&
                activeBefore != null &&
                _selectedIconPack.value == activeBefore &&
                activeBefore !in discoveredPackages
            ) {
                IconPackManager.isPackageConfirmedUninstalled(safeContext, activeBefore)
            } else {
                false
            }
            if (shouldClearMissingIconPackSelection(
                    selectedPackage = activeBefore,
                    wasUnlockedBeforeQuery = unlockedBefore,
                    isUnlockedAfterQuery = unlockedAfter,
                    discoveredPackPackages = discoveredPackages,
                    isConfirmedUninstalled = confirmedUninstalled
                )
            ) {
                withContext(Dispatchers.Main) {
                    if (_selectedIconPack.value == activeBefore) {
                        setIconPack(null)
                    }
                }
            } else if (activeBefore != null &&
                _selectedIconPack.value == activeBefore &&
                unlockedAfter &&
                IconPackManager.needsReloadFor(
                    desiredPackage = activeBefore,
                    currentLoadedPackages = currentLoadedPackageNames(),
                    isUnlocked = true
                )
            ) {
                ensureIconPackLoadedAsync()
            }
        }
    }

    fun ensureIconPackLoadedAsync(forceReload: Boolean = false) {
        if (isUnlockIconPackLoading) return
        val desired = _selectedIconPack.value ?: _systemIconPackPackage.value ?: return
        if (!forceReload && !IconPackManager.needsReloadFor(
                desiredPackage = desired,
                currentLoadedPackages = currentLoadedPackageNames(),
                isUnlocked = safeContext.isUserUnlockedSafe()
            )
        ) {
            return
        }
        if (iconPackLoadJob?.isActive == true && !forceReload) return
        val selectedAtLaunch = _selectedIconPack.value
        iconPackLoadJob?.cancel()
        iconPackLoadJob = viewModelScope.launch(Dispatchers.IO) {
            val genBefore = IconPackManager.packGeneration
            loadIconPackWithBootRetry(selectedAtLaunch, forceReload = true)
            if (IconPackManager.packGeneration != genBefore) {
                try {
                    val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                    imageLoader.memoryCache?.clear()
                } catch (_: Exception) {}
                _iconPackVersion.value = _iconPackVersion.value + 1L
                val currentApps = _apps.value
                if (currentApps.isNotEmpty() && safeContext.isUserUnlockedSafe()) {
                    appColorManager.indexApps(
                        viewModelScope,
                        buildIndexableAppsSnapshot(currentApps),
                        computeIconPackColorVersion(selectedAtLaunch)
                    )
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
            val wasDefault = _isDefaultLauncher.value
            if (safeContext.isUserUnlockedSafe()) {
                editPrefs { putBoolean("is_default_launcher", isDefault) }
            }
            if (wasDefault != isDefault) {
                _isDefaultLauncher.value = isDefault
                if (!wasDefault && isDefault) {
                    reconcilePinnedShortcutsAsync()
                }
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

    fun openGitHubProfile(username: String) {
        val clean = username.trim().removePrefix("@")
        if (clean.matches(Regex("^[A-Za-z0-9-]+$"))) {
            openUrl("https://github.com/$clean")
        }
    }

    fun openContributePage() = openUrl("https://github.com/msbluesnow/Cyclauncher/blob/master/CONTRIBUTING.md")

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
                val list = apps.value.filter { !it.isPinnedShortcut }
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
                val list = apps.value.filter { !it.isPinnedShortcut }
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
                val result = actionsManager.importAppNamesFromUri(uri, apps.value.filter { !it.isPinnedShortcut })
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

    private val importPreviews = ImportPreviewLoader(viewModelScope)

    fun dismissImportPreviews() {
        importPreviews.cancel()
        _autoTagsPreview.value = null
        _tagsBackupPreview.value = null
    }

    fun loadAutoTagsPreview(uri: Uri) {
        dismissImportPreviews()
        importPreviews.load(
            read = { actionsManager.parseAutoTags(uri, apps.value.filter { !it.isPinnedShortcut }) },
            publish = { _autoTagsPreview.value = it },
            onFailure = { showImportError(R.string.toast_parse_tags_failed, it) }
        )
    }

    fun applyAutoTags(preview: AutoTagsPreview) {
        if (_autoTagsPreview.value !== preview) return
        dismissImportPreviews()
        actionsManager.applyAutoTags(preview)
    }

    private val _tagsBackupPreview = MutableStateFlow<TagsBackupPreview?>(null)
    val tagsBackupPreview: StateFlow<TagsBackupPreview?> = _tagsBackupPreview

    fun exportTagsBackup(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val list = apps.value.filter { !it.isPinnedShortcut }
                actionsManager.exportTagsBackupToUri(uri, list)
                showToastRes(R.string.toast_backup_exported, tags.value.size, list.size)
            } catch (e: Exception) {
                showToastRes(R.string.toast_export_failed, e.message ?: "")
            }
        }
    }

    fun loadTagsBackupPreview(uri: Uri) {
        if (_restoringBackup.value) return
        dismissImportPreviews()
        importPreviews.load(
            read = { actionsManager.parseTagsBackup(uri) },
            publish = { _tagsBackupPreview.value = it },
            onFailure = { showImportError(R.string.toast_parse_tags_file_failed, it) }
        )
    }

    private fun showImportError(resId: Int, failure: Exception) {
        val app = getApplication<Application>()
        Toast.makeText(app, app.getString(resId, failure.message.orEmpty()), Toast.LENGTH_SHORT).show()
    }

    private val _restoringBackup = MutableStateFlow(false)
    val restoringBackup = _restoringBackup.asStateFlow()

    fun applyTagsBackup(preview: TagsBackupPreview) {
        if (_tagsBackupPreview.value !== preview || _restoringBackup.value) return
        viewModelScope.launch {
            _restoringBackup.value = true
            try {
                // Keep confirmation modal until earlier setting writes and this restore finish.
                withContext(prefsDispatcher) {
                    actionsManager.applyTagsBackup(preview, apps.value.filter { !it.isPinnedShortcut }) { lang ->
                        _pendingLanguageChange.tryEmit(lang)
                    }
                }
                reloadSettings()
                refreshDynamicWallpaperColor(safeContext)
                reconcilePinnedShortcutsAsync()
            } finally {
                if (_tagsBackupPreview.value === preview) _tagsBackupPreview.value = null
                _restoringBackup.value = false
            }
        }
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
            refreshSecondaryProfileLockCache()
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
            var mapChanged = widgetProviderMap.keys.removeAll { it !in activeIdSet }
            for (id in allIds) {
                val info = try { manager.getAppWidgetInfo(id) } catch (_: Exception) { null }
                if (info != null && trackWidgetProviderInternal(id, info, persist = false)) {
                    mapChanged = true
                }
            }
            if (mapChanged) {
                persistWidgetProviderMap()
                bumpWidgetLockStateVersion()
            }
        } catch (_: Throwable) {}
    }

    private fun refreshSecondaryProfileLockCache(
        userManager: UserManager? = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
    ): Boolean {
        val generation = profileStateGeneration
        val available = HashSet<Long>()
        var anyLocked = false
        val myUser = Process.myUserHandle()
        try {
            if (userManager == null) anyLocked = true
            for (profile in userManager?.userProfiles.orEmpty()) {
                if (profile == myUser) continue
                val serial = userManager?.getSerialNumberForUser(profile) ?: -1L
                if (serial >= 0L) profileSerialCache[profile] = serial
                if (serial < 0L || isProfileLockedOrQuiet(userManager, profile)) {
                    anyLocked = true
                } else {
                    available.add(serial)
                }
            }
        } catch (_: RuntimeException) {
            available.clear()
            anyLocked = true
        }

        synchronized(profileJobsLock) {
            if (generation != profileStateGeneration) return true
            if (cachedHasLockedSecondaryProfile != anyLocked || unlockedSerials.value != available) {
                unlockedSerials.value = available
                cachedHasLockedSecondaryProfile = anyLocked
                bumpWidgetLockStateVersion()
            }
        }
        return anyLocked
    }

    private fun hasAnyLockedSecondaryProfile(): Boolean {
        return refreshSecondaryProfileLockCache()
    }

    private fun cleanupOrphanedWidgetsForPackage(packageName: String, user: UserHandle) {
        if (!safeContext.isUserUnlockedSafe()) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val manager = AppWidgetManager.getInstance(safeContext) ?: return@launch
                val targetSerial = getProfileSerial(user)

                fun shouldPurgeWidgetId(id: Int): Boolean {
                    val info = try { manager.getAppWidgetInfo(id) } catch (_: Exception) { null }
                    if (info != null) {
                        val infoPkg = info.provider?.packageName
                        val infoProfile = try { info.profile } catch (_: Throwable) { null } ?: Process.myUserHandle()
                        return infoPkg == packageName && infoProfile == user
                    }
                    val tracked = widgetProviderMap[id]
                    if (tracked != null) {
                        return tracked.first == packageName && tracked.second == targetSerial
                    }
                    return false
                }

                val highlightToRemove = _highlightWidgets.value.map { it.id }.filter(::shouldPurgeWidgetId)
                val searchCfg = _searchWidgetsConfig.value
                val purgeSearchLeft = searchCfg.leftWidgetId?.takeIf(::shouldPurgeWidgetId)
                val purgeSearchRight = searchCfg.rightWidgetId?.takeIf(::shouldPurgeWidgetId)

                val sideSearchCfg = _sideSearchWidgetsConfig.value
                val purgeSideSearchBottom = sideSearchCfg.bottomWidgetId?.takeIf(::shouldPurgeWidgetId)
                val purgeSideSearchTop = sideSearchCfg.topWidgetId?.takeIf(::shouldPurgeWidgetId)

                val sideAlphaCfg = _sideAlphabetWidgetsConfig.value
                val purgeSideAlphaBottom = sideAlphaCfg.bottomWidgetId?.takeIf(::shouldPurgeWidgetId)
                val purgeSideAlphaTop = sideAlphaCfg.topWidgetId?.takeIf(::shouldPurgeWidgetId)

                val deleteIds = buildList {
                    addAll(highlightToRemove)
                    purgeSearchLeft?.let { add(it) }
                    purgeSearchRight?.let { add(it) }
                    purgeSideSearchBottom?.let { add(it) }
                    purgeSideSearchTop?.let { add(it) }
                    purgeSideAlphaBottom?.let { add(it) }
                    purgeSideAlphaTop?.let { add(it) }
                }.distinct()

                if (deleteIds.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        highlightToRemove.forEach { id -> removeHighlightWidget(id) }
                        if (purgeSearchLeft != null && _searchWidgetsConfig.value.leftWidgetId == purgeSearchLeft) {
                            removeSearchWidget(true)
                        }
                        if (purgeSearchRight != null && _searchWidgetsConfig.value.rightWidgetId == purgeSearchRight) {
                            removeSearchWidget(false)
                        }
                        if (purgeSideSearchBottom != null && _sideSearchWidgetsConfig.value.bottomWidgetId == purgeSideSearchBottom) {
                            removeSideSearchWidget(false)
                        }
                        if (purgeSideSearchTop != null && _sideSearchWidgetsConfig.value.topWidgetId == purgeSideSearchTop) {
                            removeSideSearchWidget(true)
                        }
                        if (purgeSideAlphaBottom != null && _sideAlphabetWidgetsConfig.value.bottomWidgetId == purgeSideAlphaBottom) {
                            removeSideAlphabetWidget(false)
                        }
                        if (purgeSideAlphaTop != null && _sideAlphabetWidgetsConfig.value.topWidgetId == purgeSideAlphaTop) {
                            removeSideAlphabetWidget(true)
                        }
                    }

                    val deleter = widgetHostDeleter
                    var mapChanged = false
                    for (id in deleteIds) {
                        if (widgetProviderMap.remove(id) != null) {
                            mapChanged = true
                        }
                        try { deleter?.invoke(id) } catch (_: Exception) {}
                    }
                    if (mapChanged) {
                        persistWidgetProviderMap()
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun isPackagePresentInOtherProfile(packageName: String, removedUser: UserHandle): Boolean {
        val inCache = synchronized(cacheLock) {
            val myUser = Process.myUserHandle()
            (removedUser != myUser && personalAppsCache.any { it.packageName == packageName }) ||
                workAppsCache.any { (u, list) -> u != removedUser && list.any { it.packageName == packageName } } ||
                (_privateSpaceUser.value != removedUser && privateAppsCache.any { it.packageName == packageName })
        }
        if (inCache) return true
        return try {
            val um = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
            val launcherApps = safeContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            if (um != null && launcherApps != null) {
                um.userProfiles.any { profile ->
                    profile != removedUser && try {
                        launcherApps.getActivityList(packageName, profile).isNotEmpty()
                    } catch (_: Throwable) {
                        false
                    }
                }
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun onPackageRemoved(packageName: String, user: UserHandle = Process.myUserHandle()) {
        invalidateIconCache(packageName)
        invalidateWidgetGroupsCache()
        cleanupOrphanedWidgetsForPackage(packageName, user)
        val isPersonalUser = user == Process.myUserHandle()
        val isActiveIconPack = packageName == IconPackManager.activePackageName || packageName == _selectedIconPack.value
        if (isActiveIconPack) {
            viewModelScope.launch(Dispatchers.IO) {
                if (IconPackManager.isPackageConfirmedUninstalled(safeContext, packageName)) {
                    IconPackManager.onPackageRemoved(packageName)
                    if (_selectedIconPack.value == packageName) {
                        _selectedIconPack.value = null
                        editPrefsCommit { remove("icon_pack_package") }
                    }
                    appColorManager.invalidateCache()
                    _iconPackVersion.value = _iconPackVersion.value + 1L
                } else if (_selectedIconPack.value == packageName) {
                    ensureIconPackLoadedAsync(forceReload = true)
                }
            }
        } else {
            viewModelScope.launch(Dispatchers.IO) {
                if (!isPackagePresentInOtherProfile(packageName, user)) {
                    IconPackManager.onAppRemoved(packageName)
                }
            }
        }
        val resolvedSerial = ShortcutHelper.resolveUserSerial(getShortcutServiceContext(), user)
        if (resolvedSerial >= 0L) {
            ShortcutHelper.invalidateContextualCacheForPackage(resolvedSerial, packageName)
            ShortcutHelper.evictShortcutMemoryCache(getApplication(), userSerials = listOf(resolvedSerial), packageName = packageName)
        } else {
            ShortcutHelper.invalidateContextualCacheForPackageAllProfiles(packageName)
            ShortcutHelper.evictShortcutMemoryCache(getApplication(), packageName = packageName)
        }
        val removedShortcutKeys = actionsManager.onPackageRemoved(packageName, user)
        if (removedShortcutKeys.isNotEmpty()) {
            appColorManager.removeKeys(removedShortcutKeys)
        }
        if (!isPersonalUser) {
            val um = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
            val isLocked = isProfileLockedOrQuiet(um, user)
            onProfileAvailabilityChanged(user, isAvailable = !isLocked)
            return
        }
        scheduleDebouncedPackageRefresh()
    }

    fun onPackageAddedOrUpdated(packageName: String, user: UserHandle = Process.myUserHandle()) {
        invalidateIconCache(packageName)
        val resolvedSerial = ShortcutHelper.resolveUserSerial(getShortcutServiceContext(), user)
        if (resolvedSerial >= 0L) {
            ShortcutHelper.invalidateContextualCacheForPackage(resolvedSerial, packageName)
            ShortcutHelper.evictShortcutMemoryCache(getApplication(), userSerials = listOf(resolvedSerial), packageName = packageName)
        } else {
            ShortcutHelper.invalidateContextualCacheForPackageAllProfiles(packageName)
            ShortcutHelper.evictShortcutMemoryCache(getApplication(), packageName = packageName)
        }
        invalidateWidgetGroupsCache()
        if (user != Process.myUserHandle()) {
            val um = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
            val isLocked = isProfileLockedOrQuiet(um, user)
            onProfileAvailabilityChanged(user, isAvailable = !isLocked)
            return
        }
        scheduleDebouncedPackageRefresh(packageName)
    }

    fun invalidateAllIconCaches() {
        ShortcutHelper.invalidateAllContextualCaches()
        dev.msbs.cyclauncher.coil.IconEpochManager.clear()
        dev.msbs.cyclauncher.icons.IconShapeHelper.invalidateCache()
        appColorManager.invalidateCache()
        iconPackLoadJob?.cancel()
        iconPackLoadJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                dev.msbs.cyclauncher.icons.IconShapeHelper.preload(safeContext)
            } catch (_: Exception) {}
            _systemIconPackPackage.value = IconPackManager.getSystemIconPackPackage(safeContext)
            IconPackManager.loadIconPack(safeContext, _selectedIconPack.value, forceReload = true)
            try {
                val imageLoader = coil3.SingletonImageLoader.get(getApplication())
                imageLoader.memoryCache?.clear()
            } catch (_: Exception) {}
            _iconPackVersion.value = _iconPackVersion.value + 1L
            reloadInstalledIconPacks()
            loadInstalledApps()
        }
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
        synchronized(cacheLock) {
            val workApps = workAppsCache.values.flatten()
            _apps.value = (personalAppsCache + workApps + privateAppsCache)
                .distinctBy { it.componentKey }
                .sortedBy { it.normalizedLabel }
        }
    }

    private fun loadAppsForProfile(
        profile: UserHandle,
        profileType: ProfileType,
        protectedSerialSuffixes: Set<String> = emptySet()
    ): List<AppInfo> {
        val launcherApps = safeContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return emptyList()
        val userManager = safeContext.getSystemService(Context.USER_SERVICE) as? UserManager
        val myUser = Process.myUserHandle()
        val pm = safeContext.packageManager
        val result = mutableListOf<AppInfo>()

        val userSerialNumber = if (profile == myUser) {
            -1L
        } else {
            val serial = try { userManager?.getSerialNumberForUser(profile) ?: -1L } catch (_: Throwable) { -1L }
            if (serial >= 0L) {
                profileSerialCache[profile] = serial
            }
            serial
        }
        if (profile != myUser && userSerialNumber >= 0L && safeContext.isUserUnlockedSafe() && !actionsManager.isProfileKeyMigrationDone()) {
            val resolvedProtected = if (protectedSerialSuffixes.isNotEmpty()) {
                protectedSerialSuffixes
            } else {
                try {
                    userManager?.userProfiles?.mapNotNull { other ->
                        if (other == myUser) null
                        else {
                            val s = try { userManager.getSerialNumberForUser(other) } catch (_: Throwable) { -1L }
                            if (s >= 0L) "#$s" else null
                        }
                    }?.toSet() ?: emptySet()
                } catch (_: Throwable) {
                    emptySet()
                }
            }
            actionsManager.migrateProfileKeys("#${profile.hashCode()}", "#$userSerialNumber", resolvedProtected)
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

    // Each discovery owns its cache. A late result can only populate the old generation.
    private fun newWidgetCatalog() = dev.msbs.cyclauncher.widget.WidgetCatalog {
        dev.msbs.cyclauncher.ui.components.discoverAppWidgetGroups(safeContext, _apps.value)
    }

    private val currentCatalog = MutableStateFlow(newWidgetCatalog())
    internal val widgetCatalog = currentCatalog.asStateFlow()

    fun invalidateWidgetGroupsCache() {
        currentCatalog.value = newWidgetCatalog()
    }

    private fun loadInstalledApps() {
        val loadGen: Long
        val jobToStart: Job
        synchronized(profileJobsLock) {
            loadAppsJob?.cancel()
            privateLoadJob?.cancel()
            privateLoadJob = null
            workLoadJobs.values.forEach { it.cancel() }
            workLoadJobs.clear()
            loadGen = profileStateGeneration
            val newJob = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                val context = safeContext
                val startedUnlocked = context.isUserUnlockedSafe()
                lastLoadedLocale = try {
                    getApplication<Application>().resources.configuration.locales.toLanguageTags()
                } catch (_: Throwable) {
                    Locale.getDefault().toLanguageTag()
                }
                val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
                val myUser = Process.myUserHandle()
                val profiles = try { userManager?.userProfiles ?: listOf(myUser) } catch (_: Throwable) { listOf(myUser) }

                dev.msbs.cyclauncher.coil.AppIconFetcher.updateUserProfiles(profiles, userManager)

                val protectedSerialSuffixes = HashSet<String>()
                for (profile in profiles) {
                    if (profile == myUser) continue
                    val serial = try { userManager?.getSerialNumberForUser(profile) ?: -1L } catch (_: Throwable) { -1L }
                    if (serial >= 0L) {
                        profileSerialCache[profile] = serial
                        protectedSerialSuffixes.add("#$serial")
                    }
                }

                var foundPrivateUser: UserHandle? = null
                var privateLocked = true

                val newPersonalApps = loadAppsForProfile(myUser, ProfileType.PERSONAL).toMutableList()
                if (!isActive || profileStateGeneration != loadGen) return@launch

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
                    if (!isActive || profileStateGeneration != loadGen) return@launch
                    if (profile == myUser) continue
                    val serial = profileSerialCache[profile] ?: -1L
                    if (startedUnlocked && context.isUserUnlockedSafe() && serial >= 0L && !actionsManager.isProfileKeyMigrationDone()) {
                        actionsManager.migrateProfileKeys("#${profile.hashCode()}", "#$serial", protectedSerialSuffixes)
                    }
                    val profileType = ProfileType.fromUserHandle(context, profile)
                    val isLocked = isProfileLockedOrQuiet(userManager, profile)

                    if (profileType == ProfileType.PRIVATE) {
                        foundPrivateUser = profile
                        markKnownPrivateSpaceIfNeeded()
                        privateLocked = isLocked
                        if (!isLocked) {
                            newPrivateApps = loadAppsForProfile(profile, ProfileType.PRIVATE, protectedSerialSuffixes)
                        }
                    } else if (profileType == ProfileType.WORK) {
                        if (!isLocked) {
                            newWorkAppsMap[profile] = loadAppsForProfile(profile, ProfileType.WORK, protectedSerialSuffixes)
                        }
                    }
                }

                if (!isActive || profileStateGeneration != loadGen) return@launch

                // Re-check live profile quiet/locked states before publishing so a concurrent lock is never overwritten
                if (foundPrivateUser != null && !privateLocked && isProfileLockedOrQuiet(userManager, foundPrivateUser)) {
                    privateLocked = true
                    newPrivateApps = emptyList()
                }
                val workIterator = newWorkAppsMap.keys.iterator()
                while (workIterator.hasNext()) {
                    val workUser = workIterator.next()
                    if (isProfileLockedOrQuiet(userManager, workUser)) {
                        workIterator.remove()
                    }
                }

                val prevPrivateUser: UserHandle?
                val prevPrivateLocked: Boolean
                val hadPrivateBefore: Boolean
                val prevWorkUsers: Set<UserHandle>
                synchronized(profileJobsLock) {
                    if (!isActive || profileStateGeneration != loadGen) return@launch
                    prevPrivateUser = _privateSpaceUser.value
                    prevPrivateLocked = _isPrivateSpaceLocked.value
                    synchronized(cacheLock) {
                        hadPrivateBefore = privateAppsCache.isNotEmpty()
                        prevWorkUsers = workAppsCache.keys.toSet()
                        personalAppsCache = newPersonalApps
                        workAppsCache.clear()
                        workAppsCache.putAll(newWorkAppsMap)
                        privateAppsCache = newPrivateApps
                    }
                    _privateSpaceUser.value = foundPrivateUser
                    _isPrivateSpaceLocked.value = privateLocked
                }
                if (prevPrivateLocked != privateLocked) {
                    bumpWidgetLockStateVersion()
                }
                if (prevPrivateUser != null && foundPrivateUser == null) {
                    evictPrivateProfileData(prevPrivateUser, userManager)
                }

                val anyLockedSecondary = refreshSecondaryProfileLockCache(userManager)
                if (startedUnlocked && context.isUserUnlockedSafe() && profiles.isNotEmpty()) {
                    actionsManager.markProfileKeyMigrationDone()
                }

                updateCombinedApps()
                invalidateWidgetGroupsCache()
                refreshWidgetProviderMap()

                val loadedPackages = HashSet<String>(
                    newPersonalApps.size + newPrivateApps.size + newWorkAppsMap.values.sumOf { it.size } + 8
                )
                for (app in newPersonalApps) loadedPackages.add(app.packageName)
                for (app in newPrivateApps) loadedPackages.add(app.packageName)
                for (list in newWorkAppsMap.values) {
                    for (app in list) loadedPackages.add(app.packageName)
                }

                val desiredPack = _selectedIconPack.value ?: IconPackManager.activePackageName
                val newlyUnlockedSecondary = (!hadPrivateBefore && newPrivateApps.isNotEmpty()) ||
                    (newWorkAppsMap.keys - prevWorkUsers).isNotEmpty()
                if (newlyUnlockedSecondary ||
                    (desiredPack != null && IconPackManager.needsReloadFor(
                        desiredPackage = desiredPack,
                        currentLoadedPackages = loadedPackages,
                        isUnlocked = context.isUserUnlockedSafe()
                    ))
                ) {
                    reloadIconPackForSecondaryProfileChange()
                    if (!isActive || profileStateGeneration != loadGen) return@launch
                }

                prewarmActiveIcons()

                // Wait for any in-flight icon pack parse or Direct Boot unlock reload before indexing colors
                // so stock icons are never committed under the icon pack's version hash (SEAM-07)
                val pendingUnlockJob = unlockJob
                if (pendingUnlockJob != null && pendingUnlockJob !== coroutineContext[Job] && isUnlockIconPackLoading) {
                    try { pendingUnlockJob.join() } catch (_: Throwable) {}
                }
                val pendingIconPackJob = iconPackLoadJob
                if (pendingIconPackJob != null && pendingIconPackJob !== coroutineContext[Job]) {
                    try { pendingIconPackJob.join() } catch (_: Throwable) {}
                }
                if (!isActive || profileStateGeneration != loadGen) return@launch

                val currentAppsSnapshot = _apps.value
                if (startedUnlocked && context.isUserUnlockedSafe() && isActive && !isUnlockIconPackLoading && currentAppsSnapshot.isNotEmpty()) {
                    appColorManager.indexApps(
                        scope = viewModelScope,
                        apps = buildIndexableAppsSnapshot(currentAppsSnapshot),
                        iconPackVersion = computeIconPackColorVersion(_selectedIconPack.value),
                        pruneMissing = !anyLockedSecondary
                    )
                }

                // Skip update-time diffing and DE writes during Direct Boot (or when started locked)
                if (startedUnlocked && context.isUserUnlockedSafe() && isActive) {
                    reconcilePinnedShortcutsAsync()
                    // In the background without blocking app list presentation, track update timestamps
                    launch(Dispatchers.IO) {
                        if (!isActive || !context.isUserUnlockedSafe()) return@launch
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

                        // Merge with previous timestamps so temporarily unmounted external apps
                        // are retained (genuinely uninstalled packages are removed in onPackageRemoved).
                        val mergedUpdateTimes = prevUpdateTimes.toMutableMap()
                        mergedUpdateTimes.putAll(currentUpdateTimes)
                        actionsManager.saveAppUpdateTimes(mergedUpdateTimes)
                    }
                }
            }
            loadAppsJob = newJob
            jobToStart = newJob
        }
        jobToStart.start()
    }

    /**
     * Prewarms icons for currently active favorites and recent history items,
     * strictly filtered against unlocked loaded apps so locked Private Space icons are never fetched.
     */
    fun prewarmActiveIcons() {
        prewarmIcons(actionsManager.favorites.value + actionsManager.history.value)
    }

    /**
     * Preloads favorite and recent icons asynchronously on a low-priority background dispatcher
     * so that returning to the home screen has 0ms icon pop-in delay.
     * Strictly filters against currently unlocked apps and shortcuts to prevent locked Private Space cache leaks.
     */
    fun prewarmIcons(componentKeys: Collection<String>) {
        val generation = profileStateGeneration
        val available = unlockedSerials.value
        val allowedKeys = selectPrewarmKeys(componentKeys) {
            // The installed list may still contain the previous profile while a rescan runs.
            val privateSerial = _privateSpaceUser.value?.let { profileSerialCache[it] }
            val locked = _isPrivateSpaceLocked.value
            buildIndexableAppsSnapshot(_apps.value).mapNotNullTo(HashSet()) { app ->
                if (app.profileType.isVisible(app.userSerialNumber, available, privateSerial, locked)) {
                    app.componentKey
                } else null
            }
        }
        if (allowedKeys.isEmpty()) return
        prewarmJob?.cancel()
        prewarmJob = viewModelScope.launch(Dispatchers.IO.limitedParallelism(2)) {
            try {
                val app = getApplication<Application>()
                val imageLoader = coil3.SingletonImageLoader.get(app)
                val density = app.resources.displayMetrics.density
                val px = (48 * density).roundToInt().coerceAtLeast(1)
                for (key in allowedKeys) {
                    if (!isActive || generation != profileStateGeneration || available !== unlockedSerials.value) break
                    val requestData: Any = if (ShortcutKey.isShortcutKey(key)) {
                        ShortcutHelper.iconPrewarmKeyFactory?.invoke(key) ?: continue
                    } else {
                        dev.msbs.cyclauncher.coil.AppIconKey(key)
                    }
                    val request = coil3.request.ImageRequest.Builder(app)
                        .data(requestData)
                        .size(px)
                        .build()
                    imageLoader.enqueue(request)
                }
            } catch (_: Exception) {}
        }
    }

    // Keep startup after all property initializers. Settings invalidate the catalog immediately
    // and concurrent app loading needs the profile caches and lock even on a cold start.
    init {
        initializeLauncher()
    }

    override fun onCleared() {
        super.onCleared()
        isCleared = true
        actionMenuJob?.cancel()
        reconcileShortcutsJob?.cancel()
        widgetHostDeleter = null
        // The process-wide actions manager outlives this ViewModel. Drain off the main thread.
        prefsExecutor.execute { actionsManager.flushPendingWrites() }
        prefsExecutor.shutdown()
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

internal fun SharedPreferences.safeGetBoolean(key: String, default: Boolean): Boolean = try {
    getBoolean(key, default)
} catch (_: ClassCastException) {
    (all[key] as? String)?.lowercase()?.toBooleanStrictOrNull() ?: default
}

internal fun SharedPreferences.safeGetFloat(key: String, default: Float): Float = try {
    getFloat(key, default).takeIf { it.isFinite() } ?: default
} catch (_: ClassCastException) {
    (all[key] as? String)?.toFloatOrNull()?.takeIf { it.isFinite() }
        ?: (all[key] as? Number)?.toFloat()?.takeIf { it.isFinite() }
        ?: default
}

internal fun SharedPreferences.safeGetString(key: String, default: String?): String? = try {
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
