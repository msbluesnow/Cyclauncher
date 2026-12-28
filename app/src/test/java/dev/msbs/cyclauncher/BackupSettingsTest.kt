package dev.msbs.cyclauncher

import dev.msbs.cyclauncher.data.BackupSettings
import dev.msbs.cyclauncher.model.HighlightSwipe

/** Settings retain their preference types across old backups, imports, and exports. */
fun main() {
    var checks = 0

    fun expect(condition: Boolean, description: String) {
        check(condition) { description }
        checks++
    }

    val oldBackup = mapOf(
        "hand_side" to "LEFT",
        "search_method" to "WHEEL",
        "animations_enabled" to "false",
        "screen_scrim_alpha" to "0.5",
        "app_language" to "de"
    )
    val oldSettings = BackupSettings.decode(oldBackup)
    expect(oldSettings["hand_side"] == "LEFT", "The saved hand must stay a string")
    expect(oldSettings["search_method"] == "WHEEL", "The legacy search mode must survive")
    expect(oldSettings["animations_enabled"] == false, "A text boolean must become a Boolean")
    expect(oldSettings["screen_scrim_alpha"] == 0.5f, "A text alpha must become a Float")
    expect(oldSettings["app_language"] == "de", "The legacy locale key must remain readable")
    expect(HighlightSwipe.INVERTED_KEY !in oldSettings, "An old backup must omit the new swipe preference")

    val currentSettings = mapOf<String, Any>(
        "hand_side" to "RIGHT",
        HighlightSwipe.INVERTED_KEY to true,
        "highlight_section_order" to "UPDATES,OVERVIEW,UNTAGGED,INSTALLS,WORK_PROFILE,PRIVATE_SPACE",
        "accent_color" to "CUSTOM_FF4081",
        "primary_text_color" to "BLACK",
        "shadow_color" to "WHITE",
        "button_text_color" to "BLACK",
        "popup_theme" to "LIGHT",
        "capsule_is_dark" to false,
        "screen_scrim_is_dark" to true,
        "capsule_alpha" to 0.25f,
        "popup_alpha" to 0.75f,
        "is_history_paused" to true,
        "pref_app_language" to "",
        "icon_pack_package" to ""
    )
    expect(BackupSettings.decode(currentSettings) == currentSettings, "Typed settings must keep their types and values")

    val exportedSettings = BackupSettings.encode(currentSettings)
    expect(exportedSettings == currentSettings.mapValues { (_, value) -> value.toString() }, "Export must keep the text format")
    expect(BackupSettings.decode(exportedSettings) == currentSettings, "Export and import must preserve both values and types")
    val localeAndIconSettings = mapOf(
        "app_language" to "",
        "pref_app_language" to "ja",
        "icon_pack_package" to "dev.example.icons"
    )
    expect(BackupSettings.decode(localeAndIconSettings) == localeAndIconSettings, "Both locale keys and icon selection must survive")
    expect(BackupSettings.decode(mapOf("capsule_alpha" to 0.25))["capsule_alpha"] == 0.25f, "A JSON number must decode as a Float")

    val ignoredSettings = mapOf(
        "unknown_preference" to "true",
        "show_keep_android_open_days" to "false",
        "side_search_widget_top_id" to 42,
        "prefs_migrated_to_de" to true
    )
    expect(BackupSettings.decode(ignoredSettings).isEmpty(), "Unknown and internal preferences must be ignored")
    expect(
        BackupSettings.encode(ignoredSettings + mapOf("is_history_paused" to "oops", "hand_side" to "RIGHT")) ==
            mapOf("hand_side" to "RIGHT"),
        "Export must omit unknown, internal, and invalid preferences"
    )

    val invalidSettings = listOf(
        "is_history_paused" to "oops",
        "invert_highlights_swipe" to "oops",
        "highlight_section_order" to "true",
        "highlight_section_order" to true,
        "accent_color" to "CUSTOM_INVALID",
        "icon_pack_package" to "invalid",
        "popup_alpha" to -1,
        "capsule_alpha" to "1.01",
        "popup_alpha" to "NaN",
        "screen_scrim_alpha" to Float.POSITIVE_INFINITY
    )
    for ((key, invalidValue) in invalidSettings) {
        val existingSettings = currentSettings.toMutableMap()
        val invalidBackup = mapOf("hand_side" to "LEFT", key to invalidValue)
        val result = runCatching { existingSettings.putAll(BackupSettings.decode(invalidBackup)) }
        expect(result.exceptionOrNull() is IllegalArgumentException, "Invalid $key must fail validation")
        expect(existingSettings == currentSettings, "A failed settings import must leave the existing settings intact")
    }

    println("BackupSettingsTest: PASSED ($checks assertions)")
}
