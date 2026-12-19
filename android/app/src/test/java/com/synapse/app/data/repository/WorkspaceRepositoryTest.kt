package com.synapse.app.data.repository

import com.synapse.app.data.remote.RetrofitProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WorkspaceRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var repository: WorkspaceRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = DefaultWorkspaceRepository(
            RetrofitProvider.workspaceService(server.url("/").toString()) { "test-token" }
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun historyRequestUsesBearerSessionAndMapsActualDebateData() = runBlocking {
        server.enqueue(
            json(
                """
                {
                  "items": [{
                    "id": 27,
                    "question": "Should transit be free?",
                    "mode": "groq",
                    "debate_mode": "standard",
                    "round1": {"alpha": "Opening A", "beta": "Opening B", "gamma": "Opening C"},
                    "round2": {"alpha": "Reply A", "beta": "Reply B", "gamma": "Reply C"},
                    "scores": {"alpha": {"factuality": 8.5}},
                    "synthesis": "The returned Judge synthesis.",
                    "winner": "alpha",
                    "is_saved": true,
                    "created_at": "2025-01-02T03:04:05"
                  }],
                  "total": 1,
                  "limit": 50,
                  "offset": 0
                }
                """.trimIndent()
            )
        )

        val entry = repository.history().getOrThrow().single()

        assertEquals(27L, entry.id)
        assertEquals("The returned Judge synthesis.", entry.answer.synthesis)
        assertEquals("Opening C", entry.answer.perspectives[2].argument)
        assertEquals("Reply B", entry.answer.perspectives[1].rebuttal)
        assertEquals(8.5, entry.answer.scores?.get("alpha")?.get("factuality") ?: 0.0, 0.0)
        assertEquals("alpha", entry.answer.winner)
        assertTrue(entry.isSaved)

        val request = server.takeRequest()
        assertEquals("/api/debate/history?limit=50&offset=0", request.path)
        assertTrue(request.getHeader("Authorization")?.startsWith("Bearer ") == true)
    }

    @Test
    fun notificationPreferencesLoadAndSaveUseBackendRoutes() = runBlocking {
        server.enqueue(json("""{"email_enabled":false,"email":null}"""))
        server.enqueue(json("""{"email_enabled":true,"email":"person@example.com"}"""))

        assertEquals(
            NotificationPreferences(false, null),
            repository.notificationPreferences().getOrThrow()
        )
        assertEquals(
            NotificationPreferences(true, "person@example.com"),
            repository.updateNotificationPreferences(true, "person@example.com").getOrThrow()
        )

        val getRequest = server.takeRequest()
        assertEquals("/api/notifications/preferences", getRequest.path)
        assertTrue(getRequest.getHeader("Authorization")?.startsWith("Bearer ") == true)
        val putRequest = server.takeRequest()
        assertEquals("/api/notifications/preferences", putRequest.path)
        assertEquals("PUT", putRequest.method)
        assertTrue(putRequest.getHeader("Authorization")?.startsWith("Bearer ") == true)
        val body = putRequest.body.readUtf8()
        assertTrue(body.contains("\"email_enabled\":true"))
        assertTrue(body.contains("person@example.com"))
    }

    private fun json(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
