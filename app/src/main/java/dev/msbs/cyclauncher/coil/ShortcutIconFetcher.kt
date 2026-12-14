package dev.msbs.cyclauncher.coil

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PaintFlagsDrawFilter
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.os.UserHandle
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import dev.msbs.cyclauncher.data.AppActionsManager
import dev.msbs.cyclauncher.icons.IconPackManager
import dev.msbs.cyclauncher.icons.IconShapeHelper
import dev.msbs.cyclauncher.model.ProfileType
import dev.msbs.cyclauncher.model.ShortcutKey
import dev.msbs.cyclauncher.shortcuts.ShortcutHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Coil 3 request key representing an Android App Shortcut icon with badge toggle,
 * per-package epoch, active icon pack version, and system icon shape generation.
 */
data class ShortcutIconKey(
    val shortcutKey: String,
    val includeBadge: Boolean = true,
    val epoch: Long = IconEpochManager.getEpoch(ShortcutKey.parse(shortcutKey)?.packageName.orEmpty()),
    val iconPackVersionKey: String = "${IconPackManager.activePackageName.orEmpty()}@${IconPackManager.packGeneration}",
    val shapeGeneration: Long = IconShapeHelper.shapeGeneration
)

/**
 * Coil 3 Keyer emitting memory-cache keys prefixed with [ShortcutKey.COIL_CACHE_PREFIX]
 * so `ShortcutHelper.evictShortcutMemoryCache*` matches seamlessly.
 */
class ShortcutIconKeyer : Keyer<ShortcutIconKey> {
    override fun key(data: ShortcutIconKey, options: Options): String {
        return "${ShortcutKey.COIL_CACHE_PREFIX}${data.shortcutKey}:b=${if (data.includeBadge) 1 else 0}:e=${data.epoch}:p=${data.iconPackVersionKey}:s=${data.shapeGeneration}"
    }
}

/**
 * Coil 3 Fetcher for loading Android App Shortcut icons on bounded background IO threads.
 *
 * Keeps all `Bitmap` and `Drawable` objects strictly inside Coil's pipeline (never in ViewModel/StateFlow),
 * enforces Direct Boot / Work quiet-mode / Private Space confidentiality guards, and renders the
 * bottom-right parent-app mini-badge AFTER restoring the outer icon shape clip.
 */
