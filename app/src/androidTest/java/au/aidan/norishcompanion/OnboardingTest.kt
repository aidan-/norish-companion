package au.aidan.norishcompanion

import android.content.Intent
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.platform.app.InstrumentationRegistry
import au.aidan.norishcompanion.data.CredentialStore
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class OnboardingTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun awaitText(label: String) {
        compose.waitUntil(10000) {
            compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun click(label: String) =
        compose.onNodeWithText(label).performScrollTo().performClick()

    @Test
    fun connectAndDisconnect() {
        val store = CredentialStore(InstrumentationRegistry.getInstrumentation().targetContext)
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"recipes":[],"total":0,"nextCursor":null}"""))
            awaitText("Server URL")
            val recipe = "https://example.org/soup?vegan=true"
            compose.runOnIdle {
                compose.activity.startActivity(
                    Intent(Intent.ACTION_SEND).apply {
                        setPackage(compose.activity.packageName)
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Dinner: $recipe or https://example.org/other")
                    }
                )
            }
            compose.onNodeWithText("Server URL").performTextInput("http://127.0.0.1:${server.port}")
            compose.onNodeWithText("API key").performTextInput("test-key")
            compose.onNodeWithText("Test connection").assertIsNotEnabled()
            compose.onNode(androidx.compose.ui.test.isToggleable()).performScrollTo().performClick()
            click("Test connection")
            awaitText("Connected successfully")
            click("Save and continue")
            awaitText("Which links are recipes?")
            compose.onNodeWithText("Import selected (0)").assertIsNotEnabled()
            compose.onNodeWithText(recipe).performClick()
            compose.activityRule.scenario.recreate()
            awaitText("Import selected (1)")
            assertEquals(1, server.requestCount)
            server.enqueue(MockResponse().setBody("""{"status":"queued","recipeId":"test-id"}"""))
            server.enqueue(MockResponse().setBody("""{"status":"active","recipeId":"test-id"}"""))
            compose.onNodeWithText("Import selected (1)").performClick()
            awaitText("Done")
            compose.onNodeWithText("Done").performClick()
            awaitText("Importing")
            assertEquals(3, server.requestCount)
            server.takeRequest()
            val request = server.takeRequest()
            assertEquals("/api/v1/recipes/import/url", request.path)
            assertEquals("test-key", request.getHeader("x-api-key"))
            assertEquals("""{"url":"$recipe"}""", request.body.readUtf8())
            assertEquals("/api/v1/recipes/import/status/test-id?wait=5", server.takeRequest().path)
            server.enqueue(MockResponse().setBody("""{"status":"failed","recipeId":"test-id"}"""))
            compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
            awaitText("Failed")
            val refresh = server.takeRequest()
            assertEquals("GET", refresh.method)
            assertEquals("/api/v1/recipes/import/status/test-id?wait=0", refresh.path)
            compose.activityRule.scenario.recreate()
            awaitText("Failed")
            compose.onNodeWithText("Failed").performClick()
            awaitText("Dinner: $recipe or https://example.org/other")
            awaitText("Skipped")
            awaitText("https://example.org/other")
            server.enqueue(MockResponse().setBody("""{"status":"exists","recipeId":"other"}"""))
            compose.onNodeWithContentDescription(
                "Send skipped link"
            ).performScrollTo().performClick()
            awaitText("Already imported")
            assertEquals(
                """{"url":"https://example.org/other"}""",
                server.takeRequest().body.readUtf8()
            )
            server.enqueue(MockResponse().setBody("""{"status":"queued","recipeId":"retry"}"""))
            val status = """{"status":"completed","recipeId":"retry","recipe":{"name":"Soup"}}"""
            server.enqueue(MockResponse().setBody(status))
            compose.onNodeWithContentDescription("Retry").performScrollTo().performClick()
            awaitText("Imported")
            awaitText("Soup")
            click("Show 2 attempts")
            awaitText("Failed")
            assertEquals(7, server.requestCount)
            compose.onNodeWithText("Delete entry").performClick()
            compose.onNodeWithText("Delete").performClick()
            awaitText("Share a recipe")
            assertEquals("test-key", runBlocking { store.read()?.key })
            compose.onNodeWithContentDescription("Connection settings").performClick()
            click("Disconnect")
            compose.onAllNodes(hasText("Disconnect"))[1].performClick()
            awaitText("Save and continue")
            assertNull(runBlocking { store.read() })
        }
    }
}
