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

class ImportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        private val slots = Semaphore(3)
        private val api = NorishApi()

        fun schedule(context: Context, id: String) {
            val request = OneTimeWorkRequestBuilder<ImportWorker>()
                .setInputData(workDataOf("attempt" to id))
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(id, ExistingWorkPolicy.KEEP, request)
        }
    }

    override suspend fun doWork(): Result = slots.withPermit {
        withContext(Dispatchers.IO) { process() }
    }

    private suspend fun process(): Result {
        val dao = History.open(applicationContext)
        val id = inputData.getString("attempt") ?: return Result.failure()
        var attempt = dao.find(id) ?: return Result.success()
        if (attempt.stage == Stage.Sending) {
            // The process stopped mid-POST. Replaying it could import the same recipe twice.
            dao.update(
                attempt.copy(stage = Stage.Unknown, note = "Check Norish before trying again.")
            )
            return Result.success()
        }
        if (attempt.stage !in
            setOf(Stage.Pending, Stage.Queued, Stage.Active)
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
        if (attempt.stage == Stage.Pending) {
            dao.update(attempt.copy(stage = Stage.Sending))
            if (dao.find(id) == null) return Result.success()
            val result = api.importUrl(connection, attempt.url)
            attempt = attempt.copy(
                stage = result.stage,
                recipeId = result.recipeId,
                name = result.name,
                note = result.note
            )
            dao.update(attempt)
            if (attempt.stage != Stage.Queued) return Result.success()
        }
        val recipeId = attempt.recipeId ?: return Result.failure()
        val result = api.status(connection, recipeId)
        val stage = result?.stage ?: attempt.stage
        val waiting = stage == Stage.Active || stage == Stage.Queued
        val paused = waiting && runAttemptCount >= 6
        dao.update(
            attempt.copy(
                stage = stage,
                name = result?.name,
                paused = paused,
                note = when {
                    paused -> "Automatic checks paused. Refresh to check again."
                    result == null -> "Status unavailable. Checking again soon."
                    else -> result.note
                }
            )
        )
        return if (waiting && !paused) Result.retry() else Result.success()
    }
}
