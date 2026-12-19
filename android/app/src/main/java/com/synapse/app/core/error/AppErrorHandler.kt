package com.synapse.app.core.error

import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException

object AppErrorHandler {
    fun from(throwable: Throwable): AppError = when (throwable) {
        is SocketTimeoutException -> AppError.RequestTimeout
        is HttpException -> {
            val detail = throwable.response()?.errorBody()?.string()
                ?.let(::readServerDetail)
                ?: "The server could not complete this request. Try again."
            AppError.Server(throwable.code(), detail)
        }
        is IOException -> AppError.NetworkUnavailable
        is JsonParseException -> AppError.InvalidResponse
        else -> AppError.Unexpected(
            throwable.message?.takeIf(String::isNotBlank)
                ?: "Please try again."
        )
    }

    private fun readServerDetail(body: String): String? =
        try {
            JsonParser.parseString(body)
                .asJsonObject
                .get("detail")
                ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                ?.asString
                ?.takeIf(String::isNotBlank)
        } catch (_: IllegalStateException) {
            null
        } catch (_: JsonParseException) {
            null
        }
}
