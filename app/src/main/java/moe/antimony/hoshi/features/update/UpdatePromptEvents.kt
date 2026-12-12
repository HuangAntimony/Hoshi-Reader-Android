package moe.antimony.hoshi.features.update

import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import moe.antimony.hoshi.R
import moe.antimony.hoshi.di.ApplicationScope
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import moe.antimony.hoshi.ui.UiText

@Singleton
internal class UpdatePromptEvents(
    scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    loadStartupRecord: suspend () -> UpdateDownloadRecord?,
) {
    @Inject constructor(
        @ApplicationScope scope: CoroutineScope,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
        downloads: Lazy<AndroidUpdateDownloadManager>,
    ) : this(scope, ioDispatcher, { downloads.get().prepareStartupRecord() })

    private val availableKey = MutableStateFlow<String?>(null)
    private val startup = scope.async(ioDispatcher) {
        try {
            loadStartupRecord()?.takeIf { it.status == UpdateDownloadRecordStatus.Available }?.promptKey()
        } catch (error: Exception) {
            recordUpdateStartupFailure(error)
            null
        }
    }

    suspend fun awaitStartup() {
        startup.await()
    }

    fun prompts(
        records: Flow<UpdateDownloadRecord?>,
        currentVersionName: String,
        fileExists: (String) -> Boolean,
    ): Flow<UpdateDownloadRecord?> = flow {
        val initialKey = startup.await()
        emitAll(combine(records, availableKey) { record, liveKey ->
            when {
                record == null -> null
                record.shouldPromptForAvailable(currentVersionName) ->
                    record.takeIf { it.promptKey() == initialKey || it.promptKey() == liveKey }
                record.shouldPromptForInstall(currentVersionName) && fileExists(record.fileName) -> record
                else -> null
            }
        })
    }.catch { error ->
        if (error !is Exception) throw error
        recordUpdateStartupFailure(error)
        emit(null)
    }.flowOn(ioDispatcher)

    fun notifyAvailable(update: AvailableUpdate) {
        availableKey.value = update.promptKey()
    }

    fun consumeAvailablePrompt(key: String) {
        availableKey.compareAndSet(key, null)
    }
}

internal suspend fun recordUpdateStartupFailure(error: Exception) {
    if (error is CancellationException) throw error
    currentCoroutineContext().ensureActive()
    ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.about_update_check_failed), error)
}
