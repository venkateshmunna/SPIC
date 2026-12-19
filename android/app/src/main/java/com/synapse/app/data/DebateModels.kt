package com.synapse.app.data

data class AgentPerspective(
    val name: String,
    val argument: String,
    val rebuttal: String
)

data class DebateAnswer(
    val synthesis: String,
    val perspectives: List<AgentPerspective>,
    val scores: Map<String, Map<String, Double>>?,
    val winner: String?,
    val originalQuestion: String,
    val engineMode: String,
    val debateMode: String,
    val openingArguments: Map<String, String>,
    val rebuttals: Map<String, String>,
    val historyId: Long? = null,
    val emailNotificationStatus: String? = null
)
