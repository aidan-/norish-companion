package au.aidan.norishcompanion.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Entity
data class ShareRecord(
    val connectionId: String,
    val text: String,
    val detected: String,
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val created: Long = System.currentTimeMillis()
)

enum class Stage(val label: String) {
    Pending("Pending"),
    Sending("Sending"),
    Queued("Queued"),
    Active("Importing"),
    Imported("Imported"),
    Exists("Already imported"),
    InFlight("Import already in progress"),
    Auth("Authentication required"),
    Retrying("Retrying"),
    Failed("Failed"),
    Unknown("Outcome unknown"),
    Stopped("Connection changed")
}

@Entity(
    indices = [Index("shareId")],
    foreignKeys = [
        ForeignKey(
            entity = ShareRecord::class,
            parentColumns = ["id"],
            childColumns = ["shareId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class Attempt(
    val shareId: String,
    val url: String,
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val created: Long = System.currentTimeMillis(),
    val stage: Stage = Stage.Pending,
    val recipeId: String? = null,
    val name: String? = null,
    val note: String? = null,
    val paused: Boolean = false,
    @ColumnInfo(defaultValue = "0") val retryCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val retryAt: Long = 0
)

data class Entry(
    @Embedded val share: ShareRecord,
    @Relation(parentColumn = "id", entityColumn = "shareId") val attempts: List<Attempt>
)

@Dao
abstract class HistoryDao {
    @Transaction
    @Query("SELECT * FROM ShareRecord ORDER BY created DESC")
    abstract fun entries(): Flow<List<Entry>>

    @Query("SELECT * FROM Attempt WHERE id = :id")
    abstract suspend fun find(id: String): Attempt?

    @Query("SELECT connectionId FROM ShareRecord WHERE id = :shareId")
    abstract suspend fun owner(shareId: String): String?

    @Query(
        """UPDATE Attempt SET stage = 'Sending'
           WHERE id = :id AND stage IN ('Pending', 'Retrying') AND recipeId IS NULL
           AND shareId IN (SELECT id FROM ShareRecord WHERE connectionId = :connectionId)"""
    )
    abstract suspend fun claim(id: String, connectionId: String): Int

    @Query(
        """SELECT id FROM Attempt WHERE stage IN ('Pending','Retrying','Sending','Queued','Active')
           AND paused = 0"""
    )
    abstract suspend fun unfinished(): List<String>

    @Query(
        """SELECT EXISTS(SELECT 1 FROM Attempt JOIN ShareRecord ON shareId = ShareRecord.id
           WHERE connectionId = :owner AND stage = 'Auth')"""
    )
    abstract suspend fun needsAuth(owner: String): Boolean

    @Query(
        """UPDATE Attempt SET stage = 'Auth', paused = 0,
           note = 'Imports paused. Verify your API key in connection settings.'
           WHERE shareId IN (SELECT id FROM ShareRecord WHERE connectionId = :owner)
           AND (stage IN ('Pending','Retrying','Queued','Active') OR (id = :id AND stage = 'Sending'))"""
    )
    abstract suspend fun pauseForAuth(owner: String, id: String)

    @Query(
        """UPDATE Attempt SET stage = CASE WHEN recipeId IS NULL THEN 'Pending' ELSE 'Queued' END,
           note = NULL WHERE stage = 'Auth'
           AND shareId IN (SELECT id FROM ShareRecord WHERE connectionId = :owner)"""
    )
    abstract suspend fun resume(owner: String)

    @Query(
        """UPDATE Attempt SET stage = 'Stopped', paused = 0, note = 'Original connection unavailable.'
           WHERE stage IN ('Pending','Retrying','Queued','Active','Auth')
           AND shareId IN (SELECT id FROM ShareRecord WHERE connectionId = :owner)"""
    )
    abstract suspend fun stop(owner: String)

    @Insert
    protected abstract suspend fun insert(record: ShareRecord)

    @Insert
    protected abstract suspend fun insert(attempts: List<Attempt>)

    @Transaction
    open suspend fun create(record: ShareRecord, attempts: List<Attempt>) {
        insert(record)
        insert(attempts)
    }

    @Query(
        "SELECT * FROM Attempt WHERE shareId = :shareId AND url = :url ORDER BY created DESC, rowid DESC LIMIT 1"
    )
    protected abstract suspend fun latest(shareId: String, url: String): Attempt?

    @Query("SELECT detected FROM ShareRecord WHERE id = :shareId AND connectionId = :connectionId")
    protected abstract suspend fun detected(shareId: String, connectionId: String): String?

    @Transaction
    open suspend fun sendSkipped(shareId: String, url: String, connectionId: String): String? {
        val links = detected(shareId, connectionId) ?: return null
        if (url !in links.lineSequence() || latest(shareId, url) != null) return null
        val attempt = Attempt(shareId, url)
        insert(listOf(attempt))
        return attempt.id
    }

    @Transaction
    open suspend fun retry(attempt: Attempt): String? {
        val last = latest(attempt.shareId, attempt.url) ?: return null
        if (last.id != attempt.id || last.stage != Stage.Failed) return null
        val next = Attempt(last.shareId, last.url)
        insert(listOf(next))
        return next.id
    }

    @Update
    abstract suspend fun update(attempt: Attempt)

    // Manual and background checks can finish out of order. Never reopen a finished job.
    @Transaction
    open suspend fun applyStatus(id: String, result: ImportResponse?, pause: Boolean): Boolean {
        val current = find(id) ?: return false
        if (current.stage != Stage.Queued && current.stage != Stage.Active) return false
        if (result?.stage == Stage.Auth) {
            owner(current.shareId)?.let { pauseForAuth(it, id) }
            return false
        }
        if (result?.stage == Stage.Retrying) {
            val next = current.afterFailure(result)
            update(next)
            return !next.paused
        }
        val stage = when {
            result == null -> current.stage
            current.stage == Stage.Active && result.stage == Stage.Queued -> Stage.Active
            else -> result.stage
        }
        val waiting = stage == Stage.Active || stage == Stage.Queued
        val paused = waiting && pause
        update(
            current.copy(
                stage = stage,
                name = result?.name ?: current.name,
                paused = paused,
                retryAt = 0,
                retryCount = 0,
                note = when {
                    paused -> "Automatic checks paused. Refresh to check again."
                    result == null -> "Status unavailable. Checking again soon."
                    else -> result.note
                }
            )
        )
        return waiting && !paused
    }

    @Query("DELETE FROM ShareRecord WHERE :id IS NULL OR id = :id")
    abstract suspend fun remove(id: String?)
}

@Database(
    entities = [ShareRecord::class, Attempt::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)]
)
abstract class History : RoomDatabase() {
    abstract fun dao(): HistoryDao

    companion object {
        private var instance: History? = null

        @Synchronized
        fun open(context: Context): HistoryDao {
            val db = instance ?: Room.databaseBuilder(
                context.applicationContext,
                History::class.java,
                "history.db"
            ).build().also { instance = it }
            return db.dao()
        }
    }
}
