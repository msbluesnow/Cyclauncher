package dev.msbs.cyclauncher.shortcuts

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.annotation.DoNotInline
import androidx.annotation.RequiresApi
import coil3.SingletonImageLoader
import dev.msbs.cyclauncher.coil.IconEpochManager
import dev.msbs.cyclauncher.data.AppActionsManager
import dev.msbs.cyclauncher.data.AppColorManager
import dev.msbs.cyclauncher.model.AppShortcut
import dev.msbs.cyclauncher.model.PinnedShortcutJsonCodec
import dev.msbs.cyclauncher.model.PinnedShortcutRecord
import dev.msbs.cyclauncher.model.ProfileType
import dev.msbs.cyclauncher.model.ShortcutKey
import dev.msbs.cyclauncher.model.computeTargetOsPinnedIds
import dev.msbs.cyclauncher.utils.isUserUnlockedSafe
import java.util.concurrent.ConcurrentHashMap

/**
 * Central Android App Shortcuts helper (API 25+ contextual & pinned shortcuts, API 26+ PinItemRequest).
 *
 * All API 25 ([ShortcutInfo], [LauncherApps.ShortcutQuery], `onShortcutsChanged`) and API 26
 * ([LauncherApps.PinItemRequest]) framework references are strictly isolated inside `@RequiresApi`
 * nested helper objects with `@DoNotInline` methods so API 24 Dalvik/ART class verification never fails.
 */
object ShortcutHelper {

    const val MAX_CONTEXTUAL_SHORTCUTS = 4

    /**
     * Optional factory set by `CyclauncherApp.newImageLoader` in Stage 2 to map a [ShortcutKey]
     * string to its Coil 3 `ShortcutIconKey` for background icon prewarming.
     */
    @Volatile
    var iconPrewarmKeyFactory: ((String) -> Any)? = null

    private val contextualCache = ConcurrentHashMap<String, List<AppShortcut>>()

    /**
     * API-24-safe snapshot of live OS shortcut metadata retrieved from `LauncherApps.getShortcuts`.
     */
    data class LiveShortcutSnapshot(
        val shortcutId: String,
        val shortLabel: String,
        val longLabel: String?,
        val parentActivityName: String?,
        val isEnabled: Boolean,
        val disabledMessage: String?,
        val isPinnedInOs: Boolean
    )

    /**
     * API-24-safe metadata extracted from an incoming API 26+ `LauncherApps.PinItemRequest`.
     */
    data class ExtractedPinShortcut(
        val shortcutKey: String,
        val packageName: String,
        val shortcutId: String,
        val userSerialNumber: Long,
        val userHandle: UserHandle,
        val profileType: ProfileType,
        val shortLabel: String,
        val longLabel: String?,
        val parentActivityName: String?,
        val parentAppLabel: String?,
        val isEnabled: Boolean,
        val disabledMessage: String?
    )

