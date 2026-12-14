package dev.msbs.cyclauncher.data

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import dev.msbs.cyclauncher.icons.IconPackManager
import dev.msbs.cyclauncher.model.AppColorBucket
import dev.msbs.cyclauncher.model.AppInfo
import dev.msbs.cyclauncher.model.ProfileType
import dev.msbs.cyclauncher.model.ShortcutKey
import dev.msbs.cyclauncher.shortcuts.ShortcutHelper
import dev.msbs.cyclauncher.utils.AppColorExtractor
import dev.msbs.cyclauncher.utils.getSafeStorageContext
import dev.msbs.cyclauncher.utils.isUserUnlockedSafe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Manages persistent caching and background indexing of application icon colors.
 */
class AppColorManager(context: Context) {
    private val appContext = context.getSafeStorageContext()
    private val legacyPrefs: SharedPreferences = appContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
    private val prefs: SharedPreferences = appContext.getSharedPreferences("launcher_cache_prefs", Context.MODE_PRIVATE)
    private val stateLock = Any()

    companion object {
        private const val CURRENT_ALGO_VERSION = 5
    }

    init {
        migrateLegacyColorCacheIfNeeded()
    }

    private fun migrateLegacyColorCacheIfNeeded() {
        try {
            val hasNewData = prefs.contains("app_icon_colors") || prefs.contains("cached_colors_algo_version")
            val hasLegacyData = legacyPrefs.contains("app_icon_colors") ||
                legacyPrefs.contains("cached_colors_algo_version") ||
                legacyPrefs.contains("cached_colors_icon_pack_version")
            if (!hasLegacyData) return
            if (!hasNewData) {
                val editor = prefs.edit()
                legacyPrefs.getString("app_icon_colors", null)?.let { editor.putString("app_icon_colors", it) }
                if (legacyPrefs.contains("cached_colors_icon_pack_version")) {
                    editor.putLong("cached_colors_icon_pack_version", legacyPrefs.getLong("cached_colors_icon_pack_version", -1L))
                }
                if (legacyPrefs.contains("cached_colors_algo_version")) {
                    editor.putInt("cached_colors_algo_version", legacyPrefs.getInt("cached_colors_algo_version", 0))
                }
                if (appContext.isUserUnlockedSafe()) {
                    editor.apply()
                }
            }
            if (appContext.isUserUnlockedSafe()) {
                legacyPrefs.edit()
                    .remove("app_icon_colors")
                    .remove("cached_colors_icon_pack_version")
                    .remove("cached_colors_algo_version")
                    .apply()
            }
        } catch (_: Exception) {}
    }

    private var lastIndexedIconPackVersion: Long = prefs.getLong(
        "cached_colors_icon_pack_version",
        legacyPrefs.getLong("cached_colors_icon_pack_version", -1L)
    )
    private val indexingDispatcher = Dispatchers.IO.limitedParallelism(3)
    private var indexingJob: Job? = null
    @Volatile
    private var indexingJobIsFullReindex: Boolean = false
    @Volatile
    private var indexingJobTargetVersion: Long = -1L
    private var indexingHasPrivateApps: Boolean = false
    private val subsetJobs = mutableMapOf<Job, Boolean>()
    private val fullReindexOverlay = mutableMapOf<String, AppColorBucket>()
    private val privateProfileKeys = mutableSetOf<String>()

    private val _appColors = MutableStateFlow<Map<String, AppColorBucket>>(loadCachedColors())
    val appColors: StateFlow<Map<String, AppColorBucket>> = _appColors

