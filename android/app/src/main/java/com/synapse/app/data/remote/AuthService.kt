package com.synapse.app.data.remote

import com.google.gson.annotations.SerializedName
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST

data class OtpRequestDto(val target: String)

data class OtpVerificationRequestDto(
    val target: String,
    val code: String,
    @SerializedName("full_name") val fullName: String
)

data class RegistrationRequestDto(
    @SerializedName("full_name") val fullName: String,
    val email: String,
    val password: String
)

data class LoginRequestDto(val email: String, val password: String)

data class ProfileUpdateRequestDto(
    @SerializedName("full_name") val fullName: String
)

data class AuthResponseDto(
    val status: String?,
    val message: String?,
    val user: AuthUserDto?,
    @SerializedName("access_token") val accessToken: String?,
    @SerializedName("token_type") val tokenType: String?,
    @SerializedName("expires_at") val expiresAt: String?
)

data class AuthUserDto(
    val id: Long?,
    @SerializedName("full_name") val fullName: String?,
    val identifier: String?,
    val email: String?
)

interface AuthService {
    @POST("api/auth/request-otp")
    suspend fun requestOtp(@Body request: OtpRequestDto): AuthResponseDto

    @POST("api/auth/verify-otp")
    suspend fun verifyOtp(@Body request: OtpVerificationRequestDto): AuthResponseDto

    @POST("api/auth/register")
    suspend fun register(@Body request: RegistrationRequestDto): AuthResponseDto

    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequestDto): AuthResponseDto

    @GET("api/auth/me")
    suspend fun getProfile(@Header("Authorization") authorization: String): AuthResponseDto

    @PATCH("api/auth/me")
    suspend fun updateProfile(
        @Header("Authorization") authorization: String,
        @Body request: ProfileUpdateRequestDto
    ): AuthResponseDto

    @POST("api/auth/logout")
    suspend fun logout(@Header("Authorization") authorization: String): AuthResponseDto
}
