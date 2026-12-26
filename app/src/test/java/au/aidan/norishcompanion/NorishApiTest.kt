package au.aidan.norishcompanion

import au.aidan.norishcompanion.data.Attempt
import au.aidan.norishcompanion.data.Connection
import au.aidan.norishcompanion.data.ImportResponse
import au.aidan.norishcompanion.data.NorishApi
import au.aidan.norishcompanion.data.Stage
import au.aidan.norishcompanion.data.afterFailure
import au.aidan.norishcompanion.data.retryAfterMillis
import au.aidan.norishcompanion.data.serverUrl
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class NorishApiTest {
    @Test
    fun unavailableServerCannotReplayAnImport() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
            server.enqueue(MockResponse().setBody("""{"status":"queued","recipeId":"second"}"""))
            val connection = Connection(server.url("/"), "secret", true)
            val result = NorishApi().importUrl(connection, "https://example.org/soup")
            assertEquals(1, server.requestCount)
            assertEquals(Stage.Retrying, result.stage)
        }
    }

    @Test
    fun conflictAndInvalidRequestsDoNotTriggerRetries() = runTest {
        MockWebServer().use { server ->
            val connection = Connection(server.url("/"), "secret", true)
            val api = NorishApi()
            for ((code, stage) in listOf(
                409 to Stage.InFlight,
                401 to Stage.Auth,
                403 to Stage.Auth,
                422 to Stage.Failed,
                408 to Stage.Retrying,
                500 to Stage.Retrying
            )) {
                server.enqueue(MockResponse().setResponseCode(code))
                assertEquals(stage, api.importUrl(connection, "https://example.org/soup").stage)
            }
        }
    }

    @Test
    fun rateLimitAppliesToBothOperations() = runTest {
        MockWebServer().use { server ->
            val connection = Connection(server.url("/"), "secret", true)
            val api = NorishApi()
            repeat(2) {
                server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "123"))
            }
            val post = api.importUrl(connection, "https://example.org/soup")
            assertEquals(123000L, post.retryAfter)
            assertEquals(post, api.status(connection, "job"))
            assertEquals(124000L, Attempt("id", "url").afterFailure(post, 1000).retryAt)
            assertEquals(59000L, retryAfterMillis("Thu, 1 Jan 1970 00:01:00 GMT", 1000))
            assertEquals(0L, retryAfterMillis("invalid"))
        }
    }

    @Test
    fun boundedRetriesLeaveAcceptedJobsAvailableForRefresh() {
        var attempt = Attempt("share", "url")
        val transient = ImportResponse(Stage.Retrying)
        for (seconds in listOf(30, 60, 120, 240, 480)) {
            attempt = attempt.afterFailure(transient, 0)
            assertEquals(seconds * 1000L, attempt.retryAt)
        }
        assertEquals(Stage.Failed, attempt.afterFailure(transient).stage)
        val accepted = attempt.copy(stage = Stage.Queued, recipeId = "job").afterFailure(transient)
        assertEquals(Stage.Queued, accepted.stage)
        assertEquals(true, accepted.paused)
    }

    @Test
    fun rejectsUnusableReceiptsAndMismatchedStatus() = runTest {
        MockWebServer().use { server ->
            val api = NorishApi()
            val connection = Connection(server.url("/"), "secret", true)
            server.enqueue(MockResponse().setBody("""{"status":"queued","recipeId":".."}"""))
            server.enqueue(MockResponse().setBody("""{"status":"completed","recipeId":"other"}"""))
            assertEquals(Stage.Unknown, api.importUrl(connection, "https://example.org/").stage)
            assertNull(api.status(connection, "job"))
        }
    }

    @Test
    fun enforceServerBoundaries() {
        listOf(
            "ftp://a",
            "https://a?q=test",
            "https://user:key@host",
            "https://",
            "https:///bad"
        ).forEach {
            assertNull(serverUrl(it))
        }
        assertEquals(
            "https://host:8080/path/",
            serverUrl(" https://host:8080/path/api/v1/ ").toString()
        )
        assertThrows(IllegalArgumentException::class.java) {
            Connection(requireNotNull(serverUrl("http://host")), "secret", false)
        }
    }

    @Test
    fun authenticatedSearchAcceptsEmptyLibrary() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"recipes":[],"total":0,"nextCursor":null}"""))
            val connection = Connection(server.url("/proxy/"), "test-key", true)
            assertNull(NorishApi().test(connection))
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/proxy/api/v1/recipes/search", request.path)
            assertEquals("test-key", request.getHeader("x-api-key"))
            assertEquals("""{"limit":1}""", request.body.readUtf8())
        }
    }

    @Test
    fun refusesLoginPagesErrorsAndRedirects() = runTest {
        MockWebServer().use { server ->
            val connection = Connection(server.url("/"), "secret", true)
            val api = NorishApi()
            server.enqueue(MockResponse().setBody("<html>Sign in</html>"))
            server.enqueue(MockResponse().setBody("{}"))
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/redirect"))
            server.enqueue(MockResponse().setResponseCode(403))
            repeat(4) { assertNotNull(api.test(connection)) }
            assertEquals(4, server.requestCount)
        }
    }
}
