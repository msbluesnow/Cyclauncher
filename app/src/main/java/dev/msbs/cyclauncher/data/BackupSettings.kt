package dev.msbs.cyclauncher.data

import dev.msbs.cyclauncher.HandSide
import dev.msbs.cyclauncher.SearchMethod
import dev.msbs.cyclauncher.SideAlphabetSlotMode
import dev.msbs.cyclauncher.model.HighlightSection
import dev.msbs.cyclauncher.model.HighlightSwipe
import dev.msbs.cyclauncher.model.ShortcutKey

/** Only portable settings may cross the backup boundary. Never infer a type from local preferences. */
internal object BackupSettings {
    private val customColor = Regex("(?:CUSTOM_|#)[0-9a-fA-F]{6}(?:[0-9a-fA-F]{2})?")
    private val languageTag = Regex("[a-zA-Z]{2,3}(?:-[a-zA-Z0-9]{2,8}){0,3}")
    // Keep the presets and legacy aliases from AccentColor.fromName without loading the UI layer.
    private val accentNames = setOf(
        "WALLPAPER", "SKY", "LAVENDER", "MINT", "ROSE", "PEACH", "SNOW",
        "DARK_SKY", "DARK_LAVENDER", "DARK_MINT", "DARK_ROSE", "DARK_PEACH", "DARK_SLATE",
        "ECHO_BLUE_LIGHT", "ECHO_BLUE", "ECHO_BLUE_DARK", "ECHO_GREEN_LIGHT", "ECHO_GREEN",
        "ECHO_GREEN_DARK", "ECHO_YELLOW", "ECHO_ORANGE", "ECHO_ORANGE_DARK", "ECHO_RED_LIGHT",
        "ECHO_RED", "ECHO_RED_DARK", "ECHO_PURPLE_LIGHT", "ECHO_PURPLE", "ECHO_PURPLE_DARK",
        "ECHO_BROWN_LIGHT", "ECHO_BROWN", "ECHO_BROWN_DARK", "ECHO_METALLIC_LIGHT", "ECHO_METALLIC",
        "ECHO_METALLIC_DARK", "ECHO_METALLIC_DEEP", "ECHO_WHITE", "ECHO_GREY_LIGHT", "ECHO_GREY",
        "ECHO_GREY_DARK", "ECHO_CHARCOAL"
    )

    /** Accept legacy strings and JSON primitives, rejecting the entire import on a malformed known key. */
    fun decode(settings: Map<String, *>): Map<String, Any> = validated(settings, strict = true)

    /** Preserve the version 1 string format, omitting corrupt local preferences before adding defaults. */
    fun encode(settings: Map<String, *>): Map<String, String> =
        validated(settings, strict = false).mapValues { it.value.toString() }

    private fun validated(settings: Map<String, *>, strict: Boolean): Map<String, Any> = buildMap {
        for ((key, raw) in settings) {
            val text = (raw as? String)?.trim()
            val value = when (key) {
                "is_history_paused", "is_tutorial_completed", HighlightSwipe.INVERTED_KEY,
                "screen_scrim_is_dark", "capsule_is_dark", "show_shadows", "hide_status_bar",
                "show_search_widgets", "show_search_history", "animations_enabled", "marquee_enabled",
                "haptic_feedback_enabled", "monochrome_history", "monochrome_tags", "show_tags_area",
                "show_history_area", "compact_app_menu", "show_keep_android_open_days" ->
                    raw as? Boolean ?: text?.lowercase()?.toBooleanStrictOrNull()

                "screen_scrim_alpha", "capsule_alpha", "popup_alpha", "side_alphabet_button_y_ratio",
                "search_widget_split_ratio", "side_search_widget_split_ratio", "side_alphabet_widget_split_ratio",
                "side_search_widget_width_fraction", "side_search_widget_offset_x", "side_search_widget_offset_y",
                "side_alphabet_widget_width_fraction", "side_alphabet_widget_offset_x", "side_alphabet_widget_offset_y" ->
                    ((raw as? Number)?.toFloat() ?: text?.toFloatOrNull())?.takeIf { it in 0f..1f }

                "side_search_widget_height", "side_alphabet_widget_height" ->
                    (text ?: (raw as? Number)?.toString())?.toIntOrNull()?.takeIf { it > 0 }

                "hand_side" -> text?.takeIf { name -> HandSide.entries.any { it.name == name } }
                "search_method", "last_alphabet_search_method" ->
                    text?.takeIf { name -> SearchMethod.entries.any { it.name == name } }
                "side_alphabet_slot_mode" -> text?.takeIf { name -> SideAlphabetSlotMode.entries.any { it.name == name } }
                "primary_text_color", "button_text_color", "shadow_color" -> text?.takeIf { it == "BLACK" || it == "WHITE" }
                "popup_theme" -> text?.takeIf { it == "DARK" || it == "LIGHT" }
                "accent_color" -> text?.takeIf { it in accentNames || customColor.matches(it) }
                "highlight_section_order" -> text?.takeIf { order ->
                    val names = order.split(',', limit = HighlightSection.entries.size + 1).map { it.trim() }
                    names.distinct().size == names.size && names.all { name -> HighlightSection.entries.any { it.name == name } }
                }
                "icon_pack_package" -> text?.takeIf { it.isEmpty() || ShortcutKey.isValidPackageName(it) }
                "pref_app_language", "app_language" -> text?.takeIf { it.isEmpty() || languageTag.matches(it) }
                else -> continue
            }
            if (strict) require(value != null) { "Invalid backup setting: $key" }
            if (value != null) put(key, value)
        }
    }
}
