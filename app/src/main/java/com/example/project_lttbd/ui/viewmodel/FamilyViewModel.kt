package com.example.project_lttbd.ui.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.project_lttbd.data.remote.FamilyException
import com.example.project_lttbd.data.remote.FamilyRepository
import com.example.project_lttbd.data.remote.dto.ScheduleResponseDto
import com.example.project_lttbd.data.remote.dto.family.CaregiverReminderResponseDto
import com.example.project_lttbd.data.remote.dto.family.FamilyAlertDto
import com.example.project_lttbd.data.remote.dto.family.FamilyMemberResponseDto
import com.example.project_lttbd.data.remote.dto.family.FamilyPermissionsDto
import com.example.project_lttbd.data.remote.dto.family.InvitationResponseDto
import com.example.project_lttbd.data.remote.dto.family.SharedDoseDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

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

    init {
        loadMembers()
    }

    fun loadMembers() {
        if (isLoadingMembers) return

        isLoadingMembers = true
        membersError = null

        viewModelScope.launch {
            try {
                members =
                    repository.listMembers()

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                membersError = error.message

            } catch (error: Exception) {
                membersError =
                    "Không thể tải danh sách người thân. Vui lòng thử lại."

            } finally {
                isLoadingMembers = false
            }
        }
    }

    fun createInvitation(
        onSuccess: ((InvitationResponseDto) -> Unit)? = null
    ) {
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

                loadMembers()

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

                loadMembers()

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

                loadMembers()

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
                    requestVersion ==
                    scheduleRequestVersion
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
        date: String
    ) {
        val targetLinkId =
            linkId.trim()

        val targetDate =
            date.trim()

        val requestVersion =
            ++doseRequestVersion

        activeDoseLinkId = targetLinkId
        activeDoseDate = targetDate

        isLoadingDoses = true
        sharedDataError = null
        sharedDoses = emptyList()

        viewModelScope.launch {
            try {
                val result =
                    repository.getSharedDoses(
                        targetLinkId,
                        targetDate
                    )

                if (
                    requestVersion ==
                    doseRequestVersion &&
                    activeDoseLinkId ==
                    targetLinkId &&
                    activeDoseDate ==
                    targetDate
                ) {
                    sharedDoses = result
                }

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (error: FamilyException) {
                if (
                    requestVersion ==
                    doseRequestVersion
                ) {
                    sharedDataError = error.message
                }

            } catch (error: Exception) {
                if (
                    requestVersion ==
                    doseRequestVersion
                ) {
                    sharedDataError =
                        "Không thể tải trạng thái liều của người thân."
                }

            } finally {
                if (
                    requestVersion ==
                    doseRequestVersion
                ) {
                    isLoadingDoses = false
                }
            }
        }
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