    /**
     * API-24-safe wrapper around an active API 26+ shortcut pin request.
     */
    class PendingPinRequest internal constructor(
        val info: ExtractedPinShortcut,
        private val acceptAction: () -> Boolean,
        private val validCheck: () -> Boolean,
        private val previewIconLoader: (Context) -> Drawable?
    ) {
        fun isStillValid(): Boolean = try {
            validCheck()
        } catch (_: Throwable) {
            false
        }

        fun accept(): Boolean = acceptAction()

        fun loadPreviewDrawable(context: Context): Drawable? = try {
            previewIconLoader(context)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Resolves the canonical non-negative user serial number for [userHandle] via [UserManager].
     *
     * Never read `AppInfo.userSerialNumber` (which is `-1L` for personal profile apps).
     * Falls back to `0L` ONLY for [Process.myUserHandle]; returns `-1L` if secondary profile
     * serial resolution fails.
     */
    fun resolveUserSerial(context: Context, userHandle: UserHandle): Long {
        val um = context.getSystemService(Context.USER_SERVICE) as? UserManager
        val serial = try {
            um?.getSerialNumberForUser(userHandle) ?: -1L
        } catch (_: Throwable) {
            -1L
        }
        if (serial >= 0L) return serial
        return if (userHandle == Process.myUserHandle()) 0L else -1L
    }

    /**
     * Resolves a [UserHandle] for the given non-negative [userSerialNumber].
     */
    fun resolveUserHandleForSerial(context: Context, userSerialNumber: Long): UserHandle? {
        if (userSerialNumber < 0L) return null
        val myUser = Process.myUserHandle()
        if (resolveUserSerial(context, myUser) == userSerialNumber) return myUser
        val um = context.getSystemService(Context.USER_SERVICE) as? UserManager ?: return null
        return try {
            um.getUserForSerialNumber(userSerialNumber)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Returns `true` only when the OS supports shortcuts (API 25+), the primary user is unlocked
     * (not in Direct Boot), and for secondary profiles the target profile is unlocked and not in quiet mode.
     */
    fun isProfileAvailableForShortcuts(context: Context, userHandle: UserHandle): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false
        if (!context.isUserUnlockedSafe()) return false
        if (userHandle != Process.myUserHandle()) {
            val um = context.getSystemService(Context.USER_SERVICE) as? UserManager ?: return false
            val isQuiet = try {
                um.isQuietModeEnabled(userHandle)
            } catch (_: Throwable) {
                true
            }
            if (isQuiet) return false
            val isUnlocked = try {
                um.isUserUnlocked(userHandle)
            } catch (_: Throwable) {
                false
            }
            if (!isUnlocked) return false
        }
        return true
    }

    /**
     * Safely checks whether Cyclauncher currently holds Android's shortcut host permission
     * (typically granted when Cyclauncher is the default Home app).
     */
    fun hasShortcutHostPermissionSafe(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false
        return try {
            ShortcutApi25Helper.hasShortcutHostPermission(context)
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Fast non-blocking cache lookup for contextual shortcuts.
     * Returns `emptyList()` immediately when shortcuts are unavailable on this API/profile/permission state,
     * a cached list on hit, or `null` on cache miss (signaling caller to perform bounded IO query).
     */
    fun getCachedContextualShortcuts(
        context: Context,
        packageName: String,
        activityName: String,
        userHandle: UserHandle
    ): List<AppShortcut>? {
        if (!isProfileAvailableForShortcuts(context, userHandle)) return emptyList()
        if (!hasShortcutHostPermissionSafe(context)) return emptyList()
        val userSerial = resolveUserSerial(context, userHandle)
        if (userSerial < 0L) return emptyList()
        val cacheKey = contextualCacheKey(userSerial, packageName, activityName)
        return contextualCache[cacheKey]
    }

    /**
     * Queries enabled contextual (manifest + dynamic) shortcuts for `(packageName, activityName, userHandle)`,
     * sorted static-first -> `rank` ascending -> `id` ascending and capped at [MAX_CONTEXTUAL_SHORTCUTS].
     *
     * Supports `activity-alias` custom-icon apps (e.g. Telegram/Signal) by querying the whole package
     * without `setActivity` and falling back to the package's enabled dynamic shortcuts when none match
     * [activityName] directly.
     */
    fun queryContextualShortcuts(
        context: Context,
        packageName: String,
        activityName: String,
        userHandle: UserHandle,
        useCache: Boolean = true
    ): List<AppShortcut> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return emptyList()
        if (!isProfileAvailableForShortcuts(context, userHandle)) return emptyList()
        if (!hasShortcutHostPermissionSafe(context)) return emptyList()
        val userSerial = resolveUserSerial(context, userHandle)
        if (userSerial < 0L) return emptyList()

        val cacheKey = contextualCacheKey(userSerial, packageName, activityName)
        if (useCache) {
            contextualCache[cacheKey]?.let { return it }
        }

        val result = try {
            ShortcutApi25Helper.queryContextualShortcuts(
                context = context,
                packageName = packageName,
                activityName = activityName,
                userHandle = userHandle,
                userSerial = userSerial
            )
        } catch (_: Throwable) {
            return emptyList()
        }

        contextualCache[cacheKey] = result
        return result
    }

    fun invalidateContextualCacheForPackage(userSerialNumber: Long, packageName: String) {
        if (userSerialNumber < 0L) {
            invalidateContextualCacheForPackageAllProfiles(packageName)
            return
        }
        val prefix = "$userSerialNumber:$packageName/"
        contextualCache.keys.removeAll { it.startsWith(prefix) }
    }

    fun invalidateContextualCacheForPackageAllProfiles(packageName: String) {
        val marker = ":$packageName/"
        contextualCache.keys.removeAll { it.contains(marker) }
    }

    fun invalidateContextualCacheForProfile(userSerialNumber: Long) {
        if (userSerialNumber < 0L) return
        val prefix = "$userSerialNumber:"
        contextualCache.keys.removeAll { it.startsWith(prefix) }
    }

    fun invalidateAllContextualCaches() {
        contextualCache.clear()
    }

    /**
     * Returns whether `(packageName, shortcutId, userHandle)` is currently present in Cyclauncher's
     * OS `FLAG_MATCH_PINNED` set.
     */
    fun isShortcutPinnedInOs(
        context: Context,
        packageName: String,
        shortcutId: String,
        userHandle: UserHandle
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false
        if (!isProfileAvailableForShortcuts(context, userHandle)) return false
        if (!hasShortcutHostPermissionSafe(context)) return false
        return try {
            ShortcutApi25Helper.isShortcutPinned(context, packageName, shortcutId, userHandle)
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Queries a single shortcut's live metadata across `MANIFEST | DYNAMIC | PINNED`.
     */
    fun queryShortcutMetadata(
        context: Context,
        packageName: String,
        shortcutId: String,
        userHandle: UserHandle
    ): LiveShortcutSnapshot? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return null
        if (!isProfileAvailableForShortcuts(context, userHandle)) return null
        if (!hasShortcutHostPermissionSafe(context)) return null
        return try {
            ShortcutApi25Helper.queryShortcutMetadata(context, packageName, shortcutId, userHandle)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Queries all live shortcuts (`MANIFEST | DYNAMIC | PINNED`) for `(packageName, userHandle)`.
     * Returns `null` if the Binder query failed or shortcuts are unavailable (distinguishing IPC errors
     * from a legitimately empty shortcut list).
     */
    fun queryPackageShortcutsSnapshot(
        context: Context,
        packageName: String,
        userHandle: UserHandle
    ): Map<String, LiveShortcutSnapshot>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return null
        if (!isProfileAvailableForShortcuts(context, userHandle)) return null
        if (!hasShortcutHostPermissionSafe(context)) return null
        return try {
            ShortcutApi25Helper.queryPackageShortcutsSnapshot(context, packageName, userHandle)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Synchronizes Cyclauncher's authoritative OS pinned shortcut ID list for `(packageName, userHandle)`
     * using [computeTargetOsPinnedIds] so existing pinned shortcuts for the package are never overwritten
     * and unpinning the last shortcut passes `emptyList()`.
     */
    fun syncOsPinnedShortcutsForPackage(
        context: Context,
        packageName: String,
        userHandle: UserHandle,
        persistedDesiredIds: Collection<String>,
        addedId: String? = null,
        removedId: String? = null
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false
        if (!isProfileAvailableForShortcuts(context, userHandle)) return false
        if (!hasShortcutHostPermissionSafe(context)) return false
        val targetIds = computeTargetOsPinnedIds(
            persistedDesiredIdsForPkgAndUser = persistedDesiredIds,
            addedId = addedId,
            removedId = removedId
        )
        return try {
            ShortcutApi25Helper.pinShortcuts(context, packageName, targetIds, userHandle)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Starts an app shortcut safely on API 25+, returning `true` on launch or `false` if unavailable/failed.
     */
    fun startShortcut(
        context: Context,
        packageName: String,
        shortcutId: String,
        userHandle: UserHandle,
        sourceBounds: Rect? = null,
        startActivityOptions: Bundle? = null
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return false
        if (!isProfileAvailableForShortcuts(context, userHandle)) return false
        return try {
            ShortcutApi25Helper.startShortcut(
                context = context,
                packageName = packageName,
                shortcutId = shortcutId,
                userHandle = userHandle,
                sourceBounds = sourceBounds,
                startActivityOptions = startActivityOptions
            )
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Extracts and validates an incoming API 26+ `LauncherApps.PinItemRequest` from [intent].
     * Returns `null` on API < 26, during Direct Boot, if the request is invalid/non-shortcut,
     * or if the target profile is locked/quiet.
     */
    fun extractPinShortcutRequest(context: Context, intent: Intent?): PendingPinRequest? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || intent == null) return null
        if (!context.isUserUnlockedSafe()) return null
        return try {
            PinShortcutApi26Helper.extractPinShortcutRequest(context, intent)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Loads the raw shortcut icon drawable for [shortcutKey] strictly for color extraction in `AppColorManager`.
     * Returns `null` (without falling back to parent `PackageManager.getApplicationIcon`) whenever
     * the profile is locked/quiet or the shortcut is unavailable.
     */
    fun loadShortcutDrawableForColor(context: Context, shortcutKey: String): Drawable? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return null
        val parsed = ShortcutKey.parse(shortcutKey) ?: return null
        val targetUser = resolveUserHandleForSerial(context, parsed.userSerialNumber) ?: return null
        return loadShortcutIconDrawable(
            context = context,
            packageName = parsed.packageName,
            shortcutId = parsed.shortcutId,
            userHandle = targetUser,
            badged = false
        )
    }

    /**
     * Loads the shortcut icon drawable for `(packageName, shortcutId, userHandle)` on API 25+.
     * Safe for Stage 2's `ShortcutIconFetcher` and `AppColorManager`.
     */
    fun loadShortcutIconDrawable(
        context: Context,
        packageName: String,
        shortcutId: String,
        userHandle: UserHandle,
        badged: Boolean = false
    ): Drawable? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return null
        if (!isProfileAvailableForShortcuts(context, userHandle)) return null
        if (!hasShortcutHostPermissionSafe(context)) return null
        return try {
            ShortcutApi25Helper.loadShortcutIconDrawable(
                context = context,
                packageName = packageName,
                shortcutId = shortcutId,
                userHandle = userHandle,
                badged = badged
            )
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Checks whether [packageName] is genuinely installed for [userHandle].
     * Conservatively returns `true` if the profile is locked/quiet or the query fails transiently,
     * so persisted shortcuts are never falsely wiped.
     */
    fun isPackageInstalledForUser(
        context: Context,
        packageName: String,
        userHandle: UserHandle
    ): Boolean {
        if (!context.isUserUnlockedSafe()) return true
        if (userHandle == Process.myUserHandle()) {
            val pm = context.packageManager
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(packageName, 0)
                }
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            } catch (_: Throwable) {
                true
            }
        }

        val um = context.getSystemService(Context.USER_SERVICE) as? UserManager ?: return true
        val isQuietOrLocked = try {
            um.isQuietModeEnabled(userHandle) || !um.isUserUnlocked(userHandle)
        } catch (_: Throwable) {
            true
        }
        if (isQuietOrLocked) return true

        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            ?: return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return try {
                PinShortcutApi26Helper.isPackageInstalled(launcherApps, packageName, userHandle)
            } catch (_: PackageManager.NameNotFoundException) {
                false
            } catch (_: Throwable) {
                true
            }
        }
        return try {
            launcherApps.isPackageEnabled(packageName, userHandle) ||
                launcherApps.getActivityList(packageName, userHandle).isNotEmpty()
        } catch (_: Throwable) {
            true
        }
    }

    /**
     * Reconciles all persisted [PinnedShortcutRecord]s against live OS state for every unlocked,
     * non-quiet profile.
     *
     * Privacy & data-safety guarantees:
     * - No-ops without modifying storage when lacking host permission or during Direct Boot.
     * - NEVER deletes `ProfileType.PRIVATE` records when Private Space is locked/hidden
     *   (including Android 15 "Hide Private Space when locked" where `getUserForSerialNumber` returns `null`).
     * - Purges `ProfileType.PRIVATE` records ONLY when Private Space IS unlocked and a record belongs
     *   to a stale serial != the active Private Space serial, or when a package is genuinely uninstalled.
     * - Purges `ProfileType.WORK` records when unlocked and absent from `userProfiles`, or when a package
     *   is genuinely uninstalled.
     * - Re-pins persisted shortcuts present in manifest/dynamic that are not yet OS-pinned, refreshes
     *   metadata, and marks missing IDs of still-installed apps as `isEnabled = false`.
     */
    fun reconcileAllPinnedShortcuts(
        context: Context,
        actionsManager: AppActionsManager,
        activePrivateUser: UserHandle? = null,
        isPrivateSpaceLocked: Boolean = true,
        onRemovedKeys: ((Collection<String>) -> Unit)? = null
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        if (!context.isUserUnlockedSafe()) return
        if (!hasShortcutHostPermissionSafe(context)) return

        val currentRecords = actionsManager.pinnedShortcuts.value
        if (currentRecords.isEmpty()) return

        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager ?: return
        val myUser = Process.myUserHandle()
        val myUserSerial = resolveUserSerial(context, myUser)
        val visibleProfiles = try {
            userManager.userProfiles
        } catch (_: Throwable) {
            return
        }

        val livePrivateUser = activePrivateUser?.takeIf {
            !isPrivateSpaceLocked && isProfileAvailableForShortcuts(context, it)
        }
        val activePrivateSerial = livePrivateUser?.let { resolveUserSerial(context, it).takeIf { s -> s >= 0L } }

        val purgedKeys = LinkedHashSet<String>()
        val updatedRecords = mutableListOf<PinnedShortcutRecord>()

        val grouped = currentRecords.values.groupBy { it.userSerialNumber to it.packageName }
        for ((groupKey, records) in grouped) {
            val (_, packageName) = groupKey
            val activeRecordsForPkg = mutableListOf<Pair<PinnedShortcutRecord, UserHandle>>()

            for (record in records) {
                when (record.profileType) {
                    ProfileType.PRIVATE -> {
                        if (livePrivateUser == null || activePrivateSerial == null) {
                            // Private Space is locked or hidden — NEVER delete these records
                            continue
                        }
                        if (record.userSerialNumber != activePrivateSerial) {
                            // Stale record from a previously deleted Private Space
                            purgedKeys.add(record.shortcutKey)
                        } else {
                            activeRecordsForPkg.add(record to livePrivateUser)
                        }
                    }

                    ProfileType.WORK -> {
                        val workUser = try {
                            userManager.getUserForSerialNumber(record.userSerialNumber)
                        } catch (_: Throwable) {
                            null
                        }
                        if (workUser == null || workUser !in visibleProfiles) {
                            // Work profile is never hidden from userProfiles; absence means deleted
                            purgedKeys.add(record.shortcutKey)
                        } else if (isProfileAvailableForShortcuts(context, workUser)) {
                            activeRecordsForPkg.add(record to workUser)
                        }
                    }

                    ProfileType.PERSONAL -> {
                        val personalUser = if (record.userSerialNumber == myUserSerial) {
                            myUser
                        } else {
                            try {
                                userManager.getUserForSerialNumber(record.userSerialNumber)
                            } catch (_: Throwable) {
                                null
                            }
                        }
                        if (personalUser != null && isProfileAvailableForShortcuts(context, personalUser)) {
                            activeRecordsForPkg.add(record to personalUser)
                        }
                    }
                }
            }

            if (activeRecordsForPkg.isEmpty()) continue
            val targetUser = activeRecordsForPkg.first().second

            if (!isPackageInstalledForUser(context, packageName, targetUser)) {
                for ((record, _) in activeRecordsForPkg) {
                    purgedKeys.add(record.shortcutKey)
                }
                continue
            }

            val liveMap = queryPackageShortcutsSnapshot(context, packageName, targetUser) ?: continue
            var needsOsRepin = false
            val desiredIds = mutableListOf<String>()

            for ((record, _) in activeRecordsForPkg) {
                desiredIds.add(record.shortcutId)
                val live = liveMap[record.shortcutId]
                if (live != null) {
                    if (!live.isPinnedInOs) {
                        needsOsRepin = true
                    }
                    val refreshed = record.copy(
                        shortLabel = live.shortLabel,
                        longLabel = live.longLabel,
                        parentActivityName = live.parentActivityName ?: record.parentActivityName,
                        isEnabled = live.isEnabled,
                        disabledMessage = live.disabledMessage
                    )
                    if (refreshed != record) {
                        updatedRecords.add(refreshed)
                    }
                } else {
                    if (record.isEnabled) {
                        updatedRecords.add(record.copy(isEnabled = false))
                    }
                }
            }

            if (needsOsRepin) {
                syncOsPinnedShortcutsForPackage(
                    context = context,
                    packageName = packageName,
                    userHandle = targetUser,
                    persistedDesiredIds = desiredIds
                )
            }
        }

        if (purgedKeys.isNotEmpty()) {
            actionsManager.removePinnedShortcutsByKeys(purgedKeys)
            onRemovedKeys?.invoke(purgedKeys)
        }
        if (updatedRecords.isNotEmpty()) {
            actionsManager.updatePinnedShortcutRecords(updatedRecords)
        }
    }

    /**
     * Handles `LauncherApps.Callback.onShortcutsChanged` safely:
     * invalidates contextual cache, bumps [IconEpochManager], evicts Coil shortcut memory cache,
     * clears package shortcut color keys, and re-queries full `MANIFEST | DYNAMIC | PINNED`
     * `ShortcutInfo` (never relying on potentially stripped callback items) when pinned shortcuts
     * exist for `(userSerial, packageName)`.
     *
     * @return `true` if persisted pinned shortcuts for `(userSerial, packageName)` were refreshed.
     */
    fun handleShortcutsChanged(
        context: Context,
        packageName: String,
        userHandle: UserHandle,
        actionsManager: AppActionsManager,
        appColorManager: AppColorManager
    ): Boolean {
        val userSerial = resolveUserSerial(context, userHandle)
        if (userSerial >= 0L) {
            invalidateContextualCacheForPackage(userSerial, packageName)
            appColorManager.removePackageShortcutKeys(userSerial, packageName)
        } else {
            invalidateContextualCacheForPackageAllProfiles(packageName)
        }

        IconEpochManager.incrementEpoch(packageName)
        evictShortcutMemoryCache(
            context = context,
            userSerials = if (userSerial >= 0L) listOf(userSerial) else null,
            packageName = packageName
        )

        if (userSerial < 0L ||
            !isProfileAvailableForShortcuts(context, userHandle) ||
            !hasShortcutHostPermissionSafe(context) ||
            !actionsManager.hasPinnedShortcutsForPackage(userSerial, packageName)
        ) {
            return false
        }

        val liveMap = queryPackageShortcutsSnapshot(context, packageName, userHandle) ?: return false
        val persistedForPkg = actionsManager.getPinnedShortcutsForPackage(userSerial, packageName)
        if (persistedForPkg.isEmpty()) return false

        val updates = mutableListOf<PinnedShortcutRecord>()
        for (record in persistedForPkg) {
            val live = liveMap[record.shortcutId]
            val refreshed = if (live != null) {
                // One-shot PinItemRequest shortcuts returned solely via FLAG_MATCH_PINNED keep live.isEnabled
                record.copy(
                    shortLabel = live.shortLabel,
                    longLabel = live.longLabel,
                    parentActivityName = live.parentActivityName ?: record.parentActivityName,
                    isEnabled = live.isEnabled,
                    disabledMessage = live.disabledMessage
                )
            } else {
                record.copy(isEnabled = false)
            }
            if (refreshed != record) {
                updates.add(refreshed)
            }
        }
        if (updates.isNotEmpty()) {
            actionsManager.updatePinnedShortcutRecords(updates)
        }
        return true
    }

    /**
     * Evicts shortcut icon entries directly from Coil 3's [SingletonImageLoader] memory cache using
     * [ShortcutKey.COIL_CACHE_PREFIX], requiring zero compile-time coupling to `ShortcutIconFetcher`.
     */
    fun evictShortcutMemoryCache(
        context: Context,
        userSerials: Collection<Long>? = null,
        packageName: String? = null,
        shortcutKey: String? = null
    ) {
        try {
            val memoryCache = SingletonImageLoader.get(context.applicationContext).memoryCache ?: return
            val keysToRemove = memoryCache.keys.filter { cacheKey ->
                val keyStr = cacheKey.key
                if (!keyStr.startsWith(ShortcutKey.COIL_CACHE_PREFIX)) return@filter false
                when {
                    shortcutKey != null -> {
                        keyStr.startsWith("${ShortcutKey.COIL_CACHE_PREFIX}$shortcutKey:")
                    }
                    userSerials != null && packageName != null -> {
                        userSerials.any { serial ->
                            keyStr.startsWith("${ShortcutKey.COIL_CACHE_PREFIX}${ShortcutKey.packagePrefix(serial, packageName)}")
                        }
                    }
                    userSerials != null -> {
                        userSerials.any { serial ->
                            keyStr.startsWith("${ShortcutKey.COIL_CACHE_PREFIX}${ShortcutKey.profilePrefix(serial)}")
                        }
                    }
                    packageName != null -> {
                        keyStr.contains(":$packageName:")
                    }
                    else -> true
                }
            }
            for (k in keysToRemove) {
                memoryCache.remove(k)
            }
        } catch (_: Throwable) {}
    }

    /**
     * Evicts shortcut icons from Coil 3's memory cache matching raw string profile serial/hash tokens.
     */
    fun evictShortcutMemoryCacheByTokens(context: Context, profileTokens: Collection<String>) {
        val prefixes = profileTokens
            .map { it.trim().removePrefix("#") }
            .filter { it.isNotEmpty() }
            .map { "${ShortcutKey.COIL_CACHE_PREFIX}${ShortcutKey.PREFIX}$it:" }
            .distinct()
        if (prefixes.isEmpty()) return
        try {
            val memoryCache = SingletonImageLoader.get(context.applicationContext).memoryCache ?: return
            val keysToRemove = memoryCache.keys.filter { cacheKey ->
                val keyStr = cacheKey.key
                prefixes.any { prefix -> keyStr.startsWith(prefix) }
            }
            for (k in keysToRemove) {
                memoryCache.remove(k)
            }
        } catch (_: Throwable) {}
    }

    /**
     * Creates a [LauncherApps.Callback] that is safe on API 24 (without referencing `ShortcutInfo`
     * in loaded bytecode) while wiring `onShortcutsChanged` on API 25+.
     */
    fun createLauncherAppsCallback(
        onPackageAdded: (packageName: String, user: UserHandle) -> Unit,
        onPackageChanged: (packageName: String, user: UserHandle) -> Unit,
        onPackageRemoved: (packageName: String, user: UserHandle) -> Unit,
        onPackagesAvailable: (packageNames: Array<out String>, user: UserHandle, replacing: Boolean) -> Unit,
        onPackagesUnavailable: (packageNames: Array<out String>, user: UserHandle, replacing: Boolean) -> Unit,
        onShortcutsChanged: (packageName: String, user: UserHandle) -> Unit
    ): LauncherApps.Callback {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            ShortcutApi25Helper.createCallback(
                onPackageAdded = onPackageAdded,
                onPackageChanged = onPackageChanged,
                onPackageRemoved = onPackageRemoved,
                onPackagesAvailable = onPackagesAvailable,
                onPackagesUnavailable = onPackagesUnavailable,
                onShortcutsChanged = onShortcutsChanged
            )
        } else {
            object : LauncherApps.Callback() {
                override fun onPackageAdded(packageName: String, user: UserHandle) {
                    onPackageAdded(packageName, user)
                }

                override fun onPackageChanged(packageName: String, user: UserHandle) {
                    onPackageChanged(packageName, user)
                }

                override fun onPackageRemoved(packageName: String, user: UserHandle) {
                    onPackageRemoved(packageName, user)
                }

                override fun onPackagesAvailable(
                    packageNames: Array<out String>,
                    user: UserHandle,
                    replacing: Boolean
                ) {
                    onPackagesAvailable(packageNames, user, replacing)
                }

                override fun onPackagesUnavailable(
                    packageNames: Array<out String>,
                    user: UserHandle,
                    replacing: Boolean
                ) {
                    onPackagesUnavailable(packageNames, user, replacing)
                }
            }
        }
    }

    internal fun resolveParentAppLabel(
        context: Context,
        packageName: String,
        activityName: String?,
        userHandle: UserHandle
    ): String? {
        try {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            if (launcherApps != null) {
                val activities = launcherApps.getActivityList(packageName, userHandle)
                val match = if (!activityName.isNullOrBlank()) {
                    activities.firstOrNull { it.componentName.className == activityName }
                } else {
                    null
                } ?: activities.firstOrNull()
                val label = match?.label?.toString()?.trim()
                if (!label.isNullOrEmpty()) return label
            }
        } catch (_: Throwable) {}

        if (userHandle == Process.myUserHandle()) {
            try {
                val pm = context.packageManager
                val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(packageName, 0)
                }
                val label = pm.getApplicationLabel(appInfo).toString().trim()
                if (label.isNotEmpty()) return label
            } catch (_: Throwable) {}
        }
        return null
    }

    private fun contextualCacheKey(userSerial: Long, packageName: String, activityName: String): String {
        return "$userSerial:$packageName/$activityName"
    }

    @RequiresApi(Build.VERSION_CODES.N_MR1)
    private object ShortcutApi25Helper {

        @DoNotInline
        fun hasShortcutHostPermission(context: Context): Boolean {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return false
            return launcherApps.hasShortcutHostPermission()
        }

        @DoNotInline
        fun queryContextualShortcuts(
            context: Context,
            packageName: String,
            activityName: String,
            userHandle: UserHandle,
            userSerial: Long
        ): List<AppShortcut> {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return emptyList()
            val query = LauncherApps.ShortcutQuery()
                .setPackage(packageName)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                )
            val rawShortcuts = launcherApps.getShortcuts(query, userHandle) ?: return emptyList()
            val enabled = rawShortcuts.filter { it.isEnabled }
            if (enabled.isEmpty()) return emptyList()

            val matched = if (activityName.isBlank()) {
                enabled
            } else {
                enabled.filter { info ->
                    val comp = info.activity
                    comp == null || comp.className == activityName
                }
            }

            val candidates = if (activityName.isBlank() || matched.any { it.isDynamic }) {
                matched
            } else {
                val merged = LinkedHashMap<String, ShortcutInfo>()
                for (info in matched) {
                    merged[info.id] = info
                }
                for (info in enabled) {
                    if (info.isDynamic) {
                        merged.putIfAbsent(info.id, info)
                    }
                }
                merged.values.toList()
            }

            if (candidates.isEmpty()) return emptyList()

            val sorted = candidates
                .sortedWith(
                    compareByDescending<ShortcutInfo> { it.isDeclaredInManifest }
                        .thenBy { it.rank }
                        .thenBy { it.id }
                )
                .take(MAX_CONTEXTUAL_SHORTCUTS)

            val profileType = ProfileType.fromUserHandle(context, userHandle)
            val result = ArrayList<AppShortcut>(sorted.size)
            for (info in sorted) {
                val id = info.id
                val key = try {
                    ShortcutKey.encode(userSerial, packageName, id)
                } catch (_: IllegalArgumentException) {
                    continue
                }
                val longLabel = info.longLabel?.toString()?.trim()
                    ?.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
                    ?.takeIf { it.isNotEmpty() }
                val shortLabel = info.shortLabel?.toString()?.trim()
                    ?.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
                    ?.takeIf { it.isNotEmpty() }
                    ?: longLabel
                    ?: id.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
                result.add(
                    AppShortcut(
                        shortcutKey = key,
                        packageName = packageName,
                        shortcutId = id,
                        userSerialNumber = userSerial,
                        profileType = profileType,
                        shortLabel = shortLabel,
                        longLabel = longLabel,
                        isStatic = info.isDeclaredInManifest,
                        rank = info.rank
                    )
                )
            }
            return result
        }

        @DoNotInline
        fun isShortcutPinned(
            context: Context,
            packageName: String,
            shortcutId: String,
            userHandle: UserHandle
        ): Boolean {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return false
            val query = LauncherApps.ShortcutQuery()
                .setPackage(packageName)
                .setShortcutIds(listOf(shortcutId))
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            return !launcherApps.getShortcuts(query, userHandle).isNullOrEmpty()
        }

        @DoNotInline
        fun queryShortcutMetadata(
            context: Context,
            packageName: String,
            shortcutId: String,
            userHandle: UserHandle
        ): LiveShortcutSnapshot? {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return null
            val query = LauncherApps.ShortcutQuery()
                .setPackage(packageName)
                .setShortcutIds(listOf(shortcutId))
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            val info = launcherApps.getShortcuts(query, userHandle)?.firstOrNull() ?: return null
            return info.toLiveSnapshot()
        }

        @DoNotInline
        fun queryPackageShortcutsSnapshot(
            context: Context,
            packageName: String,
            userHandle: UserHandle
        ): Map<String, LiveShortcutSnapshot>? {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return null
            val query = LauncherApps.ShortcutQuery()
                .setPackage(packageName)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            val list = launcherApps.getShortcuts(query, userHandle) ?: return emptyMap()
            val map = LinkedHashMap<String, LiveShortcutSnapshot>(list.size)
            for (info in list) {
                map[info.id] = info.toLiveSnapshot()
            }
            return map
        }

        @DoNotInline
        fun pinShortcuts(
            context: Context,
            packageName: String,
            shortcutIds: List<String>,
            userHandle: UserHandle
        ) {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: throw IllegalStateException("LauncherApps unavailable")
            launcherApps.pinShortcuts(packageName, shortcutIds, userHandle)
        }

        @DoNotInline
        fun startShortcut(
            context: Context,
            packageName: String,
            shortcutId: String,
            userHandle: UserHandle,
            sourceBounds: Rect?,
            startActivityOptions: Bundle?
        ) {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: throw IllegalStateException("LauncherApps unavailable")
            launcherApps.startShortcut(packageName, shortcutId, sourceBounds, startActivityOptions, userHandle)
        }

        @DoNotInline
        fun loadShortcutIconDrawable(
            context: Context,
            packageName: String,
            shortcutId: String,
            userHandle: UserHandle,
            badged: Boolean
        ): Drawable? {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return null
            val query = LauncherApps.ShortcutQuery()
                .setPackage(packageName)
                .setShortcutIds(listOf(shortcutId))
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            val info = launcherApps.getShortcuts(query, userHandle)?.firstOrNull() ?: return null
            return loadDrawableForShortcutInfo(context, launcherApps, info, badged)
        }

        @DoNotInline
        fun loadDrawableForShortcutInfo(
            context: Context,
            launcherApps: LauncherApps,
            info: ShortcutInfo,
            badged: Boolean
        ): Drawable? {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val iconDpi = am?.launcherLargeIconDensity?.takeIf { it > 0 }
                ?: context.resources.displayMetrics.densityDpi
            return if (badged) {
                launcherApps.getShortcutBadgedIconDrawable(info, iconDpi)
            } else {
                launcherApps.getShortcutIconDrawable(info, iconDpi)
            }
        }

        @DoNotInline
        fun createCallback(
            onPackageAdded: (packageName: String, user: UserHandle) -> Unit,
            onPackageChanged: (packageName: String, user: UserHandle) -> Unit,
            onPackageRemoved: (packageName: String, user: UserHandle) -> Unit,
            onPackagesAvailable: (packageNames: Array<out String>, user: UserHandle, replacing: Boolean) -> Unit,
            onPackagesUnavailable: (packageNames: Array<out String>, user: UserHandle, replacing: Boolean) -> Unit,
            onShortcutsChanged: (packageName: String, user: UserHandle) -> Unit
        ): LauncherApps.Callback {
            return object : LauncherApps.Callback() {
                override fun onPackageAdded(packageName: String, user: UserHandle) {
                    onPackageAdded(packageName, user)
                }

                override fun onPackageChanged(packageName: String, user: UserHandle) {
                    onPackageChanged(packageName, user)
                }

                override fun onPackageRemoved(packageName: String, user: UserHandle) {
                    onPackageRemoved(packageName, user)
                }

                override fun onPackagesAvailable(
                    packageNames: Array<out String>,
                    user: UserHandle,
                    replacing: Boolean
                ) {
                    onPackagesAvailable(packageNames, user, replacing)
                }

                override fun onPackagesUnavailable(
                    packageNames: Array<out String>,
                    user: UserHandle,
                    replacing: Boolean
                ) {
                    onPackagesUnavailable(packageNames, user, replacing)
                }

                override fun onShortcutsChanged(
                    packageName: String,
                    shortcuts: MutableList<ShortcutInfo>,
                    user: UserHandle
                ) {
                    onShortcutsChanged(packageName, user)
                }
            }
        }

        private fun ShortcutInfo.toLiveSnapshot(): LiveShortcutSnapshot {
            val longLabel = longLabel?.toString()?.trim()
                ?.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
                ?.takeIf { it.isNotEmpty() }
            val shortLabel = shortLabel?.toString()?.trim()
                ?.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
                ?.takeIf { it.isNotEmpty() }
                ?: longLabel
                ?: id.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
            val disabledMsg = disabledMessage?.toString()?.trim()
                ?.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
                ?.takeIf { it.isNotEmpty() }
            return LiveShortcutSnapshot(
                shortcutId = id,
                shortLabel = shortLabel,
                longLabel = longLabel,
                parentActivityName = activity?.className?.takeIf { it.isNotBlank() },
                isEnabled = isEnabled,
                disabledMessage = disabledMsg,
                isPinnedInOs = isPinned
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private object PinShortcutApi26Helper {

        @DoNotInline
        fun isPackageInstalled(
            launcherApps: LauncherApps,
            packageName: String,
            userHandle: UserHandle
        ): Boolean {
            return launcherApps.getApplicationInfo(packageName, 0, userHandle) != null
        }

        @DoNotInline
        fun extractPinShortcutRequest(context: Context, intent: Intent): PendingPinRequest? {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return null
            val request = launcherApps.getPinItemRequest(intent) ?: return null
            if (request.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) return null
            if (!request.isValid) return null
            val info = request.shortcutInfo ?: return null

            val userHandle = info.userHandle ?: return null
            if (!isProfileAvailableForShortcuts(context, userHandle)) return null

            val userSerial = resolveUserSerial(context, userHandle)
            if (userSerial < 0L) return null

            val packageName = info.`package`
            val shortcutId = info.id
            val shortcutKey = try {
                ShortcutKey.encode(userSerial, packageName, shortcutId)
            } catch (_: IllegalArgumentException) {
                return null
            }

            val profileType = ProfileType.fromUserHandle(context, userHandle)
            val longLabel = info.longLabel?.toString()?.trim()
                ?.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
                ?.takeIf { it.isNotEmpty() }
            val shortLabel = info.shortLabel?.toString()?.trim()
                ?.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
                ?.takeIf { it.isNotEmpty() }
                ?: longLabel
                ?: shortcutId.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
            val parentActivityName = info.activity?.className?.takeIf { it.isNotBlank() }
            val parentAppLabel = resolveParentAppLabel(context, packageName, parentActivityName, userHandle)
            val disabledMsg = info.disabledMessage?.toString()?.trim()
                ?.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
                ?.takeIf { it.isNotEmpty() }

            val extracted = ExtractedPinShortcut(
                shortcutKey = shortcutKey,
                packageName = packageName,
                shortcutId = shortcutId,
                userSerialNumber = userSerial,
                userHandle = userHandle,
                profileType = profileType,
                shortLabel = shortLabel,
                longLabel = longLabel,
                parentActivityName = parentActivityName,
                parentAppLabel = parentAppLabel,
                isEnabled = info.isEnabled,
                disabledMessage = disabledMsg
            )

            return PendingPinRequest(
                info = extracted,
                acceptAction = { request.accept() },
                validCheck = { request.isValid },
                previewIconLoader = { ctx ->
                    val la = ctx.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                    if (la != null) {
                        ShortcutApi25Helper.loadDrawableForShortcutInfo(ctx, la, info, badged = false)
                    } else {
                        null
                    }
                }
            )
        }
    }
}
