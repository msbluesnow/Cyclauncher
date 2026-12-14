package dev.msbs.cyclauncher.model

import android.os.Process
import android.os.UserHandle
import androidx.compose.runtime.Immutable

/**
 * Metadata for an installed application or projected pinned app shortcut.
 * App and shortcut icons are loaded lazily on demand via Coil using [iconKey]
 * to prevent ViewModels from holding decoded Bitmaps in memory.
 */
@Immutable
data class AppInfo(
    val label: String,
    val packageName: String,
    val activityName: String,
    val iconKey: String,
    val searchChar: Char = ' ',
    val userHandle: UserHandle = Process.myUserHandle(),
    val userSerialNumber: Long = -1L,
    val profileType: ProfileType = ProfileType.PERSONAL,
    val firstInstallTime: Long = 0L,
    val lastUpdateTime: Long = 0L,
    val firstSymbol: String = "",
    val shortcutId: String? = null,
    val shortcutKey: String? = null,
    val parentActivityName: String? = null,
    val isEnabled: Boolean = true,
    val disabledMessage: String? = null,
    val parentAppLabel: String? = null
) {
    val isPinnedShortcut: Boolean = shortcutId != null && shortcutKey != null
    val baseComponentKey: String = shortcutKey ?: "$packageName/$activityName"
    val componentKey: String = shortcutKey ?: if (userHandle == Process.myUserHandle()) {
        baseComponentKey
    } else {
        val idSuffix = if (userSerialNumber >= 0L) userSerialNumber.toString() else userHandle.hashCode().toString()
        "$baseComponentKey#$idSuffix"
    }

    val normalizedLabel: String = label.lowercase().trim()
}
