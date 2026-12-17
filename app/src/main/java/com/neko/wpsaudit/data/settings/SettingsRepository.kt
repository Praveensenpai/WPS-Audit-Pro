package com.neko.wpsaudit.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.neko.wpsaudit.core.util.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "wps_audit_settings")

data class UserSettings(
    val defaultCooldownSeconds: Int = DEFAULT_COOLDOWN_SECONDS,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
) {
    companion object {
        const val DEFAULT_COOLDOWN_SECONDS = 300
        const val MIN_COOLDOWN_SECONDS = 30
        const val MAX_COOLDOWN_SECONDS = 7200
    }
}

class SettingsRepository(context: Context) {
    private val dataStore = context.applicationContext.settingsDataStore

    val settings: Flow<UserSettings> = dataStore.data.map { prefs ->
        val cooldown = prefs[KEY_DEFAULT_COOLDOWN]?.coerceIn(
            UserSettings.MIN_COOLDOWN_SECONDS,
            UserSettings.MAX_COOLDOWN_SECONDS,
        ) ?: UserSettings.DEFAULT_COOLDOWN_SECONDS
        val theme = prefs[KEY_THEME_MODE]
            ?.let { raw -> ThemeMode.entries.firstOrNull { it.name == raw } }
            ?: ThemeMode.SYSTEM
        UserSettings(defaultCooldownSeconds = cooldown, themeMode = theme)
    }

    suspend fun setDefaultCooldown(seconds: Int) {
        val safe = seconds.coerceIn(UserSettings.MIN_COOLDOWN_SECONDS, UserSettings.MAX_COOLDOWN_SECONDS)
        dataStore.edit { it[KEY_DEFAULT_COOLDOWN] = safe }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    private companion object {
        val KEY_DEFAULT_COOLDOWN = intPreferencesKey("default_cooldown_seconds")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
    }
}
