package com.example.project_lttbd.data.remote

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object SessionDataCache {

    private data class CacheKey(
        val ownerUid: String,
        val screen: String,
        val dataKey: String
    )

    private data class ScreenKey(
        val ownerUid: String,
        val screen: String
    )

    private const val MAX_ENTRIES = 64

    private val entries =
        LinkedHashMap<CacheKey, Any>(16, 0.75f, true)

    private val versions =
        mutableMapOf<ScreenKey, Long>()

    private val userVersions =
        mutableMapOf<String, Long>()

    private var globalVersion = 0L

    private val _changes = MutableStateFlow(0L)

    val changes = _changes.asStateFlow()

    private val medicationScreens = setOf(
        "home",
        "medicine",
        "schedule",
        "history"
    )

    // Lấy phiên bản hiện tại của dữ liệu
    @Synchronized
    fun version(
        ownerUid: String,
        screen: String
    ): Long {
        return maxOf(
            globalVersion,
            userVersions[ownerUid] ?: 0L,
            versions[ScreenKey(ownerUid, screen)] ?: 0L
        )
    }

    // Đọc dữ liệu đã lưu
    @Synchronized
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(
        ownerUid: String,
        screen: String,
        dataKey: String = ""
    ): T? {
        if (ownerUid.isBlank()) return null

        return entries[
            CacheKey(ownerUid, screen, dataKey)
        ] as? T
    }

    // Lưu dữ liệu vào cache
    @Synchronized
    fun <T : Any> put(
        ownerUid: String,
        screen: String,
        dataKey: String = "",
        data: T,
        expectedVersion: Long? = null
    ) {
        if (ownerUid.isBlank()) return

        // Không cho request cũ ghi đè dữ liệu
        // sau khi cache đã bị vô hiệu hóa
        if (
            expectedVersion != null &&
            expectedVersion != version(ownerUid, screen)
        ) {
            return
        }

        entries[
            CacheKey(ownerUid, screen, dataKey)
        ] = data

        while (entries.size > MAX_ENTRIES) {
            val oldestKey =
                entries.keys.firstOrNull() ?: break

            entries.remove(oldestKey)
        }
    }

    // Vô hiệu hóa cache của một màn hình
    @Synchronized
    fun invalidate(
        ownerUid: String,
        screen: String
    ) {
        if (ownerUid.isBlank()) return

        entries.keys.removeAll {
            it.ownerUid == ownerUid &&
                    it.screen == screen
        }

        val nextVersion = _changes.value + 1L

        versions[
            ScreenKey(ownerUid, screen)
        ] = nextVersion

        _changes.value = nextVersion
    }

    // Vô hiệu hóa dữ liệu thuốc và lịch uống
    @Synchronized
    fun invalidateMedicationData(
        ownerUid: String
    ) {
        if (ownerUid.isBlank()) return

        entries.keys.removeAll {
            it.ownerUid == ownerUid &&
                    it.screen in medicationScreens
        }

        val nextVersion = _changes.value + 1L

        medicationScreens.forEach { screen ->
            versions[
                ScreenKey(ownerUid, screen)
            ] = nextVersion
        }

        _changes.value = nextVersion
    }

    // Xóa cache của một tài khoản
    @Synchronized
    fun clearUser(ownerUid: String) {
        if (ownerUid.isBlank()) return

        entries.keys.removeAll {
            it.ownerUid == ownerUid
        }

        versions.keys.removeAll {
            it.ownerUid == ownerUid
        }

        val nextVersion = _changes.value + 1L

        userVersions[ownerUid] = nextVersion

        _changes.value = nextVersion
    }

    // Xóa toàn bộ cache
    @Synchronized
    fun clearAll() {
        entries.clear()
        versions.clear()
        userVersions.clear()

        val nextVersion = _changes.value + 1L

        globalVersion = nextVersion

        _changes.value = nextVersion
    }
}