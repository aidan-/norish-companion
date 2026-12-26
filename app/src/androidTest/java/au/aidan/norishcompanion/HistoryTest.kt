package au.aidan.norishcompanion

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import au.aidan.norishcompanion.data.Attempt
import au.aidan.norishcompanion.data.History
import au.aidan.norishcompanion.data.ImportResponse
import au.aidan.norishcompanion.data.ShareRecord
import au.aidan.norishcompanion.data.Stage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, History::class.java).build()
    private val dao = db.dao()
    private val url = "https://example.org/soup"
    private val other = "https://example.org/bread"
    private val record = ShareRecord("original", "$url $other", "$url\n$other")

    @After
    fun close() = db.close()

    @Test
    fun onlyOneWorkerCanClaimAnImportAndOnlyForItsOriginalConnection() = runBlocking {
        val attempt = Attempt(record.id, url)
        dao.create(record, listOf(attempt))
        assertEquals(0, dao.claim(attempt.id, "replacement"))
        val claims = List(3) { async { dao.claim(attempt.id, record.connectionId) } }.awaitAll()
        assertEquals(1, claims.sum())
        assertEquals(Stage.Sending, dao.find(attempt.id)?.stage)
        dao.remove(record.id)
        assertNull(dao.find(attempt.id))
        assertEquals(0, dao.claim(attempt.id, record.connectionId))
    }

    @Test
    fun staleChecksCannotReverseProgressOrResurrectDeletedHistory() = runBlocking {
        val job = Attempt(record.id, url, stage = Stage.Active, recipeId = "job")
        dao.create(record, listOf(job))
        val waiting = ImportResponse(Stage.Queued, "job")
        assertTrue(dao.applyStatus(job.id, waiting, pause = false))
        assertEquals(Stage.Active, dao.find(job.id)?.stage)
        assertFalse(dao.applyStatus(job.id, null, pause = true))
        assertTrue(dao.unfinished().isEmpty())
        val done = ImportResponse(Stage.Imported, "job", name = "Soup")
        assertFalse(dao.applyStatus(job.id, done, pause = false))
        assertFalse(dao.applyStatus(job.id, waiting, pause = false))
        assertEquals(Stage.Imported, dao.find(job.id)?.stage)
        dao.remove(record.id)
        assertFalse(dao.applyStatus(job.id, done, pause = false))
        assertNull(dao.find(job.id))
    }

    @Test
    fun authRecoveryPreservesQueuedJobIdsAndStopsOtherConnections() = runBlocking {
        val pending = Attempt(record.id, url)
        val job = Attempt(record.id, other, stage = Stage.Queued, recipeId = "job")
        dao.create(record, listOf(pending, job))
        dao.applyStatus(job.id, ImportResponse(Stage.Auth), pause = false)
        assertTrue(dao.needsAuth(record.connectionId))
        dao.resume("replacement")
        assertTrue(dao.unfinished().isEmpty())
        dao.resume(record.connectionId)
        assertEquals(Stage.Pending, dao.find(pending.id)?.stage)
        assertEquals(Stage.Queued, dao.find(job.id)?.stage)
        assertEquals("job", dao.find(job.id)?.recipeId)
        assertEquals(0, dao.claim(job.id, record.connectionId))
        dao.stop(record.connectionId)
        assertTrue(dao.unfinished().isEmpty())
        assertEquals(Stage.Stopped, dao.find(job.id)?.stage)
    }

    @Test
    fun doubleTapsOnlyCreateOneRetryAndOneSkippedSubmission() = runBlocking {
        val failed = Attempt(record.id, url, stage = Stage.Failed)
        dao.create(record, listOf(failed))
        assertNull(dao.sendSkipped(record.id, other, "replacement"))
        val retries = List(2) { async { dao.retry(failed) } }.awaitAll().filterNotNull()
        val sends = List(2) {
            async { dao.sendSkipped(record.id, other, record.connectionId) }
        }.awaitAll().filterNotNull()
        assertEquals(setOf(retries.single(), sends.single()), dao.unfinished().toSet())
        assertEquals(Stage.Failed, dao.find(failed.id)?.stage)
    }
}