    private fun loadCachedColors(): Map<String, AppColorBucket> {
        val sourcePrefs = if (prefs.contains("cached_colors_algo_version") || prefs.contains("app_icon_colors")) prefs else legacyPrefs
        val savedAlgoVersion = sourcePrefs.getInt("cached_colors_algo_version", 0)
        if (savedAlgoVersion < CURRENT_ALGO_VERSION) {
            if (appContext.isUserUnlockedSafe()) {
                prefs.edit()
                    .remove("app_icon_colors")
                    .remove("cached_colors_icon_pack_version")
                    .putInt("cached_colors_algo_version", CURRENT_ALGO_VERSION)
                    .apply()
            }
            lastIndexedIconPackVersion = -1L
            return emptyMap()
        }

        val jsonStr = sourcePrefs.getString("app_icon_colors", null) ?: return emptyMap()
        val result = mutableMapOf<String, AppColorBucket>()
        try {
            val json = JSONObject(jsonStr)
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val bucketName = if (json.isNull(key)) null else json.optString(key).takeIf { it.isNotEmpty() }
                val bucket = AppColorBucket.fromNameOrNull(bucketName)
                if (bucket != null) {
                    result[key] = bucket
                }
            }
        } catch (_: Exception) {}
        return result
    }

    private fun saveCachedColors(colors: Map<String, AppColorBucket>, iconPackVersion: Long) {
        if (!appContext.isUserUnlockedSafe()) return
        try {
            val json = JSONObject()
            for ((k, v) in colors) {
                if (k in privateProfileKeys) continue
                json.put(k, v.name)
            }
            prefs.edit()
                .putString("app_icon_colors", json.toString())
                .putLong("cached_colors_icon_pack_version", iconPackVersion)
                .putInt("cached_colors_algo_version", CURRENT_ALGO_VERSION)
                .apply()
        } catch (_: Exception) {}
    }

    /**
     * Reloads persisted icon color cache from preferences (e.g. after Direct Boot CE->DE migration).
     */
    fun reloadFromPrefs() {
        synchronized(stateLock) {
            indexingJob?.cancel()
            indexingJob = null
            indexingJobIsFullReindex = false
            indexingJobTargetVersion = -1L
            indexingHasPrivateApps = false
            val subsetJobsToCancel = subsetJobs.keys.toList()
            subsetJobs.clear()
            subsetJobsToCancel.forEach { it.cancel() }
            fullReindexOverlay.clear()
            privateProfileKeys.clear()
            migrateLegacyColorCacheIfNeeded()
            lastIndexedIconPackVersion = prefs.getLong("cached_colors_icon_pack_version", -1L)
            _appColors.value = loadCachedColors()
        }
    }

    /**
     * Removes all in-memory and any legacy persisted icon color entries matching the given profile suffixes
     * (both app keys ending with `#<serial>` and shortcut keys starting with `shortcut:<serial>:`),
     * e.g. when Private Space or Work Profile locks or is removed.
     */
    fun removeProfileKeys(suffixes: Collection<String>) {
        val rawTokens = suffixes
            .map { it.trim().removePrefix("#") }
            .filter { it.isNotEmpty() }
            .distinct()
        if (rawTokens.isEmpty()) return

        val normalizedSuffixes = rawTokens.map { "#$it" }
        val shortcutPrefixes = rawTokens.map { "${ShortcutKey.PREFIX}$it:" }

        fun matchesProfileKey(key: String): Boolean =
            normalizedSuffixes.any { key.endsWith(it) } || shortcutPrefixes.any { key.startsWith(it) }

        synchronized(stateLock) {
            if (indexingHasPrivateApps) {
                indexingJob?.cancel()
                indexingJob = null
                indexingJobIsFullReindex = false
                indexingJobTargetVersion = -1L
                indexingHasPrivateApps = false
                fullReindexOverlay.clear()
            }
            val subsetJobsToCancel = mutableListOf<Job>()
            val subsetIter = subsetJobs.entries.iterator()
            while (subsetIter.hasNext()) {
                val entry = subsetIter.next()
                if (entry.value) {
                    subsetJobsToCancel.add(entry.key)
                    subsetIter.remove()
                }
            }
            subsetJobsToCancel.forEach { it.cancel() }
            fullReindexOverlay.keys.removeAll(::matchesProfileKey)
            privateProfileKeys.removeAll(::matchesProfileKey)

            val current = _appColors.value
            val filtered = current.filterKeys { !matchesProfileKey(it) }
            if (filtered.size != current.size) {
                _appColors.value = filtered
            }

            if (appContext.isUserUnlockedSafe()) {
                val rawPersisted = prefs.getString("app_icon_colors", null)
                if (rawPersisted != null && (normalizedSuffixes.any { rawPersisted.contains(it) } || shortcutPrefixes.any { rawPersisted.contains(it) })) {
                    val hasLegacyPersistedMatch = try {
                        val json = JSONObject(rawPersisted)
                        val keys = json.keys()
                        var found = false
                        while (keys.hasNext()) {
                            if (matchesProfileKey(keys.next())) {
                                found = true
                                break
                            }
                        }
                        found
                    } catch (_: Exception) {
                        false
                    }
                    if (hasLegacyPersistedMatch) {
                        saveCachedColors(filtered, lastIndexedIconPackVersion)
                    }
                }
            }
        }
    }

    /**
     * Removes specific cached icon color keys (e.g. when a pinned shortcut is unpinned or refreshed).
     */
    fun removeKeys(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val keySet = keys.toHashSet()
        synchronized(stateLock) {
            fullReindexOverlay.keys.removeAll(keySet)
            privateProfileKeys.removeAll(keySet)
            val current = _appColors.value
            val filtered = current.filterKeys { it !in keySet }
            if (filtered.size != current.size) {
                _appColors.value = filtered
                saveCachedColors(filtered, lastIndexedIconPackVersion)
            }
        }
    }

    /**
     * Removes a single cached icon color key.
     */
    fun removeKey(key: String) {
        removeKeys(listOf(key))
    }

    /**
     * Removes all cached shortcut icon color keys for `(userSerialNumber, packageName)`.
     */
    fun removePackageShortcutKeys(userSerialNumber: Long, packageName: String) {
        if (userSerialNumber < 0L) return
        val prefix = ShortcutKey.packagePrefix(userSerialNumber, packageName)
        synchronized(stateLock) {
            fullReindexOverlay.keys.removeAll { it.startsWith(prefix) }
            privateProfileKeys.removeAll { it.startsWith(prefix) }
            val current = _appColors.value
            val filtered = current.filterKeys { !it.startsWith(prefix) }
            if (filtered.size != current.size) {
                _appColors.value = filtered
                saveCachedColors(filtered, lastIndexedIconPackVersion)
            }
        }
    }

    /**
     * Synchronously commits any pending SharedPreferences edits to disk (used before process relaunch).
     */
    fun flushPendingWrites() {
        synchronized(stateLock) {
            try {
                prefs.edit().commit()
            } catch (_: Exception) {}
        }
    }

    /**
     * Asynchronously indexes colors for the given apps without blocking the UI.
     * Set [pruneMissing] to false when indexing a subset (e.g. a single unlocked profile)
     * so colors cached for other profiles are preserved.
     */
    fun indexApps(
        scope: CoroutineScope,
        apps: List<AppInfo>,
        iconPackVersion: Long,
        pruneMissing: Boolean = true
    ) {
        if (apps.isEmpty()) return
        val incomingPrivateKeys = apps.asSequence()
            .filter { it.profileType == ProfileType.PRIVATE }
            .mapTo(HashSet()) { it.componentKey }
        val hasIncomingPrivate = incomingPrivateKeys.isNotEmpty()
        val jobToStart: Job
        synchronized(stateLock) {
            privateProfileKeys.addAll(incomingPrivateKeys)

            val preserveActiveFullReindex = !pruneMissing &&
                indexingJob?.isActive == true &&
                indexingJobIsFullReindex &&
                indexingJobTargetVersion == iconPackVersion

            if (preserveActiveFullReindex) {
                // Keep the in-flight full re-index running; extract and merge this subset safely.
                val mergeJob = scope.launch(Dispatchers.Default, start = CoroutineStart.LAZY) {
                    val selfJob = coroutineContext[Job]
                    try {
                        val (existingMap, isVersionChanged) = synchronized(stateLock) {
                            _appColors.value to (iconPackVersion != lastIndexedIconPackVersion)
                        }
                        val preservedExisting = if (isVersionChanged) {
                            emptyMap()
                        } else {
                            apps.mapNotNull { app ->
                                existingMap[app.componentKey]?.let { app.componentKey to it }
                            }.toMap()
                        }
                        val missingApps = if (isVersionChanged) {
                            apps
                        } else {
                            apps.filter { !existingMap.containsKey(it.componentKey) }
                        }
                        val newlyExtracted = extractMissingColors(missingApps)
                        if (!isActive || (newlyExtracted.isEmpty() && preservedExisting.isEmpty())) return@launch

                        synchronized(stateLock) {
                            if (!isActive || (selfJob != null && !subsetJobs.containsKey(selfJob))) {
                                return@launch
                            }
                            privateProfileKeys.addAll(incomingPrivateKeys)
                            val subsetColors = if (preservedExisting.isEmpty()) {
                                newlyExtracted
                            } else {
                                preservedExisting + newlyExtracted
                            }
                            val current = _appColors.value
                            val merged = current.toMutableMap().apply { putAll(subsetColors) }
                            val mapChanged = merged != current
                            if (mapChanged) {
                                _appColors.value = merged
                            }
                            if (indexingJob?.isActive == true &&
                                indexingJobIsFullReindex &&
                                indexingJobTargetVersion == iconPackVersion
                            ) {
                                fullReindexOverlay.putAll(subsetColors)
                            }
                            if (newlyExtracted.isNotEmpty() || mapChanged) {
                                // Preserve lastIndexedIconPackVersion so a full re-index still completes version transitions.
                                saveCachedColors(merged, lastIndexedIconPackVersion)
                            }
                        }
                    } finally {
                        synchronized(stateLock) {
                            if (selfJob != null) {
                                subsetJobs.remove(selfJob)
                            }
                        }
                    }
                }
                if (!mergeJob.isCompleted) {
                    subsetJobs[mergeJob] = hasIncomingPrivate
                    mergeJob.invokeOnCompletion {
                        synchronized(stateLock) {
                            subsetJobs.remove(mergeJob)
                        }
                    }
                }
                jobToStart = mergeJob
            } else {
                indexingJob?.cancel()
                if (pruneMissing || indexingJobTargetVersion != iconPackVersion) {
                    val subsetJobsToCancel = subsetJobs.keys.toList()
                    subsetJobs.clear()
                    subsetJobsToCancel.forEach { it.cancel() }
                    fullReindexOverlay.clear()
                }
                indexingHasPrivateApps = hasIncomingPrivate
                indexingJobIsFullReindex = pruneMissing
                indexingJobTargetVersion = iconPackVersion
                val newJob = scope.launch(Dispatchers.Default, start = CoroutineStart.LAZY) {
                    val selfJob = coroutineContext[Job]
                    try {
                        val (isIconPackChanged, baseMap) = synchronized(stateLock) {
                            val changed = iconPackVersion != lastIndexedIconPackVersion
                            val map = if (changed && pruneMissing) {
                                mutableMapOf()
                            } else {
                                _appColors.value.toMutableMap()
                            }
                            changed to map
                        }

                        val activeKeys = apps.mapTo(HashSet(apps.size * 2)) { it.componentKey }
                        val staleRemoved = if (pruneMissing && !isIconPackChanged && apps.isNotEmpty()) {
                            baseMap.keys.removeAll { it !in activeKeys }
                        } else {
                            false
                        }

                        val missingApps = if (isIconPackChanged && !pruneMissing) {
                            // Never wipe other profiles' cached colors during a subset call;
                            // re-extract only the incoming subset for the new icon pack version.
                            apps
                        } else {
                            apps.filter { !baseMap.containsKey(it.componentKey) }
                        }

                        val newlyExtracted = extractMissingColors(missingApps)
                        if (!isActive) return@launch
                        baseMap.putAll(newlyExtracted)

                        synchronized(stateLock) {
                            if (!isActive || indexingJob !== selfJob) return@launch
                            privateProfileKeys.addAll(incomingPrivateKeys)
                            if (newlyExtracted.isNotEmpty() || (isIconPackChanged && pruneMissing) || staleRemoved) {
                                val finalMap = if (!pruneMissing) {
                                    _appColors.value.toMutableMap().apply { putAll(newlyExtracted) }
                                } else {
                                    if (fullReindexOverlay.isNotEmpty()) {
                                        for ((k, v) in fullReindexOverlay) {
                                            if (!baseMap.containsKey(k)) {
                                                baseMap[k] = v
                                            }
                                        }
                                        fullReindexOverlay.clear()
                                    }
                                    baseMap
                                }
                                if (pruneMissing) {
                                    lastIndexedIconPackVersion = iconPackVersion
                                }
                                _appColors.value = finalMap
                                saveCachedColors(finalMap, lastIndexedIconPackVersion)
                            } else if (pruneMissing) {
                                fullReindexOverlay.clear()
                            }
                            indexingHasPrivateApps = false
                        }
                    } finally {
                        synchronized(stateLock) {
                            if (indexingJob === selfJob) {
                                indexingJob = null
                                indexingJobIsFullReindex = false
                                indexingJobTargetVersion = -1L
                                indexingHasPrivateApps = false
                            }
                        }
                    }
                }
                indexingJob = newJob
                jobToStart = newJob
            }
        }
        jobToStart.start()
    }

    private suspend fun extractMissingColors(missingApps: List<AppInfo>): Map<String, AppColorBucket> {
        if (missingApps.isEmpty()) return emptyMap()
        val pm = appContext.packageManager
        val newlyExtracted = mutableMapOf<String, AppColorBucket>()
        val chunks = missingApps.chunked(16)
        for (chunk in chunks) {
            if (!currentCoroutineContext().isActive) return newlyExtracted
            val chunkResults = coroutineScope {
                chunk.map { app ->
                    async(indexingDispatcher) {
                        val drawable = resolveAppIcon(pm, app.componentKey, app.packageName, app.activityName, app.userHandle)
                        if (drawable != null) {
                            val bucket = AppColorExtractor.extractColorBucket(drawable)
                            Pair(app.componentKey, bucket)
                        } else null
                    }
                }.awaitAll().filterNotNull()
            }

            for ((compKey, bucket) in chunkResults) {
                newlyExtracted[compKey] = bucket
            }
        }
        return newlyExtracted
    }

    private fun resolveAppIcon(
        pm: PackageManager,
        compKey: String,
        pkg: String,
        activity: String,
        userHandle: android.os.UserHandle
    ): Drawable? {
        if (ShortcutKey.isShortcutKey(compKey)) {
            return try {
                ShortcutHelper.loadShortcutDrawableForColor(appContext, compKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }

        val iconPackDrawable: Drawable? = try {
            IconPackManager.getIcon(compKey)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        if (iconPackDrawable != null) return iconPackDrawable

        if (userHandle != android.os.Process.myUserHandle()) {
            try {
                val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
                val list = launcherApps?.getActivityList(pkg, userHandle)
                val info = list?.firstOrNull { it.componentName.className == activity } ?: list?.firstOrNull()
                if (info != null) {
                    return info.getIcon(appContext.resources.displayMetrics.densityDpi)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {}
        }

        return try {
            val component = android.content.ComponentName(pkg, activity)
            try {
                pm.getActivityIcon(component)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getActivityInfo(component, PackageManager.ComponentInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getActivityInfo(component, 0)
                }
                info.loadIcon(pm)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            try {
                pm.getApplicationIcon(pkg)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Never fall back to pm.defaultActivityIcon so placeholder robot icons
                // are not color-extracted or persisted into launcher_cache_prefs.
                null
            }
        }
    }

    fun invalidateCache() {
        synchronized(stateLock) {
            indexingJob?.cancel()
            indexingJob = null
            indexingJobIsFullReindex = false
            indexingJobTargetVersion = -1L
            indexingHasPrivateApps = false
            val subsetJobsToCancel = subsetJobs.keys.toList()
            subsetJobs.clear()
            subsetJobsToCancel.forEach { it.cancel() }
            fullReindexOverlay.clear()
            privateProfileKeys.clear()
            lastIndexedIconPackVersion = -1L
            _appColors.value = emptyMap()
            if (appContext.isUserUnlockedSafe()) {
                prefs.edit().remove("app_icon_colors").remove("cached_colors_icon_pack_version").apply()
            }
        }
    }
}
