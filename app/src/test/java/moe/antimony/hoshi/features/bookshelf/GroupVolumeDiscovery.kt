package moe.antimony.hoshi.features.bookshelf

import java.text.Normalizer

private val editionTag = Regex("""【[^【】]*(?:電子|限定|特典|通常版|付き|収録版|特装版|文庫)[^【】]*】|[（(][^()]*(?:文庫|ノベルス|ブックス|BOOKS)[^()]*[）)]""", RegexOption.IGNORE_CASE)
private val standaloneBonus = Regex("""^(?:【(?:劇場|購入|店舗)特典】|購入特典)|』.*(?:購入特典|書き下ろし|ショートストーリー|特典SS)|BOOK☆WALKER限定.*(?:ショートストーリー|特典SS)""", RegexOption.IGNORE_CASE)
private val extraTitle = Regex("""(?:スペシャルブック|ファンブック|外伝|番外編|短編集|画集|特別編|(?<![a-z])extra(?![a-z]))""", RegexOption.IGNORE_CASE)
private const val kanjiDigits = "〇零一二三四五六七八九十百壱弐参肆伍陸漆捌玖拾"
private const val digits = """[0-9]+(?:\.[0-9]+)?"""
private val token = Regex("""$digits|[$kanjiDigits]+|(?<![A-Za-z])[IVXL]+(?![A-Za-z])""")
private val range = Regex("""($digits)\s*巻?\s*[-―–—~〜]\s*(?:第\s*)?($digits)(?:\s*巻)?(?=$|[\s)】〉\]]|合本|セット)""")
private val collection = Regex("""合本|セット版|全\s*[0-9]+\s*巻""")
private val part = Regex("""(?:^|[\s(【〈\[]|(?<=[0-9巻]))([上中下前後])(?:巻|編)?(?=$|[\s)】〉\]])""")
private val labeledBefore = Regex("""(?:第|其ノ|その|巻[ノ之]|#|(?<![a-z])(?:vol(?:ume)?|ep(?:isode)?)\.?)\s*$""", RegexOption.IGNORE_CASE)
private val labeledAfter = Regex("""^(?:回目|の?巻(?!の)|分冊)""")
private val bracketNumber = Regex("""[(〈【\[]\s*$""")
private val bracketEnd = Regex("""^\s*[)〉】\]]""")
private val dimensional = Regex("""^(?:歳|才|年|月|日|円|人|万|億|千|兆|倍|%|kg|km|cm)""", RegexOption.IGNORE_CASE)
private val embeddedPrefix = Regex("""(?:レベル|level|lv\.?|西暦|年齢|\bver(?:sion)?\.?)\s*$""", RegexOption.IGNORE_CASE)
private val address = Regex("""(?:[a-z]+://|www\.)[^\s　]+""", RegexOption.IGNORE_CASE)
private val creditSeparator = Regex("""[、,;/&]""")
private val illustratorCredit = Regex("""^(?:イラスト|挿絵|illustrator)\s*[:：]|[(\[](?:イラスト|挿絵|illustrator)[)\]]$""", RegexOption.IGNORE_CASE)
private val authorRole = Regex("""^(?:著者?|作者|author)\s*[:：]\s*|\s*[(\[](?:著者?|作者|author)[)\]]$""", RegexOption.IGNORE_CASE)
private val unknownCredits = setOf("", "著者不明", "不詳", "不明", "unknown")
private val novelLabel = Regex("""【小説\s*第?\s*([$kanjiDigits]+|$digits)\s*巻】""")
private val roman = (1..69).associateBy { n ->
    "L".repeat(n / 50) + (if (n % 50 >= 40) "XL" else "X".repeat(n % 50 / 10)) +
        listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX")[n % 10]
}
private val japaneseDigit = "零一二三四五六七八九"
private val normalizedKanji = "〇壱弐参肆伍陸漆捌玖拾".zip("零一二三四五六七八九十").toMap()

private fun compact(text: String) = text.filter(Char::isLetterOrDigit).lowercase()

