package au.aidan.norishcompanion

import au.aidan.norishcompanion.data.Connection
import au.aidan.norishcompanion.data.NorishApi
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
