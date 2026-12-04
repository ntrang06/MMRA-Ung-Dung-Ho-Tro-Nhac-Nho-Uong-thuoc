package com.example.project_lttbd.data.remote

import com.example.project_lttbd.data.account.AccountSession
import com.example.project_lttbd.data.account.AccountSessionManager
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging

object FirebaseProvider {

    /**
     * FirebaseAuth của tài khoản đang hoạt động.
     *
     * Trong giai đoạn chuyển đổi, các repository cũ vẫn có thể
     * sử dụng getter này. Sau đó sẽ chuyển sang truyền session cụ thể.
     */
    val auth: FirebaseAuth
        get() {
            return if (AccountSessionManager.isInitialized()) {
                AccountSessionManager.getActiveSession().auth
            } else {
                FirebaseAuth.getInstance()
            }
        }

    /**
     * Firestore của tài khoản đang hoạt động.
     */
    val firestore: FirebaseFirestore
        get() {
            return if (AccountSessionManager.isInitialized()) {
                AccountSessionManager.getActiveSession().firestore
            } else {
                FirebaseFirestore.getInstance()
            }
        }

    /**
     * FCM dùng FirebaseApp mặc định.
     * Không tạo FirebaseMessaging riêng cho từng tài khoản.
     */
    val messaging: FirebaseMessaging by lazy {
        FirebaseMessaging.getInstance()
    }

    private const val USERS = "users"
    private const val MEDICINES = "medicines"
    private const val DEVICES = "devices"

    /**
     * Truy cập Auth theo một phiên cụ thể.
     */
    fun auth(session: AccountSession): FirebaseAuth {
        return session.auth
    }

    /**
     * Truy cập Firestore theo một phiên cụ thể.
     */
    fun firestore(session: AccountSession): FirebaseFirestore {
        return session.firestore
    }

    fun userDocument(uid: String): DocumentReference {
        requireValidUid(uid)

        return firestore
            .collection(USERS)
            .document(uid)
    }

    fun userDocument(
        session: AccountSession,
        uid: String
    ): DocumentReference {
        requireValidUid(uid)

        require(session.isActiveUserValid) {
            "Phiên tài khoản không còn hợp lệ."
        }

        return session.firestore
            .collection(USERS)
            .document(uid)
    }

    fun medicinesCollection(
        uid: String
    ): CollectionReference {
        return userDocument(uid)
            .collection(MEDICINES)
    }

    fun medicinesCollection(
        session: AccountSession,
        uid: String
    ): CollectionReference {
        return userDocument(session, uid)
            .collection(MEDICINES)
    }

    fun devicesCollection(
        uid: String
    ): CollectionReference {
        return userDocument(uid)
            .collection(DEVICES)
    }

    fun devicesCollection(
        session: AccountSession,
        uid: String
    ): CollectionReference {
        return userDocument(session, uid)
            .collection(DEVICES)
    }

    private fun requireValidUid(uid: String) {
        require(uid.isNotBlank() && '/' !in uid) {
            "UID không được để trống hoặc chứa dấu /"
        }
    }
}