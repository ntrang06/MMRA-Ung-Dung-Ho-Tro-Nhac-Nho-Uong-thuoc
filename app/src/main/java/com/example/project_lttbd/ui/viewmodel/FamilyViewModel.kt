package com.example.project_lttbd.ui.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.project_lttbd.data.remote.FamilyException
import com.example.project_lttbd.data.remote.FamilyRepository
import com.example.project_lttbd.data.remote.FirebaseProvider
import com.example.project_lttbd.data.remote.SessionDataCache
import com.example.project_lttbd.data.remote.dto.ScheduleResponseDto
import com.example.project_lttbd.data.remote.dto.family.CaregiverReminderResponseDto
import com.example.project_lttbd.data.remote.dto.family.FamilyAlertDto
import com.example.project_lttbd.data.remote.dto.family.FamilyMemberResponseDto
import com.example.project_lttbd.data.remote.dto.family.FamilyPermissionsDto
import com.example.project_lttbd.data.remote.dto.family.InvitationResponseDto
import com.example.project_lttbd.data.remote.dto.family.SharedDoseDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class FamilyViewModel(
    private val repository: FamilyRepository = FamilyRepository()
) : ViewModel() {

    var members by mutableStateOf<List<FamilyMemberResponseDto>>(emptyList())
        private set

    var isLoadingMembers by mutableStateOf(false)
        private set

    var membersError by mutableStateOf<String?>(null)
        private set

    var isCreatingInvitation by mutableStateOf(false)
        private set

    var createdInvitation by mutableStateOf<InvitationResponseDto?>(null)
        private set

    var createInvitationError by mutableStateOf<String?>(null)
        private set

    var isAcceptingInvitation by mutableStateOf(false)
        private set

    var acceptedLinkId by mutableStateOf<String?>(null)
        private set

    var acceptInvitationError by mutableStateOf<String?>(null)
        private set

    var isUpdatingPermissions by mutableStateOf(false)
        private set

    var updatePermissionsError by mutableStateOf<String?>(null)
        private set

    var isRevokingLink by mutableStateOf(false)
        private set

    var revokeLinkError by mutableStateOf<String?>(null)
        private set

    var sharedSchedules by mutableStateOf<List<ScheduleResponseDto>>(emptyList())
        private set

    var sharedDoses by mutableStateOf<List<SharedDoseDto>>(emptyList())
        private set

    private var isLoadingSchedules by mutableStateOf(false)

    private var isLoadingDoses by mutableStateOf(false)

    val isLoadingSharedData: Boolean
        get() =
            isLoadingSchedules || isLoadingDoses

    var sharedDataError by mutableStateOf<String?>(null)
        private set

    var familyAlerts by mutableStateOf<List<FamilyAlertDto>>(emptyList())
        private set

    var isLoadingAlerts by mutableStateOf(false)
        private set

    var alertsError by mutableStateOf<String?>(null)
        private set

    var activeDoseDate by mutableStateOf<String?>(null)
        private set

    var activeDoseLinkId by mutableStateOf<String?>(null)
        private set

    var activeScheduleLinkId by mutableStateOf<String?>(null)
        private set

    var isSendingReminder by mutableStateOf(false)
        private set

    var reminderError by mutableStateOf<String?>(null)
        private set

    var remindedDoseIds by mutableStateOf<Set<String>>(emptySet())
        private set

    private var scheduleRequestVersion = 0L

    private var doseRequestVersion = 0L
    private var membersRequestJob: Job? = null
    private var membersRequestVersion = 0L
    private var membersOwnerUid: String? = null
    private var observedFamilyVersion: Long? = null
    private data class SharedDoseCacheEntry(
        val doses: List<SharedDoseDto>,
        val loadedAt: Long,
        val member: FamilyMemberResponseDto
    )

    private val sharedDoseCacheMaxAge = 60_000L

    var hasLoadedMembers by mutableStateOf(false)
        private set

    var hasLoadedSharedDoses by mutableStateOf(false)
        private set

    private fun sharedDoseCacheKey(
        linkId: String,
        date: String
    ): String {
        return "shared_doses:$linkId:$date"
    }

    private fun getCachedSharedDoses(
        ownerUid: String,
        linkId: String,
        date: String
    ): SharedDoseCacheEntry? {
        val member = members.firstOrNull {
            it.linkId == linkId &&
                    it.role == "caregiver" &&
                    it.permissions.viewDoseStatus == true
        } ?: return null

        val cached =
            SessionDataCache.get<SharedDoseCacheEntry>(
                ownerUid = ownerUid,
                screen = "family",
                dataKey = sharedDoseCacheKey(linkId, date)
            ) ?: return null

        val age = android.os.SystemClock.elapsedRealtime() -
                cached.loadedAt

        return cached.takeIf {
            age in 0L..sharedDoseCacheMaxAge &&
                    it.member == member
        }
    }
    private fun clearSharedData() {
        scheduleRequestVersion++
        doseRequestVersion++

        sharedSchedules = emptyList()
        sharedDoses = emptyList()
        hasLoadedSharedDoses = false

        activeScheduleLinkId = null
        activeDoseLinkId = null
        activeDoseDate = null

        isLoadingSchedules = false
        isLoadingDoses = false
        sharedDataError = null

        remindedDoseIds = emptySet()
    }

    init {
        loadMembers(forceRefresh = false)

        viewModelScope.launch {
            SessionDataCache.changes.collect {
                val uid = FirebaseProvider.auth.currentUser?.uid
                    ?: return@collect

                if (membersOwnerUid != uid) {
                    return@collect
                }

                val currentVersion = SessionDataCache.version(
                    ownerUid = uid,
                    screen = "family"
                )

                if (observedFamilyVersion != currentVersion) {
                    loadMembers(forceRefresh = false)
                }
            }
        }
    }

    fun loadMembers(forceRefresh: Boolean = true) {
        val ownerUid = FirebaseProvider.auth.currentUser?.uid

        if (membersOwnerUid != ownerUid || ownerUid == null) {
            membersRequestVersion++

            membersRequestJob?.cancel()
            membersRequestJob = null

            membersOwnerUid = ownerUid
            observedFamilyVersion = null

            members = emptyList()
            membersError = null
            isLoadingMembers = false
            hasLoadedMembers = false

            clearSharedData()
        }

        if (ownerUid == null) return

        val cacheVersion = SessionDataCache.version(
            ownerUid = ownerUid,
            screen = "family"
        )

        if (
            isLoadingMembers &&
            observedFamilyVersion == cacheVersion
        ) {
            return
        }

        if (observedFamilyVersion != cacheVersion) {
            clearSharedData()
        }

        observedFamilyVersion = cacheVersion

        val requestVersion = ++membersRequestVersion

        membersRequestJob?.cancel()
        membersRequestJob = null

        if (!forceRefresh) {
            val cachedMembers =
                SessionDataCache.get<List<FamilyMemberResponseDto>>(
                    ownerUid = ownerUid,
                    screen = "family",
                    dataKey = "members"
                )

            if (cachedMembers != null) {
                if (members != cachedMembers) {
                    clearSharedData()
                }

                members = cachedMembers
                membersError = null
                isLoadingMembers = false
                hasLoadedMembers = true
                return
            }
        }

        isLoadingMembers = true
        membersError = null

        fun isCurrentRequest(): Boolean {
            return FirebaseProvider.auth.currentUser?.uid == ownerUid &&
                    membersOwnerUid == ownerUid &&
                    requestVersion == membersRequestVersion &&
                    cacheVersion == SessionDataCache.version(
                ownerUid = ownerUid,
                screen = "family"
            )
        }

        membersRequestJob = viewModelScope.launch {
            try {
                val result = repository.listMembers()

                currentCoroutineContext().ensureActive()

                if (!isCurrentRequest()) {
                    return@launch
                }

                SessionDataCache.put(
                    ownerUid = ownerUid,
                    screen = "family",
                    dataKey = "members",
                    data = result,
                    expectedVersion = cacheVersion
                )

                if (members != result) {
                    clearSharedData()
                }

                members = result
                hasLoadedMembers = true

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                if (isCurrentRequest()) {
                    clearSharedData()
                    membersError = error.message
                }

            } catch (error: Exception) {
                if (isCurrentRequest()) {
                    clearSharedData()

                    membersError =
                        "Không thể tải danh sách người thân. Vui lòng thử lại."
                }

            } finally {
                if (requestVersion == membersRequestVersion) {
                    isLoadingMembers = false
                }
            }
        }
    }

    fun createInvitation(
        onSuccess: ((InvitationResponseDto) -> Unit)? = null
    ) {
        if (!com.example.project_lttbd.data.model.UserProfileManager.canCreateInvitation) {
            createInvitationError = "Chế độ sử dụng hiện tại không hỗ trợ tạo lời mời."
            return
        }

        if (isCreatingInvitation) return

        isCreatingInvitation = true
        createInvitationError = null

        viewModelScope.launch {
            try {
                val result =
                    repository.createInvitation()

                createdInvitation = result

                onSuccess?.invoke(result)

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                createInvitationError = error.message

            } catch (error: Exception) {
                createInvitationError =
                    "Không thể tạo mã mời. Vui lòng thử lại."

            } finally {
                isCreatingInvitation = false
            }
        }
    }

    fun acceptInvitation(
        code: String,
        onSuccess: ((String) -> Unit)? = null
    ) {
        acceptInvitation(
            code = code,
            shareMedicineDetails = false,
            onSuccess = onSuccess
        )
    }

    fun acceptInvitation(
        code: String,
        shareMedicineDetails: Boolean,
        onSuccess: ((String) -> Unit)? = null
    ) {
        if (!com.example.project_lttbd.data.model.UserProfileManager.canJoinByInvitationCode) {
            acceptInvitationError = "Chế độ sử dụng hiện tại không hỗ trợ tham gia liên kết bằng mã lời mời."
            return
        }

        if (isAcceptingInvitation) return

        val trimmedCode = code.trim()

        if (trimmedCode.length < 32) {
            acceptInvitationError =
                "Mã mời phải có đủ 32 ký tự."

            return
        }

        isAcceptingInvitation = true
        acceptInvitationError = null
        acceptedLinkId = null

        viewModelScope.launch {
            try {
                val result =
                    repository.acceptInvitation(
                        code = trimmedCode,
                        shareMedicineDetails =
                            shareMedicineDetails
                    )

                acceptedLinkId = result.linkId

                loadMembers(forceRefresh = false)

                onSuccess?.invoke(
                    result.linkId
                )

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                acceptInvitationError = error.message

            } catch (error: Exception) {
                acceptInvitationError =
                    "Không thể chấp nhận lời mời. Vui lòng thử lại."

            } finally {
                isAcceptingInvitation = false
            }
        }
    }

    fun declineInvitation(
        code: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                repository.declineInvitation(code)

                onSuccess()

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (_: Exception) {
            }
        }
    }

    fun cancelInvitation(
        invitationId: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                repository.cancelInvitation(
                    invitationId
                )

                onSuccess()

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (_: Exception) {
            }
        }
    }

    fun updatePermissions(
        linkId: String,
        permissions: FamilyPermissionsDto,
        onSuccess: (() -> Unit)? = null
    ) {
        if (isUpdatingPermissions) return

        isUpdatingPermissions = true
        updatePermissionsError = null

        viewModelScope.launch {
            try {
                repository.updatePermissions(
                    linkId,
                    permissions
                )

                loadMembers(forceRefresh = false)

                onSuccess?.invoke()

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                updatePermissionsError = error.message

            } catch (error: Exception) {
                updatePermissionsError =
                    "Không thể cập nhật quyền chia sẻ. Vui lòng thử lại."

            } finally {
                isUpdatingPermissions = false
            }
        }
    }

    fun revokeLink(
        linkId: String,
        onSuccess: (() -> Unit)? = null
    ) {
        if (isRevokingLink) return

        isRevokingLink = true
        revokeLinkError = null

        viewModelScope.launch {
            try {
                repository.revokeLink(linkId)

                members = members.filterNot {
                    it.linkId == linkId
                }

                if (
                    activeDoseLinkId == linkId
                ) {
                    doseRequestVersion++

                    sharedDoses = emptyList()
                    activeDoseLinkId = null
                    activeDoseDate = null
                    isLoadingDoses = false
                }

                if (
                    activeScheduleLinkId == linkId
                ) {
                    scheduleRequestVersion++

                    sharedSchedules = emptyList()
                    activeScheduleLinkId = null
                    isLoadingSchedules = false
                }

                loadMembers(forceRefresh = false)

                onSuccess?.invoke()

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                revokeLinkError = error.message

            } catch (error: Exception) {
                revokeLinkError =
                    "Không thể hủy liên kết. Vui lòng thử lại."

            } finally {
                isRevokingLink = false
            }
        }
    }

    fun loadSharedSchedules(
        linkId: String
    ) {
        val targetLinkId =
            linkId.trim()

        val ownerUid = FirebaseProvider.auth.currentUser?.uid
            ?: return

        val familyVersion = SessionDataCache.version(
            ownerUid = ownerUid,
            screen = "family"
        )

        val requestVersion =
            ++scheduleRequestVersion

        activeScheduleLinkId = targetLinkId

        isLoadingSchedules = true
        sharedDataError = null
        sharedSchedules = emptyList()

        viewModelScope.launch {
            try {
                val result =
                    repository.getSharedSchedules(
                        targetLinkId
                    )

                if (
                    requestVersion == scheduleRequestVersion &&
                    FirebaseProvider.auth.currentUser?.uid == ownerUid &&
                    familyVersion == SessionDataCache.version(
                        ownerUid = ownerUid,
                        screen = "family"
                    )
                ) {
                    sharedSchedules = result
                }

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                if (
                    requestVersion ==
                    scheduleRequestVersion
                ) {
                    sharedDataError = error.message
                }

            } catch (error: Exception) {
                if (
                    requestVersion ==
                    scheduleRequestVersion
                ) {
                    sharedDataError =
                        "Không thể tải lịch uống của người thân."
                }

            } finally {
                if (
                    requestVersion ==
                    scheduleRequestVersion
                ) {
                    isLoadingSchedules = false
                }
            }
        }
    }

    fun loadSharedDoses(
        linkId: String,
        date: String,
        forceRefresh: Boolean = true
    ) {
        val targetLinkId = linkId.trim()
        val targetDate = date.trim()

        val ownerUid = FirebaseProvider.auth.currentUser?.uid
            ?: return

        if (membersOwnerUid != ownerUid) return

        val member = members.firstOrNull {
            it.linkId == targetLinkId &&
                    it.role == "caregiver" &&
                    it.permissions.viewDoseStatus == true
        }

        if (member == null) {
            clearSharedData()
            return
        }

        val familyVersion = SessionDataCache.version(
            ownerUid = ownerUid,
            screen = "family"
        )

        val cacheKey = sharedDoseCacheKey(
            targetLinkId,
            targetDate
        )

        val requestVersion = ++doseRequestVersion

        val cached = getCachedSharedDoses(
            ownerUid = ownerUid,
            linkId = targetLinkId,
            date = targetDate
        )

        activeDoseLinkId = targetLinkId
        activeDoseDate = targetDate
        sharedDataError = null

        hasLoadedSharedDoses = cached != null
        sharedDoses = cached?.doses.orEmpty()

        if (!forceRefresh && cached != null) {
            isLoadingDoses = false
            return
        }

        isLoadingDoses = true

        fun isCurrentRequest(): Boolean {
            return requestVersion == doseRequestVersion &&
                    activeDoseLinkId == targetLinkId &&
                    activeDoseDate == targetDate &&
                    membersOwnerUid == ownerUid &&
                    FirebaseProvider.auth.currentUser?.uid == ownerUid &&
                    familyVersion == SessionDataCache.version(
                ownerUid = ownerUid,
                screen = "family"
            ) &&
                    members.any { it == member }
        }

        viewModelScope.launch {
            try {
                val result = repository.getSharedDoses(
                    targetLinkId,
                    targetDate
                )

                currentCoroutineContext().ensureActive()

                if (!isCurrentRequest()) {
                    return@launch
                }

                SessionDataCache.put(
                    ownerUid = ownerUid,
                    screen = "family",
                    dataKey = cacheKey,
                    data = SharedDoseCacheEntry(
                        doses = result,
                        loadedAt =
                            android.os.SystemClock.elapsedRealtime(),
                        member = member
                    ),
                    expectedVersion = familyVersion
                )

                sharedDoses = result
                hasLoadedSharedDoses = true

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                if (isCurrentRequest()) {
                    sharedDoses = emptyList()
                    hasLoadedSharedDoses = false

                    sharedDataError = error.message

                    SessionDataCache.put(
                        ownerUid = ownerUid,
                        screen = "family",
                        dataKey = cacheKey,
                        data = SharedDoseCacheEntry(
                            doses = emptyList(),
                            loadedAt = -sharedDoseCacheMaxAge,
                            member = member
                        ),
                        expectedVersion = familyVersion
                    )
                }

            } catch (error: Exception) {
                if (isCurrentRequest()) {
                    sharedDoses = emptyList()
                    hasLoadedSharedDoses = false

                    sharedDataError =
                        "Không thể tải trạng thái liều của người thân."

                    SessionDataCache.put(
                        ownerUid = ownerUid,
                        screen = "family",
                        dataKey = cacheKey,
                        data = SharedDoseCacheEntry(
                            doses = emptyList(),
                            loadedAt = -sharedDoseCacheMaxAge,
                            member = member
                        ),
                        expectedVersion = familyVersion
                    )
                }

            } finally {
                if (requestVersion == doseRequestVersion) {
                    isLoadingDoses = false
                }
            }
        }
    }
    fun hasCachedSharedDoses(
        linkId: String,
        date: String
    ): Boolean {
        val ownerUid = FirebaseProvider.auth.currentUser?.uid
            ?: return false

        if (membersOwnerUid != ownerUid) return false

        return getCachedSharedDoses(
            ownerUid = ownerUid,
            linkId = linkId,
            date = date
        ) != null
    }
    fun loadFamilyAlerts(
        date: String? = null,
        linkId: String? = null
    ) {
        isLoadingAlerts = true
        alertsError = null

        viewModelScope.launch {
            try {
                familyAlerts =
                    repository.getFamilyAlerts(
                        date,
                        linkId
                    )

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                alertsError = error.message

            } catch (error: Exception) {
                alertsError =
                    "Không thể tải danh sách cảnh báo."

            } finally {
                isLoadingAlerts = false
            }
        }
    }

    fun sendCaregiverReminder(
        linkId: String,
        doseId: String?,
        localDate: String? = null,
        onSuccess: ((CaregiverReminderResponseDto) -> Unit)? = null
    ) {
        if (isSendingReminder) return

        val targetLinkId =
            linkId.trim()

        val normalizedDoseId =
            doseId?.trim()?.ifBlank { null }

        if (targetLinkId.isBlank()) {
            reminderError =
                "Không xác định được liên kết gia đình."

            return
        }

        isSendingReminder = true
        reminderError = null

        viewModelScope.launch {
            try {
                val result =
                    repository.sendCaregiverReminder(
                        linkId = targetLinkId,
                        doseId = normalizedDoseId,
                        localDate = localDate
                    )

                val updated =
                    remindedDoseIds.toMutableSet()

                if (result.doseId.isNotBlank()) {
                    updated.add(result.doseId)
                }

                if (normalizedDoseId != null) {
                    updated.add(normalizedDoseId)
                }

                remindedDoseIds = updated

                onSuccess?.invoke(result)

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                reminderError = error.message

            } catch (error: Exception) {
                reminderError =
                    "Không thể gửi lời nhắc lúc này. Vui lòng thử lại."

            } finally {
                isSendingReminder = false
            }
        }
    }

    fun clearErrors() {
        membersError = null
        createInvitationError = null
        acceptInvitationError = null
        updatePermissionsError = null
        revokeLinkError = null
        sharedDataError = null
        alertsError = null
        reminderError = null
    }

    fun clearAcceptState() {
        acceptedLinkId = null
        acceptInvitationError = null
    }
}