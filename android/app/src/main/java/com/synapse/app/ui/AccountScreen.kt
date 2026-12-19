package com.synapse.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.synapse.app.viewmodel.AccountForm
import com.synapse.app.viewmodel.SynapseUiState

@Composable
fun AccountScreen(
    state: SynapseUiState,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onOtpChange: (String) -> Unit,
    onFormSelected: (AccountForm) -> Unit,
    onRequestOtp: () -> Unit,
    onVerifyOtp: () -> Unit,
    onRegister: () -> Unit,
    onLogin: () -> Unit,
    onUpdateProfile: (String) -> Unit,
    onSignOut: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("SYNAPSE", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(32.dp))
        if (state.session != null) {
            var profileName by remember(state.session) { mutableStateOf(state.session.fullName) }
            Text("Your account", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text(state.session.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Text(
                "Your server-issued session token is encrypted on this device. Sign out revokes it on the server and clears the local copy.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = profileName,
                onValueChange = { profileName = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Full name") },
                singleLine = true
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onUpdateProfile(profileName) },
                enabled = !state.accountLoading && profileName.isNotBlank() && profileName != state.session.fullName
            ) {
                if (state.accountLoading) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Save profile")
            }
            state.accountMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            state.error?.let { Text(it.userMessage, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onSignOut, enabled = !state.accountLoading) { Text("Sign out") }
            return@Column
        }

        Text("Welcome to SYNAPSE", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Sign in to manage your profile, or create an account.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(22.dp))

        if (state.accountForm != AccountForm.VERIFY_OTP) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AccountForm.entries.filterNot { it == AccountForm.VERIFY_OTP }.forEach { form ->
                    val label = when (form) {
                        AccountForm.OTP -> "Email code"
                        AccountForm.REGISTER -> "Register"
                        AccountForm.LOGIN -> "Password"
                        AccountForm.VERIFY_OTP -> ""
                    }
                    TextButton(onClick = { onFormSelected(form) }) {
                        Text(
                            label,
                            color = if (state.accountForm == form) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (state.accountForm == form) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
        }

        if (state.accountForm == AccountForm.REGISTER || state.accountForm == AccountForm.VERIFY_OTP) {
            AccountInput(
                value = state.accountName,
                onValueChange = onNameChange,
                label = if (state.accountForm == AccountForm.VERIFY_OTP) "Name (optional for first sign-in)" else "Full name"
            )
            Spacer(Modifier.height(12.dp))
        }

        AccountInput(
            value = state.accountEmail,
            onValueChange = onEmailChange,
            label = "Email address",
            keyboardType = KeyboardType.Email
        )

        when (state.accountForm) {
            AccountForm.OTP -> {
                Spacer(Modifier.height(18.dp))
                AccountActionButton(
                    label = "Send verification code",
                    loading = state.accountLoading,
                    enabled = state.accountEmail.isNotBlank(),
                    onClick = onRequestOtp
                )
            }
            AccountForm.VERIFY_OTP -> {
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = onRequestOtp, enabled = !state.accountLoading) {
                    Text("Send a new code")
                }
                AccountInput(
                    value = state.accountOtp,
                    onValueChange = onOtpChange,
                    label = "Verification code",
                    keyboardType = KeyboardType.Number
                )
                Spacer(Modifier.height(18.dp))
                AccountActionButton(
                    label = "Verify and sign in",
                    loading = state.accountLoading,
                    enabled = state.accountOtp.isNotBlank(),
                    onClick = onVerifyOtp
                )
            }
            AccountForm.REGISTER, AccountForm.LOGIN -> {
                Spacer(Modifier.height(12.dp))
                AccountInput(
                    value = state.accountPassword,
                    onValueChange = onPasswordChange,
                    label = "Password",
                    keyboardType = KeyboardType.Password,
                    password = true
                )
                Spacer(Modifier.height(18.dp))
                AccountActionButton(
                    label = if (state.accountForm == AccountForm.REGISTER) "Create account" else "Sign in",
                    loading = state.accountLoading,
                    enabled = state.accountPassword.isNotBlank() &&
                        (state.accountForm != AccountForm.REGISTER || state.accountName.isNotBlank()),
                    onClick = if (state.accountForm == AccountForm.REGISTER) onRegister else onLogin
                )
            }
        }

        state.accountMessage?.let { message ->
            Spacer(Modifier.height(12.dp))
            Text(message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        }
        state.error?.let { error ->
            Spacer(Modifier.height(12.dp))
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.07f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    "${error.title}: ${error.userMessage}",
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun AccountInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None
    )
}

@Composable
private fun AccountActionButton(
    label: String,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.height(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(label)
    }
}
