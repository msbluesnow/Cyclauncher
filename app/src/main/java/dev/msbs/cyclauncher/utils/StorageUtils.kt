package dev.msbs.cyclauncher.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.UserManager
import androidx.core.content.edit

private val deMigrationLock = Any()

@Volatile
private var deMigrationVerified = false

/**
 * Safely returns whether the current user's credential-encrypted storage is unlocked.
 * Returns false during Direct Boot before the user unlocks the device.
 */
fun Context.isUserUnlockedSafe(): Boolean {
    return try {
        val um = getSystemService(Context.USER_SERVICE) as? UserManager
        um?.isUserUnlocked != false
    } catch (_: Throwable) {
        true
    }
}

/**
 * Returns a device-protected storage context for Direct Boot compatibility.
 * Automatically migrates SharedPreferences from credential-protected storage once unlocked,
 * preserving existing DE data if CE has no preferences.
 */
@SuppressLint("ApplySharedPref")
fun Context.getSafeStorageContext(): Context {
    if (this.isDeviceProtectedStorage) {
        return this
    }
    val ceContext = this.applicationContext?.takeIf { !it.isDeviceProtectedStorage } ?: this
    val deviceProtectedContext = ceContext.createDeviceProtectedStorageContext()
    if (deMigrationVerified) {
        return deviceProtectedContext
    }
    synchronized(deMigrationLock) {
        if (deMigrationVerified) {
            return deviceProtectedContext
        }
        try {
            val initialPrefs = deviceProtectedContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
            if (initialPrefs.getBoolean("prefs_migrated_to_de", false)) {
                deMigrationVerified = true
                return deviceProtectedContext
            }
            if (!ceContext.isUserUnlockedSafe()) {
                return deviceProtectedContext
            }
            val launcherMigrated = migratePrefsFromCeToDe(ceContext, deviceProtectedContext, "launcher_prefs", initialPrefs)
            val localeMigrated = migratePrefsFromCeToDe(ceContext, deviceProtectedContext, "cyclauncher_prefs")
            if (launcherMigrated && localeMigrated) {
                initialPrefs.edit(commit = true) {
                    putBoolean("prefs_migrated_to_de", true)
                }
                deMigrationVerified = true
            }
        } catch (_: Exception) {
            // Credential-protected storage may be locked during Direct Boot
        }
    }
    return deviceProtectedContext
}

private fun migratePrefsFromCeToDe(
    ceContext: Context,
    deContext: Context,
    name: String,
    existingDePrefs: SharedPreferences? = null
): Boolean {
    val cePrefs = ceContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    val ceAll = cePrefs.all
    if (ceAll.isEmpty()) {
        // CE has no data; preserve any existing DE preferences untouched
        return true
    }
    val dePrefs = existingDePrefs ?: deContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    val deEmpty = dePrefs.all.isEmpty()
    // Copy keys into the live DE SharedPreferences instance instead of moveSharedPreferencesFrom(),
    // which evicts sSharedPrefsCache and leaves already-held SharedPreferencesImpl instances detached.
    val editor = dePrefs.edit()
    for ((key, value) in ceAll) {
        if (deEmpty || !dePrefs.contains(key)) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> {
                    val stringSet = LinkedHashSet<String>()
                    for (entry in value) {
                        if (entry is String) {
                            stringSet.add(entry)
                        }
                    }
                    editor.putStringSet(key, stringSet)
                }
            }
        }
    }
    val committed = editor.commit()
    if (committed) {
        ceContext.deleteSharedPreferences(name)
    }
    return committed
}
