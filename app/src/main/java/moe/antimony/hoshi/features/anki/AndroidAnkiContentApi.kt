package moe.antimony.hoshi.features.anki

import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import com.ichi2.anki.FlashCardsContract
import java.lang.SecurityException
import java.math.BigInteger
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException

class AndroidAnkiContentApi(
    context: Context,
    private val client: AnkiDroidClient = AnkiDroidClient.AnkiDroid,
    private val resolveProviderPackage: (String) -> String? = { authority ->
        context.applicationContext.packageManager.resolveContentProvider(authority, 0)?.packageName
    },
) : AnkiContentApi {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private fun contentUri(path: String): Uri = "content://${client.authority}/$path".toUri()

    override fun deckList(): Map<Long, String> =
        readAnkiApi(AnkiFetchFailure.DeckListUnavailable) {
            val cursor = resolver.query(contentUri("decks"), null, null, null, null)
                ?: throw AnkiFetchException(AnkiFetchFailure.DeckListUnavailable)
            cursor.use {
                buildMap {
                    while (it.moveToNext()) put(
                        it.getLong(it.getColumnIndexOrThrow(FlashCardsContract.Deck.DECK_ID)),
                        it.getString(it.getColumnIndexOrThrow(FlashCardsContract.Deck.DECK_NAME)),
                    )
                }
            }
        }

    override fun modelList(): Map<Long, String> =
        readAnkiApi(AnkiFetchFailure.ModelListUnavailable) {
            val cursor = resolver.query(contentUri("models"), null, null, null, null)
                ?: throw AnkiFetchException(AnkiFetchFailure.ModelListUnavailable)
            cursor.use {
                buildMap {
                    while (it.moveToNext()) put(
                        it.getLong(it.getColumnIndexOrThrow(FlashCardsContract.Model._ID)),
                        it.getString(it.getColumnIndexOrThrow(FlashCardsContract.Model.NAME)),
                    )
                }
            }
        }

    override fun fieldList(modelId: Long): List<String> =
        readAnkiApi(AnkiFetchFailure.ModelFieldsUnavailable) {
            val cursor = resolver.query(contentUri("models/$modelId"), null, null, null, null)
                ?: throw AnkiFetchException(AnkiFetchFailure.ModelFieldsUnavailable)
            cursor.use {
                if (!it.moveToFirst()) throw AnkiFetchException(AnkiFetchFailure.ModelFieldsUnavailable)
                it.getString(it.getColumnIndexOrThrow(FlashCardsContract.Model.FIELD_NAMES)).split('\u001f')
            }
        }

    override fun findDuplicateNotes(
        deck: AnkiDeck,
        modelId: Long,
        key: String,
        duplicateScope: AnkiDuplicateScope,
        checkAllModels: Boolean,
    ): Boolean {
        if (key.isBlank()) return false
        val checksum = ankiFirstFieldChecksum(key)
        if (checksum == 0L) return false
        val scopeDeckIds = ankiDuplicateScopeDeckIds(
            decksById = deckList(),
            selectedDeck = deck,
            duplicateScope = duplicateScope,
        )
        val cursor = resolver.query(
            contentUri("notes_v2"),
            NoteProjection,
            ankiDuplicateNoteSelection(
                modelId = modelId,
                checksum = checksum,
                checkAllModels = checkAllModels,
            ),
            null,
            null,
        ) ?: return false

        cursor.use {
            while (it.moveToNext()) {
                if (duplicateScope == AnkiDuplicateScope.Collection) return true
                val noteId = it.getLong(it.getColumnIndexOrThrow(FlashCardsContract.Note._ID))
                if (noteHasCardInDeck(noteId, scopeDeckIds)) return true
            }
        }
        return false
    }

    override fun addNote(
        modelId: Long,
        deckId: Long,
        fields: Array<String>,
        tags: Set<String>,
    ): Long? {
        val values = ContentValues().apply {
            put(FlashCardsContract.Note.MID, modelId)
            put(FlashCardsContract.Note.FLDS, fields.joinToString("\u001f"))
            put(FlashCardsContract.Note.TAGS, tags.joinToString(" "))
        }
        val inserted = resolver.insert(contentUri("notes"), values) ?: return null
        val noteId = inserted.lastPathSegment?.toLongOrNull() ?: return null
        // kuma3 can return the official authority. Only the ID belongs to this response;
        // subsequent requests must remain bound to the selected collection.
        val cardsUri = contentUri("notes/$noteId/cards")
        val cards = resolver.query(cardsUri, arrayOf(FlashCardsContract.Card.CARD_ORD), null, null, null)
            ?: return null
        cards.use {
            while (it.moveToNext()) {
                val ordinal = it.getInt(it.getColumnIndexOrThrow(FlashCardsContract.Card.CARD_ORD))
                val deckValues = ContentValues().apply { put(FlashCardsContract.Card.DECK_ID, deckId) }
                if (resolver.update(Uri.withAppendedPath(cardsUri, ordinal.toString()), deckValues, null, null) <= 0) {
                    throw IllegalStateException("${client.displayName} could not move card $ordinal of note $noteId to deck $deckId.")
                }
            }
        }
        return noteId
    }

    override fun addMediaFromUri(uriString: String, preferredName: String, mimeType: String): String? {
        val fileUri = uriString.toUri()
        appContext.grantUriPermission(client.packageName, fileUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val values = ContentValues().apply {
            put(FlashCardsContract.AnkiMedia.FILE_URI, uriString)
            put(FlashCardsContract.AnkiMedia.PREFERRED_NAME, ankiPreferredMediaName(preferredName).replace(' ', '_'))
        }
        val result = resolver.insert(contentUri("media"), values) ?: return null
        val name = result.path?.removePrefix("/")?.takeIf { it.isNotEmpty() } ?: return null
        return if (mimeType.startsWith("audio/")) "[sound:$name]" else "<img src=\"$name\" />"
    }

    override fun sync(): Boolean {
        appContext.startActivity(ankiDroidSyncIntent(client.packageName))
        return true
    }

    override fun openNotes(query: String): Boolean {
        val spec = ankiDroidBrowserIntentSpec(
            query = query,
            packageName = client.packageName,
        )
        appContext.startActivity(
            Intent(spec.action, spec.uri.toUri()).apply {
                setPackage(spec.packageName)
                if (spec.newTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        return true
    }

    override fun isAvailable(): Boolean =
        resolveProviderPackage(client.authority) == client.packageName

    private inline fun <T> readAnkiApi(fallbackFailure: AnkiFetchFailure, block: () -> T): T {
        if (!isAvailable()) throw AnkiFetchException(AnkiFetchFailure.ApiUnavailable)
        return try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: AnkiFetchException) {
            throw error
        } catch (error: SecurityException) {
            logAnkiApiFailure("${client.displayName} database permission denied.", error)
            throw AnkiFetchException(AnkiFetchFailure.PermissionDenied, cause = error)
        } catch (error: Throwable) {
            logAnkiApiFailure("${client.displayName} API request failed.", error)
            throw AnkiFetchException(fallbackFailure, cause = error)
        }
    }

    private fun noteHasCardInDeck(noteId: Long, deckIds: Set<Long>): Boolean {
        if (deckIds.isEmpty()) return false
        val noteUri = contentUri("notes/$noteId")
        val cardUri = Uri.withAppendedPath(noteUri, "cards")
        val cursor = resolver.query(
            cardUri,
            CardProjection,
            null,
            null,
            null,
        ) ?: return false

        cursor.use {
            while (it.moveToNext()) {
                val cardDeckId = it.getLong(it.getColumnIndexOrThrow(FlashCardsContract.Card.DECK_ID))
                if (cardDeckId in deckIds) return true
            }
        }
        return false
    }

    private companion object {
        val NoteProjection = arrayOf(FlashCardsContract.Note._ID, FlashCardsContract.Note.CSUM)
        val CardProjection = arrayOf(FlashCardsContract.Card.DECK_ID)
    }
}

private fun logAnkiApiFailure(message: String, error: Throwable) {
    runCatching { Log.w("AndroidAnkiContentApi", message, error) }
}

internal fun ankiDroidSyncIntent(packageName: String = AnkiDroidClient.AnkiDroid.packageName): Intent =
    ankiDroidSyncIntentSpec(packageName).let { spec ->
        Intent(spec.action).apply {
            setPackage(spec.packageName)
            spec.categories.forEach(::addCategory)
            flags = spec.flags
        }
    }

internal data class AnkiDroidSyncIntentSpec(
    val action: String,
    val packageName: String,
    val categories: Set<String>,
    val flags: Int,
)

internal fun ankiDroidSyncIntentSpec(packageName: String = AnkiDroidClient.AnkiDroid.packageName): AnkiDroidSyncIntentSpec =
    AnkiDroidSyncIntentSpec(
        action = "com.ichi2.anki.DO_SYNC",
        packageName = packageName,
        categories = setOf(Intent.CATEGORY_DEFAULT),
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_NO_HISTORY or
            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
            Intent.FLAG_ACTIVITY_NO_ANIMATION,
    )

internal data class AnkiDroidBrowserIntentSpec(
    val action: String,
    val uri: String,
    val packageName: String,
    val newTask: Boolean,
)

internal fun ankiDroidBrowserIntentSpec(
    query: String,
    packageName: String = "com.ichi2.anki",
): AnkiDroidBrowserIntentSpec =
    AnkiDroidBrowserIntentSpec(
        action = Intent.ACTION_VIEW,
        uri = "anki://x-callback-url/browser?search=" +
            URLEncoder.encode(query, StandardCharsets.UTF_8.name()),
        packageName = packageName,
        newTask = true,
    )

internal fun ankiDuplicateNoteSelection(
    modelId: Long,
    checksum: Long,
    checkAllModels: Boolean,
): String {
    val checksumSelection = String.format(
        Locale.US,
        "%s in (%d)",
        FlashCardsContract.Note.CSUM,
        checksum,
    )
    return if (checkAllModels) {
        checksumSelection
    } else {
        String.format(
            Locale.US,
            "%s=%d and %s",
            FlashCardsContract.Note.MID,
            modelId,
            checksumSelection,
        )
    }
}

internal fun ankiPreferredMediaName(preferredName: String): String {
    val fileName = preferredName.substringAfterLast('/').substringAfterLast('\\')
    return fileName.substringBeforeLast('.', missingDelimiterValue = fileName)
        .ifBlank { "hoshi_media" }
}

internal fun ankiDuplicateScopeDeckIds(
    decksById: Map<Long, String>,
    selectedDeck: AnkiDeck,
    duplicateScope: AnkiDuplicateScope,
): Set<Long> =
    when (duplicateScope) {
        AnkiDuplicateScope.Collection -> emptySet()
        AnkiDuplicateScope.Deck -> setOf(selectedDeck.id)
        AnkiDuplicateScope.DeckRoot -> {
            val rootName = selectedDeck.name.substringBefore("::")
            decksById.mapNotNull { (id, name) ->
                id.takeIf { name == rootName || name.startsWith("$rootName::") }
            }.toSet()
        }
    }

internal fun ankiFirstFieldChecksum(data: String): Long {
    // Anki normalizes note fields to NFC before stripping HTML and computing csum.
    val strippedData = Normalizer.normalize(data, Normalizer.Form.NFC).stripHtmlMedia()
    val digest = MessageDigest.getInstance("SHA1")
        .digest(strippedData.toByteArray(StandardCharsets.UTF_8))
    val hex = BigInteger(1, digest).toString(16).padStart(40, '0')
    return hex.substring(0, 8).toLong(16)
}

private val StyleRegex = Regex("(?is)<style.*?>.*?</style>")
private val ScriptRegex = Regex("(?is)<script.*?>.*?</script>")
private val TagRegex = Regex("<.*?>")
private val ImgRegex = Regex("<img src=[\"']?([^\"'>]+)[\"']? ?/?>", RegexOption.IGNORE_CASE)
private val HtmlEntityRegex = Regex("&#?\\w+;")

private fun String.stripHtmlMedia(): String =
    ImgRegex.replace(this) { " ${it.groupValues[1]} " }
        .replace(StyleRegex, "")
        .replace(ScriptRegex, "")
        .replace(TagRegex, "")
        .decodeHtmlEntities()

private fun String.decodeHtmlEntities(): String =
    HtmlEntityRegex.replace(replace("&nbsp;", " ")) { match ->
        when (val entity = match.value) {
            "&amp;" -> "&"
            "&lt;" -> "<"
            "&gt;" -> ">"
            "&quot;" -> "\""
            "&#39;", "&apos;" -> "'"
            else -> entity.decodeNumericHtmlEntity() ?: entity
        }
    }

private fun String.decodeNumericHtmlEntity(): String? {
    val value = removePrefix("&#").removeSuffix(";")
    val codePoint = when {
        value.startsWith("x", ignoreCase = true) -> value.drop(1).toIntOrNull(16)
        value.all(Char::isDigit) -> value.toIntOrNull()
        else -> null
    } ?: return null
    return runCatching { String(Character.toChars(codePoint)) }.getOrNull()
}
