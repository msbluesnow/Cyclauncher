package dev.msbs.cyclauncher.icons

/**
 * Pure-JVM policy helpers governing when a persisted icon pack selection may be cleared
 * and when the active in-memory icon pack state must be reloaded.
 */
internal fun shouldClearMissingIconPackSelection(
    selectedPackage: String?,
    wasUnlockedBeforeQuery: Boolean,
    isUnlockedAfterQuery: Boolean,
    discoveredPackPackages: Set<String>,
    isConfirmedUninstalled: Boolean
): Boolean {
    if (selectedPackage.isNullOrBlank()) return false
    if (!wasUnlockedBeforeQuery || !isUnlockedAfterQuery) return false
    if (selectedPackage in discoveredPackPackages) return false
    return isConfirmedUninstalled
}

internal fun shouldReloadActiveIconPack(
    desiredPackage: String?,
    activePackage: String?,
    hasResources: Boolean,
    hasMappings: Boolean,
    loadedWhileUnlocked: Boolean,
    isUnlockedNow: Boolean,
    filteredPackages: Set<String>?,
    currentLoadedPackages: Set<String>
): Boolean {
    if (desiredPackage.isNullOrBlank()) return false
    if (activePackage != desiredPackage || !hasResources || !hasMappings) return true
    if (!loadedWhileUnlocked && isUnlockedNow) return true
    if (filteredPackages != null &&
        filteredPackages.isNotEmpty() &&
        currentLoadedPackages.any { it !in filteredPackages }
    ) {
        return true
    }
    return false
}
