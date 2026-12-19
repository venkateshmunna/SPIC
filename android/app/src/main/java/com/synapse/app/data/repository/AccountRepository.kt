package com.synapse.app.data.repository

import com.google.gson.JsonParseException
import com.synapse.app.core.error.AppError
import com.synapse.app.core.error.AppErrorHandler
import com.synapse.app.data.remote.AuthResponseDto
import com.synapse.app.data.remote.AuthService
import com.synapse.app.data.remote.LoginRequestDto
import com.synapse.app.data.remote.OtpRequestDto
import com.synapse.app.data.remote.OtpVerificationRequestDto
import com.synapse.app.data.remote.ProfileUpdateRequestDto
import com.synapse.app.data.remote.RegistrationRequestDto
import kotlinx.coroutines.CancellationException

data class UserSession(
    val fullName: String,
    val email: String,
    val accessToken: String = "",
    val expiresAt: String = ""
)

data class LogoutOutcome(
    val serverRevoked: Boolean,
    val error: AppError? = null
)

interface AccountRepository {
    suspend fun requestOtp(email: String): Result<String>
    suspend fun verifyOtp(email: String, code: String, fullName: String): Result<UserSession>
    suspend fun register(fullName: String, email: String, password: String): Result<UserSession>
    suspend fun login(email: String, password: String): Result<UserSession>
    suspend fun profile(): Result<UserSession>
    suspend fun updateProfile(fullName: String): Result<UserSession>
    suspend fun logout(): Result<LogoutOutcome>
    fun currentSession(): UserSession?
    fun saveSession(session: UserSession)
    fun clearSession()
}

class DefaultAccountRepository(
    private val service: AuthService,
    private val sessionStore: UserSessionStore
) : AccountRepository {
    override suspend fun requestOtp(email: String): Result<String> = call {
        val response = service.requestOtp(OtpRequestDto(email.trim()))
        response.requireSuccess()
        response.message?.takeIf(String::isNotBlank)
            ?: throw JsonParseException("The OTP response did not contain a message.")
    }

    override suspend fun verifyOtp(
        email: String,
        code: String,
        fullName: String
    ): Result<UserSession> = call {
        val response = service.verifyOtp(OtpVerificationRequestDto(email.trim(), code.trim(), fullName.trim()))
        response.requireSuccess()
        response.requireUser().let { user ->
            response.toSession(
                user.fullName?.takeIf(String::isNotBlank)
                    ?: throw JsonParseException("The verified user response did not contain a name."),
                (user.identifier ?: user.email)?.takeIf(String::isNotBlank)
                    ?: throw JsonParseException("The verified user response did not contain an email.")
            )
        }
    }.onSuccess(sessionStore::save)

    override suspend fun register(
        fullName: String,
        email: String,
        password: String
    ): Result<UserSession> = call {
        val response = service.register(RegistrationRequestDto(fullName.trim(), email.trim(), password))
        response.requireSuccess()
        response.requireUser().let { user ->
            response.toSession(
                user.fullName?.takeIf(String::isNotBlank) ?: fullName.trim(),
                user.email?.takeIf(String::isNotBlank)
                    ?: throw JsonParseException("The registration response did not contain an email.")
            )
        }
    }.onSuccess(sessionStore::save)

    override suspend fun login(email: String, password: String): Result<UserSession> = call {
        val response = service.login(LoginRequestDto(email.trim(), password))
        response.requireSuccess()
        val user = response.requireUser()
        response.toSession(
            user.fullName?.takeIf(String::isNotBlank)
                ?: throw JsonParseException("The login response did not contain a name."),
            (user.email ?: user.identifier)?.takeIf(String::isNotBlank)
                ?: throw JsonParseException("The login response did not contain an email.")
        )
    }.onSuccess(sessionStore::save)

    override suspend fun updateProfile(fullName: String): Result<UserSession> = call {
        val current = sessionStore.read()
            ?: throw JsonParseException("Sign in again before updating your profile.")
        val response = service.updateProfile(
            "Bearer ${current.accessToken}",
            ProfileUpdateRequestDto(fullName.trim())
        )
        response.requireSuccess()
        val user = response.requireUser()
        UserSession(
            fullName = user.fullName?.takeIf(String::isNotBlank)
                ?: throw JsonParseException("The profile response did not contain a name."),
            email = (user.email ?: user.identifier)?.takeIf(String::isNotBlank)
                ?: throw JsonParseException("The profile response did not contain an email."),
            accessToken = current.accessToken,
            expiresAt = current.expiresAt
        )
    }.onSuccess(sessionStore::save)

    override suspend fun profile(): Result<UserSession> = call {
        val current = sessionStore.read()
            ?: throw JsonParseException("Sign in again to load your profile.")
        val response = service.getProfile("Bearer ${current.accessToken}")
        response.requireSuccess()
        val user = response.requireUser()
        UserSession(
            fullName = user.fullName?.takeIf(String::isNotBlank)
                ?: throw JsonParseException("The profile response did not contain a name."),
            email = (user.email ?: user.identifier)?.takeIf(String::isNotBlank)
                ?: throw JsonParseException("The profile response did not contain an email."),
            accessToken = current.accessToken,
            expiresAt = current.expiresAt
        )
    }.onSuccess(sessionStore::save)

    override suspend fun logout(): Result<LogoutOutcome> {
        val current = try {
            sessionStore.read()
        } catch (error: Exception) {
            return Result.failure(AccountRepositoryException(AppErrorHandler.from(error)))
        }
        val serverResult = if (current == null || current.accessToken.isBlank()) {
            Result.success(Unit)
        } else {
            call {
                service.logout("Bearer ${current.accessToken}").requireSuccess()
            }
        }
        return try {
            sessionStore.clear()
            if (serverResult.isSuccess) {
                Result.success(LogoutOutcome(serverRevoked = true))
            } else {
                Result.success(
                    LogoutOutcome(
                        serverRevoked = false,
                        error = AppError.Unexpected(
                            "Signed out on this device, but the server could not confirm token revocation. The session will expire automatically."
                        )
                    )
                )
            }
        } catch (error: Exception) {
            Result.failure(AccountRepositoryException(AppErrorHandler.from(error)))
        }
    }

    override fun currentSession(): UserSession? = sessionStore.read()

    override fun saveSession(session: UserSession) = sessionStore.save(session)

    override fun clearSession() = sessionStore.clear()

    private suspend fun <T> call(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Result.failure(AccountRepositoryException(AppErrorHandler.from(error)))
    }
}

class AccountRepositoryException(val appError: AppError) : Exception(appError.userMessage)

private fun AuthResponseDto.requireSuccess() {
    if (status != "success") throw JsonParseException("The server did not confirm the authentication request.")
}

private fun AuthResponseDto.requireUser() =
    user ?: throw JsonParseException("The authentication response did not contain a user.")

private fun AuthResponseDto.toSession(name: String, email: String): UserSession =
    UserSession(
        fullName = name,
        email = email,
        accessToken = accessToken?.takeIf(String::isNotBlank)
            .takeIf { tokenType.equals("bearer", ignoreCase = true) }
            ?: throw JsonParseException("The authentication response did not contain a session token."),
        expiresAt = expiresAt?.takeIf(String::isNotBlank)
            ?: throw JsonParseException("The authentication response did not contain a session expiry.")
    )
