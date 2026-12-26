package au.aidan.norishcompanion

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import au.aidan.norishcompanion.data.Attempt
import au.aidan.norishcompanion.data.Connection
import au.aidan.norishcompanion.data.CredentialStore
import au.aidan.norishcompanion.data.History
import au.aidan.norishcompanion.data.ImportWorker
import au.aidan.norishcompanion.data.ShareRecord
import au.aidan.norishcompanion.data.Stage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RecoveryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule val migration = MigrationTestHelper(instrumentation, History::class.java)

    @Test
    fun existingQueuedRecipesKeepTheirJobId() {
        val name = "migration-test.db"
        migration.createDatabase(name, 1).apply {
            execSQL("INSERT INTO ShareRecord VALUES ('owner','text','url','share',123)")
            execSQL(
                """INSERT INTO Attempt (shareId,url,id,created,stage,recipeId,paused)
                       VALUES ('share','url','attempt',123,'Queued','job',0)"""
            )
            close()
        }
        migration.runMigrationsAndValidate(name, 2, true).apply {
            query("SELECT recipeId,retryCount,retryAt FROM Attempt").use {
                assertTrue(it.moveToFirst())
                assertEquals("job", it.getString(0))
                assertEquals(0, it.getInt(1))
                assertEquals(0L, it.getLong(2))
            }
            close()
        }
    }

    @Test
    fun workManagerRetriesOnceAfterOutageThenStopsOnConflict() = runBlocking {
        val context = instrumentation.targetContext
        val store = CredentialStore(context)
        check(store.read() == null) { "Run on a clean emulator" }
        val dao = History.open(context)
        MockWebServer().use { server ->
            val connection = Connection(server.url("/"), "sample-key", true)
            val url = "https://example.org/recipe"
            val share = ShareRecord(connection.id, url, url)
            val attempt = Attempt(share.id, url)
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setResponseCode(409))
            try {
                store.save(connection)
                dao.create(share, listOf(attempt))
                ImportWorker.schedule(context, attempt.id)
                withTimeout(90000) {
                    suspend fun awaitStage(stage: Stage) = dao.entries().first { entries ->
                        entries.any {
                            it.share.id == share.id && it.attempts.single().stage == stage
                        }
                    }
                    awaitStage(Stage.Retrying)
                    assertEquals(1, server.requestCount)
                    awaitStage(Stage.InFlight)
                }
                assertEquals(2, server.requestCount)
                assertEquals(
                    server.takeRequest().body.readUtf8(),
                    server.takeRequest().body.readUtf8()
                )
                assertTrue(attempt.id !in dao.unfinished())
            } finally {
                dao.remove(share.id)
                store.save(null)
            }
        }
    }
}
