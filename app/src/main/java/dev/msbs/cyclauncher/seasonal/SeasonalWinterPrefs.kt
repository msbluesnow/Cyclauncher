package dev.msbs.cyclauncher.seasonal

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.msbs.cyclauncher.utils.getSafeStorageContext
import dev.msbs.cyclauncher.utils.isUserUnlockedSafe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Calendar

/**
 * Isolated preferences and calendar window for the temporary Winter/New Year mini-game.
 * Uses a dedicated SharedPreferences file so seasonal flags never leak into user JSON backups.
 */
object SeasonalWinterPrefs {

    private const val PREFS_NAME = "cyclauncher_seasonal_winter"
    private const val KEY_SNOWFLAKE_HIDDEN = "snowflake_hidden"
    private const val KEY_BEST_SCORE = "winter_flame_best_score"

    private val _isSnowflakeHidden = MutableStateFlow(false)
    val isSnowflakeHidden: StateFlow<Boolean> = _isSnowflakeHidden

    private val _bestScore = MutableStateFlow(0)
    val bestScore: StateFlow<Int> = _bestScore

    @Volatile
    private var initialized = false

    /**
     * Randomized once per launcher process start: +1f clockwise, -1f counter-clockwise.
     */
    val shimmerDirection: Float = if (kotlin.random.Random.nextBoolean()) 1f else -1f

    @Volatile
    private var launchSpinConsumed = false

    /**
     * Grants the one-time 2-turn launch spin once per launcher start / cold restart.
     */
    fun tryStartLaunchSpin(): Boolean {
        if (launchSpinConsumed) return false
        synchronized(this) {
            if (launchSpinConsumed) return false
            launchSpinConsumed = true
            return true
        }
    }

    private fun getPrefs(context: Context): SharedPreferences? {
        return try {
            val safeContext = context.applicationContext?.getSafeStorageContext() ?: context
            safeContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Loads persisted seasonal state once. Safe to call repeatedly and during Direct Boot.
     */
    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = getPrefs(context) ?: return
            try {
                _isSnowflakeHidden.value = prefs.getBoolean(KEY_SNOWFLAKE_HIDDEN, false)
                _bestScore.value = prefs.getInt(KEY_BEST_SCORE, 0).coerceAtLeast(0)
                initialized = true
            } catch (_: Exception) {
                // Storage may still be unavailable before device unlock
            }
        }
    }

    /**
     * Persists whether the user hid the seasonal snowflake icon on the home screen.
     */
    fun setSnowflakeHidden(context: Context, hidden: Boolean) {
        _isSnowflakeHidden.value = hidden
        if (!context.isUserUnlockedSafe()) return
        try {
            getPrefs(context)?.edit {
                putBoolean(KEY_SNOWFLAKE_HIDDEN, hidden)
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Records a finished run score, returning true if it established a new personal best.
     */
    fun recordScore(context: Context, score: Int): Boolean {
        if (score <= _bestScore.value) return false
        _bestScore.value = score
        if (context.isUserUnlockedSafe()) {
            try {
                getPrefs(context)?.edit {
                    putInt(KEY_BEST_SCORE, score)
                }
            } catch (_: Exception) {
            }
        }
        return true
    }

    /**
     * Automatically bounds the home-screen snowflake and game to Dec 1 – Jan 14 inclusive
     * so un-updated F-Droid installs revert to the default star icon cleanly after the holidays.
     */
    fun isWithinSeasonalWindow(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val month = cal.get(Calendar.MONTH)
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return month == Calendar.DECEMBER || (month == Calendar.JANUARY && day <= 14)
    }

    /**
     * Returns true when the Favorites star icon should be replaced by the seasonal snowflake.
     */
    fun shouldShowHomeSnowflake(isHidden: Boolean, winterActive: Boolean): Boolean =
        winterActive && !isHidden
}
