package moe.antimony.hoshi.epub

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.ErrorDiagnosticEvents
import moe.antimony.hoshi.ui.UiText

internal const val METADATA_FILE_NAME = "metadata.json"

internal class BookMetadataReadException(root: File, cause: Exception) :
    IOException("Could not read ${root.name}/$METADATA_FILE_NAME", cause) {
    fun recordDuringDiscovery() {
        ErrorDiagnosticEvents.buffer.record(UiText.Resource(R.string.bookshelf_update_failed), this)
    }
}

/** Called on IO within the caller's storage transaction. Only a confirmed absence permits a new identity. */
internal fun Json.readBookMetadata(root: File): BookMetadata? {
    val file = root.resolve(METADATA_FILE_NAME)
    try {
        if (Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return null
        return decodeFromString(BookMetadata.serializer(), file.readText())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        throw BookMetadataReadException(root, failure)
    }
}

internal fun resolveBookCover(root: File, path: String?): File? {
    if (path.isNullOrBlank()) return null
    val archive = if (root.parentFile?.name == STATISTICS_ARCHIVE_DIRECTORY) "$STATISTICS_ARCHIVE_DIRECTORY/" else ""
    val name = path.substringAfterLast('/')
    if (path != "Books/$archive${root.name}/$name") return null
    val directory = root.canonicalFile
    return directory.resolve(name).canonicalFile.takeIf { it.parentFile == directory && it.isFile }
}

// Only discovery may skip a damaged book. Mutations and sync require its previous identity.
internal inline fun <T> discoverBook(read: () -> T): T? = try {
    read()
} catch (error: BookMetadataReadException) {
    error.recordDuringDiscovery()
    null
}
