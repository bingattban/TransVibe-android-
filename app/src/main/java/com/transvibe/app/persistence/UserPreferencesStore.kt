package com.transvibe.app.persistence

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "transvibe_prefs")

data class UserPreferences(
    val uiLanguage: String = "ar",
    val onboardingCompleted: Boolean = false,
    val defaultModelId: String = "whisper-tiny",
    val bilingualExportDefault: Boolean = false,
    val themeMode: String = "system",
    val subtitleDisplayMode: String = "translated",
    val subtitleFontSizeSp: Float = 17f,
    val subtitleBackgroundStyle: String = "compact",
    val subtitleBackgroundOpacity: Float = 0.72f,
    val subtitleTextColor: String = "white",
    val subtitleAlignment: String = "center",
    val subtitleVerticalPosition: Float = 0.86f
)

class UserPreferencesStore(private val context: Context) {
    private object Keys {
        val UI_LANGUAGE = stringPreferencesKey("ui_language")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DEFAULT_MODEL_ID = stringPreferencesKey("default_model_id")
        val BILINGUAL_EXPORT = booleanPreferencesKey("bilingual_export")
        val THEME_MODE = stringPreferencesKey("ui_theme_mode")
        val SUB_DISPLAY_MODE = stringPreferencesKey("sub_display_mode")
        val SUB_FONT_SIZE = floatPreferencesKey("sub_font_size")
        val SUB_BG_STYLE = stringPreferencesKey("sub_bg_style")
        val SUB_BG_OPACITY = floatPreferencesKey("sub_bg_opacity")
        val SUB_TEXT_COLOR = stringPreferencesKey("sub_text_color")
        val SUB_ALIGNMENT = stringPreferencesKey("sub_alignment")
        val SUB_VERTICAL_POS = floatPreferencesKey("sub_vertical_pos")
    }

    val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            uiLanguage = prefs[Keys.UI_LANGUAGE] ?: "ar",
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            defaultModelId = prefs[Keys.DEFAULT_MODEL_ID] ?: "whisper-tiny",
            bilingualExportDefault = prefs[Keys.BILINGUAL_EXPORT] ?: false,
            themeMode = prefs[Keys.THEME_MODE] ?: "system",
            subtitleDisplayMode = prefs[Keys.SUB_DISPLAY_MODE] ?: "translated",
            subtitleFontSizeSp = prefs[Keys.SUB_FONT_SIZE] ?: 17f,
            subtitleBackgroundStyle = prefs[Keys.SUB_BG_STYLE] ?: "compact",
            subtitleBackgroundOpacity = prefs[Keys.SUB_BG_OPACITY] ?: 0.72f,
            subtitleTextColor = prefs[Keys.SUB_TEXT_COLOR] ?: "white",
            subtitleAlignment = prefs[Keys.SUB_ALIGNMENT] ?: "center",
            subtitleVerticalPosition = prefs[Keys.SUB_VERTICAL_POS] ?: 0.86f
        )
    }

    suspend fun setThemeMode(mode: String) {
        require(mode in setOf("system", "light", "dark"))
        context.dataStore.edit { it[Keys.THEME_MODE] = mode }
    }

    suspend fun setUiLanguage(lang: String) {
        context.dataStore.edit { it[Keys.UI_LANGUAGE] = lang }
    }

    suspend fun setOnboardingCompleted(done: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = done }
    }

    suspend fun setDefaultModelId(modelId: String) {
        context.dataStore.edit { it[Keys.DEFAULT_MODEL_ID] = modelId }
    }

    suspend fun saveSubtitleStyle(
        displayMode: String,
        fontSizeSp: Float,
        backgroundStyle: String,
        backgroundOpacity: Float,
        textColor: String,
        alignment: String,
        verticalPosition: Float
    ) {
        context.dataStore.edit {
            it[Keys.SUB_DISPLAY_MODE] = displayMode
            it[Keys.SUB_FONT_SIZE] = fontSizeSp
            it[Keys.SUB_BG_STYLE] = backgroundStyle
            it[Keys.SUB_BG_OPACITY] = backgroundOpacity
            it[Keys.SUB_TEXT_COLOR] = textColor
            it[Keys.SUB_ALIGNMENT] = alignment
            it[Keys.SUB_VERTICAL_POS] = verticalPosition
        }
    }
}
