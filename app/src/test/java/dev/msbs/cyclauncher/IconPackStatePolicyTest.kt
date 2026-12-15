package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.icons.shouldClearMissingIconPackSelection
import dev.msbs.cyclauncher.icons.shouldReloadActiveIconPack

/**
 * Pure-JVM contract tests for Direct Boot / reboot icon pack retention and self-healing policies.
 */
object IconPackStatePolicyTest {
    private var assertionCount = 0

    private fun checkEquals(expected: Boolean, actual: Boolean, label: String) {
        assertionCount++
        if (expected != actual) {
            throw AssertionError("Assertion #$assertionCount failed ($label): expected <$expected>, actual <$actual>")
        }
    }

    fun runAll(): Int {
        assertionCount = 0
        testShouldClearMissingIconPackSelection()
        testShouldReloadActiveIconPack()
        return assertionCount
    }

    private fun testShouldClearMissingIconPackSelection() {
        val pack = "com.donnnno.arcticons"

        // 1. TOCTOU race across Direct Boot unlock: locked before query, unlocked after
        checkEquals(
            false,
            shouldClearMissingIconPackSelection(
                selectedPackage = pack,
                wasUnlockedBeforeQuery = false,
                isUnlockedAfterQuery = true,
                discoveredPackPackages = emptySet(),
                isConfirmedUninstalled = true
            ),
            "must not clear when locked before query (Direct Boot TOCTOU)"
        )

        // 2. Locked after query
        checkEquals(
            false,
            shouldClearMissingIconPackSelection(
                selectedPackage = pack,
                wasUnlockedBeforeQuery = true,
                isUnlockedAfterQuery = false,
                discoveredPackPackages = emptySet(),
                isConfirmedUninstalled = true
            ),
            "must not clear when locked after query"
        )

        // 3. Selected pack is present in discovered packs
        checkEquals(
            false,
            shouldClearMissingIconPackSelection(
                selectedPackage = pack,
                wasUnlockedBeforeQuery = true,
                isUnlockedAfterQuery = true,
                discoveredPackPackages = setOf(pack),
                isConfirmedUninstalled = true
            ),
            "must not clear when pack is present in discovered packs"
        )

        // 4. Not confirmed uninstalled (e.g., transient IPC / visibility / unmounted error)
        checkEquals(
            false,
            shouldClearMissingIconPackSelection(
                selectedPackage = pack,
                wasUnlockedBeforeQuery = true,
                isUnlockedAfterQuery = true,
                discoveredPackPackages = emptySet(),
                isConfirmedUninstalled = false
            ),
            "must not clear without confirmed NameNotFoundException uninstall"
        )

        // 5. Null or blank selection
        checkEquals(
            false,
            shouldClearMissingIconPackSelection(
                selectedPackage = null,
                wasUnlockedBeforeQuery = true,
                isUnlockedAfterQuery = true,
                discoveredPackPackages = emptySet(),
                isConfirmedUninstalled = true
            ),
            "must not clear null selection"
        )
        checkEquals(
            false,
            shouldClearMissingIconPackSelection(
                selectedPackage = "  ",
                wasUnlockedBeforeQuery = true,
                isUnlockedAfterQuery = true,
                discoveredPackPackages = emptySet(),
                isConfirmedUninstalled = true
            ),
            "must not clear blank selection"
        )

        // 6. Genuine uninstall: unlocked before & after, absent from discovered packs, confirmed uninstalled
        checkEquals(
            true,
            shouldClearMissingIconPackSelection(
                selectedPackage = pack,
                wasUnlockedBeforeQuery = true,
                isUnlockedAfterQuery = true,
                discoveredPackPackages = setOf("com.other.pack"),
                isConfirmedUninstalled = true
            ),
            "clears selection only when unlocked before & after and genuinely uninstalled"
        )
    }

