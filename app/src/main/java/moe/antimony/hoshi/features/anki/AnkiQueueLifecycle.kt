package moe.antimony.hoshi.features.anki

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import moe.antimony.hoshi.R
import moe.antimony.hoshi.di.ApplicationScope
import moe.antimony.hoshi.profiles.ProfileRepository
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import moe.antimony.hoshi.ui.UiText

@Singleton
internal class AnkiQueueLifecycle @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val scope: CoroutineScope,
    private val repository: AnkiRepository,
    private val profiles: ProfileRepository,
) {
    fun register(lifecycle: Lifecycle = ProcessLifecycleOwner.get().lifecycle) {
        val foreground = MutableStateFlow(false)
        val requests = Channel<Unit>(Channel.CONFLATED)
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                requests.trySend(Unit)
            }
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                foreground.value = true
                connectivity.registerDefaultNetworkCallback(callback)
                requests.trySend(Unit)
            }

            override fun onStop(owner: LifecycleOwner) {
                foreground.value = false
                connectivity.unregisterNetworkCallback(callback)
                requests.trySend(Unit)
            }
        })
        scope.launch { repository.requestedSends.collect { requests.trySend(Unit) } }
        scope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.profileSettings.map { it.connectionTarget }.distinctUntilChanged().retryWhen { error, _ ->
                    if (error is CancellationException) throw error
                    ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.settings_load_failed), error)
                    delay(30_000)
                    true
                }.collect { requests.trySend(Unit) }
            }
        }
        scope.launch {
            profiles.state.map { state -> state.profiles.map { it.id }.toSet() }.distinctUntilChanged().collect {
                try {
                    repository.removeQueuedNotesForDeletedProfiles {
                        // An unreadable profile index can fall back to the default profile.
                        // Keep pending notes while their original profile directory still exists.
                        profiles.profilesDirectory.list()?.let { directories ->
                            profiles.state.value.profiles.map { it.id }.toSet() + directories
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.anki_operation_failed), error)
                }
            }
        }
        scope.launch {
            for (request in requests) {
                var backoff = 15_000L
                while (foreground.value && send { foreground.value }) {
                    val requested = withTimeoutOrNull(backoff) { requests.receive() }
                    backoff = if (requested == null) (backoff * 2).coerceAtMost(120_000L) else 15_000L
                }
            }
        }
    }

    private suspend fun send(isForeground: () -> Boolean): Boolean = try {
        repository.sendQueuedNotes(checkConnectionWhenEmpty = true, isForeground = isForeground)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.anki_operation_failed), error)
        false
    }
}
