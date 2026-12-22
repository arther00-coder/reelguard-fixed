package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.guardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "reelguard_preferences"
)

data class GuardSettings(
    val isGuardEnabled: Boolean = true,
    val dmReelGuardEnabled: Boolean = true,
    val nonDmReelTimerEnabled: Boolean = true,
    val defaultTimerMinutes: Int = 3,
    val exitToHomeScreen: Boolean = true,
    val showFloatingTimerPill: Boolean = true,
)

data class GuardStats(
    val dmScrollsBlocked: Int = 0,
    val reelsDeclined: Int = 0,
    val timerExits: Int = 0,
    val minutesSavedEstimate: Int = 0,
) {
    val totalInterventions: Int
        get() = dmScrollsBlocked + reelsDeclined + timerExits
}

class GuardPreferencesRepository(private val context: Context) {

    private object Keys {
        val IS_GUARD_ENABLED = booleanPreferencesKey("is_guard_enabled")
        val DM_REEL_GUARD_ENABLED = booleanPreferencesKey("dm_reel_guard_enabled")
        val NON_DM_REEL_TIMER_ENABLED = booleanPreferencesKey("non_dm_reel_timer_enabled")
        val DEFAULT_TIMER_MINUTES = intPreferencesKey("default_timer_minutes")
        val EXIT_TO_HOME_SCREEN = booleanPreferencesKey("exit_to_home_screen")
        val SHOW_FLOATING_TIMER_PILL = booleanPreferencesKey("show_floating_timer_pill")

        val DM_SCROLLS_BLOCKED = intPreferencesKey("dm_scrolls_blocked")
        val REELS_DECLINED = intPreferencesKey("reels_declined")
        val TIMER_EXITS = intPreferencesKey("timer_exits")
        val MINUTES_SAVED = intPreferencesKey("minutes_saved")
    }

    val settingsFlow: Flow<GuardSettings> = context.guardDataStore.data.map { prefs ->
        GuardSettings(
            isGuardEnabled = prefs[Keys.IS_GUARD_ENABLED] ?: true,
            dmReelGuardEnabled = prefs[Keys.DM_REEL_GUARD_ENABLED] ?: true,
            nonDmReelTimerEnabled = prefs[Keys.NON_DM_REEL_TIMER_ENABLED] ?: true,
            defaultTimerMinutes = (prefs[Keys.DEFAULT_TIMER_MINUTES] ?: 3).coerceIn(1, 10),
            exitToHomeScreen = prefs[Keys.EXIT_TO_HOME_SCREEN] ?: true,
            showFloatingTimerPill = prefs[Keys.SHOW_FLOATING_TIMER_PILL] ?: true,
        )
    }

    val statsFlow: Flow<GuardStats> = context.guardDataStore.data.map { prefs ->
        GuardStats(
            dmScrollsBlocked = prefs[Keys.DM_SCROLLS_BLOCKED] ?: 0,
            reelsDeclined = prefs[Keys.REELS_DECLINED] ?: 0,
            timerExits = prefs[Keys.TIMER_EXITS] ?: 0,
            minutesSavedEstimate = prefs[Keys.MINUTES_SAVED] ?: 0,
        )
    }

    suspend fun setGuardEnabled(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.IS_GUARD_ENABLED] = enabled }
    }

    suspend fun setDmReelGuardEnabled(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.DM_REEL_GUARD_ENABLED] = enabled }
    }

    suspend fun setNonDmReelTimerEnabled(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.NON_DM_REEL_TIMER_ENABLED] = enabled }
    }

    suspend fun setDefaultTimerMinutes(minutes: Int) {
        context.guardDataStore.edit {
            it[Keys.DEFAULT_TIMER_MINUTES] = minutes.coerceIn(1, 10)
        }
    }

    suspend fun setExitToHomeScreen(exitHome: Boolean) {
        context.guardDataStore.edit { it[Keys.EXIT_TO_HOME_SCREEN] = exitHome }
    }

    suspend fun setShowFloatingTimerPill(show: Boolean) {
        context.guardDataStore.edit { it[Keys.SHOW_FLOATING_TIMER_PILL] = show }
    }

    suspend fun recordDmScrollBlocked() {
        context.guardDataStore.edit { prefs ->
            prefs[Keys.DM_SCROLLS_BLOCKED] = (prefs[Keys.DM_SCROLLS_BLOCKED] ?: 0) + 1
            prefs[Keys.MINUTES_SAVED] = (prefs[Keys.MINUTES_SAVED] ?: 0) + 4
        }
    }

    suspend fun recordReelsDeclined() {
        context.guardDataStore.edit { prefs ->
            prefs[Keys.REELS_DECLINED] = (prefs[Keys.REELS_DECLINED] ?: 0) + 1
            prefs[Keys.MINUTES_SAVED] = (prefs[Keys.MINUTES_SAVED] ?: 0) + 6
        }
    }

    suspend fun recordTimerExit() {
        context.guardDataStore.edit { prefs ->
            prefs[Keys.TIMER_EXITS] = (prefs[Keys.TIMER_EXITS] ?: 0) + 1
            prefs[Keys.MINUTES_SAVED] = (prefs[Keys.MINUTES_SAVED] ?: 0) + 5
        }
    }

    suspend fun resetStats() {
        context.guardDataStore.edit { prefs ->
            prefs[Keys.DM_SCROLLS_BLOCKED] = 0
            prefs[Keys.REELS_DECLINED] = 0
            prefs[Keys.TIMER_EXITS] = 0
            prefs[Keys.MINUTES_SAVED] = 0
        }
    }
}
