package com.example.project_lttbd.data.account

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

data class AccountSession(
    val account: SavedAccount,
    val firebaseApp: FirebaseApp,
    val auth: FirebaseAuth,
    val firestore: FirebaseFirestore
) {
    val uid: String
        get() = account.uid

    val isActiveUserValid: Boolean
        get() {
            val currentUid = auth.currentUser?.uid
            return currentUid != null &&
                    currentUid.isNotBlank() &&
                    currentUid == uid
        }
}