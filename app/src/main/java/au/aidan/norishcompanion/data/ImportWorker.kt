package au.aidan.norishcompanion.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val MAX_RETRIES = 5

internal fun Attempt.afterFailure(
    result: ImportResponse,
    now: Long = System.currentTimeMillis()
): Attempt {
    val submitting = recipeId == null
    val reason = result.note ?: "Connection interrupted."
    if (retryCount >= MAX_RETRIES) {
        return copy(
            stage = if (submitting) Stage.Failed else stage,
            paused = !submitting,
            note = "$reason Automatic retries exhausted.",
            retryAt = 0
        )
    }
    val delay = maxOf(30_000L shl retryCount, result.retryAfter)
    return copy(
        stage = if (submitting) Stage.Retrying else stage,
        retryCount = retryCount + 1,
        retryAt = now + delay.coerceAtMost(Long.MAX_VALUE - now),
        note = "$reason Retry ${retryCount + 1} of $MAX_RETRIES scheduled."
    )
}

class ImportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        private val slots = Semaphore(3)
        private val api = NorishApi()

        private fun request(id: String, delay: Long = 0) = OneTimeWorkRequestBuilder<ImportWorker>()
            .setInputData(workDataOf("attempt" to id))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            .build()

        fun schedule(context: Context, id: String) {
            WorkManager.getInstance(
                context
            ).enqueueUniqueWork(id, ExistingWorkPolicy.KEEP, request(id))
        }
    }

    // Persist the successor before completing this worker. KEEP still protects cold-start recovery.
    private fun defer(attempt: Attempt): Result {
        val delay = (attempt.retryAt - System.currentTimeMillis()).coerceIn(
            0,
            TimeUnit.DAYS.toMillis(1)
        )
        WorkManager.getInstance(applicationContext).enqueueUniqueWork(
            attempt.id,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request(attempt.id, delay)
        ).result.get()
        return Result.success()
    }

    override suspend fun doWork(): Result = slots.withPermit {
        withContext(Dispatchers.IO) { process() }
    }

    private suspend fun process(): Result {
        val dao = History.open(applicationContext)
        val id = inputData.getString("attempt") ?: return Result.failure()
        var attempt = dao.find(id) ?: return Result.success()
        if (attempt.stage !in
            setOf(Stage.Pending, Stage.Sending, Stage.Retrying, Stage.Queued, Stage.Active)
        ) {
            return Result.success()
        }
        val connection = try {
            CredentialStore(applicationContext).read()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (runAttemptCount < 3) return Result.retry()
            null
        }
        if (connection == null || connection.id != dao.owner(attempt.shareId)) {
            dao.update(
                attempt.copy(stage = Stage.Stopped, note = "Original connection unavailable.")
            )
            return Result.success()
        }
        if (dao.needsAuth(connection.id)) {
            dao.pauseForAuth(connection.id, id)
            return Result.success()
        }
        if (attempt.retryAt > System.currentTimeMillis()) return defer(attempt)
        if (attempt.stage == Stage.Sending) {
            // A previous process stopped mid-request. Norish deduplicates by URL.
            val next = attempt.afterFailure(ImportResponse(Stage.Retrying))
            dao.update(next)
            return if (next.stage == Stage.Retrying) defer(next) else Result.success()
        }
        if (attempt.stage == Stage.Pending || attempt.stage == Stage.Retrying) {
            if (dao.claim(id, connection.id) != 1) return Result.success()
            val result = api.importUrl(connection, attempt.url)
            if (result.stage == Stage.Auth) {
                dao.pauseForAuth(connection.id, id)
                return Result.success()
            }
            if (result.stage == Stage.Retrying) {
                val next = attempt.afterFailure(result)
                dao.update(next)
                return if (next.stage == Stage.Retrying) defer(next) else Result.success()
            }
            attempt = attempt.copy(
                stage = result.stage,
                recipeId = result.recipeId,
                name = result.name,
                retryAt = 0,
                retryCount = 0,
                note = result.note
            )
            dao.update(attempt)
            if (attempt.stage != Stage.Queued) return Result.success()
        }
        val recipeId = attempt.recipeId ?: return Result.failure()
        val result = api.status(connection, recipeId)
        val keepChecking = dao.applyStatus(id, result, pause = runAttemptCount >= 6)
        if (keepChecking && result?.stage == Stage.Retrying) {
            return defer(dao.find(id) ?: return Result.success())
        }
        return if (keepChecking) Result.retry() else Result.success()
    }
}
