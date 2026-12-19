package com.synapse.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Scaffold
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.South
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.synapse.app.data.AgentPerspective
import com.synapse.app.data.DebateMode
import com.synapse.app.data.InferenceEngine
import com.synapse.app.viewmodel.ConversationMessage
import com.synapse.app.viewmodel.AccountForm
import com.synapse.app.viewmodel.MessageRole
import com.synapse.app.viewmodel.SynapseEvent
import com.synapse.app.viewmodel.SynapseUiState
import com.synapse.app.viewmodel.SynapseViewModel
import kotlinx.coroutines.flow.collect

internal object SynapseRoute {
    const val HOME = "home"
    const val CHAT = "chat"
    const val ACCOUNT = "account"
    const val HUB = "hub"
    const val EXPLORE = "explore"
    const val MODELS = "models"
    const val HISTORY = "history"
    const val SAVED = "saved"
    const val ANALYTICS = "analytics"
    const val NOTIFICATIONS = "notifications"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
}

@Composable
fun SynapseApp(viewModel: SynapseViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel, navController) {
        viewModel.events.collect { event ->
            when (event) {
                SynapseEvent.NavigateToChat -> navController.navigate(SynapseRoute.CHAT) {
                    launchSingleTop = true
                }
                SynapseEvent.NavigateToAccount -> navController.navigate(SynapseRoute.ACCOUNT) {
                    launchSingleTop = true
                }
                SynapseEvent.AccountAuthenticated -> navController.navigate(SynapseRoute.HOME) {
                    popUpTo(SynapseRoute.HOME) { inclusive = false }
                    launchSingleTop = true
                }
            }
        }
    }

    LaunchedEffect(state.error) {
        state.error?.let { snackbarHostState.showSnackbar(it.userMessage) }
    }

    BackHandler(
        enabled = backStackEntry?.destination?.route != SynapseRoute.HOME
    ) {
        viewModel.clearError()
        navController.popBackStack()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { insets ->
        NavHost(
            navController = navController,
            startDestination = SynapseRoute.HOME,
            modifier = Modifier.padding(insets)
        ) {
            composable(SynapseRoute.HOME) {
                HomeScreen(
                    state = state,
                    onDraftChange = viewModel::updateDraft,
                    onEngineSelected = viewModel::selectEngine,
                    onModeSelected = viewModel::selectDebateMode,
                    onAccountClick = viewModel::openAccount,
                    onStartDebate = viewModel::startDebate,
                    onHubClick = { navController.navigate(SynapseRoute.HUB) }
                )
            }
            composable(SynapseRoute.CHAT) {
                ChatScreen(
                    state = state,
                    onBack = {
                        viewModel.clearError()
                        navController.popBackStack()
                    },
                    onDraftChange = viewModel::updateDraft,
                    onSend = viewModel::startDebate,
                    onRetry = viewModel::retryDebate,
                    onSave = viewModel::saveDebate
                )
            }
            composable(SynapseRoute.ACCOUNT) {
                LaunchedEffect(Unit) { viewModel.loadProfile() }
                AccountScreen(
                    state = state,
                    onBack = {
                        viewModel.clearError()
                        navController.popBackStack()
                    },
                    onNameChange = viewModel::updateAccountName,
                    onEmailChange = viewModel::updateAccountEmail,
                    onPasswordChange = viewModel::updateAccountPassword,
                    onOtpChange = viewModel::updateAccountOtp,
                    onFormSelected = viewModel::setAccountForm,
                    onRequestOtp = viewModel::requestOtp,
                    onVerifyOtp = viewModel::verifyOtp,
                    onRegister = viewModel::register,
                    onLogin = viewModel::login,
                    onUpdateProfile = viewModel::updateProfile,
                    onSignOut = viewModel::signOut
                )
            }
            composable(SynapseRoute.HUB) {
                FeatureHubScreen(
                    onBack = { navController.popBackStack() },
                    onNavigate = { route ->
                        if (route == SynapseRoute.ACCOUNT) viewModel.openAccount()
                        else navController.navigate(route)
                    }
                )
            }
            composable(SynapseRoute.EXPLORE) {
                ExploreScreen(
                    onBack = { navController.popBackStack() },
                    onChoosePrompt = { prompt ->
                        viewModel.updateDraft(prompt)
                        navController.popBackStack(SynapseRoute.HOME, inclusive = false)
                    }
                )
            }
            composable(SynapseRoute.MODELS) {
                LaunchedEffect(Unit) { viewModel.loadModels() }
                ModelHubScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    selectedEngine = state.engine,
                    onSelectEngine = { engine ->
                        viewModel.selectEngine(engine)
                        navController.popBackStack(SynapseRoute.HOME, inclusive = false)
                    }
                )
            }
            composable(SynapseRoute.HISTORY) {
                LaunchedEffect(Unit) { viewModel.loadHistory() }
                HistoryScreen(state, onBack = { navController.popBackStack() }, onRefresh = viewModel::loadHistory)
            }
            composable(SynapseRoute.SAVED) {
                LaunchedEffect(Unit) { viewModel.loadSavedDebates() }
                SavedDebatesScreen(
                    state,
                    onBack = { navController.popBackStack() },
                    onRefresh = viewModel::loadSavedDebates,
                    onUnsave = viewModel::unsaveDebate
                )
            }
            composable(SynapseRoute.ANALYTICS) {
                LaunchedEffect(Unit) { viewModel.loadAnalytics() }
                AnalyticsScreen(state, onBack = { navController.popBackStack() }, onRefresh = viewModel::loadAnalytics)
            }
            composable(SynapseRoute.NOTIFICATIONS) {
                LaunchedEffect(Unit) { viewModel.loadNotifications() }
                NotificationsScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    onEmailChange = viewModel::updateNotificationEmail,
                    onEnabledChange = viewModel::setEmailNotificationsEnabled,
                    onSavePreferences = viewModel::saveNotificationPreferences,
                    onMarkRead = viewModel::markNotificationRead,
                    onRefresh = viewModel::loadNotifications
                )
            }
            composable(SynapseRoute.SETTINGS) {
                SettingsScreen(
                    colorTheme = state.colorTheme,
                    fontChoice = state.fontChoice,
                    onBack = { navController.popBackStack() },
                    onColorThemeChange = viewModel::setColorTheme,
                    onFontChoiceChange = viewModel::setFontChoice,
                    onNotifications = { navController.navigate(SynapseRoute.NOTIFICATIONS) }
                )
            }
            composable(SynapseRoute.ABOUT) {
                AboutScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: SynapseUiState,
    onDraftChange: (String) -> Unit,
    onEngineSelected: (InferenceEngine) -> Unit,
    onModeSelected: (DebateMode) -> Unit,
    onAccountClick: () -> Unit,
    onStartDebate: () -> Unit,
    onHubClick: () -> Unit = {}
) {
    val prompts = EXPLORE_PROMPTS
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.imePadding()
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(insets)
                .padding(horizontal = 22.dp)
                .padding(top = 18.dp, bottom = 28.dp)
        ) {
            BrandHeader(state.session?.fullName, onAccountClick, onHubClick)
            Spacer(Modifier.height(52.dp))
            Text(
                text = greeting(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "A better answer starts\nwith different perspectives.",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 34.sp,
                    lineHeight = 41.sp,
                    letterSpacing = (-1.1).sp
                ),
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Ask a question. Independent models debate it, then bring their strongest ideas together.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 25.sp
            )
            Spacer(Modifier.height(28.dp))

            ComposerCard(
                value = state.draft,
                onValueChange = onDraftChange,
                onSubmit = onStartDebate,
                submitLabel = "Start debate",
                enabled = !state.isLoading
            )

            Spacer(Modifier.height(25.dp))
            SectionHeading("Debate mode", "Choose how much detail to explore")
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                DebateMode.entries.forEach { mode ->
                    ChoiceCard(
                        modifier = Modifier.weight(1f),
                        title = mode.title,
                        subtitle = mode.subtitle,
                        selected = state.debateMode == mode,
                        onClick = { onModeSelected(mode) },
                        testTag = "mode-${mode.apiValue}"
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            SectionHeading("Inference provider", "Android debates use Groq Cloud")
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InferenceEngine.entries.forEach { engine ->
                    EngineCard(
                        modifier = Modifier.weight(1f),
                        engine = engine,
                        selected = state.engine == engine,
                        onClick = { onEngineSelected(engine) }
                    )
                }
            }

            Spacer(Modifier.height(26.dp))
            SectionHeading("Try a question", null)
            Spacer(Modifier.height(11.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                prompts.forEach { prompt ->
                    PromptSuggestion(prompt = prompt, onClick = { onDraftChange(prompt) })
                }
            }

            Spacer(Modifier.height(24.dp))
            SectionHeading("Quick starts", "A starting point, ready to edit")
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickActionChip("Compare viewpoints", Icons.Rounded.Forum) {
                    onDraftChange("Compare the strongest arguments for and against this idea: ")
                }
                QuickActionChip("Explore an idea", Icons.Rounded.Lightbulb) {
                    onDraftChange("Explore the opportunities, risks, and open questions around: ")
                }
            }
            Spacer(Modifier.height(24.dp))
            PrivacyNote(engine = state.engine)
        }
    }
}

