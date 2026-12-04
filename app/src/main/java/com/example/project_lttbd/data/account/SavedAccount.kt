package com.example.project_lttbd.data.account

data class SavedAccount(
    val uid: String,
    val email: String,
    val displayName: String,
    val firebaseAppName: String,
    val isDefaultApp: Boolean = false
)