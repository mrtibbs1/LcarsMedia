package com.lcars.media.sync

import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Controls playback on another LCARS device: this device acts as its remote. */
class RemoteController(private val scope: CoroutineScope) {
    private val client = SyncClient()

    private val _target = MutableStateFlow<RemoteDevice?>(null)
    val target: StateFlow<RemoteDevice?> = _target.asStateFlow()

    private val _state = MutableStateFlow<RemoteState?>(null)
    val state: StateFlow<RemoteState?> = _state.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _library = MutableStateFlow<List<RemoteItem>>(emptyList())
    val library: StateFlow<List<RemoteItem>> = _library.asStateFlow()

    private val _playlists = MutableStateFlow<List<PlaylistSummary>>(emptyList())
    val playlists: StateFlow<List<PlaylistSummary>> = _playlists.asStateFlow()

    private var pollJob: Job? = null
    private var debounceJob: Job? = null

    /** For drags (volume): send only the last value after a short pause. */
    fun commandDebounced(action: String, value: Long) {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(150)
            command(action, value)
        }
    }

    fun select(device: RemoteDevice) {
        _target.value = device
        _state.value = null
        _error.value = null
        _library.value = emptyList()
        _playlists.value = emptyList()
        startPolling()
        refreshLibrary()
    }

    fun release() {
        _target.value = null
        stopPolling()
    }

    /** Refresh the target's now-playing once a second while the Remote screen is open. */
    fun startPolling() {
        pollJob?.cancel()
        val device = _target.value ?: return
        pollJob = scope.launch {
            while (isActive && _target.value == device) {
                attempt { _state.value = client.remoteState(device) }
                delay(1_000)
            }
        }
    }

    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    fun refreshLibrary() {
        val device = _target.value ?: return
        scope.launch {
            attempt {
                _library.value = client.remoteLibrary(device)
                _playlists.value = client.playlists(device).filter { !it.deleted }
            }
        }
    }

    fun command(action: String, value: Long = 0) {
        val device = _target.value ?: return
        scope.launch {
            attempt {
                client.remoteCommand(device, RemoteCommand(action, value))
                _state.value = client.remoteState(device)
            }
        }
    }

    fun play(items: List<RemoteItem>, index: Int) {
        val device = _target.value ?: return
        scope.launch {
            attempt {
                client.remotePlay(device, RemotePlay(items.map { it.id }, index))
                _state.value = client.remoteState(device)
            }
        }
    }

    fun playPlaylist(id: String, shuffle: Boolean) {
        val device = _target.value ?: return
        scope.launch {
            attempt {
                client.remotePlayPlaylist(device, RemotePlayPlaylist(id, shuffle))
                _state.value = client.remoteState(device)
            }
        }
    }

    private suspend fun attempt(block: suspend () -> Unit) {
        try {
            block()
            _error.value = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: ClientRequestException) {
            _error.value = if (e.response.status == HttpStatusCode.Forbidden) {
                "Remote control is switched off on that device"
            } else {
                "Request refused (${e.response.status.value})"
            }
        } catch (e: Exception) {
            _error.value = "No response from device"
        }
    }
}