private fun volumeNumber(text: String): String? {
    text.toBigDecimalOrNull()?.let { return it.stripTrailingZeros().toPlainString() }
    roman[text]?.let { return it.toString() }
    if (text.any { it !in kanjiDigits }) return null
    val normalized = text.map { normalizedKanji[it] ?: it }
    if (normalized.none { it == '十' || it == '百' }) {
        return normalized.joinToString("") { japaneseDigit.indexOf(it).toString() }.trimStart('0').ifEmpty { "0" }
    }
    var sum = 0
    var digit: Int? = null
    var lastUnit = 1000
    for (ch in normalized) {
        val value = japaneseDigit.indexOf(ch)
        if (value >= 0) {
            if (digit != null) return null
            digit = value
        } else {
            val unit = if (ch == '十') 10 else 100
            if (unit >= lastUnit) return null
            sum += (digit ?: 1) * unit
            lastUnit = unit
            digit = null
        }
    }
    return (sum + (digit ?: 0)).toString()
}

/** The text before a number can be a shared series name, even after each volume's own subtitle. */
private data class Position(val before: String, val atStart: Boolean)
private data class Choice(val label: String, val position: Position, val stem: String, val explicit: Boolean, val ordinary: Boolean) {
    fun rank(variants: Map<Position, Int>): Int {
        val count = variants[position] ?: 0
        return when {
            explicit -> 1000
            count >= 2 && position.before.isNotEmpty() -> 100 + minOf(80, count)
            ordinary -> 1
            else -> 0
        }
    }
}
private data class VolumeReading(
    val book: DiscoveryBook,
    val body: String,
    val choices: List<Choice>,
    val fixed: String?,
    val part: String?,
    val supplemental: Boolean,
)

private fun readVolume(book: DiscoveryBook, group: String?): VolumeReading {
    val raw = Normalizer.normalize(book.title, Normalizer.Form.NFKC)
    if (standaloneBonus.containsMatchIn(raw)) return VolumeReading(book, raw, emptyList(), null, null, true)
    val body = editionTag.replace(raw, "").trim()
    fun finished(label: String?, supplemental: Boolean) =
        VolumeReading(book, body, emptyList(), label, null, supplemental)
    novelLabel.find(body)?.let { return finished(volumeNumber(it.groupValues[1]), false) }
    range.find(body)?.let {
        val start = it.groupValues[1].toBigDecimal()
        val end = it.groupValues[2].toBigDecimal()
        if (start <= end && end < 1900.toBigDecimal()) return finished(volumeNumber(it.groupValues[1]) + "–" + volumeNumber(it.groupValues[2]), true)
        return finished(null, true)
    }
    if (collection.containsMatchIn(body)) return finished(null, true)

    val groupText = compact(Normalizer.normalize(group.orEmpty(), Normalizer.Form.NFKC))
    val compactTitle = compact(body)
    val groupStart = compactTitle.indexOf(groupText)
    val splitPart = part.find(body)?.groupValues?.get(1)
    val addresses = address.findAll(body).map { it.range }.toList()
    val choices = token.findAll(body).mapNotNull { match ->
        if (addresses.any { match.range.first in it }) return@mapNotNull null
        val label = volumeNumber(match.value) ?: return@mapNotNull null
        val before = body.substring(0, match.range.first)
        val after = body.substring(match.range.last + 1)
        val left = compact(before)
        if (groupText.isNotEmpty() && groupStart >= 0 &&
            left.length >= groupStart && left.length + compact(match.value).length <= groupStart + groupText.length
        ) return@mapNotNull null
        // A part heading may precede an independent ordinal in its subtitle.
        if (before.endsWith('第') && after.startsWith('部')) return@mapNotNull null
        val explicit = labeledBefore.containsMatchIn(before) || labeledAfter.containsMatchIn(after) ||
            (bracketNumber.containsMatchIn(before) && bracketEnd.containsMatchIn(after))
        val embedded = before.endsWith('/') || after.startsWith('/') ||
            before.lastOrNull() in listOf('.', ':') && before.getOrNull(before.lastIndex - 1)?.isDigit() == true ||
            after.firstOrNull() in listOf('.', ':') && after.getOrNull(1)?.isDigit() == true
        if (!explicit && (label.toBigDecimal() >= 1900.toBigDecimal() || dimensional.containsMatchIn(after) ||
                embeddedPrefix.containsMatchIn(before) || embedded)) return@mapNotNull null

        val separatedRight = after.isEmpty() || after.first().isWhitespace() ||
            after.first() in "-―–—~〜)〉】]("
        val position = if (left.isNotEmpty()) Position(left.takeLast(16), false)
            else Position(compact(after).take(12), true)
        val isRomanWord = match.value in roman && before.none { it.code > 127 } &&
            after.trimStart().firstOrNull()?.let { it in 'a'..'z' || it in 'A'..'Z' } == true
        val isKanji = match.value.first() in kanjiDigits
        val ordinary = left.isNotEmpty() && separatedRight && !isRomanWord &&
            (!isKanji || before.lastOrNull()?.isWhitespace() == true) &&
            !(before.length == 1 && before.first() in 'A'..'Z') &&
            !(after.isNotBlank() && dimensional.containsMatchIn(after.trimStart()))
        Choice(label, position, compact(labeledBefore.replace(before, "")), explicit, ordinary)
    }.toList()
    return VolumeReading(book, body, choices, null, splitPart, false)
}

