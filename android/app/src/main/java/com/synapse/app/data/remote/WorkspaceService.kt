package com.synapse.app.data.remote

import com.google.gson.annotations.SerializedName
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

data class DebateHistoryResponseDto(
    val items: List<DebateHistoryDto>?,
    val total: Int?,
    val limit: Int?,
    val offset: Int?
)

data class DebateHistoryDto(
    val id: Long?,
    val question: String?,
    val mode: String?,
    @SerializedName("debate_mode") val debateMode: String?,
    val round1: Map<String, String>?,
    val round2: Map<String, String>?,
    val scores: Map<String, Map<String, Double>>?,
    val synthesis: String?,
    val winner: String?,
    @SerializedName("is_saved") val isSaved: Boolean?,
    @SerializedName("created_at") val createdAt: String?
)

data class AnalyticsResponseDto(
    @SerializedName("total_debates") val totalDebates: Int?,
    @SerializedName("saved_debates") val savedDebates: Int?,
    @SerializedName("by_engine") val byEngine: Map<String, Int>?
)

data class ModelsResponseDto(val engines: List<ModelEngineDto>?)

data class ModelEngineDto(
    val mode: String?,
    val provider: String?,
    val models: List<ModelAssignmentDto>?
)

data class ModelAssignmentDto(
    val agent: String?,
    val model: String?
)

data class NotificationsResponseDto(
    val items: List<NotificationDto>?,
    @SerializedName("unread_count") val unreadCount: Int?,
    val total: Int?,
    val limit: Int?,
    val offset: Int?
)

data class NotificationDto(
    val id: Long?,
    @SerializedName("debate_id") val debateId: Long?,
    val title: String?,
    val body: String?,
    @SerializedName("email_status") val emailStatus: String?,
    @SerializedName("is_read") val isRead: Boolean?,
    @SerializedName("created_at") val createdAt: String?
)

data class NotificationPreferencesDto(
    @SerializedName("email_enabled") val emailEnabled: Boolean,
    val email: String?
)

interface WorkspaceService {
    @GET("api/debate/history")
    suspend fun getHistory(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0
    ): DebateHistoryResponseDto

    @GET("api/debate/saved")
    suspend fun getSavedDebates(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0
    ): DebateHistoryResponseDto

    @DELETE("api/debate/saved/{debateId}")
    suspend fun removeSavedDebate(@Path("debateId") debateId: Long): StatusResponseDto

    @GET("api/models")
    suspend fun getModels(): ModelsResponseDto

    @GET("api/analytics")
    suspend fun getAnalytics(): AnalyticsResponseDto

    @GET("api/notifications/preferences")
    suspend fun getNotificationPreferences(): NotificationPreferencesDto

    @PUT("api/notifications/preferences")
    suspend fun updateNotificationPreferences(
        @Body preferences: NotificationPreferencesDto
    ): NotificationPreferencesDto

    @GET("api/notifications")
    suspend fun getNotifications(
        @Query("limit") limit: Int = 50,
        @Query("offset") offset: Int = 0
    ): NotificationsResponseDto

    @PATCH("api/notifications/{notificationId}/read")
    suspend fun markNotificationRead(
        @Path("notificationId") notificationId: Long
    ): StatusResponseDto
}

data class StatusResponseDto(val status: String?)