@Composable
fun ChatScreen(
    state: SynapseUiState,
    onBack: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onRetry: () -> Unit,
    onSave: (ConversationMessage) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.size, state.isLoading, state.error) {
        val extraItems = (if (state.isLoading) 1 else 0) + (if (state.error != null) 1 else 0)
        val lastIndex = state.messages.size + extraItems - 1
        if (lastIndex >= 0) listState.animateScrollToItem(lastIndex)
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ChatHeader(
                engine = state.engine,
                mode = state.debateMode,
                onBack = onBack
            )
        },
        bottomBar = {
            ChatComposer(
                value = state.draft,
                onValueChange = onDraftChange,
                onSend = onSend,
                enabled = !state.isLoading
            )
        }
    ) { insets ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(insets),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            items(state.messages) { message ->
                if (message.role == MessageRole.USER) {
                    UserMessage(message = message)
                } else {
                    AssistantMessage(
                        message = message,
                        canSave = state.session != null,
                        onSave = { onSave(message) }
                    )
                }
            }
            if (state.messages.lastOrNull()?.role == MessageRole.ASSISTANT && state.followUps.isNotEmpty()) {
                item(key = "follow-ups") {
                    FollowUpPrompts(state.followUps, onDraftChange)
                }
            }
            if (state.isLoading) {
                item(key = "loading") { LoadingMessage() }
            }
            state.error?.let { error ->
                item(key = "error") {
                    ErrorMessage(error = error.userMessage, onRetry = onRetry, retryEnabled = !state.isLoading)
                }
            }
        }
    }
}

