
package com.example.project_lttbd.data.model

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object AppearancePreferences {

    private const val PREFS_NAME = "mmra_appearance"
    private const val KEY_DARK_MODE = "dark_mode"

    var isDarkModeEnabled by mutableStateOf(false)
        private set

    fun init(context: Context) {
        val prefs = context.applicationContext
            .getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
            )

        isDarkModeEnabled = prefs.getBoolean(
            KEY_DARK_MODE,
            false
        )
    }

    fun setDarkMode(
        context: Context,
        enabled: Boolean
    ) {
        val saved = context.applicationContext
            .getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
            )
            .edit()
            .putBoolean(KEY_DARK_MODE, enabled)
            .commit()

        if (!saved) {
            throw IllegalStateException(
                "Không lưu được chế độ giao diện."
            )
        }

        isDarkModeEnabled = enabled
    }
}
