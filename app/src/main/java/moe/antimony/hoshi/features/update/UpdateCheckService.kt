package moe.antimony.hoshi.features.update

import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import moe.antimony.hoshi.di.CurrentVersionName

internal sealed interface UpdateDownloadStatus {
    data object None : UpdateDownloadStatus
    data class Downloading(val downloadId: Long) : UpdateDownloadStatus
    data class Downloaded(val file: File) : UpdateDownloadStatus
}

internal interface UpdateDownloadController {
    suspend fun statusFor(update: AvailableUpdate): UpdateDownloadStatus
    suspend fun enqueue(update: AvailableUpdate): Long
}

internal sealed interface UpdateCheckOutcome {
    data object UpToDate : UpdateCheckOutcome
    data object NoInstallableAsset : UpdateCheckOutcome
    data class Skipped(val update: AvailableUpdate) : UpdateCheckOutcome
    data class Available(val update: AvailableUpdate) : UpdateCheckOutcome
    data class DownloadStarted(val update: AvailableUpdate, val downloadId: Long) : UpdateCheckOutcome
    data class DownloadInProgress(val update: AvailableUpdate, val downloadId: Long) : UpdateCheckOutcome
    data class DownloadAlreadyFinished(val update: AvailableUpdate, val file: File) : UpdateCheckOutcome
}

@Singleton
internal class UpdateCheckService @Inject constructor(
    @param:CurrentVersionName
    private val currentVersionName: String,
    private val releaseRepository: ReleaseUpdateRepository,
    private val downloadController: UpdateDownloadController,
    private val updateStore: UpdateDownloadStore,
    private val updatePromptEvents: UpdatePromptEvents,
) {
    suspend fun check(
        ignoreSkipped: Boolean = false,
        notifyAvailable: Boolean = false,
    ): UpdateCheckOutcome {
        val release = releaseRepository.latestRelease()
        val releaseVersion = AppVersion.parse(release.tagName) ?: return UpdateCheckOutcome.NoInstallableAsset
        val currentVersion = AppVersion.parse(currentVersionName) ?: return UpdateCheckOutcome.UpToDate
        if (releaseVersion <= currentVersion) return UpdateCheckOutcome.UpToDate
        val update = release.availableUpdateOrNull(currentVersionName, releaseRepository.supportedAbis)
            ?: return UpdateCheckOutcome.NoInstallableAsset
        // A manual check must never become the process-start notification.
        updatePromptEvents.awaitStartup()
        return when (val status = downloadController.statusFor(update)) {
            is UpdateDownloadStatus.Downloaded -> UpdateCheckOutcome.DownloadAlreadyFinished(update, status.file)
            is UpdateDownloadStatus.Downloading -> UpdateCheckOutcome.DownloadInProgress(update, status.downloadId)
            UpdateDownloadStatus.None -> {
                val record = updateStore.load()?.takeIf { it.matches(update) }
                if (record?.status == UpdateDownloadRecordStatus.Skipped && !ignoreSkipped) {
                    return UpdateCheckOutcome.Skipped(update)
                }
                if (record?.status != UpdateDownloadRecordStatus.Skipped &&
                    record?.status != UpdateDownloadRecordStatus.Failed
                ) {
                    updateStore.saveAvailable(update)
                    if (notifyAvailable) {
                        updatePromptEvents.notifyAvailable(update)
                    }
                }
                UpdateCheckOutcome.Available(update)
            }
        }
    }

    suspend fun download(update: AvailableUpdate): UpdateCheckOutcome.DownloadStarted =
        UpdateCheckOutcome.DownloadStarted(update, downloadController.enqueue(update))
}
