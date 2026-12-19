package com.synapse.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.synapse.app.data.AgentPerspective
import com.synapse.app.data.AppColorTheme
import com.synapse.app.data.AppFontChoice
import com.synapse.app.core.error.AppError
import com.synapse.app.data.DebateAnswer
import com.synapse.app.data.DebateMode
import com.synapse.app.data.InferenceEngine
import com.synapse.app.data.repository.DebateRepository
import com.synapse.app.data.repository.AccountRepository
import com.synapse.app.data.repository.AnalyticsSummary
import com.synapse.app.data.repository.BackendModelEngine
import com.synapse.app.data.repository.DebateHistoryEntry
import com.synapse.app.data.repository.NotificationCenter
import com.synapse.app.data.repository.NotificationPreferences
import com.synapse.app.data.repository.UserSession
import com.synapse.app.data.repository.WorkspaceRepository
import com.synapse.app.ui.theme.SynapseTheme
import com.synapse.app.viewmodel.ConversationMessage
import com.synapse.app.viewmodel.MessageRole
import com.synapse.app.viewmodel.SynapseUiState
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import com.synapse.app.viewmodel.SynapseViewModel
import com.synapse.app.data.repository.InMemoryAppSettingsStore

@RunWith(AndroidJUnit4::class)
class SynapseScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun navigationStartsAtHomeAndOpensChatAfterSubmission() {
        val viewModel = SynapseViewModel(
            object : DebateRepository {
                override suspend fun runDebate(
                    question: String,
                    engine: InferenceEngine,
                    debateMode: DebateMode,
                    recipient: String?
                ) = Result.success(
                    DebateAnswer(
                        synthesis = "A considered synthesis for the test.",
                        perspectives = emptyList(),
                        scores = null,
                        winner = null,
                        originalQuestion = question,
                        engineMode = engine.apiValue,
                        debateMode = debateMode.apiValue,
                        openingArguments = emptyMap(),
                        rebuttals = emptyMap()
                    )
                )

                override suspend fun saveDebate(
                    question: String,
                    answer: DebateAnswer,
                    userEmail: String?
                ) = Result.success(1L)
            },
            FakeAccountRepository(),
            InMemoryAppSettingsStore(),
            FakeWorkspaceRepository()
        )
        composeRule.setContent {
            SynapseTheme {
                SynapseApp(viewModel)
            }
        }

