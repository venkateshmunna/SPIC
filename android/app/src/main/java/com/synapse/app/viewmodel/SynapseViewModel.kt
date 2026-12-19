package com.synapse.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synapse.app.core.error.AppError
import com.synapse.app.core.error.AppErrorHandler
import com.synapse.app.data.AgentPerspective
import com.synapse.app.data.AppColorTheme
import com.synapse.app.data.AppFontChoice
import com.synapse.app.data.DebateAnswer
import com.synapse.app.data.DebateMode
import com.synapse.app.data.InferenceEngine
import com.synapse.app.data.repository.AccountRepository
import com.synapse.app.data.repository.AccountRepositoryException
import com.synapse.app.data.repository.AnalyticsSummary
import com.synapse.app.data.repository.AppNotification
import com.synapse.app.data.repository.BackendModelEngine
import com.synapse.app.data.repository.AppSettingsStore
import com.synapse.app.data.repository.DebateHistoryEntry
import com.synapse.app.data.repository.NotificationCenter
import com.synapse.app.data.repository.NotificationPreferences
import com.synapse.app.data.repository.WorkspaceRepository
import com.synapse.app.data.repository.WorkspaceRepositoryException
import com.synapse.app.data.repository.UserSession
import com.synapse.app.data.repository.DebateRepository
import com.synapse.app.data.repository.DebateRepositoryException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface SynapseEvent {
    data object NavigateToChat : SynapseEvent
    data object NavigateToAccount : SynapseEvent
    data object AccountAuthenticated : SynapseEvent
}

enum class AccountForm {
    OTP,
    VERIFY_OTP,
    REGISTER,
    LOGIN
}

enum class MessageRole {
    USER,
    ASSISTANT
}

data class ConversationMessage(
    val role: MessageRole,
    val text: String,
    val perspectives: List<AgentPerspective> = emptyList(),
    val originalQuestion: String? = null,
    val scores: Map<String, Map<String, Double>>? = null,
    val winner: String? = null,
    val debateAnswer: DebateAnswer? = null,
    val savedDebateId: Long? = null,
    val isSaving: Boolean = false,
    val id: String = UUID.randomUUID().toString()
)

data class DebateContext(
    val motion: String,
    val synthesis: String
)

data class SynapseUiState(
    val draft: String = "",
    val engine: InferenceEngine = InferenceEngine.CLOUD,
    val debateMode: DebateMode = DebateMode.STANDARD,
    val messages: List<ConversationMessage> = emptyList(),
    val isLoading: Boolean = false,
    val error: AppError? = null,
    val retryQuestion: String? = null,
    val followUpContext: DebateContext? = null,
    val followUps: List<String> = emptyList(),
    val accountForm: AccountForm = AccountForm.OTP,
    val accountName: String = "",
    val accountEmail: String = "",
    val accountPassword: String = "",
    val accountOtp: String = "",
    val accountLoading: Boolean = false,
    val accountMessage: String? = null,
    val session: UserSession? = null,
    val colorTheme: AppColorTheme = AppColorTheme.FOREST,
    val fontChoice: AppFontChoice = AppFontChoice.SYSTEM,
    val notificationEmail: String = "",
    val emailNotificationsEnabled: Boolean = false,
    val historyEntries: List<DebateHistoryEntry> = emptyList(),
    val savedDebateEntries: List<DebateHistoryEntry> = emptyList(),
    val backendModels: List<BackendModelEngine> = emptyList(),
    val analytics: AnalyticsSummary? = null,
    val notificationCenter: NotificationCenter? = null,
    val notificationPreferences: NotificationPreferences? = null,
    val workspaceLoading: Boolean = false,
    val workspaceLoadingSection: String? = null,
    val workspaceError: AppError? = null,
    val notificationSaveMessage: String? = null
)

