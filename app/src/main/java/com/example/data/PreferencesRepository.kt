package com.example.data

import android.content.Context
import androidx.core.content.edit
import com.example.model.BotConfigDraft

/**
 * Lightweight local SharedPreferences store for Android setup checklist progress,
 * theme choice, and custom bot workflow configuration defaults.
 */
class PreferencesRepository(context: Context) {

    private val prefs = context.getSharedPreferences("mangadub_bot_prefs", Context.MODE_PRIVATE)

    fun isDarkTheme(): Boolean = prefs.getBoolean(KEY_DARK_THEME, true)

    fun setDarkTheme(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_DARK_THEME, enabled) }
    }

    fun getCompletedSteps(): Set<String> =
        prefs.getStringSet(KEY_COMPLETED_STEPS, emptySet())?.toSet() ?: emptySet()

    fun saveCompletedSteps(steps: Set<String>) {
        prefs.edit { putStringSet(KEY_COMPLETED_STEPS, steps) }
    }

    fun loadConfigDraft(): BotConfigDraft {
        return BotConfigDraft(
            ocrModel = prefs.getString(KEY_OCR_MODEL, "gemini-2.5-flash") ?: "gemini-2.5-flash",
            translateModel = prefs.getString(KEY_TRANSLATE_MODEL, "gemini-2.5-flash")
                ?: "gemini-2.5-flash",
            fallbackModel = prefs.getString(KEY_FALLBACK_MODEL, "gemini-2.5-flash-lite")
                ?: "gemini-2.5-flash-lite",
            ocrBatchSize = prefs.getInt(KEY_OCR_BATCH, 3).coerceIn(1, 10),
            translateBatchItems = prefs.getInt(KEY_TR_BATCH, 45).coerceIn(10, 100),
            maxImageWidth = prefs.getInt(KEY_MAX_WIDTH, 1600).coerceIn(800, 2400),
            tileMaxHeight = prefs.getInt(KEY_TILE_HEIGHT, 2600).coerceIn(1200, 4000),
            runTimeBudgetSeconds = prefs.getInt(KEY_TIME_BUDGET, 240).coerceIn(60, 420),
            sendOcrJsonToo = prefs.getBoolean(KEY_SEND_OCR_TOO, false),
        )
    }

    fun saveConfigDraft(draft: BotConfigDraft) {
        prefs.edit {
            putString(KEY_OCR_MODEL, draft.ocrModel.trim().ifEmpty { "gemini-2.5-flash" })
            putString(KEY_TRANSLATE_MODEL, draft.translateModel.trim().ifEmpty { "gemini-2.5-flash" })
            putString(KEY_FALLBACK_MODEL, draft.fallbackModel.trim().ifEmpty { "gemini-2.5-flash-lite" })
            putInt(KEY_OCR_BATCH, draft.ocrBatchSize.coerceIn(1, 10))
            putInt(KEY_TR_BATCH, draft.translateBatchItems.coerceIn(10, 100))
            putInt(KEY_MAX_WIDTH, draft.maxImageWidth.coerceIn(800, 2400))
            putInt(KEY_TILE_HEIGHT, draft.tileMaxHeight.coerceIn(1200, 4000))
            putInt(KEY_TIME_BUDGET, draft.runTimeBudgetSeconds.coerceIn(60, 420))
            putBoolean(KEY_SEND_OCR_TOO, draft.sendOcrJsonToo)
        }
    }

    companion object {
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_COMPLETED_STEPS = "completed_steps"
        private const val KEY_OCR_MODEL = "ocr_model"
        private const val KEY_TRANSLATE_MODEL = "translate_model"
        private const val KEY_FALLBACK_MODEL = "fallback_model"
        private const val KEY_OCR_BATCH = "ocr_batch_size"
        private const val KEY_TR_BATCH = "translate_batch_items"
        private const val KEY_MAX_WIDTH = "max_image_width"
        private const val KEY_TILE_HEIGHT = "tile_max_height"
        private const val KEY_TIME_BUDGET = "run_time_budget"
        private const val KEY_SEND_OCR_TOO = "send_ocr_json_too"
    }
}
