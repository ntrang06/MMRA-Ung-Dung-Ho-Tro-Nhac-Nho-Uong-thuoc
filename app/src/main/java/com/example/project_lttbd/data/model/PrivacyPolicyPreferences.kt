
package com.example.project_lttbd.data.model

import android.content.Context

object PrivacyPolicyPreferences {

    const val POLICY_VERSION = "2026-11-29-v1"

    private const val PREFS_NAME =
        "mmra_privacy_preferences"

    private const val KEY_ACCEPTED_VERSION =
        "accepted_privacy_version"

    private const val KEY_ACCEPTED_AT =
        "accepted_privacy_at"

    fun hasAccepted(context: Context): Boolean {
        val prefs = context.applicationContext
            .getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
            )

        return prefs.getString(
            KEY_ACCEPTED_VERSION,
            null
        ) == POLICY_VERSION
    }

    fun accept(context: Context): Boolean {
        val prefs = context.applicationContext
            .getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
            )

        return prefs.edit()
            .putString(
                KEY_ACCEPTED_VERSION,
                POLICY_VERSION
            )
            .putLong(
                KEY_ACCEPTED_AT,
                System.currentTimeMillis()
            )
            .commit()
    }

    fun acceptedAt(context: Context): Long {
        return context.applicationContext
            .getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
            )
            .getLong(KEY_ACCEPTED_AT, 0L)
    }
}
