package com.synapse.app.data.repository

import com.google.gson.JsonParseException
import com.synapse.app.core.error.AppError
import com.synapse.app.core.error.AppErrorHandler
import com.synapse.app.data.AgentPerspective
import com.synapse.app.data.DebateAnswer
import com.synapse.app.data.remote.DebateHistoryDto
import com.synapse.app.data.remote.NotificationPreferencesDto
import com.synapse.app.data.remote.WorkspaceService
import kotlinx.coroutines.CancellationException

data class DebateHistoryEntry(
    val id: Long,
    val answer: DebateAnswer,
    val isSaved: Boolean,
    val createdAt: String
)

data class AnalyticsSummary(
    val totalDebates: Int,
    val savedDebates: Int,
    val debatesByEngine: Map<String, Int>
)

data class BackendModelEngine(
    val mode: String,
    val provider: String,
    val models: Map<String, String>
)

data class AppNotification(
    val id: Long,
    val debateId: Long?,
    val title: String,
    val body: String,
    val emailStatus: String,
    val isRead: Boolean,
    val createdAt: String
)

data class NotificationPreferences(
    val emailEnabled: Boolean,
    val email: String?
)

data class NotificationCenter(
    val items: List<AppNotification>,
    val unreadCount: Int
)

interface WorkspaceRepository {
    suspend fun history(): Result<List<DebateHistoryEntry>>
    suspend fun savedDebates(): Result<List<DebateHistoryEntry>>
    suspend fun unsaveDebate(id: Long): Result<Unit>
    suspend fun models(): Result<List<BackendModelEngine>>
    suspend fun analytics(): Result<AnalyticsSummary>
    suspend fun notifications(): Result<NotificationCenter>
    suspend fun markNotificationRead(id: Long): Result<Unit>
    suspend fun notificationPreferences(): Result<NotificationPreferences>
    suspend fun updateNotificationPreferences(
        enabled: Boolean,
        email: String?
    ): Result<NotificationPreferences>
}

class DefaultWorkspaceRepository(
    private val service: WorkspaceService
) : WorkspaceRepository {
    override suspend fun history(): Result<List<DebateHistoryEntry>> = call {
        service.getHistory().items.required("history records").map { it.toDomain() }
    }

    override suspend fun savedDebates(): Result<List<DebateHistoryEntry>> = call {
        service.getSavedDebates().items.required("saved debates").map { it.toDomain() }
    }

    override suspend fun unsaveDebate(id: Long): Result<Unit> = call {
        service.removeSavedDebate(id).requireSuccess()
    }

    override suspend fun models(): Result<List<BackendModelEngine>> = call {
        service.getModels().engines.required("model engines").map { engine ->
            BackendModelEngine(
                mode = engine.mode?.takeIf(String::isNotBlank)
                    ?: throw JsonParseException("The model response did not contain an engine mode."),
                provider = engine.provider?.takeIf(String::isNotBlank)
                    ?: throw JsonParseException("The model response did not contain a provider."),
                models = engine.models.required("model assignments").associate { model ->
                    val agent = model.agent?.takeIf(String::isNotBlank)
                        ?: throw JsonParseException("A model assignment did not contain an agent.")
                    val name = model.model?.takeIf(String::isNotBlank)
                        ?: throw JsonParseException("A model assignment did not contain a model name.")
                    agent to name
                }
            )
        }
    }

    override suspend fun analytics(): Result<AnalyticsSummary> = call {
        val response = service.getAnalytics()
        AnalyticsSummary(
            totalDebates = response.totalDebates
                ?: throw JsonParseException("The analytics response omitted the debate count."),
            savedDebates = response.savedDebates
                ?: throw JsonParseException("The analytics response omitted the saved count."),
            debatesByEngine = response.byEngine
                ?: throw JsonParseException("The analytics response omitted engine totals.")
        )
    }

    override suspend fun notifications(): Result<NotificationCenter> = call {
        val response = service.getNotifications()
        NotificationCenter(
            items = response.items.required("notifications").map { item ->
                AppNotification(
                    id = item.id ?: throw JsonParseException("A notification did not contain an ID."),
                    debateId = item.debateId,
                    title = item.title?.takeIf(String::isNotBlank)
                        ?: throw JsonParseException("A notification did not contain a title."),
                    body = item.body ?: throw JsonParseException("A notification did not contain a body."),
                    emailStatus = item.emailStatus?.takeIf(String::isNotBlank)
                        ?: throw JsonParseException("A notification did not contain an email status."),
                    isRead = item.isRead ?: throw JsonParseException("A notification did not contain its read state."),
                    createdAt = item.createdAt?.takeIf(String::isNotBlank)
                        ?: throw JsonParseException("A notification did not contain a timestamp.")
                )
            },
            unreadCount = response.unreadCount
                ?: throw JsonParseException("The notifications response omitted the unread count.")
        )
    }

    override suspend fun markNotificationRead(id: Long): Result<Unit> = call {
        service.markNotificationRead(id).requireSuccess()
    }

    override suspend fun notificationPreferences(): Result<NotificationPreferences> = call {
        service.getNotificationPreferences().toDomain()
    }

    override suspend fun updateNotificationPreferences(
        enabled: Boolean,
        email: String?
    ): Result<NotificationPreferences> = call {
        service.updateNotificationPreferences(
            NotificationPreferencesDto(enabled, email?.trim()?.takeIf(String::isNotBlank))
        ).toDomain()
    }

    private suspend fun <T> call(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Result.failure(WorkspaceRepositoryException(AppErrorHandler.from(error)))
    }
}