@Composable
private fun BrandHeader(userName: String?, onAccountClick: () -> Unit, onHubClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            modifier = Modifier.size(36.dp),
            shape = RoundedCornerShape(11.dp),
            color = MaterialTheme.colorScheme.primary
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("S", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            }
        }
        Text(
            "SYNAPSE",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onHubClick, modifier = Modifier.testTag("feature-hub")) {
            Icon(Icons.Rounded.Menu, contentDescription = "Explore SYNAPSE sections")
        }
        Surface(
            modifier = Modifier.clickable(onClick = onAccountClick),
            color = MaterialTheme.colorScheme.surface,
            shape = CircleShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                Text(userName?.takeIf(String::isNotBlank) ?: "Sign in", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ComposerCard(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    submitLabel: String,
    enabled: Boolean
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .testTag("question-input"),
                placeholder = {
                    Text(
                        "What would you like to think through?",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                textStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                shape = RoundedCornerShape(12.dp),
                minLines = 3,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (value.isNotBlank()) onSubmit() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f),
                    focusedContainerColor = MaterialTheme.colorScheme.background,
                    unfocusedContainerColor = MaterialTheme.colorScheme.background
                )
            )
            Spacer(Modifier.height(13.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Three perspectives · one considered answer",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onSubmit,
                    enabled = enabled && value.isNotBlank(),
                    shape = RoundedCornerShape(11.dp),
                    contentPadding = PaddingValues(horizontal = 15.dp, vertical = 10.dp)
                ) {
                    Text(submitLabel, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String?) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChoiceCard(
    modifier: Modifier,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        modifier = modifier
            .semantics(mergeDescendants = true) { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(Modifier.padding(horizontal = 11.dp, vertical = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(3.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EngineCard(
    modifier: Modifier,
    engine: InferenceEngine,
    selected: Boolean,
    onClick: () -> Unit
) {
    val icon = Icons.Rounded.Public
    Surface(
        modifier = modifier
            .semantics(mergeDescendants = true) { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .testTag("engine-${engine.apiValue}"),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline)
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
            Column {
                Text(engine.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                Text(engine.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PromptSuggestion(prompt: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("suggestion"),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(11.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f))
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                prompt,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(Icons.Rounded.South, contentDescription = "Use this question", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun QuickActionChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun PrivacyNote(engine: InferenceEngine) {
    val description = "Your prompt is sent to the configured backend for Groq Cloud inference."
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(
            Icons.Rounded.Public,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChatHeader(engine: InferenceEngine, mode: DebateMode, onBack: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, shadowElevation = 0.dp) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to home")
                }
                Column(Modifier.weight(1f)) {
                    Text("SYNAPSE", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                    Text("A considered answer", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = CircleShape) {
                    Text(
                        "${engine.title} · ${mode.title}",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
        }
    }
}

@Composable
private fun UserMessage(message: ConversationMessage) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.88f),
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 5.dp),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Text(
                message.text,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                style = MaterialTheme.typography.bodyLarge,
                lineHeight = 25.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun AssistantMessage(message: ConversationMessage, canSave: Boolean, onSave: () -> Unit) {
    val context = LocalContext.current
    val expandedAgents = remember(message.originalQuestion, message.text) {
        mutableStateOf(setOf("alpha", "beta", "gamma"))
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                Text(
                    "S",
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text("SYNAPSE", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
            Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Judge", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(10.dp))
        DebateWorkspace(
            message = message,
            expandedAgents = expandedAgents.value,
            canSave = canSave,
            onAgentExpandedChange = { agent, expanded ->
                expandedAgents.value = if (expanded) {
                    expandedAgents.value + agent
                } else {
                    expandedAgents.value - agent
                }
            },
            onSave = onSave,
            onCopy = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("SYNAPSE response", message.text))
                Toast.makeText(context, "Response copied", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun DebateWorkspace(
    message: ConversationMessage,
    expandedAgents: Set<String>,
    canSave: Boolean,
    onAgentExpandedChange: (String, Boolean) -> Unit,
    onSave: () -> Unit,
    onCopy: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
        message.originalQuestion?.let { question ->
            WorkspaceSection(title = "ORIGINAL QUESTION") {
                SelectableResponseText(question)
            }
        }

        JudgeSynthesisCard(
            synthesis = message.text,
            scores = message.scores,
            winner = message.winner
        )

        if (message.perspectives.any { it.argument.isNotBlank() || it.rebuttal.isNotBlank() }) {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(
                    "AGENT DEBATE",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.sp
                )
                Text(
                    "Compare each opening argument with its rebuttal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth >= 900.dp) 3 else 1
                    val cardWidth = if (columns == 1) maxWidth else (maxWidth - 24.dp) / 3
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        message.perspectives.forEachIndexed { index, perspective ->
                            val agentId = listOf("alpha", "beta", "gamma").getOrNull(index) ?: "agent-$index"
                            AgentDebateCard(
                                perspective = perspective,
                                agentId = agentId,
                                identity = AgentIdentity.forAgent(agentId),
                                expanded = agentId in expandedAgents,
                                onExpandedChange = { onAgentExpandedChange(agentId, it) },
                                modifier = Modifier.width(cardWidth)
                            )
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TextButton(onClick = onCopy, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy synthesis")
            }
            if (message.debateAnswer != null) {
                TextButton(
                    onClick = onSave,
                    enabled = !message.isSaving && message.savedDebateId == null,
                    contentPadding = PaddingValues(horizontal = 0.dp)
                ) {
                    Text(
                        when {
                            message.savedDebateId != null -> "Saved"
                            message.isSaving -> "Saving…"
                            canSave -> "Save debate"
                            else -> "Sign in to save"
                        }
                    )
                }
                Text(
                    if (canSave) "Saved debates are linked to your account."
                    else "Sign in to save this debate to your account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private data class AgentIdentity(
    val label: String,
    val accent: Color,
    val tint: Color
) {
    companion object {
        fun forAgent(agentId: String): AgentIdentity = when (agentId) {
            "alpha" -> AgentIdentity("ALPHA", Color(0xFF657587), Color(0xFFEEF1F4))
            "beta" -> AgentIdentity("BETA", Color(0xFF657861), Color(0xFFEEF2ED))
            else -> AgentIdentity("GAMMA", Color(0xFF85735F), Color(0xFFF3F0EB))
        }
    }
}

@Composable
private fun JudgeSynthesisCard(
    synthesis: String,
    scores: Map<String, Map<String, Double>>?,
    winner: String?
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.36f))
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("JUDGE", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("FINAL SYNTHESIS", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(13.dp))
            SelectableResponseText(synthesis, prominent = true)

            val judgeSelection = winner?.trim()?.takeIf(String::isNotBlank)
            if (judgeSelection != null) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        "Judge selection · $judgeSelection",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            val scoreMetrics = listOf("factual", "clarity", "depth", "originality")
            val hasScores = scores?.values?.any { agentScores -> scoreMetrics.any(agentScores::containsKey) } == true
            if (hasScores) {
                Spacer(Modifier.height(18.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
                Spacer(Modifier.height(13.dp))
                Text(
                    "JUDGE EVALUATION",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.8.sp
                )
                Spacer(Modifier.height(9.dp))
                ScoreComparison(scores = scores.orEmpty(), metricKeys = scoreMetrics)
            }
        }
    }
}

@Composable
private fun ScoreComparison(
    scores: Map<String, Map<String, Double>>,
    metricKeys: List<String>
) {
    val agents = listOf("A" to "Alpha", "B" to "Beta", "C" to "Gamma")
        .filter { (key, _) -> scores[key]?.let { values -> metricKeys.any(values::containsKey) } == true }
    val metricLabels = mapOf(
        "factual" to "Factuality",
        "clarity" to "Clarity",
        "depth" to "Depth",
        "originality" to "Originality"
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("METRIC", modifier = Modifier.weight(1.25f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            agents.forEach { (_, label) ->
                Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        metricKeys.forEach { metric ->
            val availableScores = agents.mapNotNull { (agentCode, _) ->
                scores[agentCode]?.get(metric)
            }
            if (availableScores.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        metricLabels.getValue(metric),
                        modifier = Modifier.weight(1.25f),
                        style = MaterialTheme.typography.labelMedium
                    )
                    agents.forEach { (agentCode, _) ->
                        val score = scores[agentCode]?.get(metric)
                        Text(
                            score?.let(::formatScore) ?: "—",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (score == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

private fun formatScore(score: Double): String =
    if (score % 1.0 == 0.0) score.toInt().toString() else score.toString()

@Composable
private fun AgentDebateCard(
    perspective: AgentPerspective,
    agentId: String,
    identity: AgentIdentity,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onExpandedChange(!expanded) }
                    .padding(horizontal = 13.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(shape = CircleShape, color = identity.tint) {
                    Text(
                        identity.label.take(1),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        color = identity.accent,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        perspective.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(identity.label, style = MaterialTheme.typography.labelSmall, color = identity.accent, letterSpacing = 0.8.sp)
                }
                Text(
                    if (expanded) "−" else "+",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
                    Column(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        if (perspective.argument.isNotBlank()) {
                            DebateRound(
                                label = "ROUND 1 · OPENING",
                                response = perspective.argument,
                                accent = identity.accent
                            )
                        }
                        if (perspective.rebuttal.isNotBlank()) {
                            DebateRound(
                                label = "ROUND 2 · REBUTTAL",
                                response = perspective.rebuttal,
                                accent = identity.accent
                            )
                        }
                        if (perspective.argument.isBlank() && perspective.rebuttal.isBlank()) {
                            Text(
                                "No response was returned for this agent.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DebateRound(label: String, response: String, accent: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            letterSpacing = 0.55.sp
        )
        SelectableResponseText(response)
    }
}

@Composable
private fun WorkspaceSection(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(13.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 0.8.sp
            )
            content()
        }
    }
}

@Composable
private fun SelectableResponseText(text: String, prominent: Boolean = false) {
    androidx.compose.foundation.text.selection.SelectionContainer {
        Text(
            text = text,
            style = if (prominent) {
                MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 28.sp)
            } else {
                MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp)
            },
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun LoadingMessage() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary
        )
        Column {
            Text("The debate is underway", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text("Waiting for the models and synthesis.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ErrorMessage(error: String, onRetry: () -> Unit, retryEnabled: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.07f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f))
    ) {
        Column(Modifier.padding(14.dp)) {
            Text("Debate couldn’t finish", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(4.dp))
            Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            TextButton(onClick = onRetry, enabled = retryEnabled) {
                Text("Try again")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FollowUpPrompts(prompts: List<String>, onDraftChange: (String) -> Unit) {
    Column {
        Text("Keep exploring", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            prompts.forEach { prompt ->
                Surface(
                    modifier = Modifier.clickable(onClick = { onDraftChange(prompt) }),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(prompt, modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun ChatComposer(value: String, onValueChange: (String) -> Unit, onSend: () -> Unit, enabled: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 1.dp,
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars).imePadding()
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chat-input")
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        enabled = enabled,
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { if (value.isNotBlank()) onSend() }),
                        decorationBox = { innerTextField ->
                            Box {
                                if (value.isEmpty()) {
                                    Text("Ask a follow-up", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                innerTextField()
                            }
                        }
                    )
                }
                IconButton(
                    onClick = onSend,
                    enabled = enabled && value.isNotBlank(),
                    modifier = Modifier
                        .size(46.dp)
                        .semantics { }
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (enabled && value.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send follow-up",
                                tint = if (enabled && value.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun greeting(): String = when (java.time.LocalTime.now().hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}
