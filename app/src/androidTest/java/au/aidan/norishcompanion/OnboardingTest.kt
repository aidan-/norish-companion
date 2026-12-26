package au.aidan.norishcompanion

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
            compose.onNodeWithText("Server URL").performTextInput("http://127.0.0.1:${server.port}")
            compose.onNodeWithText("API key").performTextInput("test-key")
            compose.onNodeWithText("Test connection").assertIsNotEnabled()
            compose.onNode(androidx.compose.ui.test.isToggleable()).performScrollTo().performClick()
            click("Test connection")
            awaitText("Connected successfully")
            click("Save and continue")
            awaitText("No imports yet")
            assertEquals("test-key", runBlocking { store.read()?.key })
            click("Connection settings")
            click("Disconnect")
            compose.onAllNodes(hasText("Disconnect"))[1].performClick()
            awaitText("Save and continue")
            assertNull(runBlocking { store.read() })
        }
    }
}
