package com.example.project_lttbd.data.remote.dto.feedback

import com.google.gson.annotations.SerializedName

data class FeedbackRequestDto(
    @SerializedName("type") val type: String,
    @SerializedName("content") val content: String
)

data class FeedbackResponseDto(
    @SerializedName("feedbackId") val feedbackId: String,
    @SerializedName("userUid") val userUid: String,
    @SerializedName("userEmail") val userEmail: String? = null,
    @SerializedName("userName") val userName: String? = null,
    @SerializedName("type") val type: String,
    @SerializedName("content") val content: String,
    @SerializedName("createdAt") val createdAt: String,
    @SerializedName("status") val status: String
)
