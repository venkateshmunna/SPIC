package com.synapse.app.data.repository

import android.content.Context
import com.synapse.app.data.AppColorTheme
import com.synapse.app.data.AppFontChoice

interface AppSettingsStore {
    fun colorTheme(): AppColorTheme
    fun setColorTheme(theme: AppColorTheme)
    fun fontChoice(): AppFontChoice
    fun setFontChoice(fontChoice: AppFontChoice)
}

class SharedPreferencesAppSettingsStore(context: Context) : AppSettingsStore {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    override fun colorTheme(): AppColorTheme {
        val savedTheme = preferences.getString(KEY_COLOR_THEME, null)
        if (savedTheme != null) {
            return AppColorTheme.values().firstOrNull { it.name == savedTheme }
                ?: AppColorTheme.FOREST
        }
        return if (preferences.getBoolean(KEY_DARK_THEME, false)) {
            AppColorTheme.MIDNIGHT
        } else {
            AppColorTheme.FOREST
        }
    }

    override fun setColorTheme(theme: AppColorTheme) {
        check(
            preferences.edit()
                .putString(KEY_COLOR_THEME, theme.name)
                .putBoolean(KEY_DARK_THEME, theme.isDark)
                .commit()
        ) {
            "Could not persist the appearance setting."
        }
    }

    override fun fontChoice(): AppFontChoice {
        val savedFont = preferences.getString(KEY_FONT_CHOICE, null)
        return AppFontChoice.values().firstOrNull { it.name == savedFont }
            ?: AppFontChoice.SYSTEM
    }

    override fun setFontChoice(fontChoice: AppFontChoice) {
        check(preferences.edit().putString(KEY_FONT_CHOICE, fontChoice.name).commit()) {
            "Could not persist the font setting."
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "synapse_settings"
        const val KEY_COLOR_THEME = "color_theme"
        const val KEY_FONT_CHOICE = "font_choice"
        const val KEY_DARK_THEME = "dark_theme"
    }
}

class InMemoryAppSettingsStore : AppSettingsStore {
    private var selectedTheme = AppColorTheme.FOREST
    private var selectedFont = AppFontChoice.SYSTEM

    override fun colorTheme(): AppColorTheme = selectedTheme

    override fun setColorTheme(theme: AppColorTheme) {
        selectedTheme = theme
    }

    override fun fontChoice(): AppFontChoice = selectedFont

    override fun setFontChoice(fontChoice: AppFontChoice) {
        selectedFont = fontChoice
    }
}
