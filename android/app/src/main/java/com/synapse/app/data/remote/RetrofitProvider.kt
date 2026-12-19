package com.synapse.app.data.remote

import com.synapse.app.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Interceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitProvider {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.MINUTES)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun debateService(
        baseUrl: String = BuildConfig.API_BASE_URL,
        tokenProvider: () -> String? = { null }
    ): DebateService =
        retrofit(baseUrl, tokenProvider).create(DebateService::class.java)

    fun authService(baseUrl: String = BuildConfig.API_BASE_URL): AuthService =
        retrofit(baseUrl, { null }).create(AuthService::class.java)

    fun workspaceService(
        baseUrl: String = BuildConfig.API_BASE_URL,
        tokenProvider: () -> String? = { null }
    ): WorkspaceService =
        retrofit(baseUrl, tokenProvider).create(WorkspaceService::class.java)

    private fun retrofit(baseUrl: String, tokenProvider: () -> String?): Retrofit {
        require(baseUrl.startsWith("http://") || baseUrl.startsWith("https://")) {
            "The backend URL must use HTTP or HTTPS."
        }
        val normalizedBaseUrl = baseUrl.trimEnd('/') + "/"
        val authenticatedClient = httpClient.newBuilder()
            .addInterceptor(Interceptor { chain ->
                val token = tokenProvider()?.takeIf(String::isNotBlank)
                val request = chain.request().newBuilder().apply {
                    if (token != null) header("Authorization", "Bearer $token")
                }.build()
                chain.proceed(request)
            })
            .build()
        return Retrofit.Builder()
            .baseUrl(normalizedBaseUrl)
            .client(authenticatedClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }
}