class WorkspaceRepositoryException(val appError: AppError) : Exception(appError.userMessage)

private fun DebateHistoryDto.toDomain(): DebateHistoryEntry {
    val question = question?.takeIf(String::isNotBlank)
        ?: throw JsonParseException("A history record did not contain a question.")
    val engine = mode?.takeIf(String::isNotBlank)
        ?: throw JsonParseException("A history record did not contain an engine.")
    val modeName = debateMode?.takeIf(String::isNotBlank)
        ?: throw JsonParseException("A history record did not contain a debate mode.")
    val opening = round1 ?: throw JsonParseException("A history record did not contain opening arguments.")
    val replies = round2 ?: throw JsonParseException("A history record did not contain rebuttals.")
    val synthesis = synthesis?.takeIf(String::isNotBlank)
        ?: throw JsonParseException("A history record did not contain a synthesis.")
    val perspectives = listOf(
        Triple("Agent Alpha", "alpha", "alpha"),
        Triple("Agent Beta", "beta", "beta"),
        Triple("Agent Gamma", "gamma", "gamma")
    ).map { (agent, argumentKey, rebuttalKey) ->
        AgentPerspective(
            agent,
            opening[argumentKey] ?: throw JsonParseException("A history record omitted an opening argument."),
            replies[rebuttalKey] ?: throw JsonParseException("A history record omitted a rebuttal.")
        )
    }
    return DebateHistoryEntry(
        id = id ?: throw JsonParseException("A history record did not contain an ID."),
        answer = DebateAnswer(
            synthesis = synthesis,
            perspectives = perspectives,
            scores = scores,
            winner = winner,
            originalQuestion = question,
            engineMode = engine,
            debateMode = modeName,
            openingArguments = opening,
            rebuttals = replies,
            historyId = id
        ),
        isSaved = isSaved ?: throw JsonParseException("A history record did not contain saved status."),
        createdAt = createdAt?.takeIf(String::isNotBlank)
            ?: throw JsonParseException("A history record did not contain a timestamp.")
    )
}

private fun NotificationPreferencesDto.toDomain() = NotificationPreferences(
    emailEnabled = emailEnabled,
    email = email?.takeIf(String::isNotBlank)
)

private fun <T> List<T>?.required(label: String): List<T> =
    this ?: throw JsonParseException("The response did not contain $label.")

private fun com.synapse.app.data.remote.StatusResponseDto.requireSuccess() {
    if (status != "success") throw JsonParseException("The server did not confirm the requested action.")
}