private fun credits(reading: VolumeReading): Set<String> {
    val author = Normalizer.normalize(reading.book.author.orEmpty(), Normalizer.Form.NFKC)
    return creditSeparator.split(author).map(String::trim).filterNot(illustratorCredit::containsMatchIn)
        .map { compact(authorRole.replace(it, "")) }.filterNot(unknownCredits::contains).toSet()
}

private fun firstByAuthor(candidates: List<VolumeReading>, sequels: List<Pair<VolumeReading, Choice>>): VolumeReading? {
    if (candidates.size < 2) return null
    val known = candidates.associateWith(::credits)
    if (known.values.any { it.isEmpty() }) return null
    // Two editions of the same volume supply only one witness.
    val repeated = sequels.flatMap { (book, choice) -> credits(book).map { it to choice.label } }
        .distinct().groupingBy { it.first }.eachCount().filterValues { it >= 2 }.keys
    return candidates.singleOrNull { known.getValue(it).any(repeated::contains) }
}

private fun volumeLabels(group: String?, readings: List<VolumeReading>): Map<String, String> {
    val variants = if (group == null) emptyMap() else readings.flatMap { it.choices }
        .groupBy { it.position }.mapValues { (_, choices) -> choices.map { it.label }.toSet().size }
    val labels = mutableMapOf<String, String>()
    val sequels = mutableListOf<Pair<VolumeReading, Choice>>()
    for (reading in readings) {
        val choice = reading.choices.maxByOrNull { it.rank(variants) }?.takeIf { it.rank(variants) > 0 }
        val label = reading.fixed ?: listOfNotNull(choice?.label, reading.part).joinToString(" ").ifEmpty { null }
        if (label != null) labels[reading.book.id] = label
        if (choice != null && !reading.supplemental && choice.label.toBigDecimal() > 1.toBigDecimal()) sequels.add(reading to choice)
    }
    if (group == null) return labels
    val numbers = labels.values.mapNotNull { it.substringBefore(' ').substringBefore('–').toBigDecimalOrNull() }
    if (numbers.none { it > 1.toBigDecimal() } || numbers.any { it == 1.toBigDecimal() }) return labels

    val key = compact(Normalizer.normalize(group, Normalizer.Form.NFKC))
    val stems = sequels.map { it.second.stem }.filter { key in it }.toSet()
    val candidates = readings.filter {
        val title = compact(it.body)
        it.book.id !in labels && !it.supplemental && key.isNotEmpty() && key in title &&
            (title == key || stems.any(title::startsWith)) &&
            !extraTitle.containsMatchIn(title.replaceFirst(key, ""))
    }
    val first = candidates.singleOrNull { compact(it.body) == key } ?: candidates.singleOrNull() ?: firstByAuthor(candidates, sequels)
    first?.let { labels[it.book.id] = "1" }
    return labels
}

internal fun discoverVolumes(books: List<DiscoveryBook>, groups: Map<String, String>): Map<String, String> = buildMap {
    for ((group, members) in books.groupBy { groups[it.id] }) {
        val readings = members.map { readVolume(it, group) }
        putAll(volumeLabels(group, readings))
    }
}
