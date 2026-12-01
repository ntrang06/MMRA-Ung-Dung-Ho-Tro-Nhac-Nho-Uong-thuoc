package com.example.project_lttbd.data.remote

import com.example.project_lttbd.data.remote.dto.feedback.FeedbackRequestDto
import com.example.project_lttbd.data.remote.dto.feedback.FeedbackResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

interface FeedbackApi {
    @POST("api/v1/feedback")
    suspend fun submitFeedback(
        @Header("Authorization") authorization: String,
        @Body body: FeedbackRequestDto
    ): Response<FeedbackResponseDto>
}
