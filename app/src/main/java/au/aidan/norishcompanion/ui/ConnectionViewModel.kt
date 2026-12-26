package au.aidan.norishcompanion.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import au.aidan.norishcompanion.data.Attempt
import au.aidan.norishcompanion.data.Connection
import au.aidan.norishcompanion.data.CredentialStore
import au.aidan.norishcompanion.data.History
import au.aidan.norishcompanion.data.ImportWorker
import au.aidan.norishcompanion.data.NorishApi
import au.aidan.norishcompanion.data.ShareRecord
import au.aidan.norishcompanion.data.Stage
import au.aidan.norishcompanion.data.extractLinks
import au.aidan.norishcompanion.data.serverUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { Loading, Connect, History, Settings }

data class ShareReview(
    val text: String,
    val links: List<String> = extractLinks(text),
    val selected: Set<String> = setOfNotNull(links.singleOrNull()),
    val saving: Boolean = false,
    val recordId: String? = null,
    val error: String? = null
) {
    val submitted get() = saving || recordId != null
}

data class Form(
    val screen: Screen = Screen.Connect,
    val address: String = "",
    val key: String = "",
    val http: Boolean = false,
    val busy: Boolean = false,
    val verified: Connection? = null,
    val error: String? = null,
    val canResume: Boolean = false,
    val resumeWithKey: Boolean = false
) {
    val server = serverUrl(address)
    val canTest = server != null && (server.isHttps || http) && key.isNotBlank() && !busy

    override fun toString() = "Form(screen=$screen)"
}

class ConnectionViewModel(application: Application) : AndroidViewModel(application) {
    private val store = CredentialStore(application)
    private val api = NorishApi()
    private val state = MutableStateFlow(Form(Screen.Loading))
    val form = state.asStateFlow()
    private var saved: Connection? = null
    private val dao = History.open(application)
    val history = dao.entries().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val connectionId get() = saved?.id
    private val pending = ArrayDeque<String>()
    private val review = MutableStateFlow<ShareReview?>(null)
    val share = review.asStateFlow()

    fun receive(text: String) {
        if (review.value == null) review.value = ShareReview(text) else pending.addLast(text)
    }

    fun select(links: Set<String>) {
        val current = review.value ?: return
        if (!current.submitted) {
            review.value =
                current.copy(selected = current.links.intersect(links))
        }
    }