internal class ShortcutIconFetcher private constructor(
    private val context: Context,
    private val key: ShortcutIconKey,
    private val options: Options
) : Fetcher {

    companion object {
        private val iconDispatcher = Dispatchers.IO.limitedParallelism(4)

        /**
         * Evicts cached shortcut icons belonging to any of the given [userSerials].
         */
        fun evictProfileIcons(imageLoader: ImageLoader, userSerials: Collection<Long>) {
            if (userSerials.isEmpty()) return
            try {
                val memoryCache = imageLoader.memoryCache ?: return
                val prefixes = userSerials.map { serial ->
                    "${ShortcutKey.COIL_CACHE_PREFIX}${ShortcutKey.profilePrefix(serial)}"
                }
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
         * Evicts cached shortcut icons belonging to `(userSerial, packageName)`.
         */
        fun evictPackageIcons(imageLoader: ImageLoader, userSerial: Long, packageName: String) {
            if (userSerial < 0L || packageName.isBlank()) return
            try {
                val memoryCache = imageLoader.memoryCache ?: return
                val prefix = "${ShortcutKey.COIL_CACHE_PREFIX}${ShortcutKey.packagePrefix(userSerial, packageName)}"
                val keysToRemove = memoryCache.keys.filter { it.key.startsWith(prefix) }
                for (k in keysToRemove) {
                    memoryCache.remove(k)
                }
            } catch (_: Throwable) {}
        }

        /**
         * Rasterizes a shortcut drawable clipped to the active system icon shape, optionally overlaying
         * a `40%` bottom-right parent-app mini-badge AFTER `canvas.restore()` with a `1.5dp`-scaled
         * contrast halo ring.
         *
         * Shared by [ShortcutIconFetcher] and `PinShortcutActivity` preview rendering.
         */
        internal fun renderShapedShortcutBitmap(
            context: Context,
            mainDrawable: Drawable,
            sizePx: Int,
            hasOwnShortcutIcon: Boolean,
            badgeDrawable: Drawable? = null
        ): Bitmap? {
            val safeSize = sizePx.coerceAtLeast(1)
            val bitmap = try {
                Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            } catch (_: Throwable) {
                return null
            }
            val canvas = Canvas(bitmap)
            canvas.drawFilter = PaintFlagsDrawFilter(
                Paint.DITHER_FLAG,
                Paint.FILTER_BITMAP_FLAG
            )

            val scaledPath = IconShapeHelper.getScaledPath(context, safeSize)

            canvas.save()
            canvas.clipPath(scaledPath)

            val workingDrawable = try {
                mainDrawable.mutate()
            } catch (_: Throwable) {
                mainDrawable
            }

            val isAdaptive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                workingDrawable is AdaptiveIconDrawable
            if (workingDrawable is BitmapDrawable) {
                workingDrawable.isFilterBitmap = true
                workingDrawable.setDither(true)
            }

            if (isAdaptive || (hasOwnShortcutIcon && workingDrawable is BitmapDrawable)) {
                // Full-bleed for AdaptiveIconDrawable and BitmapDrawable shortcut avatars
                workingDrawable.setBounds(0, 0, safeSize, safeSize)
                workingDrawable.draw(canvas)
            } else {
                // 10% inset for non-bitmap/vector or fallback drawables
                val inset = (safeSize * 0.10f).toInt()
                workingDrawable.setBounds(inset, inset, safeSize - inset, safeSize - inset)
                workingDrawable.draw(canvas)
            }

            // Restore outer clip FIRST so the outer icon shape never slices off the mini-badge
            canvas.restore()

            if (hasOwnShortcutIcon && badgeDrawable != null) {
                drawParentMiniBadge(context, canvas, safeSize, badgeDrawable)
            }

            return bitmap
        }

        private fun drawParentMiniBadge(
            context: Context,
            canvas: Canvas,
            safeSize: Int,
            badgeDrawable: Drawable
        ) {
            val badgeSize = (safeSize * 0.40f).roundToInt().coerceAtLeast(1)
            val haloStroke = (safeSize * (1.5f / 48f)).coerceAtLeast(1.5f)
            val outerRingExtra = (safeSize * (0.5f / 48f)).coerceAtLeast(0.75f)
            val badgeOffset = (safeSize - badgeSize - haloStroke - outerRingExtra).coerceAtLeast(0f)
            val badgePath = IconShapeHelper.getScaledPath(context, badgeSize)

            val outerShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (haloStroke + outerRingExtra) * 2f
                color = 0x38000000
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            val innerHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = haloStroke * 2f
                color = 0xF5FFFFFF.toInt()
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            val backingFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0xF5FFFFFF.toInt()
            }

            canvas.save()
            canvas.translate(badgeOffset, badgeOffset)

            // Draw subtle dark contrast edge + 1.5dp-scaled white halo + opaque backing
            canvas.drawPath(badgePath, outerShadowPaint)
            canvas.drawPath(badgePath, innerHaloPaint)
            canvas.drawPath(badgePath, backingFillPaint)

            // Clip parent badge drawable to its own translated IconShapeHelper path
            canvas.clipPath(badgePath)

            val workingBadge = try {
                badgeDrawable.mutate()
            } catch (_: Throwable) {
                badgeDrawable
            }
            if (workingBadge is BitmapDrawable) {
                workingBadge.isFilterBitmap = true
                workingBadge.setDither(true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && workingBadge is AdaptiveIconDrawable) {
                workingBadge.setBounds(0, 0, badgeSize, badgeSize)
                workingBadge.draw(canvas)
            } else {
                val inset = (badgeSize * 0.08f).toInt()
                workingBadge.setBounds(inset, inset, badgeSize - inset, badgeSize - inset)
                workingBadge.draw(canvas)
            }

            canvas.restore()
        }

        /**
         * Resolves the parent application icon drawable for `(packageName, parentActivityName, targetUser)`,
         * respecting active icon packs and secondary profile badging.
         */
        internal fun resolveParentAppDrawable(
            context: Context,
            packageName: String,
            parentActivityName: String?,
            targetUser: UserHandle,
            allowLauncherAppsQuery: Boolean = true
        ): Drawable? {
            val pm = context.packageManager
            val myUser = Process.myUserHandle()
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val iconDpi = am?.launcherLargeIconDensity?.takeIf { it > 0 }
                ?: context.resources.displayMetrics.densityDpi

            val launcherApps = if (allowLauncherAppsQuery) {
                context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            } else null

            val resolvedActivityName = parentActivityName?.takeIf { it.isNotBlank() } ?: run {
                try {
                    launcherApps?.getActivityList(packageName, targetUser)
                        ?.firstOrNull()?.componentName?.className
                } catch (_: Throwable) {
                    null
                }
            }

            // 1. Check active third-party icon pack first
            val packLookupKey = if (!resolvedActivityName.isNullOrBlank()) {
                "$packageName/$resolvedActivityName"
            } else {
                packageName
            }
            val iconPackDrawable = try {
                val raw = IconPackManager.getIcon(packLookupKey)
                if (raw != null && targetUser != myUser) {
                    badgeForUserSafe(pm, raw, targetUser)
                } else {
                    raw
                }
            } catch (_: Throwable) {
                null
            }
            if (iconPackDrawable != null) return iconPackDrawable

            // 2. Primary profile: high-density activity drawable via PackageManager
            if (targetUser == myUser && !resolvedActivityName.isNullOrBlank()) {
                loadActivityDrawable(pm, ComponentName(packageName, resolvedActivityName), iconDpi)?.let {
                    return it
                }
            }

            // 3. LauncherApps badged icon (especially for secondary profiles)
            if (launcherApps != null) {
                try {
                    val activities = launcherApps.getActivityList(packageName, targetUser)
                    val match = if (!resolvedActivityName.isNullOrBlank()) {
                        activities.firstOrNull { it.componentName.className == resolvedActivityName }
                    } else {
                        null
                    } ?: activities.firstOrNull()
                    if (match != null) {
                        return match.getBadgedIcon(iconDpi)
                    }
                } catch (_: Throwable) {}
            }

            // 4. Fallback to PackageManager application icon (user-badged if secondary profile)
            return try {
                val appIcon = pm.getApplicationIcon(packageName)
                if (targetUser != myUser) badgeForUserSafe(pm, appIcon, targetUser) else appIcon
            } catch (_: Throwable) {
                null
            }
        }

        private fun loadActivityDrawable(
            pm: PackageManager,
            component: ComponentName,
            iconDpi: Int
        ): Drawable? {
            return try {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getActivityInfo(component, PackageManager.ComponentInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getActivityInfo(component, 0)
                }
                val iconRes = info.iconResource.takeIf { it != 0 } ?: info.applicationInfo.icon
                if (iconRes != 0) {
                    try {
                        val res = pm.getResourcesForApplication(info.applicationInfo)
                        val dr = res.getDrawableForDensity(iconRes, iconDpi, null)
                        if (dr != null) return dr
                    } catch (_: Throwable) {}
                }
                info.loadIcon(pm)
            } catch (_: Throwable) {
                try {
                    pm.getActivityIcon(component)
                } catch (_: Throwable) {
                    null
                }
            }
        }

        private fun badgeForUserSafe(pm: PackageManager, drawable: Drawable, user: UserHandle): Drawable {
            return try {
                pm.getUserBadgedIcon(drawable, user)
            } catch (_: Throwable) {
                drawable
            }
        }
    }

    override suspend fun fetch(): FetchResult? = withContext(iconDispatcher) {
        try {
            val parsed = ShortcutKey.parse(key.shortcutKey) ?: return@withContext null
            val pm = context.packageManager
            val myUser = Process.myUserHandle()
            val persistedRecord = try {
                AppActionsManager.getInstance(context).getPinnedShortcut(key.shortcutKey)
            } catch (_: Throwable) {
                null
            }

            val targetUser = ShortcutHelper.resolveUserHandleForSerial(context, parsed.userSerialNumber)
            if (targetUser == null) {
                // Hidden Private Space user (or deleted profile) — never leak or fabricate an icon
                return@withContext null
            }

            val profileType = persistedRecord?.profileType
                ?: ProfileType.fromUserHandle(context, targetUser)

            val isAvailable = ShortcutHelper.isProfileAvailableForShortcuts(context, targetUser)
            if (!isAvailable) {
                if (profileType == ProfileType.PRIVATE) {
                    return@withContext null
                }
                // Direct Boot (personal) or quiet Work profile: render non-cached fallback
                val fallbackDrawable = resolveParentAppDrawable(
                    context = context,
                    packageName = parsed.packageName,
                    parentActivityName = persistedRecord?.parentActivityName,
                    targetUser = targetUser,
                    allowLauncherAppsQuery = false
                ) ?: run {
                    val def = pm.defaultActivityIcon
                    if (targetUser != myUser) {
                        try { pm.getUserBadgedIcon(def, targetUser) } catch (_: Throwable) { def }
                    } else {
                        def
                    }
                }
                val targetSize = resolveTargetSize(fallbackDrawable, options)
                val bitmap = renderShapedShortcutBitmap(
                    context = context,
                    mainDrawable = fallbackDrawable,
                    sizePx = targetSize,
                    hasOwnShortcutIcon = false,
                    badgeDrawable = null
                ) ?: return@withContext null

                return@withContext ImageFetchResult(
                    image = bitmap.asImage(shareable = false),
                    isSampled = true,
                    dataSource = DataSource.NETWORK
                )
            }

            val rawShortcutDrawable = ShortcutHelper.loadShortcutIconDrawable(
                context = context,
                packageName = parsed.packageName,
                shortcutId = parsed.shortcutId,
                userHandle = targetUser,
                badged = false
            )
            val hasOwnShortcutIcon = rawShortcutDrawable != null
            val isFallback = !hasOwnShortcutIcon

            val mainDrawable: Drawable = if (rawShortcutDrawable != null) {
                if (!key.includeBadge && targetUser != myUser) {
                    try {
                        pm.getUserBadgedIcon(rawShortcutDrawable, targetUser)
                    } catch (_: Throwable) {
                        rawShortcutDrawable
                    }
                } else {
                    rawShortcutDrawable
                }
            } else {
                resolveParentAppDrawable(
                    context = context,
                    packageName = parsed.packageName,
                    parentActivityName = persistedRecord?.parentActivityName,
                    targetUser = targetUser,
                    allowLauncherAppsQuery = true
                ) ?: run {
                    val def = pm.defaultActivityIcon
                    if (targetUser != myUser) {
                        try { pm.getUserBadgedIcon(def, targetUser) } catch (_: Throwable) { def }
                    } else {
                        def
                    }
                }
            }

            val badgeDrawable: Drawable? = if (key.includeBadge && hasOwnShortcutIcon) {
                resolveParentAppDrawable(
                    context = context,
                    packageName = parsed.packageName,
                    parentActivityName = persistedRecord?.parentActivityName,
                    targetUser = targetUser,
                    allowLauncherAppsQuery = true
                )
            } else {
                null
            }

            val targetSize = resolveTargetSize(mainDrawable, options)
            val bitmap = renderShapedShortcutBitmap(
                context = context,
                mainDrawable = mainDrawable,
                sizePx = targetSize,
                hasOwnShortcutIcon = hasOwnShortcutIcon,
                badgeDrawable = badgeDrawable
            ) ?: return@withContext null

            ImageFetchResult(
                image = bitmap.asImage(shareable = !isFallback),
                isSampled = isFallback,
                dataSource = if (isFallback) DataSource.NETWORK else DataSource.DISK
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveTargetSize(drawable: Drawable, options: Options): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val standardSize = am?.launcherLargeIconSize?.takeIf { it > 0 }
            ?: (context.resources.displayMetrics.density * 48).toInt()

        val reqPx = (options.size.width as? coil3.size.Dimension.Pixels)?.px
        if (reqPx != null && reqPx > 0) {
            return maxOf(reqPx, standardSize).coerceIn(48, 288)
        }
        val intrinsic = drawable.intrinsicWidth
        return if (intrinsic > 0) maxOf(intrinsic, standardSize).coerceIn(48, 288) else standardSize
    }

    class Factory(private val context: Context) : Fetcher.Factory<Any> {
        override fun create(data: Any, options: Options, imageLoader: ImageLoader): Fetcher? {
            val key = when (data) {
                is ShortcutIconKey -> data
                is String -> {
                    if (!ShortcutKey.isShortcutKey(data)) return null
                    ShortcutIconKey(shortcutKey = data)
                }
                else -> return null
            }
            return ShortcutIconFetcher(context.applicationContext, key, options)
        }
    }
}
