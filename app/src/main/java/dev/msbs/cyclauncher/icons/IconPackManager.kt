package dev.msbs.cyclauncher.icons

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserManager
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import androidx.core.content.res.ResourcesCompat
import dev.msbs.cyclauncher.utils.isUserUnlockedSafe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Information about an installed icon pack on the device.
 */
data class IconPackInfo(
    val packageName: String,
    val name: String
)

/**
 * High-performance singleton manager for scanning, parsing, and retrieving icons from standard
 * Android icon packs (supporting Nova, Lawnchair, ADW, Apex, Go, etc. formats) as well as
 * auto-detecting custom ROM / system-wide active icon packs.
 */
object IconPackManager {

    private val THEME_INTENT_ACTIONS = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.teslacoilsw.launcher.THEME",
        "com.anddoes.launcher.THEME",
        "app.lawnchair.icons.action.APPLICATION",
        "com.fede.launcher.THEME_ICONPACK",
        "com.gau.go.launcherex.theme",
        "com.dlto.atom.launcher.THEME",
        "com.sonymobile.home.ICON_PACK",
        "ch.deletescape.lawnchair.ICONPACK"
    )

    private val THEME_CATEGORIES = listOf(
        "com.fede.launcher.THEME_ICONPACK",
        "com.anddoes.launcher.THEME",
        "com.teslacoilsw.launcher.THEME"
    )

    private class IconPackState(
        val packageName: String? = null,
        val resources: Resources? = null,
        val componentToDrawable: Map<String, String> = emptyMap(),
        val packageToDrawable: Map<String, String> = emptyMap(),
        val drawableToResId: ConcurrentHashMap<String, Int> = ConcurrentHashMap(),
        val loadedWhileUnlocked: Boolean = true,
        val filteredPackages: Set<String>? = null
    )

    private val loadMutex = Mutex()
    private val stateLock = Any()
    private val generationCounter = AtomicLong(0L)

    @Volatile
    private var state: IconPackState = IconPackState()

    val activePackageName: String?
        get() = state.packageName

    val packGeneration: Long
        get() = generationCounter.get()

    /**
     * Prefers the Credential-Protected [Context.getApplicationContext] over a Device-Protected
     * storage context for `PackageManager` / `LauncherApps` / `UserManager` queries once unlocked.
     */
    private fun serviceContext(context: Context): Context {
        if (!context.isDeviceProtectedStorage) return context
        val appCtx = try {
            context.applicationContext
        } catch (_: Throwable) {
            null
        }
        return if (appCtx != null && !appCtx.isDeviceProtectedStorage && appCtx.isUserUnlockedSafe()) {
            appCtx
        } else {
            context
        }
    }

    private fun directBootMatchFlags(): Int =
        PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE

    private fun getResourcesForIconPack(pm: PackageManager, packageName: String): Resources {
        return try {
            pm.getResourcesForApplication(packageName)
        } catch (e: PackageManager.NameNotFoundException) {
            val flags = directBootMatchFlags()
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, flags)
            }
            pm.getResourcesForApplication(appInfo)
        }
    }

    /**
     * Returns true ONLY when the primary user is unlocked and [PackageManager] affirmatively
     * reports [PackageManager.NameNotFoundException] for [packageName] even with Direct Boot
     * match flags enabled. Transient IPC/lock errors return false.
     */
    fun isPackageConfirmedUninstalled(context: Context, packageName: String): Boolean {
        if (packageName.isBlank() || !context.isUserUnlockedSafe()) return false
        val pm = serviceContext(context).packageManager
        val flags = directBootMatchFlags()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
            false
        } catch (_: PackageManager.NameNotFoundException) {
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun needsReloadFor(
        desiredPackage: String?,
        currentLoadedPackages: Set<String> = emptySet(),
        isUnlocked: Boolean = true
    ): Boolean {
        val current = state
        return shouldReloadActiveIconPack(
            desiredPackage = desiredPackage,
            activePackage = current.packageName,
            hasResources = current.resources != null,
            hasMappings = current.componentToDrawable.isNotEmpty() || current.packageToDrawable.isNotEmpty(),
            loadedWhileUnlocked = current.loadedWhileUnlocked,
            isUnlockedNow = isUnlocked,
            filteredPackages = current.filteredPackages,
            currentLoadedPackages = currentLoadedPackages
        )
    }

    /**
     * Attempts to auto-detect the active icon pack package configured in the system / custom ROM settings.
     */
    fun getSystemIconPackPackage(context: Context): String? {
        val svcContext = serviceContext(context)
        val cr = svcContext.contentResolver

        // 1. AOSP ThemePicker / Styles & Wallpapers theme_customization_overlay_packages JSON
        try {
            val jsonStr = Settings.Secure.getString(cr, "theme_customization_overlay_packages")
            if (!jsonStr.isNullOrBlank()) {
                val json = JSONObject(jsonStr)
                // Check launcher-specific keys first; ignore pure SystemUI/Android/Settings RRO
                // overlays that do not provide a launcher icon pack (appfilter or theme intent).
                val iconPackKeys = listOf(
                    "android.theme.customization.icon_pack.launcher",
                    "android.theme.customization.icon_pack",
                    "android.theme.customization.iconpack.icon",
                    "android.theme.customization.icon_pack.android",
                    "android.theme.customization.icon_pack.systemui",
                    "android.theme.customization.icon_pack.settings"
                )
                for (key in iconPackKeys) {
                    if (json.has(key) && !json.isNull(key)) {
                        val pkg = json.optString(key, "").trim()
                        if (pkg.isNotBlank() && isValidLauncherIconPack(svcContext, pkg)) {
                            return pkg
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        // 2. Custom ROM Settings.Secure & Settings.System keys (crDroid, LineageOS, EvolutionX, OxygenOS, NothingOS, etc.)
        val settingKeys = listOf(
            "icon_pack",
            "theme_icon_pack_package",
            "current_icon_pack",
            "custom_icon_pack",
            "iconpack_name",
            "op_custom_icon_pack_package",
            "nothing_icon_pack_package",
            "asus_icon_pack"
        )
        for (key in settingKeys) {
            try {
                val pkg = (Settings.Secure.getString(cr, key)
                    ?: Settings.System.getString(cr, key))?.trim()
                if (!pkg.isNullOrBlank() && isValidLauncherIconPack(svcContext, pkg)) {
                    return pkg
                }
            } catch (_: Exception) {}
        }

        return null
    }

    /**
     * Returns true if [packageName] is installed and represents a genuine launcher icon pack
     * (either shipping an appfilter XML resource/asset or handling a standard launcher icon pack
     * theme intent), filtering out pure SystemUI/Android/Settings RRO overlays.
     */
    internal fun isValidLauncherIconPack(context: Context, packageName: String): Boolean {
        val svcContext = serviceContext(context)
        if (packageName.isBlank() || packageName == svcContext.packageName) return false
        if (!isPackageInstalled(svcContext, packageName)) return false
        val pm = svcContext.packageManager
        return hasAppFilterResource(pm, packageName) || handlesIconPackIntent(pm, packageName)
    }

    @SuppressLint("DiscouragedApi")
    private fun hasAppFilterResource(pm: PackageManager, packageName: String): Boolean {
        return try {
            val res = getResourcesForIconPack(pm, packageName)
            if (res.getIdentifier("appfilter", "xml", packageName) != 0 ||
                res.getIdentifier("theme_resources", "xml", packageName) != 0 ||
                res.getIdentifier("iconpack", "xml", packageName) != 0
            ) {
                return true
            }
            for (assetName in listOf("appfilter.xml", "iconpack.xml")) {
                try {
                    res.assets.open(assetName).use { return true }
                } catch (_: Exception) {}
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun handlesIconPackIntent(pm: PackageManager, packageName: String): Boolean {
        for (action in THEME_INTENT_ACTIONS) {
            try {
                val intent = Intent(action).setPackage(packageName)
                if (queryIntentActivities(pm, intent).isNotEmpty()) {
                    return true
                }
            } catch (_: Exception) {}
        }
        for (cat in THEME_CATEGORIES) {
            try {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(cat).setPackage(packageName)
                if (queryIntentActivities(pm, intent).isNotEmpty()) {
                    return true
                }
            } catch (_: Exception) {}
        }
        return false
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        val svcContext = serviceContext(context)
        val flags = directBootMatchFlags()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                svcContext.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                svcContext.packageManager.getPackageInfo(packageName, flags)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Scans the system for installed icon packs.
     */
    suspend fun getInstalledIconPacks(context: Context): List<IconPackInfo> = withContext(Dispatchers.IO) {
        val svcContext = serviceContext(context)
        val pm = svcContext.packageManager
        val discoveredPackages = mutableSetOf<String>()
        val result = mutableListOf<IconPackInfo>()

        // 1. Query by actions
        for (action in THEME_INTENT_ACTIONS) {
            val intent = Intent(action)
            val list = queryIntentActivities(pm, intent)
            for (resolveInfo in list) {
                val pkg = resolveInfo.activityInfo?.packageName ?: continue
                if (pkg != svcContext.packageName && discoveredPackages.add(pkg)) {
                    val name = resolveInfo.loadLabel(pm).toString()
                    result.add(IconPackInfo(pkg, name))
                }
            }
        }

        // 2. Query by categories
        for (cat in THEME_CATEGORIES) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(cat)
            val list = queryIntentActivities(pm, intent)
            for (resolveInfo in list) {
                val pkg = resolveInfo.activityInfo?.packageName ?: continue
                if (pkg != svcContext.packageName && discoveredPackages.add(pkg)) {
                    val name = resolveInfo.loadLabel(pm).toString()
                    result.add(IconPackInfo(pkg, name))
                }
            }
        }

        // 3. Add system custom ROM icon pack if not already discovered
        val systemPkg = getSystemIconPackPackage(svcContext)
        if (systemPkg != null && discoveredPackages.add(systemPkg)) {
            try {
                val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(systemPkg, PackageManager.ApplicationInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(systemPkg, 0)
                }
                val name = appInfo.loadLabel(pm).toString()
                result.add(IconPackInfo(systemPkg, name))
            } catch (_: Exception) {}
        }

        result.sortBy { it.name.lowercase() }
        result
    }

    private fun queryIntentActivities(pm: PackageManager, intent: Intent) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

    /**
     * Releases active icon pack resources and mappings from memory.
     */
    fun unload() {
        synchronized(stateLock) {
            if (state.packageName != null || state.resources != null || state.componentToDrawable.isNotEmpty()) {
                state = IconPackState()
                generationCounter.incrementAndGet()
            }
        }
    }

    fun onPackageRemoved(packageName: String) {
        synchronized(stateLock) {
            if (state.packageName == packageName) {
                state = IconPackState()
                generationCounter.incrementAndGet()
            }
        }
    }

    /**
     * Asynchronously loads and parses the icon pack's appfilter.xml mapping.
     * If [packageName] is null or blank, automatically attempts to load the custom ROM's
     * active system icon pack.
     */
    /**
     * Resolves installed launcher package names across all user profiles to prevent
     * holding tens of thousands of unused mapping strings for non-installed apps in memory.
     */
    private fun getInstalledPackages(context: Context): Set<String> {
        val svcContext = serviceContext(context)
        val result = HashSet<String>()
        try {
            val launcherApps = svcContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            val userManager = svcContext.getSystemService(Context.USER_SERVICE) as? UserManager
            val profiles = try {
                userManager?.userProfiles ?: listOf(Process.myUserHandle())
            } catch (_: Throwable) {
                listOf(Process.myUserHandle())
            }

            if (launcherApps != null) {
                for (profile in profiles) {
                    try {
                        val list = launcherApps.getActivityList(null, profile)
                        for (info in list) {
                            result.add(info.componentName.packageName)
                        }
                    } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {}

        if (result.isEmpty()) {
            try {
                val pm = svcContext.packageManager
                val intent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
                val resolved = queryIntentActivities(pm, intent)
                for (info in resolved) {
                    result.add(info.activityInfo.packageName)
                }
            } catch (_: Throwable) {}
        }
        return result
    }

    suspend fun loadIconPack(
        context: Context,
        packageName: String?,
        forceReload: Boolean = false
    ) = withContext(Dispatchers.IO) {
        loadMutex.withLock {
            val svcContext = serviceContext(context)
            val targetPackage = if (!packageName.isNullOrBlank()) {
                packageName
            } else {
                getSystemIconPackPackage(svcContext)
            }

            if (targetPackage.isNullOrBlank()) {
                unload()
                return@withLock
            }

            val isUnlocked = svcContext.isUserUnlockedSafe()
            val current = state
            if (!forceReload &&
                targetPackage == current.packageName &&
                current.resources != null &&
                current.componentToDrawable.isNotEmpty() &&
                (current.loadedWhileUnlocked || !isUnlocked)
            ) {
                return@withLock
            }

            try {
                val pm = svcContext.packageManager
                val res = getResourcesForIconPack(pm, targetPackage)
                // Avoid filtering out regular (non-Direct-Boot) packages while user storage is locked
                val installedPackages = if (isUnlocked) getInstalledPackages(svcContext) else emptySet()
                val effectiveLoadedWhileUnlocked = isUnlocked && installedPackages.isNotEmpty()
                val filteredSet = installedPackages.takeIf { it.isNotEmpty() }?.toSet()
                val capacity = if (installedPackages.isNotEmpty()) installedPackages.size * 2 else 2048
                val compMap = HashMap<String, String>(capacity)
                val pkgMap = HashMap<String, String>(capacity / 2)

                // Try opening appfilter.xml from assets or res/xml, filtered by installed packages
                var parsed = parseXmlFromAssets(res, compMap, pkgMap, installedPackages, "appfilter.xml")
                if (!parsed) {
                    parsed = parseXmlFromRes(res, targetPackage, compMap, pkgMap, installedPackages, "appfilter")
                }
                if (!parsed) {
                    parsed = parseXmlFromRes(res, targetPackage, compMap, pkgMap, installedPackages, "theme_resources")
                }
                if (!parsed) {
                    parsed = parseXmlFromRes(res, targetPackage, compMap, pkgMap, installedPackages, "iconpack")
                }
                if (!parsed) {
                    parseXmlFromAssets(res, compMap, pkgMap, installedPackages, "iconpack.xml")
                }

                val newState = IconPackState(
                    packageName = targetPackage,
                    resources = res,
                    componentToDrawable = compMap,
                    packageToDrawable = pkgMap,
                    loadedWhileUnlocked = effectiveLoadedWhileUnlocked,
                    filteredPackages = filteredSet
                )
                synchronized(stateLock) {
                    state = newState
                    generationCounter.incrementAndGet()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (targetPackage == current.packageName &&
                    current.resources != null &&
                    current.componentToDrawable.isNotEmpty() &&
                    !isUnlocked
                ) {
                    // Keep valid in-memory mappings if Direct Boot transiently blocks reload
                } else {
                    unload()
                }
            }
        }
    }

    /**
     * Purges entries belonging to an uninstalled package from mapping caches.
     */
    fun onAppRemoved(packageName: String) {
        synchronized(stateLock) {
            val current = state
            if (current.packageName == null) return
            val prefix = "$packageName/"
            val hasPkg = current.packageToDrawable.containsKey(packageName)
            val hasComp = current.componentToDrawable.keys.any { it.startsWith(prefix) }
            val hasFiltered = current.filteredPackages?.contains(packageName) == true
            if (!hasPkg && !hasComp && !hasFiltered) return
            val newComp = current.componentToDrawable.filterKeys { !it.startsWith(prefix) }
            val newPkg = current.packageToDrawable - packageName
            state = IconPackState(
                packageName = current.packageName,
                resources = current.resources,
                componentToDrawable = newComp,
                packageToDrawable = newPkg,
                drawableToResId = current.drawableToResId,
                loadedWhileUnlocked = current.loadedWhileUnlocked,
                filteredPackages = current.filteredPackages?.let { it - packageName }
            )
        }
    }

    private fun parseXmlFromAssets(
        res: Resources,
        compMap: MutableMap<String, String>,
        pkgMap: MutableMap<String, String>,
        installedPackages: Set<String>,
        fileName: String
    ): Boolean {
        var inputStream: InputStream? = null
        return try {
            inputStream = res.assets.open(fileName)
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(inputStream, "UTF-8")
            parseAppFilter(parser, compMap, pkgMap, installedPackages)
            true
        } catch (_: Exception) {
            false
        } finally {
            try { inputStream?.close() } catch (_: Exception) {}
        }
    }

    private fun parseXmlFromRes(
        res: Resources,
        packageName: String,
        compMap: MutableMap<String, String>,
        pkgMap: MutableMap<String, String>,
        installedPackages: Set<String>,
        resName: String
    ): Boolean {
        val resId = res.getIdentifier(resName, "xml", packageName)
        if (resId == 0) return false
        var parser: XmlResourceParser? = null
        return try {
            parser = res.getXml(resId)
            parseAppFilter(parser, compMap, pkgMap, installedPackages)
            true
        } catch (_: Exception) {
            false
        } finally {
            parser?.close()
        }
    }

    private fun parseAppFilter(
        parser: XmlPullParser,
        compMap: MutableMap<String, String>,
        pkgMap: MutableMap<String, String>,
        installedPackages: Set<String>
    ) {
        val filterByInstalled = installedPackages.isNotEmpty()
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && parser.name == "item") {
                val componentAttr = parser.getAttributeValue(null, "component")
                val drawableAttr = parser.getAttributeValue(null, "drawable")
                if (!componentAttr.isNullOrBlank() && !drawableAttr.isNullOrBlank()) {
                    if (filterByInstalled) {
                        val raw = componentAttr.removePrefix("ComponentInfo{").trim()
                        val slashIdx = raw.indexOf('/')
                        val rawPkg = if (slashIdx != -1) raw.substring(0, slashIdx).trim() else raw.removeSuffix("}").trim()
                        if (!installedPackages.contains(rawPkg)) {
                            eventType = parser.next()
                            continue
                        }
                    }
                    val key = normalizeComponentKey(componentAttr)
                    if (key.isNotEmpty()) {
                        compMap[key] = drawableAttr
                        val pkg = key.substringBefore('/')
                        if (!pkgMap.containsKey(pkg)) {
                            pkgMap[pkg] = drawableAttr
                        }
                    }
                }
            }
            eventType = parser.next()
        }
    }

    private fun normalizeComponentKey(raw: String): String {
        val trimmed = raw.removePrefix("ComponentInfo{").removeSuffix("}").trim()
        val parts = trimmed.split('/', limit = 2)
        if (parts.isEmpty()) return ""
        val pkg = parts[0].trim()
        if (parts.size == 1 || parts[1].isBlank()) return pkg
        val act = parts[1].trim()
        val fullAct = if (act.startsWith(".")) "$pkg$act" else act
        return "$pkg/$fullAct"
    }

    /**
     * Retrieves a themed Drawable from the currently active icon pack for the given componentKey.
     * Returns null if no icon pack is active or no mapping exists.
     */
    fun getIcon(componentKey: String): Drawable? {
        val snapshot = state
        val res = snapshot.resources ?: return null
        val pkgName = snapshot.packageName ?: return null

        val baseKey = componentKey.substringBefore('#')
        val drawableName = snapshot.componentToDrawable[baseKey]
            ?: snapshot.packageToDrawable[baseKey.substringBefore('/')]
            ?: return null

        val resId = snapshot.drawableToResId.getOrPut(drawableName) {
            res.getIdentifier(drawableName, "drawable", pkgName)
        }
        if (resId == 0) return null

        return try {
            ResourcesCompat.getDrawable(res, resId, null)
        } catch (_: Exception) {
            null
        }
    }
}
