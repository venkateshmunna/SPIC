package com.synapse.app.core.error

sealed interface AppError {
    val title: String
    val userMessage: String

    data object NetworkUnavailable : AppError {
        override val title = "Connection problem"
        override val userMessage = "Could not reach SYNAPSE. Check your connection and backend URL."
    }

    data object RequestTimeout : AppError {
        override val title = "The request timed out"
        override val userMessage = "The server took too long to respond. Please try again."
    }

    data class Server(val statusCode: Int, override val userMessage: String) : AppError {
        override val title = "The debate could not be completed"
    }

    data object InvalidResponse : AppError {
        override val title = "Unexpected server response"
        override val userMessage = "The server returned a response SYNAPSE could not understand."
    }

    data class Unexpected(override val userMessage: String) : AppError {
        override val title = "Something went wrong"
    }
}
