package com.synapse.app.data.repository

import com.synapse.app.data.remote.RetrofitProvider
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccountRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var sessionStore: FakeUserSessionStore
    private lateinit var repository: AccountRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        sessionStore = FakeUserSessionStore()
        repository = DefaultAccountRepository(
            RetrofitProvider.authService(server.url("/").toString()),
            sessionStore
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun requestOtpUsesTheExistingTargetSchema() = runBlocking {
        server.enqueue(
            json("""{"status":"success","message":"Verification code sent."}""")
        )

        assertEquals("Verification code sent.", repository.requestOtp(" person@example.com ").getOrThrow())
        val request = server.takeRequest()
        assertEquals("/api/auth/request-otp", request.path)
        assertEquals("""{"target":"person@example.com"}""", request.body.readUtf8())
    }

    @Test
    fun otpVerificationUsesExistingSchemaAndPersistsReturnedIdentifier() = runBlocking {
        server.enqueue(
            json(
                authJson("""{"full_name":"Sam Person","identifier":"person@example.com"}""")
            )
        )

        val user = repository.verifyOtp("person@example.com", "123456", "Sam Person").getOrThrow()

        assertEquals(UserSession("Sam Person", "person@example.com", "access-token", "2999-01-01T00:00:00Z"), user)
        assertEquals(user, sessionStore.read())
        val request = server.takeRequest()
        assertEquals("/api/auth/verify-otp", request.path)
        assertEquals(
            """{"target":"person@example.com","code":"123456","full_name":"Sam Person"}""",
            request.body.readUtf8()
        )
    }

    @Test
    fun registrationUsesFullNameEmailPasswordAndPersistsUser() = runBlocking {
        server.enqueue(
            json(authJson("""{"full_name":"Sam Person","email":"person@example.com"}"""))
        )

        val user = repository.register("Sam Person", "person@example.com", "never-persist-this").getOrThrow()

        assertEquals(UserSession("Sam Person", "person@example.com", "access-token", "2999-01-01T00:00:00Z"), user)
        assertEquals(user, sessionStore.read())
        val request = server.takeRequest()
        assertEquals("/api/auth/register", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"full_name\":\"Sam Person\""))
        assertTrue(body.contains("\"email\":\"person@example.com\""))
        assertTrue(body.contains("\"password\":\"never-persist-this\""))
    }

    @Test
    fun loginUsesEmailAndPasswordWithoutPersistingPassword() = runBlocking {
        server.enqueue(
            json(authJson("""{"full_name":"Sam Person","email":"person@example.com"}"""))
        )

        val user = repository.login("person@example.com", "login-secret").getOrThrow()

        assertEquals(UserSession("Sam Person", "person@example.com", "access-token", "2999-01-01T00:00:00Z"), user)
        assertEquals(user, sessionStore.read())
        val request = server.takeRequest()
        assertEquals("/api/auth/login", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"email\":\"person@example.com\""))
        assertTrue(body.contains("\"password\":\"login-secret\""))
    }

    @Test
    fun logoutRevokesServerSessionAndClearsEncryptedStore() = runBlocking {
        server.enqueue(
            json(authJson("""{"full_name":"Sam Person","email":"person@example.com"}"""))
        )
        server.enqueue(json("""{"status":"success"}"""))

        repository.login("person@example.com", "login-secret").getOrThrow()
        val outcome = repository.logout().getOrThrow()

        assertTrue(outcome.serverRevoked)
        assertEquals(null, sessionStore.read())
        val loginRequest = server.takeRequest()
        assertEquals("/api/auth/login", loginRequest.path)
        assertNull(loginRequest.getHeader("Authorization"))
        val logoutRequest = server.takeRequest()
        assertEquals("/api/auth/logout", logoutRequest.path)
        assertTrue(logoutRequest.getHeader("Authorization")?.startsWith("Bearer ") == true)
    }

    @Test
    fun profileUpdateUsesBearerTokenAndPersistsReturnedProfile() = runBlocking {
        sessionStore.save(UserSession("Sam Person", "person@example.com", "access-token", "2999-01-01T00:00:00Z"))
        server.enqueue(
            json("""{"status":"success","user":{"id":7,"full_name":"Updated Name","email":"person@example.com"}}""")
        )

        val updated = repository.updateProfile("Updated Name").getOrThrow()

        assertEquals("Updated Name", updated.fullName)
        assertEquals("access-token", updated.accessToken)
        val request = server.takeRequest()
        assertEquals("/api/auth/me", request.path)
        assertTrue(request.getHeader("Authorization")?.startsWith("Bearer ") == true)
        assertTrue(request.body.readUtf8().contains("\"full_name\":\"Updated Name\""))
    }

    private fun json(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun authJson(user: String) =
        """{"status":"success","user":$user,"access_token":"access-token","token_type":"bearer","expires_at":"2999-01-01T00:00:00Z"}"""
}

private class FakeUserSessionStore : UserSessionStore {
    private var session: UserSession? = null

    override fun read(): UserSession? = session
    override fun save(session: UserSession) {
        this.session = session
    }
    override fun clear() {
        session = null
    }
}