class SynapseViewModel(
    private val debateRepository: DebateRepository,
    private val accountRepository: AccountRepository,
    private val settingsStore: AppSettingsStore,
    private val workspaceRepository: WorkspaceRepository
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        loadInitialState()
    )
    val state: StateFlow<SynapseUiState> = mutableState.asStateFlow()
    private val eventChannel = Channel<SynapseEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    fun updateDraft(value: String) {
        mutableState.update { it.copy(draft = value) }
    }

    fun selectEngine(engine: InferenceEngine) {
        mutableState.update { it.copy(engine = engine) }
    }

    fun selectDebateMode(mode: DebateMode) {
        mutableState.update { it.copy(debateMode = mode) }
    }

    fun loadProfile() {
        if (mutableState.value.session == null || mutableState.value.accountLoading) return
        runAccountRequest {
            accountRepository.profile().map { profile ->
                mutableState.update { it.copy(session = profile) }
            }
        }
    }

    fun updateProfile(fullName: String) {
        val name = fullName.trim()
        if (name.isBlank() || mutableState.value.accountLoading) return
        runAccountRequest {
            accountRepository.updateProfile(name).map { profile ->
                mutableState.update {
                    it.copy(session = profile, accountMessage = "Profile updated.")
                }
            }
        }
    }

    fun loadHistory() = runWorkspaceRequest("history", workspaceRepository::history) { entries ->
        mutableState.update { it.copy(historyEntries = entries) }
    }

    fun loadSavedDebates() = runWorkspaceRequest("saved", workspaceRepository::savedDebates) { entries ->
        mutableState.update { it.copy(savedDebateEntries = entries) }
    }

    fun unsaveDebate(entry: DebateHistoryEntry) {
        runWorkspaceRequest("saved", { workspaceRepository.unsaveDebate(entry.id) }) {
            mutableState.update { current ->
                current.copy(
                    savedDebateEntries = current.savedDebateEntries.filterNot { it.id == entry.id },
                    historyEntries = current.historyEntries.map {
                        if (it.id == entry.id) it.copy(isSaved = false) else it
                    }
                )
            }
        }
    }

    fun loadModels() = runWorkspaceRequest("models", workspaceRepository::models) { models ->
        mutableState.update { it.copy(backendModels = models) }
    }

    fun loadAnalytics() = runWorkspaceRequest("analytics", workspaceRepository::analytics) { summary ->
        mutableState.update { it.copy(analytics = summary) }
    }

    fun loadNotifications() {
        if (mutableState.value.workspaceLoading) return
        mutableState.update {
            it.copy(
                workspaceLoading = true,
                workspaceLoadingSection = "notifications",
                workspaceError = null,
                notificationSaveMessage = null
            )
        }
        viewModelScope.launch {
            val notificationResult = workspaceRepository.notifications()
            val preferenceResult = workspaceRepository.notificationPreferences()
            if (notificationResult.isSuccess && preferenceResult.isSuccess) {
                val center = notificationResult.getOrThrow()
                val preferences = preferenceResult.getOrThrow()
                mutableState.update {
                    it.copy(
                        notificationCenter = center,
                        notificationPreferences = preferences,
                        notificationEmail = preferences.email.orEmpty(),
                        emailNotificationsEnabled = preferences.emailEnabled,
                        workspaceLoading = false,
                        workspaceLoadingSection = null
                    )
                }
            } else {
                val error = notificationResult.exceptionOrNull() ?: preferenceResult.exceptionOrNull()
                mutableState.update {
                    it.copy(
                        workspaceLoading = false,
                        workspaceLoadingSection = null,
                        workspaceError = (error as? WorkspaceRepositoryException)?.appError
                            ?: AppErrorHandler.from(error ?: IllegalStateException("Could not load notifications."))
                    )
                }
            }
        }
    }

    fun saveNotificationPreferences() {
        val current = mutableState.value
        if (current.workspaceLoading) return
        if (current.emailNotificationsEnabled && !EMAIL_PATTERN.matches(current.notificationEmail.trim())) {
            mutableState.update {
                it.copy(workspaceError = AppError.Unexpected("Enter a valid email address before enabling notifications."))
            }
            return
        }
        runWorkspaceRequest("notification-preferences", {
            workspaceRepository.updateNotificationPreferences(
                current.emailNotificationsEnabled,
                current.notificationEmail.trim().takeIf(String::isNotBlank)
            )
        }) { preferences ->
            mutableState.update {
                it.copy(
                    notificationPreferences = preferences,
                    notificationEmail = preferences.email.orEmpty(),
                    emailNotificationsEnabled = preferences.emailEnabled,
                    notificationSaveMessage = "Notification preferences saved."
                )
            }
        }
    }

    fun markNotificationRead(notification: AppNotification) {
        if (notification.isRead) return
        runWorkspaceRequest("notifications", { workspaceRepository.markNotificationRead(notification.id) }) {
            mutableState.update { current ->
                val center = current.notificationCenter ?: return@update current
                current.copy(
                    notificationCenter = center.copy(
                        unreadCount = (center.unreadCount - 1).coerceAtLeast(0),
                        items = center.items.map {
                            if (it.id == notification.id) it.copy(isRead = true) else it
                        }
                    )
                )
            }
        }
    }

    fun setColorTheme(theme: AppColorTheme) {
        try {
            settingsStore.setColorTheme(theme)
            mutableState.update { it.copy(colorTheme = theme, error = null) }
        } catch (error: Exception) {
            mutableState.update {
                it.copy(error = AppError.Unexpected(error.message ?: "Could not save this setting."))
            }
        }
    }

    fun setFontChoice(fontChoice: AppFontChoice) {
        try {
            settingsStore.setFontChoice(fontChoice)
            mutableState.update { it.copy(fontChoice = fontChoice, error = null) }
        } catch (error: Exception) {
            mutableState.update {
                it.copy(error = AppError.Unexpected(error.message ?: "Could not save this setting."))
            }
        }
    }

    fun updateNotificationEmail(value: String) {
        val isValid = EMAIL_PATTERN.matches(value.trim())
        mutableState.update {
            it.copy(
                notificationEmail = value,
                emailNotificationsEnabled = it.emailNotificationsEnabled && isValid
            )
        }
    }

    fun setEmailNotificationsEnabled(enabled: Boolean) {
        val hasValidRecipient = EMAIL_PATTERN.matches(mutableState.value.notificationEmail.trim())
        mutableState.update { it.copy(emailNotificationsEnabled = enabled && hasValidRecipient) }
    }

    fun clearError() {
        mutableState.update { it.copy(error = null) }
    }

    fun openAccount() {
        mutableState.update {
            it.copy(
                accountForm = if (it.session == null) AccountForm.OTP else it.accountForm,
                error = null
            )
        }
        eventChannel.trySend(SynapseEvent.NavigateToAccount)
    }

    fun updateAccountName(value: String) = mutableState.update { it.copy(accountName = value) }
    fun updateAccountEmail(value: String) = mutableState.update { it.copy(accountEmail = value) }
    fun updateAccountPassword(value: String) = mutableState.update { it.copy(accountPassword = value) }
    fun updateAccountOtp(value: String) = mutableState.update { it.copy(accountOtp = value) }
    fun setAccountForm(form: AccountForm) =
        mutableState.update {
            it.copy(
                accountForm = form,
                accountPassword = "",
                accountOtp = "",
                accountMessage = null,
                error = null
            )
        }

    fun signOut() {
        if (mutableState.value.accountLoading) return
        mutableState.update { it.copy(accountLoading = true, error = null) }
        viewModelScope.launch {
            val result = try {
                accountRepository.logout()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Result.failure(error)
            }
            result.onSuccess { outcome ->
                mutableState.update {
                    it.copy(
                        session = null,
                        accountForm = AccountForm.OTP,
                        accountName = "",
                        accountEmail = "",
                        accountPassword = "",
                        accountOtp = "",
                        notificationEmail = "",
                        emailNotificationsEnabled = false,
                        accountLoading = false,
                        error = outcome.error,
                        accountMessage = "You are signed out."
                    )
                }
                eventChannel.trySend(SynapseEvent.AccountAuthenticated)
            }.onFailure { error ->
                mutableState.update {
                    it.copy(
                        accountLoading = false,
                        error = (error as? AccountRepositoryException)?.appError ?: AppErrorHandler.from(error)
                    )
                }
            }
        }
    }

    fun requestOtp() {
        val email = mutableState.value.accountEmail.trim()
        if (email.isBlank() || mutableState.value.accountLoading) return
        runAccountRequest {
            accountRepository.requestOtp(email).map { message ->
                mutableState.update {
                    it.copy(
                        accountForm = AccountForm.VERIFY_OTP,
                        accountMessage = message,
                        accountOtp = ""
                    )
                }
            }
        }
    }

    fun verifyOtp() {
        val current = mutableState.value
        if (current.accountEmail.isBlank() || current.accountOtp.isBlank() || current.accountLoading) return
        runAccountRequest {
            accountRepository.verifyOtp(current.accountEmail, current.accountOtp, current.accountName)
                .map(::completeSignIn)
        }
    }

    fun register() {
        val current = mutableState.value
        if (current.accountName.isBlank() || current.accountEmail.isBlank() ||
            current.accountPassword.isBlank() || current.accountLoading
        ) return
        runAccountRequest {
            accountRepository.register(current.accountName, current.accountEmail, current.accountPassword)
                .map(::completeSignIn)
        }
    }

    fun login() {
        val current = mutableState.value
        if (current.accountEmail.isBlank() || current.accountPassword.isBlank() || current.accountLoading) return
        runAccountRequest {
            accountRepository.login(current.accountEmail, current.accountPassword)
                .map(::completeSignIn)
        }
    }

    private fun completeSignIn(session: UserSession) {
        mutableState.update {
            it.copy(
                session = session,
                accountPassword = "",
                accountOtp = "",
                accountMessage = "Signed in as ${session.email}."
            )
        }
        eventChannel.trySend(SynapseEvent.AccountAuthenticated)
    }

    private fun <T> runAccountRequest(request: suspend () -> Result<T>) {
        mutableState.update { it.copy(accountLoading = true, error = null, accountMessage = null) }
        viewModelScope.launch {
            val result = try {
                request()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Result.failure<T>(error)
            }
            result.onSuccess {
                mutableState.update { it.copy(accountLoading = false) }
            }.onFailure { error ->
                mutableState.update {
                    it.copy(
                        accountLoading = false,
                        accountPassword = "",
                        accountOtp = "",
                        error = (error as? AccountRepositoryException)?.appError
                            ?: AppErrorHandler.from(error)
                    )
                }
            }
        }
    }

    private fun <T> runWorkspaceRequest(
        section: String,
        request: suspend () -> Result<T>,
        onSuccess: (T) -> Unit
    ) {
        if (mutableState.value.workspaceLoading) return
        mutableState.update {
            it.copy(
                workspaceLoading = true,
                workspaceLoadingSection = section,
                workspaceError = null,
                notificationSaveMessage = null
            )
        }
        viewModelScope.launch {
            val result = try {
                request()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Result.failure(error)
            }
            result.onSuccess { value ->
                mutableState.update {
                    it.copy(workspaceLoading = false, workspaceLoadingSection = null)
                }
                onSuccess(value)
            }.onFailure { error ->
                mutableState.update {
                    it.copy(
                        workspaceLoading = false,
                        workspaceLoadingSection = null,
                        workspaceError = (error as? WorkspaceRepositoryException)?.appError
                            ?: AppErrorHandler.from(error)
                    )
                }
            }
        }
    }

    fun startDebate() {
        val displayedQuestion = mutableState.value.draft.trim()
        val current = mutableState.value
        if (displayedQuestion.isNotEmpty() && !current.isLoading) {
            val requestQuestion = current.followUpContext?.let { context ->
                "Previous motion: ${context.motion}\n" +
                    "Previous synthesis: ${context.synthesis}\n\n" +
                    "Follow-up question: $displayedQuestion"
            } ?: displayedQuestion
            mutableState.update {
                it.copy(
                    draft = "",
                    messages = it.messages + ConversationMessage(MessageRole.USER, displayedQuestion),
                    error = null,
                    retryQuestion = requestQuestion
                )
            }
            eventChannel.trySend(SynapseEvent.NavigateToChat)
            requestAnswer(requestQuestion, displayedQuestion)
        }
    }

    fun retryDebate() {
        val current = mutableState.value
        val question = current.retryQuestion ?: return
        if (!current.isLoading) {
            requestAnswer(question, current.messages.lastOrNull { it.role == MessageRole.USER }?.text ?: question)
        }
    }

    private fun requestAnswer(question: String, displayedQuestion: String) {
        val requestState = mutableState.value
        mutableState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val result = try {
                debateRepository.runDebate(
                    question,
                    requestState.engine,
                    requestState.debateMode,
                    requestState.notificationEmail
                        .trim()
                        .takeIf { requestState.emailNotificationsEnabled && it.isNotBlank() }
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Result.failure(error)
            }
            result.onSuccess { answer ->
                mutableState.update {
                    it.copy(
                        messages = it.messages + ConversationMessage(
                            role = MessageRole.ASSISTANT,
                            text = answer.synthesis,
                            perspectives = answer.perspectives,
                            originalQuestion = displayedQuestion,
                            scores = answer.scores,
                            winner = answer.winner,
                            debateAnswer = answer
                        ),
                        isLoading = false,
                        error = null,
                        retryQuestion = null,
                        followUpContext = DebateContext(displayedQuestion, answer.synthesis),
                        followUps = listOf(
                            "What is the strongest evidence for this?",
                            "Which assumptions could change this conclusion?",
                            "What is the best counterargument?"
                        )
                    )
                }
            }.onFailure { error ->
                mutableState.update {
                    it.copy(
                        isLoading = false,
                        error = (error as? DebateRepositoryException)?.appError ?: AppErrorHandler.from(error)
                    )
                }
            }
        }
    }

    fun saveDebate(message: ConversationMessage) {
        val answer = message.debateAnswer ?: return
        val session = mutableState.value.session
        if (session == null) {
            mutableState.update {
                it.copy(error = AppError.Unexpected("Sign in to save debates to your account."))
            }
            return
        }
        if (message.savedDebateId != null || message.isSaving) return

        updateMessage(message) { it.copy(isSaving = true) }
        viewModelScope.launch {
            val result = try {
                debateRepository.saveDebate(answer.originalQuestion, answer, session.email)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Result.failure(error)
            }
            result.onSuccess { id ->
                updateMessage(message) { it.copy(isSaving = false, savedDebateId = id) }
                loadSavedDebates()
            }.onFailure { error ->
                updateMessage(message) { it.copy(isSaving = false) }
                mutableState.update {
                    it.copy(error = (error as? DebateRepositoryException)?.appError ?: AppErrorHandler.from(error))
                }
            }
        }
    }

    private fun updateMessage(
        target: ConversationMessage,
        transform: (ConversationMessage) -> ConversationMessage
    ) {
        mutableState.update { current ->
            val index = current.messages.indexOfFirst { it.id == target.id }
            if (index < 0) current else current.copy(
                messages = current.messages.toMutableList().also { messages ->
                    messages[index] = transform(messages[index])
                }
            )
        }
    }

    private fun loadInitialState(): SynapseUiState {
        val (session, error) = try {
            accountRepository.currentSession() to null
        } catch (_: Exception) {
            null to AppError.Unexpected("Could not read the encrypted account profile. Please sign in again.")
        }
        return SynapseUiState(
            session = session,
            colorTheme = settingsStore.colorTheme(),
            fontChoice = settingsStore.fontChoice(),
            error = error
        )
    }

    private companion object {
        val EMAIL_PATTERN = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
