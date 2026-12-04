package com.example.project_lttbd.data.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedAccountTest {

    @Test
    fun testSavedAccountProperties() {
        val account = SavedAccount(
            uid = "user_uid_123",
            email = "test@example.com",
            displayName = "Test User",
            firebaseAppName = "MMRA_ACCOUNT_TEST",
            isDefaultApp = false
        )

        assertEquals("user_uid_123", account.uid)
        assertEquals("test@example.com", account.email)
        assertEquals("Test User", account.displayName)
        assertEquals("MMRA_ACCOUNT_TEST", account.firebaseAppName)
        assertFalse(account.isDefaultApp)
    }

    @Test
    fun testDefaultAccountProperties() {
        val defaultAccount = SavedAccount(
            uid = "default_uid",
            email = "admin@mmra.com",
            displayName = "Admin",
            firebaseAppName = "[DEFAULT]",
            isDefaultApp = true
        )

        assertEquals("default_uid", defaultAccount.uid)
        assertEquals("[DEFAULT]", defaultAccount.firebaseAppName)
        assertTrue(defaultAccount.isDefaultApp)
    }
}
