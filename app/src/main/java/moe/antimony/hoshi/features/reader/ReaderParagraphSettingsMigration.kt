package moe.antimony.hoshi.features.reader

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Accept old backups before decoding ReaderViewMode, including display-only migration reads. */
internal fun migrateParagraphSettingsJson(source: JsonObject): JsonObject {
    val result = source.toMutableMap()
    val mode = source["viewMode"]?.jsonPrimitive?.contentOrNull
    val legacyVn = mode.equals("visualNovel", ignoreCase = true)
    val hasLegacy = legacyVn || source.keys.any { it.startsWith("visualNovel") }
    if (legacyVn) result["viewMode"] = JsonPrimitive("Paginated")
    if (mode.equals("paginated", ignoreCase = true)) result["viewMode"] = JsonPrimitive("Paginated")
    if (mode.equals("continuous", ignoreCase = true)) result["viewMode"] = JsonPrimitive("Continuous")
    if (!hasLegacy) return JsonObject(result)

    fun default(name: String, value: JsonPrimitive) {
        if (result[name] == null) result[name] = value
    }
    default("paragraphMode", JsonPrimitive(legacyVn))
    val sentences = source["visualNovelScreenMode"]?.jsonPrimitive?.contentOrNull.equals("sentences", ignoreCase = true)
    default("maxSentencesPerPage", JsonPrimitive(if (sentences) {
        (source["visualNovelSentencesPerScreen"]?.jsonPrimitive?.intOrNull ?: 1).coerceIn(1, 10)
    } else 0))
    default("splitDialogue", JsonPrimitive(!(source["visualNovelPreserveDialogueBubbles"]?.jsonPrimitive?.booleanOrNull ?: false)))
    val legacySpeed = source["visualNovelRevealSpeed"]?.jsonPrimitive?.intOrNull ?: 45
    default("textAnimation", JsonPrimitive(legacySpeed > 0))
    default("textSpeed", JsonPrimitive(if (legacySpeed > 0) legacySpeed.coerceParagraphTextSpeed() else 35))
    default("paragraphClickAdvance", JsonPrimitive(source["visualNovelClickAdvance"]?.jsonPrimitive?.booleanOrNull ?: false))
    result.keys.removeAll { it.startsWith("visualNovel") }
    return JsonObject(result)
}

internal fun Int.coerceParagraphTextSpeed(): Int = ((coerceIn(25, 100) + 2) / 5) * 5
