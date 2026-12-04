package com.example.project_lttbd.data.account

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object AccountStore {

    private const val PREFS_NAME = "mmra_account_sessions"
    private const val KEY_ACCOUNTS = "accounts"
    private const val KEY_ACTIVE_APP = "active_app"

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )

    fun getAccounts(context: Context): List<SavedAccount> {
        val raw = preferences(context)
            .getString(KEY_ACCOUNTS, null)
            ?: return emptyList()

        return try {
            val array = JSONArray(raw)

            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index)
                        ?: continue

                    val uid = item.optString("uid")
                    val appName = item.optString("firebaseAppName")

                    if (uid.isBlank() || appName.isBlank()) {
                        continue
                    }

                    add(
                        SavedAccount(
                            uid = uid,
                            email = item.optString("email"),
                            displayName = item.optString("displayName"),
                            firebaseAppName = appName,
                            isDefaultApp = item.optBoolean(
                                "isDefaultApp",
                                false
                            )
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAccounts(
        context: Context,
        accounts: List<SavedAccount>
    ): Boolean {
        val array = JSONArray()

        accounts.forEach { account ->
            array.put(
                JSONObject().apply {
                    put("uid", account.uid)
                    put("email", account.email)
                    put("displayName", account.displayName)
                    put("firebaseAppName", account.firebaseAppName)
                    put("isDefaultApp", account.isDefaultApp)
                }
            )
        }

        return preferences(context)
            .edit()
            .putString(KEY_ACCOUNTS, array.toString())
            .commit()
    }

    fun getActiveAppName(context: Context): String? {
        return preferences(context)
            .getString(KEY_ACTIVE_APP, null)
    }

    fun saveActiveAppName(
        context: Context,
        appName: String
    ): Boolean {
        return preferences(context)
            .edit()
            .putString(KEY_ACTIVE_APP, appName)
            .commit()
    }

    fun clearActiveApp(context: Context): Boolean {
        return preferences(context)
            .edit()
            .remove(KEY_ACTIVE_APP)
            .commit()
    }
}