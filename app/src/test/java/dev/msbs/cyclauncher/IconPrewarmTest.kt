package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.model.ProfileType
import dev.msbs.cyclauncher.model.isVisible
import dev.msbs.cyclauncher.model.ShortcutKey
import dev.msbs.cyclauncher.model.selectPrewarmKeys

/** Compare the previous double filter and a single snapshot with the same visible entries. */
fun main() {
    val apps = List(600) { "app$it" }
    val favorites = listOf("tag:x", "locked", "app4") + apps.take(10)
    val history = apps.subList(5, 20)
    val stress = favorites + apps.take(95) + apps.subList(80, 135)
    val privatePin = ShortcutKey.encode(11L, "example.app", "same")
    val personalPin = ShortcutKey.encode(0L, "example.app", "same")
    repeat(5) {
        for (candidates in listOf(favorites + history, stress, emptyList(), listOf("locked"))) {
            var reads = 0
            fun snapshot() = apps.mapTo(HashSet()) { reads++; it }
            val visible = snapshot()
            val oldKeys = candidates.filter { !it.startsWith("tag:") && it in visible }.distinct()
            val expected = selectPrewarmKeys(oldKeys, ::snapshot)
            val before = reads
            reads = 0
            val actual = selectPrewarmKeys(candidates, ::snapshot)
            check(actual == expected && actual.size <= 40)
            check(before == if (oldKeys.isEmpty()) 600 else 1200)
            check(reads == if (candidates.isEmpty()) 0 else 600)
        }
        check(selectPrewarmKeys(stress) { apps.toSet() } == listOf("app4") + apps.take(40).filter { it != "app4" })
        val stale = listOf("example.app/Main", "example.app/Main#10", "example.app/Main#11")
        val profiles = listOf(ProfileType.PERSONAL to 0L, ProfileType.WORK to 10L, ProfileType.PRIVATE to 11L)
        val filtered = selectPrewarmKeys(stale) {
            profiles.mapIndexedNotNullTo(HashSet()) { index, (type, serial) ->
                stale[index].takeIf { type.isVisible(serial, emptySet(), 11L, true) }
            }
        }
        check(filtered == stale.take(1))
        val pins = listOf(privatePin, personalPin)
        check(selectPrewarmKeys(pins) { setOf(personalPin) } == listOf(personalPin))
        check(selectPrewarmKeys(pins) { pins.toSet() } == pins)
    }
    println("IconPrewarmTest: PASSED (5 trials, 1200 -> 600 key reads per populated batch)")
}
