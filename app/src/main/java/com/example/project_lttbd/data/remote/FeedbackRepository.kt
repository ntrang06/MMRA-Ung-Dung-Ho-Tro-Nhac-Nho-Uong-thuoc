package com.example.project_lttbd.data.remote

import com.example.project_lttbd.data.remote.dto.feedback.FeedbackRequestDto
import com.example.project_lttbd.data.remote.dto.feedback.FeedbackResponseDto

class FeedbackRepository(
    private val api: FeedbackApi = ScheduleApiClient.feedbackApi
) {
    suspend fun submitFeedback(type: String, content: String): FeedbackResponseDto {
        val authorization = BackendSession.authorizationHeader()
        val response = api.submitFeedback(authorization, FeedbackRequestDto(type, content))
        if (!response.isSuccessful) {
            throw Exception("Không gửi được phản hồi (HTTP ${response.code()})")
        }
        return response.body() ?: throw Exception("Không nhận được dữ liệu phản hồi.")
    }
}