        composeRule.onNodeWithText("Start debate").assertIsDisplayed()
        composeRule.onNodeWithTag("question-input").performScrollTo()
        composeRule.onNodeWithText("Will AI create more jobs than it replaces?").performScrollTo().performClick()
        composeRule.onNodeWithText("Start debate").performScrollTo().performClick()
        composeRule.onNodeWithText("A considered answer").assertIsDisplayed()
    }

    @Test
    fun homeSupportsPromptSuggestionsAndRealModeSelections() {
        var state by mutableStateOf(SynapseUiState())

        composeRule.setContent {
            SynapseTheme {
                HomeScreen(
                    state = state,
                    onDraftChange = { state = state.copy(draft = it) },
                    onEngineSelected = { state = state.copy(engine = it) },
                    onModeSelected = { state = state.copy(debateMode = it) },
                    onAccountClick = {},
                    onStartDebate = {}
                )
            }
        }

        composeRule.onNodeWithText("SYNAPSE").assertIsDisplayed()
        composeRule.onNodeWithTag("mode-deep").performClick()
        composeRule.onNodeWithTag("mode-deep").assertIsSelected()
        composeRule.onNodeWithTag("engine-groq").assertIsSelected()
        assertEquals(0, composeRule.onAllNodesWithTag("engine-ollama").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Will AI create more jobs than it replaces?").performScrollTo().performClick()
        composeRule.onNodeWithTag("question-input")
            .assertTextContains("Will AI create more jobs than it replaces?")
    }

    @Test
    fun featureHubDoesNotOfferCrossEngineComparisonOnCloudOnlyAndroid() {
        var destination = ""
        composeRule.setContent {
            SynapseTheme {
                FeatureHubScreen(onBack = {}, onNavigate = { destination = it })
            }
        }

        assertEquals(0, composeRule.onAllNodesWithText("Model Comparison").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Model Hub").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals("models", destination) }
    }

    @Test
    fun settingsCanSelectAndPreviewColorThemesAndFonts() {
        var selectedTheme by mutableStateOf(AppColorTheme.FOREST)
        var selectedFont by mutableStateOf(AppFontChoice.SYSTEM)

        composeRule.setContent {
            SynapseTheme(theme = selectedTheme, fontChoice = selectedFont) {
                SettingsScreen(
                    colorTheme = selectedTheme,
                    fontChoice = selectedFont,
                    onBack = {},
                    onColorThemeChange = { selectedTheme = it },
                    onFontChoiceChange = { selectedFont = it },
                    onNotifications = {}
                )
            }
        }

        composeRule.onNodeWithTag("theme-option-OCEAN").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(AppColorTheme.OCEAN, selectedTheme) }

        composeRule.onNodeWithTag("font-option-SERIF").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(AppFontChoice.SERIF, selectedFont) }
    }

    @Test
    fun chatShowsConversationLoadingErrorCopyAndFollowUpActions() {
        var state by mutableStateOf(
            SynapseUiState(
                messages = listOf(
                    ConversationMessage(MessageRole.USER, "Should cities make public transport free?"),
                    ConversationMessage(
                        MessageRole.ASSISTANT,
                        "A well-designed fare-free transit policy can improve access when paired with reliable service and sustainable funding.",
                        listOf(
                            AgentPerspective("Agent Alpha", "Transit expands access.", "Funding still matters."),
                            AgentPerspective("Agent Beta", "Fares affect ridership.", "Service quality remains essential."),
                            AgentPerspective("Agent Gamma", "Access matters.", "Service still matters.")
                        ),
                        originalQuestion = "Should cities make public transport free?",
                        scores = mapOf(
                            "A" to mapOf("factual" to 8.0, "clarity" to 7.5, "depth" to 9.0, "originality" to 6.0),
                            "B" to mapOf("factual" to 9.0, "clarity" to 8.0, "depth" to 8.5, "originality" to 7.0),
                            "C" to mapOf("factual" to 7.0, "clarity" to 9.0, "depth" to 8.0, "originality" to 8.0)
                        ),
                        winner = "B"
                    )
                ),
                isLoading = true,
                followUps = listOf("What is the strongest evidence for this?")
            )
        )
        var retryTapped = false

        composeRule.setContent {
            SynapseTheme {
                ChatScreen(
                    state = state,
                    onBack = {},
                    onDraftChange = { state = state.copy(draft = it) },
                    onSend = {},
                    onRetry = { retryTapped = true },
                    onSave = {}
                )
            }
        }

        composeRule.onNodeWithText("Should cities make public transport free?").assertIsDisplayed()
        composeRule.onNodeWithText("The debate is underway").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("JUDGE").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Judge selection · B").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Factuality").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("7.5").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ROUND 1 · OPENING").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ROUND 2 · REBUTTAL").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Agent Alpha").performScrollTo().performClick()
        composeRule.onNodeWithText("Agent Alpha").performClick()
        composeRule.onNodeWithText("ROUND 1 · OPENING").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Copy synthesis").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("What is the strongest evidence for this?").performScrollTo().performClick()
        composeRule.onNodeWithTag("chat-input").assertTextContains("What is the strongest evidence for this?")

        composeRule.runOnIdle {
            state = state.copy(isLoading = false, error = AppError.NetworkUnavailable)
        }
        composeRule.onNodeWithText("Debate couldn’t finish").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Try again").performScrollTo().performClick()
        composeRule.runOnIdle { assertTrue(retryTapped) }
    }

    private class FakeAccountRepository : AccountRepository {
        override suspend fun requestOtp(email: String) = Result.success("Verification code sent.")
        override suspend fun verifyOtp(email: String, code: String, fullName: String) =
            Result.success(UserSession(fullName, email))
        override suspend fun register(fullName: String, email: String, password: String) =
            Result.success(UserSession(fullName, email))
        override suspend fun login(email: String, password: String) =
            Result.success(UserSession("User", email))
        override suspend fun profile() = Result.success(UserSession("User", "user@example.com"))
        override suspend fun updateProfile(fullName: String) =
            Result.success(UserSession(fullName, "user@example.com"))
        override suspend fun logout() = Result.success(com.synapse.app.data.repository.LogoutOutcome(true))
        override fun currentSession(): UserSession? = null
        override fun saveSession(session: UserSession) = Unit
        override fun clearSession() = Unit
    }

    private class FakeWorkspaceRepository : WorkspaceRepository {
        override suspend fun history(): Result<List<DebateHistoryEntry>> = Result.success(emptyList())
        override suspend fun savedDebates(): Result<List<DebateHistoryEntry>> = Result.success(emptyList())
        override suspend fun unsaveDebate(id: Long): Result<Unit> = Result.success(Unit)
        override suspend fun models(): Result<List<BackendModelEngine>> = Result.success(emptyList())
        override suspend fun analytics(): Result<AnalyticsSummary> =
            Result.success(AnalyticsSummary(0, 0, emptyMap()))
        override suspend fun notifications(): Result<NotificationCenter> =
            Result.success(NotificationCenter(emptyList(), 0))
        override suspend fun markNotificationRead(id: Long): Result<Unit> = Result.success(Unit)
        override suspend fun notificationPreferences(): Result<NotificationPreferences> =
            Result.success(NotificationPreferences(false, null))
        override suspend fun updateNotificationPreferences(
            enabled: Boolean,
            email: String?
        ): Result<NotificationPreferences> = Result.success(NotificationPreferences(enabled, email))
    }
}
