package com.synapse.app.data.repository

import com.synapse.app.core.error.AppError
import com.synapse.app.data.DebateMode
import com.synapse.app.data.InferenceEngine
import com.synapse.app.data.remote.RetrofitProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DebateRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var repository: DebateRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = DefaultDebateRepository(RetrofitProvider.debateService(server.url("/").toString()))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun sendsConfiguredEngineAndDebateModeAndMapsResponse() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "status": "success",
                      "mode": "groq",
                      "debate_mode": "deep",
                      "round1": {"alpha": "Opening A", "beta": "Opening B", "gamma": "Opening C"},
                      "round2": {"alpha": "Rebuttal A", "beta": "Rebuttal B", "gamma": "Rebuttal C"},
                      "evaluation": {
                        "synthesis": "A considered synthesis.",
                        "winner": "B",
                        "scores": {
                          "A": {"factual": 8, "clarity": 7.5, "depth": 9, "originality": 6},
                          "B": {"factual": 9, "clarity": 8, "depth": 8.5, "originality": 7},
                          "C": {"factual": 7, "clarity": 9, "depth": 8, "originality": 8}
                        }
                      }
                    }
                    """.trimIndent()
                )
        )

        val result = repository.runDebate("A test question?", InferenceEngine.CLOUD, DebateMode.DEEP)

        assertTrue(result.isSuccess)
        assertEquals("A considered synthesis.", result.getOrThrow().synthesis)
        assertEquals("Opening B", result.getOrThrow().perspectives[1].argument)
        assertEquals("Rebuttal C", result.getOrThrow().perspectives[2].rebuttal)
        assertEquals(7.5, result.getOrThrow().scores?.get("A")?.get("clarity"))
        assertEquals("B", result.getOrThrow().winner)
        assertEquals("A test question?", result.getOrThrow().originalQuestion)
        assertEquals("groq", result.getOrThrow().engineMode)
        assertEquals("deep", result.getOrThrow().debateMode)
        val request = server.takeRequest()
        assertEquals("/api/debate/run", request.path)
        val requestBody = request.body.readUtf8()
        assertTrue(requestBody.contains("\"mode\":\"groq\""))
        assertTrue(requestBody.contains("\"debate_mode\":\"deep\""))
    }

    @Test
    fun mapsServerErrorsToTypedApplicationErrors() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(503)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"detail":"The selected model is unavailable."}""")
        )

        val result = repository.runDebate("A test question?", InferenceEngine.CLOUD, DebateMode.STANDARD)

        val error = result.exceptionOrNull() as DebateRepositoryException
        assertEquals(
            AppError.Server(503, "The selected model is unavailable."),
            error.appError
        )
    }

    @Test
    fun mapsMalformedResponseToInvalidResponseError() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status":"success","round1":{},"round2":{},"evaluation":{}}""")
        )

        val result = repository.runDebate("A test question?", InferenceEngine.CLOUD, DebateMode.STANDARD)

        val error = result.exceptionOrNull() as DebateRepositoryException
        assertEquals(AppError.InvalidResponse, error.appError)
    }

    @Test
    fun sendsOptionalCompletionNotificationRecipient() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "status":"success",
                      "mode":"groq",
                      "debate_mode":"standard",
                      "round1":{"alpha":"A1","beta":"B1","gamma":"C1"},
                      "round2":{"alpha":"A2","beta":"B2","gamma":"C2"},
                      "evaluation":{"synthesis":"Actual synthesis","winner":null,"scores":null}
                    }
                    """.trimIndent()
                )
        )

        val result = repository.runDebate(
            "A test question?",
            InferenceEngine.CLOUD,
            DebateMode.STANDARD,
            "person@example.com"
        )

        assertTrue(result.isSuccess)
        assertTrue(server.takeRequest().body.readUtf8().contains("\"recipient\":\"person@example.com\""))
    }

    @Test
    fun saveUsesExistingDatabaseCompatibleRequestShape() = runBlocking {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "status": "success",
                      "mode": "groq",
                      "debate_mode": "deep",
                      "round1": {"alpha":"A1","beta":"B1","gamma":"C1"},
                      "round2": {"alpha":"A2","beta":"B2","gamma":"C2"},
                      "evaluation": {
                        "synthesis":"Actual synthesis from judge",
                        "winner":"B",
                        "scores":{"A":{"factual":8.0},"B":{"clarity":9.0},"C":{"depth":7.5}}
                      }
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status":"success","id":42}""")
        )
        val answer = repository.runDebate("Original motion", InferenceEngine.CLOUD, DebateMode.DEEP).getOrThrow()

        val savedId = repository.saveDebate("Original motion", answer, "person@example.com")

        assertEquals(42L, savedId.getOrThrow())
        val request = server.takeRequest()
        assertEquals("/api/debate/run", request.path)
        val saveRequest = server.takeRequest()
        assertEquals("/api/debate/save", saveRequest.path)
        val body = saveRequest.body.readUtf8()
        assertTrue(body.contains("\"question\":\"Original motion\""))
        assertTrue(body.contains("\"mode\":\"groq\""))
        assertTrue(body.contains("\"r1\":{\"alpha\":\"A1\",\"beta\":\"B1\",\"gamma\":\"C1\"}"))
        assertTrue(body.contains("\"r2\":{\"alpha\":\"A2\",\"beta\":\"B2\",\"gamma\":\"C2\"}"))
        assertTrue(body.contains("\"scores\""))
        assertTrue(body.contains("\"synthesis\":\"Actual synthesis from judge\""))
        assertTrue(body.contains("\"user_email\":\"person@example.com\""))
    }
}
