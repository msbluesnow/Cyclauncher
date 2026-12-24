package dev.msbs.cyclauncher.model

/** Take one visibility snapshot per batch, preserving favorite priority and the Coil request cap. */
internal inline fun selectPrewarmKeys(candidates: Collection<String>, visibleKeys: () -> Set<String>): List<String> {
    if (candidates.isEmpty()) return emptyList()
    val available = visibleKeys()
    if (available.isEmpty()) return emptyList()
    return candidates.asSequence()
        .filter { !it.startsWith("tag:") && it in available }
        .distinct()
        .take(40)
        .toList()
}
