package au.aidan.norishcompanion.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import au.aidan.norishcompanion.data.Connection
import au.aidan.norishcompanion.data.CredentialStore
import au.aidan.norishcompanion.data.NorishApi
import au.aidan.norishcompanion.data.serverUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { Loading, Connect, History, Settings }

data class Form(
    val screen: Screen = Screen.Connect,
    val address: String = "",
    val key: String = "",
    val http: Boolean = false,
    val busy: Boolean = false,
    val verified: Connection? = null,
    val error: String? = null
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

    init {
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
        val connection = Connection(requireNotNull(draft.server), key, draft.http)
        state.value = draft.copy(busy = true, verified = null, error = null)
        viewModelScope.launch {
            val error = api.test(connection)
            state.value = draft.copy(verified = connection.takeIf { error == null }, error = error)
        }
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
        val connection = if (disconnect) null else draft.verified ?: return
        state.value = draft.copy(busy = true)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { store.save(connection) }
                saved = connection
                home()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.value = draft.copy(error = "Could not update secure storage. Try again.")
            }
        }
    }
}