    private fun testShouldReloadActiveIconPack() {
        val pack = "com.donnnno.arcticons"
        val loadedApps = setOf("com.whatsapp", "com.android.chrome")

        // 1. Null or blank desired pack does not trigger reload
        checkEquals(
            false,
            shouldReloadActiveIconPack(
                desiredPackage = null,
                activePackage = null,
                hasResources = false,
                hasMappings = false,
                loadedWhileUnlocked = true,
                isUnlockedNow = true,
                filteredPackages = null,
                currentLoadedPackages = loadedApps
            ),
            "null desired package never triggers reload"
        )
        checkEquals(
            false,
            shouldReloadActiveIconPack(
                desiredPackage = "",
                activePackage = null,
                hasResources = false,
                hasMappings = false,
                loadedWhileUnlocked = true,
                isUnlockedNow = true,
                filteredPackages = null,
                currentLoadedPackages = loadedApps
            ),
            "blank desired package never triggers reload"
        )

        // 2. Active package mismatch (e.g., boot load failed / unloaded)
        checkEquals(
            true,
            shouldReloadActiveIconPack(
                desiredPackage = pack,
                activePackage = null,
                hasResources = true,
                hasMappings = true,
                loadedWhileUnlocked = true,
                isUnlockedNow = true,
                filteredPackages = loadedApps,
                currentLoadedPackages = loadedApps
            ),
            "unloaded active package triggers reload"
        )

        // 3. Missing resources or mappings
        checkEquals(
            true,
            shouldReloadActiveIconPack(
                desiredPackage = pack,
                activePackage = pack,
                hasResources = false,
                hasMappings = true,
                loadedWhileUnlocked = true,
                isUnlockedNow = true,
                filteredPackages = loadedApps,
                currentLoadedPackages = loadedApps
            ),
            "missing resources triggers reload"
        )
        checkEquals(
            true,
            shouldReloadActiveIconPack(
                desiredPackage = pack,
                activePackage = pack,
                hasResources = true,
                hasMappings = false,
                loadedWhileUnlocked = true,
                isUnlockedNow = true,
                filteredPackages = loadedApps,
                currentLoadedPackages = loadedApps
            ),
            "missing mappings triggers reload"
        )

        // 4. Direct Boot transition (loaded while locked, now unlocked)
        checkEquals(
            true,
            shouldReloadActiveIconPack(
                desiredPackage = pack,
                activePackage = pack,
                hasResources = true,
                hasMappings = true,
                loadedWhileUnlocked = false,
                isUnlockedNow = true,
                filteredPackages = null,
                currentLoadedPackages = loadedApps
            ),
            "Direct Boot unlock transition triggers reload"
        )

        // 5. Partial boot-time filtered package subset missing newly visible apps
        checkEquals(
            true,
            shouldReloadActiveIconPack(
                desiredPackage = pack,
                activePackage = pack,
                hasResources = true,
                hasMappings = true,
                loadedWhileUnlocked = true,
                isUnlockedNow = true,
                filteredPackages = setOf("com.whatsapp"),
                currentLoadedPackages = loadedApps
            ),
            "partial boot-time package filter missing loaded apps triggers reload"
        )

        // 6. Unfiltered valid state does not reload unnecessarily
        checkEquals(
            false,
            shouldReloadActiveIconPack(
                desiredPackage = pack,
                activePackage = pack,
                hasResources = true,
                hasMappings = true,
                loadedWhileUnlocked = true,
                isUnlockedNow = true,
                filteredPackages = null,
                currentLoadedPackages = loadedApps
            ),
            "unfiltered active valid state does not reload"
        )

        // 7. Filtered set covers all currently loaded apps
        checkEquals(
            false,
            shouldReloadActiveIconPack(
                desiredPackage = pack,
                activePackage = pack,
                hasResources = true,
                hasMappings = true,
                loadedWhileUnlocked = true,
                isUnlockedNow = true,
                filteredPackages = setOf("com.whatsapp", "com.android.chrome", "com.extra"),
                currentLoadedPackages = loadedApps
            ),
            "complete filtered set covering all loaded apps does not reload"
        )
    }
}

fun main() {
    val passed = IconPackStatePolicyTest.runAll()
    println("IconPackStatePolicyTest: PASSED ($passed assertions)")
}
