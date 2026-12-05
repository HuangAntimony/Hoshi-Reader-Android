package moe.antimony.hoshi.epub

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** One bulk shelf read. Only a count from a successfully decoded, byte-identical BookInfo is reusable. */
internal class BookInfoCountCache(private val file: File) {
    @Serializable
    private data class Entry(val digest: String, val count: Int)

    private val digest = MessageDigest.getInstance("SHA-256")
    private val previous = try {
        if (file.isFile) Json.decodeFromString<Map<String, Entry>>(file.readText()) else emptyMap()
    } catch (_: IOException) {
        emptyMap()
    } catch (_: SerializationException) {
        emptyMap()
    }
    private val current = mutableMapOf<String, Entry>()

    fun read(folder: String, bytes: ByteArray, decode: () -> BookInfo): Int {
        val hash = java.util.Base64.getEncoder().encodeToString(digest.digest(bytes))
        val entry = previous[folder]?.takeIf { it.digest == hash } ?: Entry(hash, decode().characterCount)
        current[folder] = entry
        return entry.count
    }

    fun finish() {
        if (current == previous) return
        try {
            writeBookJson(file, Json.encodeToString(current.toMap()))
        } catch (_: IOException) {
            // Eviction or a full cache volume must not prevent the library from opening.
        }
    }
}
