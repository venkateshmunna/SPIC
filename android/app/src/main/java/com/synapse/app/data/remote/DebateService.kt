package com.synapse.app.data.remote

import com.google.gson.annotations.SerializedName
import com.synapse.app.data.DebateMode
import com.synapse.app.data.InferenceEngine
import retrofit2.http.Body
import retrofit2.http.POST

data class DebateRequestDto(
    val question: String,
    val mode: String,
    @SerializedName("debate_mode") val debateMode: String,
    val recipient: String? = null
) {
    constructor(
        question: String,
        engine: InferenceEngine,
        debateMode: DebateMode,
        recipient: String? = null
    ) : this(question, engine.apiValue, debateMode.apiValue, recipient)
}

data class DebateResponseDto(
    val status: String?,
    val mode: String?,
    @SerializedName("debate_mode") val debateMode: String?,
    @SerializedName("round1") val openingArguments: Map<String, String>?,
    @SerializedName("round2") val rebuttals: Map<String, String>?,
    val evaluation: DebateEvaluationDto?,
    @SerializedName("history_id") val historyId: Long?,
    @SerializedName("email_notification_status") val emailNotificationStatus: String?
)

data class DebateEvaluationDto(
    val synthesis: String?,
    val winner: String?,
    val scores: Map<String, Map<String, Double>>?
)

data class SaveDebateRequestDto(
    val question: String,
    val mode: String,
    val r1: Map<String, String>,
    val r2: Map<String, String>,
    val scores: Map<String, Map<String, Double>>,
    val synthesis: String,
    @SerializedName("user_email") val userEmail: String?,
    @SerializedName("history_id") val historyId: Long? = null,
    @SerializedName("debate_mode") val debateMode: String? = null,
    val winner: String? = null
)

data class SaveDebateResponseDto(
    val status: String?,
    val id: Long?
)

interface DebateService {
    @POST("api/debate/run")
    suspend fun runDebate(@Body request: DebateRequestDto): DebateResponseDto

    @POST("api/debate/save")
    suspend fun saveDebate(@Body request: SaveDebateRequestDto): SaveDebateResponseDto
}
