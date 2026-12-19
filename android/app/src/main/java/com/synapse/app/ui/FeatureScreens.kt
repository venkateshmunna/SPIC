package com.synapse.app.ui

import android.util.Patterns
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synapse.app.BuildConfig
import com.synapse.app.data.AppColorTheme
import com.synapse.app.data.AppFontChoice
import com.synapse.app.data.InferenceEngine
import com.synapse.app.viewmodel.SynapseUiState

internal val EXPLORE_PROMPTS = listOf(
    "Will AI create more jobs than it replaces?",
    "Should cities make public transport free?",
    "What makes a scientific claim trustworthy?"
)

private data class FeatureLink(
    val title: String,
    val detail: String,
    val route: String
)

@Composable
fun FeatureHubScreen(
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val links = listOf(
        FeatureLink("Explore", "Start from a question prompt", "explore"),
        FeatureLink("Model Hub", "View the Groq Cloud model assignments", "models"),
        FeatureLink("Debate history", "View previous conversations", "history"),
        FeatureLink("Saved debates", "Open account-linked saved debates", "saved"),
        FeatureLink("Analytics", "Review account activity", "analytics"),
        FeatureLink("Notifications", "Request an email when a debate completes", "notifications"),
        FeatureLink("Settings", "Appearance and app preferences", "settings"),
        FeatureLink("About SYNAPSE", "Application and backend details", "about"),
        FeatureLink("Profile", "Account and sign-in options", "account")
    )
    FeaturePage("SYNAPSE", onBack) {
        Text("Your workspace", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Choose a section. Data-dependent features are only available when the backend supports them.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        links.forEachIndexed { index, link ->
            FeatureLinkRow(link, onClick = { onNavigate(link.route) })
            if (index != links.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
fun ExploreScreen(
    onBack: () -> Unit,
    onChoosePrompt: (String) -> Unit
) {
    FeaturePage("Explore", onBack) {
        Text("A place to begin", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Choose one of these starter questions, or edit it before starting a debate.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        EXPLORE_PROMPTS.forEach { prompt ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clickable { onChoosePrompt(prompt) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    prompt,
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}

@Composable
fun ModelHubScreen(
    state: SynapseUiState,
    selectedEngine: InferenceEngine,
    onBack: () -> Unit,
    onSelectEngine: (InferenceEngine) -> Unit
) {
    FeaturePage("Model Hub", onBack) {
        Text("Configured backend models", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Model names and assignments below come from the backend configuration. Provider credentials remain on the server.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        if (state.workspaceLoading && state.workspaceLoadingSection == "models") {
            CircularProgressIndicator()
        }
        state.workspaceError?.let { Text(it.userMessage, color = MaterialTheme.colorScheme.error) }
        state.backendModels.forEach { backendEngine ->
            val engine = InferenceEngine.entries.firstOrNull { it.apiValue == backendEngine.mode }
            if (engine == null) return@forEach
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .clickable { onSelectEngine(engine) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    if (selectedEngine == engine) 2.dp else 1.dp,
                    if (selectedEngine == engine) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(engine.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(backendEngine.provider, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selectedEngine == engine) {
                        Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                backendEngine.models.forEach { (agent, model) ->
                    Text(
                        "${agent.replaceFirstChar(Char::uppercase)} · $model",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (!state.workspaceLoading && state.backendModels.isEmpty() && state.workspaceError == null) {
            Text("No model configuration was returned by the backend.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun DataUnavailableScreen(
    title: String,
    detail: String,
    onBack: () -> Unit
) {
    FeaturePage(title, onBack) {
        Text("Not available yet", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Text(detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun NotificationsScreen(
    state: SynapseUiState,
    onBack: () -> Unit,
    onEmailChange: (String) -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onSavePreferences: () -> Unit,
    onMarkRead: (com.synapse.app.data.repository.AppNotification) -> Unit,
    onRefresh: () -> Unit
) {
    val validEmail = Patterns.EMAIL_ADDRESS.matcher(state.notificationEmail.trim()).matches()
    FeaturePage("Notifications", onBack) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Your notifications", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onRefresh, enabled = !state.workspaceLoading) { Text("Refresh") }
        }
        state.notificationCenter?.let { center ->
            Text(
                "${center.unreadCount} unread",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (state.workspaceLoading && state.workspaceLoadingSection == "notifications") {
            Spacer(Modifier.height(10.dp))
            CircularProgressIndicator()
        }
        state.workspaceError?.let { Text(it.userMessage, color = MaterialTheme.colorScheme.error) }
        state.notificationCenter?.items?.forEach { notification ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(notification.title, fontWeight = FontWeight.SemiBold)
                    Text(notification.body, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        when (notification.emailStatus) {
                            "sent" -> "Email sent"
                            "failed" -> "Email delivery failed"
                            "not_requested" -> "No email requested"
                            else -> notification.emailStatus
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!notification.isRead) {
                        TextButton(onClick = { onMarkRead(notification) }) { Text("Mark as read") }
                    }
                }
            }
        }
        if (state.notificationCenter != null && state.notificationCenter.items.isEmpty()) {
            Text("No notifications.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Spacer(Modifier.height(26.dp))
        HorizontalDivider()
        Spacer(Modifier.height(18.dp))
        Text("Completion email", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "An email is requested after an authenticated debate completes. Delivery status is recorded with the in-app notification.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = state.notificationEmail,
            onValueChange = onEmailChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Notification email") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text("Request completion email", fontWeight = FontWeight.Medium)
                Text(
                    "Stored with your account and used for new debates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = state.emailNotificationsEnabled,
                onCheckedChange = onEnabledChange,
                enabled = validEmail
            )
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onSavePreferences,
            enabled = !state.workspaceLoading && (!state.emailNotificationsEnabled || validEmail)
        ) {
            Text(if (state.workspaceLoading && state.workspaceLoadingSection == "notification-preferences") "Saving…" else "Save preferences")
        }
        state.notificationSaveMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    }
}

@Composable
fun HistoryScreen(
    state: SynapseUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit
) {
    val entries = state.historyEntries
    FeaturePage("Debate history", onBack) {
        SectionActions(
            heading = "Your debates",
            loading = state.workspaceLoading && state.workspaceLoadingSection == "history",
            error = state.workspaceError?.userMessage,
            onRefresh = onRefresh
        )
        if (!state.workspaceLoading && entries.isEmpty() && state.workspaceError == null) {
            Text("No debate history yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        entries.forEach { DebateHistoryCard(it) }
    }
}

@Composable
fun SavedDebatesScreen(
    state: SynapseUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onUnsave: (com.synapse.app.data.repository.DebateHistoryEntry) -> Unit
) {
    FeaturePage("Saved debates", onBack) {
        SectionActions(
            heading = "Saved for later",
            loading = state.workspaceLoading && state.workspaceLoadingSection == "saved",
            error = state.workspaceError?.userMessage,
            onRefresh = onRefresh
        )
        if (!state.workspaceLoading && state.savedDebateEntries.isEmpty() && state.workspaceError == null) {
            Text("No saved debates.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.savedDebateEntries.forEach { entry ->
            DebateHistoryCard(entry, onUnsave = { onUnsave(entry) })
        }
    }
}

@Composable
fun AnalyticsScreen(state: SynapseUiState, onBack: () -> Unit, onRefresh: () -> Unit) {
    FeaturePage("Analytics", onBack) {
        SectionActions(
            heading = "Account activity",
            loading = state.workspaceLoading && state.workspaceLoadingSection == "analytics",
            error = state.workspaceError?.userMessage,
            onRefresh = onRefresh
        )
        state.analytics?.let { summary ->
            MetricRow("Total debates", summary.totalDebates.toString())
            MetricRow("Saved debates", summary.savedDebates.toString())
            Spacer(Modifier.height(14.dp))
            Text("By engine", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            summary.debatesByEngine.toSortedMap().forEach { (engine, count) ->
                MetricRow(engine, count.toString())
            }
        }
    }
}

@Composable
fun SettingsScreen(
    colorTheme: AppColorTheme,
    fontChoice: AppFontChoice,
    onBack: () -> Unit,
    onColorThemeChange: (AppColorTheme) -> Unit,
    onFontChoiceChange: (AppFontChoice) -> Unit,
    onNotifications: () -> Unit
) {
    FeaturePage("Settings", onBack) {
        Text("Background themes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            "Choose a color palette. Your selection is saved on this device.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        AppColorTheme.values().forEach { theme ->
            ThemeChoiceRow(
                theme = theme,
                selected = colorTheme == theme,
                onSelected = onColorThemeChange
            )
        }

        Spacer(Modifier.height(18.dp))
        HorizontalDivider()
        Spacer(Modifier.height(18.dp))
        Text("Font", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            "Pick a type style for reading across the app.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        AppFontChoice.values().forEach { choice ->
            FontChoiceRow(
                choice = choice,
                selected = fontChoice == choice,
                onSelected = onFontChoiceChange
            )
        }

        Spacer(Modifier.height(18.dp))
        HorizontalDivider()
        Spacer(Modifier.height(18.dp))
        Text("Notifications", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = onNotifications) { Text("Configure completion email") }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(Modifier.height(18.dp))
        Text("Backend", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(BuildConfig.API_BASE_URL, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ThemeChoiceRow(
    theme: AppColorTheme,
    selected: Boolean,
    onSelected: (AppColorTheme) -> Unit
) {
    val title = when (theme) {
        AppColorTheme.FOREST -> "Forest"
        AppColorTheme.MIDNIGHT -> "Midnight"
        AppColorTheme.OCEAN -> "Ocean"
        AppColorTheme.SAND -> "Sand"
    }
    val description = when (theme) {
        AppColorTheme.FOREST -> "Original soft green palette"
        AppColorTheme.MIDNIGHT -> "Dark surfaces for low-light use"
        AppColorTheme.OCEAN -> "Cool teal with light blue-gray surfaces"
        AppColorTheme.SAND -> "Warm cream with earthy accents"
    }
    val swatch = when (theme) {
        AppColorTheme.FOREST -> Color(0xFF446957)
        AppColorTheme.MIDNIGHT -> Color(0xFF202420)
        AppColorTheme.OCEAN -> Color(0xFF176B72)
        AppColorTheme.SAND -> Color(0xFF76552D)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("theme-option-${theme.name}")
            .clickable { onSelected(theme) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(swatch)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            ) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected = selected, onClick = { onSelected(theme) })
        }
    }
}

@Composable
private fun FontChoiceRow(
    choice: AppFontChoice,
    selected: Boolean,
    onSelected: (AppFontChoice) -> Unit
) {
    val title = when (choice) {
        AppFontChoice.SYSTEM -> "System sans"
        AppFontChoice.SERIF -> "Serif"
        AppFontChoice.MONOSPACE -> "Monospace"
    }
    val sampleFont = when (choice) {
        AppFontChoice.SYSTEM -> FontFamily.Default
        AppFontChoice.SERIF -> FontFamily.Serif
        AppFontChoice.MONOSPACE -> FontFamily.Monospace
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("font-option-${choice.name}")
            .clickable { onSelected(choice) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(
                    "The quick brown fox",
                    fontFamily = sampleFont,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            RadioButton(selected = selected, onClick = { onSelected(choice) })
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    FeaturePage("About SYNAPSE", onBack) {
        Text("SYNAPSE", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("Version ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(18.dp))
        Text(
            "SYNAPSE brings Alpha, Beta, and Gamma together for two rounds of debate, followed by a Judge synthesis using the configured backend models.",
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Debate content and evaluation are provided by the configured FastAPI backend. Provider credentials remain on that server.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FeatureLinkRow(link: FeatureLink, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(link.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            Text(link.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionActions(
    heading: String,
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(heading, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = onRefresh, enabled = !loading) { Text("Refresh") }
    }
    if (loading) {
        Spacer(Modifier.height(10.dp))
        CircularProgressIndicator()
    }
    error?.let {
        Spacer(Modifier.height(8.dp))
        Text(it, color = MaterialTheme.colorScheme.error)
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun DebateHistoryCard(
    entry: com.synapse.app.data.repository.DebateHistoryEntry,
    onUnsave: (() -> Unit)? = null
) {
    val answer = entry.answer
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(answer.originalQuestion, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "${answer.engineMode} · ${answer.debateMode} · ${entry.createdAt}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(answer.synthesis, style = MaterialTheme.typography.bodyLarge, lineHeight = 24.sp)
            answer.winner?.let { Text("Judge selection · $it", style = MaterialTheme.typography.bodySmall) }
            answer.scores?.forEach { (agent, scores) ->
                Text(
                    "$agent · ${scores.entries.joinToString { "${it.key} ${it.value}" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            answer.perspectives.forEach { perspective ->
                Text("${perspective.name} · ${perspective.argument}", style = MaterialTheme.typography.bodySmall)
                Text("Rebuttal · ${perspective.rebuttal}", style = MaterialTheme.typography.bodySmall)
            }
            onUnsave?.let { TextButton(onClick = it) { Text("Remove from saved") } }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun FeaturePage(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(insets)
                .padding(horizontal = 22.dp, vertical = 16.dp)
        ) {
            content()
        }
    }
}
