package com.synapse.app.data.repository

import com.google.gson.JsonParseException
import com.synapse.app.core.error.AppError
import com.synapse.app.core.error.AppErrorHandler
import com.synapse.app.data.AgentPerspective
import com.synapse.app.data.DebateAnswer
import com.synapse.app.data.DebateMode
import com.synapse.app.data.InferenceEngine
import com.synapse.app.data.remote.DebateRequestDto
import com.synapse.app.data.remote.SaveDebateRequestDto
import com.synapse.app.data.remote.DebateService
import kotlinx.coroutines.CancellationException

interface DebateRepository {
    suspend fun runDebate(
        question: String,
        engine: InferenceEngine,
        debateMode: DebateMode,
        recipient: String? = null
    ): Result<DebateAnswer>

    suspend fun saveDebate(
        question: String,
        answer: DebateAnswer,
        userEmail: String?
    ): Result<Long>
}

class DefaultDebateRepository(
    private val service: DebateService
) : DebateRepository {
    override suspend fun runDebate(
        question: String,
        engine: InferenceEngine,
        debateMode: DebateMode,
        recipient: String?
    ): Result<DebateAnswer> = try {
        val response = service.runDebate(DebateRequestDto(question, engine, debateMode, recipient))
        if (response.status != "success") {
            throw JsonParseException("The server did not confirm that the debate completed.")
        }
        Result.success(response.toDomain(question, engine.apiValue, debateMode.apiValue))
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Result.failure(DebateRepositoryException(AppErrorHandler.from(error)))
    }

    override suspend fun saveDebate(
        question: String,
        answer: DebateAnswer,
        userEmail: String?
    ): Result<Long> = try {
        val response = service.saveDebate(
            SaveDebateRequestDto(
                question = question,
                mode = answer.engineMode,
                r1 = answer.openingArguments,
                r2 = answer.rebuttals,
                scores = answer.scores.orEmpty(),
                synthesis = answer.synthesis,
                userEmail = userEmail,
                historyId = answer.historyId,
                debateMode = answer.debateMode,
                winner = answer.winner
            )
        )
        if (response.status != "success" || response.id == null) {
            throw JsonParseException("The server did not confirm that the debate was saved.")
        }
        Result.success(response.id)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Result.failure(DebateRepositoryException(AppErrorHandler.from(error)))
    }
}

class DebateRepositoryException(
    val appError: AppError
) : Exception(appError.userMessage)

private fun com.synapse.app.data.remote.DebateResponseDto.toDomain(
    question: String,
    requestedEngine: String,
    requestedDebateMode: String
): DebateAnswer {
    val synthesis = evaluation?.synthesis?.trim()
        ?: throw JsonParseException("The response did not contain a synthesis.")
    if (synthesis.isBlank()) {
        throw JsonParseException("The response contained an empty synthesis.")
    }
    val arguments = openingArguments
        ?: throw JsonParseException("The response did not contain opening arguments.")
    val rebuttalResponses = rebuttals
        ?: throw JsonParseException("The response did not contain rebuttals.")
    val perspectives = listOf(
        Triple("Agent Alpha", "alpha", "alpha"),
        Triple("Agent Beta", "beta", "beta"),
        Triple("Agent Gamma", "gamma", "gamma")
    ).map { (name, argumentKey, rebuttalKey) ->
        AgentPerspective(
            name = name,
            argument = arguments[argumentKey]
                ?: throw JsonParseException("The response did not contain the $argumentKey opening argument."),
            rebuttal = rebuttalResponses[rebuttalKey]
                ?: throw JsonParseException("The response did not contain the $rebuttalKey rebuttal.")
        )
    }
    return DebateAnswer(
        synthesis = synthesis,
        perspectives = perspectives,
        scores = evaluation?.scores,
        winner = evaluation?.winner?.takeIf(String::isNotBlank),
        originalQuestion = question,
        engineMode = mode?.takeIf(String::isNotBlank) ?: requestedEngine,
        debateMode = this.debateMode?.takeIf(String::isNotBlank) ?: requestedDebateMode,
        openingArguments = arguments,
        rebuttals = rebuttalResponses,
        historyId = historyId,
        emailNotificationStatus = emailNotificationStatus
    )
}
