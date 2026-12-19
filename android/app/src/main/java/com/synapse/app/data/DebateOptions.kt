package com.synapse.app.data

enum class InferenceEngine(
    val apiValue: String,
    val title: String,
    val subtitle: String
) {
    CLOUD("groq", "Groq Cloud", "Groq-hosted models")
}

enum class DebateMode(
    val apiValue: String,
    val title: String,
    val subtitle: String
) {
    QUICK("quick", "Quick", "Concise arguments"),
    STANDARD("standard", "Standard", "Balanced debate"),
    DEEP("deep", "Deep", "More detailed analysis")
}