    fun submit() {
        val current = review.value ?: return
        val connection = saved ?: return
        if (current.submitted || current.selected.isEmpty()) return
        val record = ShareRecord(connection.id, current.text, current.links.joinToString("\n"))
        val attempts = current.selected.map { Attempt(record.id, it) }
        review.value = current.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                dao.create(record, attempts)
            } catch (_: android.database.sqlite.SQLiteException) {
                review.value = current.copy(error = "Could not save history. Check device storage.")
                return@launch
            }
            attempts.forEach { schedule(it.id) }
            review.value = current.copy(recordId = record.id, error = null)
        }
    }

    private fun schedule(id: String) = ImportWorker.schedule(getApplication(), id)

    fun sendSkipped(shareId: String, url: String) {
        val connectionId = saved?.id ?: return
        viewModelScope.launch {
            dao.sendSkipped(shareId, url, connectionId)?.let(::schedule)
        }
    }

    fun retry(attempt: Attempt) {
        viewModelScope.launch {
            if (dao.owner(attempt.shareId) == saved?.id) dao.retry(attempt)?.let(::schedule)
        }
    }

    fun refresh(attempt: Attempt) {
        if (attempt.paused) schedule(attempt.id)
    }

    suspend fun refreshHistory(): Boolean = coroutineScope {
        val connection = saved ?: return@coroutineScope false
        if (dao.needsAuth(connection.id)) return@coroutineScope false
        val jobs = history.value.filter { it.share.connectionId == connection.id }
            .flatMap { it.attempts }
            .filter {
                it.recipeId != null &&
                    it.retryAt <= System.currentTimeMillis() &&
                    (it.stage == Stage.Queued || it.stage == Stage.Active)
            }
        var success = true
        for (batch in jobs.chunked(3)) {
            if (dao.needsAuth(connection.id)) return@coroutineScope false
            val results = batch.map { attempt ->
                async {
                    val result = api.status(
                        connection,
                        requireNotNull(attempt.recipeId),
                        waitSeconds = 0
                    )
                    val waiting = dao.applyStatus(attempt.id, result, pause = false)
                    if (waiting) schedule(attempt.id)
                    result != null && result.stage != Stage.Auth && result.stage != Stage.Retrying
                }
            }.awaitAll()
            if (false in results) success = false
        }
        success
    }

    fun deleteHistory(id: String?) {
        viewModelScope.launch { dao.remove(id) }
    }

    fun dismissShare() {
        if (review.value?.saving != true) {
            review.value = pending.removeFirstOrNull()?.let { ShareReview(it) }
        }
    }

    init {
        // Recover the small window between the Room commit and WorkManager enqueue.
        viewModelScope.launch { dao.unfinished().forEach(::schedule) }
        viewModelScope.launch {
            try {
                saved = withContext(Dispatchers.IO) { store.read() }
                home()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.value =
                    Form(error = "Could not unlock the saved connection. Please reconnect.")
            }
        }
    }

    fun home() {
        state.value = if (saved == null) Form() else Form(Screen.History)
    }

    fun settings() {
        val current = saved ?: return
        state.value =
            Form(Screen.Settings, current.server.toString(), current.key, current.allowHttp)
    }

    fun edit(
        address: String = state.value.address,
        key: String = state.value.key,
        http: Boolean = state.value.http
    ) {
        val old = state.value
        if (old.busy) return
        // Never carry the stored key or HTTP consent over to a different server.
        val changed = address != old.address
        val clearKey = changed && old.screen == Screen.Settings && old.key == saved?.key
        state.value = Form(old.screen, address, if (clearKey) "" else key, !changed && http)
    }

    fun test() {
        val draft = state.value
        if (!draft.canTest) return
        val key = draft.key.trim()
        if (key.any { it !in '!'..'~' }) {
            state.value = draft.copy(error = "Check the API key for spaces or invalid characters.")
            return
        }
        val connection = saved?.takeIf { it.server == draft.server && it.key == key }
            ?: Connection(requireNotNull(draft.server), key, draft.http)
        state.value = draft.copy(busy = true, verified = null, error = null)
        viewModelScope.launch {
            val error = api.test(connection)
            val old = saved
            val canResume = error == null &&
                old != null &&
                old.server == connection.server &&
                old.id != connection.id &&
                dao.needsAuth(old.id)
            state.value = draft.copy(
                verified = connection.takeIf { error == null },
                error = error,
                canResume = canResume,
                resumeWithKey = false
            )
        }
    }

    fun resumeWithKey(enabled: Boolean) {
        val draft = state.value
        if (draft.canResume && !draft.busy) state.value = draft.copy(resumeWithKey = enabled)
    }

    fun denied() {
        state.value =
            state.value.copy(
                error = "Allow local network access in Android app settings to reach this server.",
                verified = null
            )
    }

    fun save(disconnect: Boolean = false) {
        val draft = state.value
        if (draft.busy) return
        val old = saved
        val connection = when {
            disconnect -> null
            draft.verified == null -> return
            draft.canResume && draft.resumeWithKey && old?.server == draft.verified.server ->
                Connection(old.server, draft.verified.key, draft.verified.allowHttp, old.id)
            else -> draft.verified
        }
        state.value = draft.copy(busy = true)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { store.save(connection) }
                saved = connection
                if (old != null && old.id != connection?.id) dao.stop(old.id)
                if (connection != null) {
                    dao.resume(connection.id)
                    dao.unfinished().forEach(::schedule)
                }
                home()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.value = draft.copy(error = "Could not update secure storage. Try again.")
            }
        }
    }
}
