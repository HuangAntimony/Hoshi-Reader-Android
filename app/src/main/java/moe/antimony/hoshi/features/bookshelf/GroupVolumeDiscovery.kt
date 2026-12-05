package moe.antimony.hoshi.features.bookshelf

import java.math.BigDecimal

private const val kanjiDigits = "〇零一二三四五六七八九十百千壱弐参肆伍陸漆捌玖拾"
private const val digits = """[0-9]+(?:\.[0-9]+)?"""
internal val seriesVolumeLabelPattern = Regex("""($digits)(?:\s*[-–—~〜]\s*($digits))?\s*([上中下前後])?""")
private val token = Regex("""$digits|[$kanjiDigits]+|(?<![A-Za-z])[IVXLCDM]+(?![A-Za-z])""")
internal val ordinalOnly = Regex("""(?:第|(?i:vol(?:ume)?)\.?|#)?\s*(?:$digits|[$kanjiDigits]+|[IVXLCDM]+)\s*(?:巻|冊|部)?""")
private val leadingOrdinal = Regex("""^(?:第|(?i:vol(?:ume)?)\.?|#)\s*($digits|[$kanjiDigits]+|[IVXLCDM]+(?![A-Za-z]))""")
private val leadingBareNumber = Regex("""^(?:$digits|[IVXLCDM]+(?![A-Za-z]))""")
private val range = Regex("""($digits)\s*巻?\s*[-―–—~〜]\s*(?:第\s*)?($digits)(?:\s*巻)?(?=$|[\s)】〉\]]|合本|セット)""")
private val collection = Regex("""合本|セット版|全\s*[0-9]+\s*巻""")
private val part = Regex("""(?:^|[\s(【〈\[]|(?<=[0-9巻]))([上中下前後])(?:巻|編)?(?=$|[\s)】〉\]])""")
private val labeledBefore = Regex("""(?:其ノ|その|巻[ノ之]|#|(?<![a-z])(?:vol(?:ume)?|ep(?:isode)?)\.?)\s*$""", RegexOption.IGNORE_CASE)
private val labeledAfter = Regex("""^(?:の?巻(?!の)|分冊)""")
private val bracketNumber = Regex("""[(〈【\[]\s*$""")
private val bracketEnd = Regex("""^\s*[)〉】\]]""")
private val calendarYear = Regex("""[12][0-9]{3}""")
private val subdivision = Regex("""^(?:部|章|節|話|次)""")
private val dimensional = Regex("""^(?:歳|才|年|月|日|円|人|万|億|千|兆|倍|版|次|%|kg|km|cm)""", RegexOption.IGNORE_CASE)
private val embeddedPrefix = Regex("""(?:レベル|level|lv\.?|西暦|年齢|\bver(?:sion)?\.?)\s*$""", RegexOption.IGNORE_CASE)
private val address = Regex("""(?:[a-z]+://|www\.)[^\s　]+""", RegexOption.IGNORE_CASE)
private val creditSeparator = Regex("""[、,;/&]""")
private val illustration = Regex("""^(?:イラスト|挿絵|illustrator)\s*:|[(\[](?:イラスト|挿絵|illustrator)[)\]]$""", RegexOption.IGNORE_CASE)
private val authorRole = Regex("""^(?:著者?|作者|author)\s*:\s*|\s*[(\[](?:著者?|作者|author)[)\]]$""", RegexOption.IGNORE_CASE)
private val unknownCredits = setOf("", "著者不明", "不詳", "不明", "unknown")
// Standard subtractive Roman notation. A magnitude is not a catalog-specific volume limit.
private val romanNumeral = Regex("""M{0,3}(?:CM|CD|D?C{0,3})(?:XC|XL|L?X{0,3})(?:IX|IV|V?I{0,3})""")
private val romanDigit = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)
private val japaneseDigit = "零一二三四五六七八九"
private val normalizedKanji = "〇壱弐参肆伍陸漆捌玖拾".zip("零一二三四五六七八九十").toMap()

private fun compact(text: String) = text.filter(Char::isLetterOrDigit).lowercase()

internal data class LeadingVolume(val number: String, val length: Int)

internal fun leadingVolume(text: String, allowBareYear: Boolean = true): LeadingVolume? {
    val marked = leadingOrdinal.find(text)
    val match = marked ?: leadingBareNumber.find(text) ?: return null
    if (marked == null && (dimensional.containsMatchIn(text.substring(match.value.length)) ||
            !allowBareYear && calendarYear.matches(match.value))) return null
    val number = volumeNumber(marked?.groupValues?.get(1) ?: match.value) ?: return null
    return LeadingVolume(number, match.value.length)
}

private fun volumeNumber(text: String): String? {
    text.toBigDecimalOrNull()?.let { return it.stripTrailingZeros().toPlainString() }
    if (text.isNotEmpty() && romanNumeral.matches(text)) {
        return text.indices.sumOf { i ->
            val digit = romanDigit.getValue(text[i])
            if (digit < (romanDigit[text.getOrNull(i + 1)] ?: 0)) -digit else digit
        }.toString()
    }
    if (text.any { it !in kanjiDigits }) return null
    val normalized = text.map { normalizedKanji[it] ?: it }
    if (normalized.none { it in "十百千" }) {
        return normalized.joinToString("") { japaneseDigit.indexOf(it).toString() }.trimStart('0').ifEmpty { "0" }
    }
    var sum = 0
    var digit: Int? = null
    var lastUnit = 10000
    for (ch in normalized) {
        val value = japaneseDigit.indexOf(ch)
        if (value >= 0) {
            if (digit != null) return null
            digit = value
        } else {
            val unit = when (ch) {
                '十' -> 10
                '百' -> 100
                else -> 1000
            }
            if (unit >= lastUnit) return null
            sum += (digit ?: 1) * unit
            lastUnit = unit
            digit = null
        }
    }
    return (sum + (digit ?: 0)).toString()
}

/** The text before a number can be a shared series name, even after each volume's own subtitle. */
private data class Choice(
    val label: String,
    val position: String,
    val numberedHeading: String,
    val withoutNumber: String,
    val explicit: Boolean,
    val ordinary: Boolean,
    val subdivision: Boolean,
)

private data class VolumeReading(
    val book: DiscoveryBook,
    val body: String,
    val choices: List<Choice>,
    val fixed: String? = null,
    val part: String? = null,
    val supplemental: Boolean = false,
)

private fun readVolume(book: DiscoveryBook, group: String?): VolumeReading {
    val title = book.parsedTitle
    val body = title.text
    fun finished(label: String?) = VolumeReading(book, body, emptyList(), fixed = label, supplemental = true)
    if (title.bonus) return finished(null)
    val addresses = address.findAll(body).map { it.range }.toList()
    range.find(body)?.takeIf { match ->
        val before = body.take(match.range.first)
        addresses.none { match.range.first in it } &&
            before.lastOrNull() !in listOf('/', '.', '-', '–') && !embeddedPrefix.containsMatchIn(before)
    }?.let {
        val start = it.groupValues[1].toBigDecimal()
        val end = it.groupValues[2].toBigDecimal()
        val explicit = collection.containsMatchIn(body) || '巻' in it.value
        val years = it.groupValues[1].matches(calendarYear) || it.groupValues[2].matches(calendarYear)
        return finished(if (start <= end && (explicit || !years)) "${volumeNumber(it.groupValues[1])}–${volumeNumber(it.groupValues[2])}" else null)
    }
    if (collection.containsMatchIn(body)) return finished(null)

    val groupText = compact(foldSeriesText(group.orEmpty()))
    val compactTitle = compact(body)
    val groupStart = compactTitle.indexOf(groupText)
    val splitPart = part.find(body)?.groupValues?.get(1)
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
        val isSubdivision = before.trimEnd().endsWith('第') && subdivision.containsMatchIn(after.trimStart())
        val explicit = labeledBefore.containsMatchIn(before) || labeledAfter.containsMatchIn(after) ||
            (bracketNumber.containsMatchIn(before) && bracketEnd.containsMatchIn(after))
        val embedded = before.endsWith('/') || after.startsWith('/') ||
            before.lastOrNull() in listOf('.', ':') && before.getOrNull(before.lastIndex - 1)?.isDigit() == true ||
            after.firstOrNull() in listOf('.', ':') && after.getOrNull(1)?.isDigit() == true
        if (!explicit && (match.value.matches(calendarYear) || dimensional.containsMatchIn(after) ||
                embeddedPrefix.containsMatchIn(before) || embedded)) return@mapNotNull null

        val separatedRight = after.isEmpty() || after.first().isWhitespace() ||
            after.first() in "-―–—~〜)〉】]("
        val position = if (left.isEmpty()) "#${compact(after)}" else left
        val isRomanWord = romanNumeral.matches(match.value) &&
            (after.isNotBlank() || match.value.length == 1 && before.all { it.code < 128 })
        val isKanji = match.value.first() in kanjiDigits
        val ordinary = left.isNotEmpty() && separatedRight && !isRomanWord &&
            (!isKanji || before.lastOrNull()?.isWhitespace() == true) &&
            !(after.isNotBlank() && dimensional.containsMatchIn(after.trimStart()))
        val base = if (labeledAfter.containsMatchIn(after)) before.trimEnd().removeSuffix("第") else before
        val heading = labeledBefore.replace(base, "")
        val remainder = heading + labeledAfter.replaceFirst(after, "")
        Choice(label, position, compact(heading), compact(remainder), explicit, ordinary, isSubdivision)
    }.toList()
    return VolumeReading(book, body, choices, null, splitPart, false)
}

private fun authorCredits(reading: VolumeReading): Set<String> =
    creditSeparator.split(foldSeriesText(reading.book.author.orEmpty())).map(String::trim)
        .filterNot(illustration::containsMatchIn).map { compact(authorRole.replace(it, "")) }
        .filterNot(unknownCredits::contains).toSet()

private fun inferFirstVolume(
    group: String,
    unnumbered: List<VolumeReading>,
    sequels: Map<VolumeReading, Choice>,
): VolumeReading? {
    val name = compact(foldSeriesText(group))
    if (name.isEmpty()) return null
    val exact = unnumbered.filter { compact(it.body) == name }
    if (exact.isNotEmpty()) return exact.singleOrNull()
    val sequelTitles = sequels.values.mapTo(mutableSetOf()) { it.withoutNumber }
    val sameTitle = unnumbered.filter { compact(it.body) in sequelTitles }
    if (sameTitle.isNotEmpty()) return sameTitle.singleOrNull()

    // A number after a shared heading leaves room for each volume's own subtitle.
    val matchingSequels = sequels.filterValues { name in it.numberedHeading }
    val headings = matchingSequels.values.mapTo(mutableSetOf()) { it.numberedHeading }
    val groupKey = seriesKey(foldSeriesText(group))
    val candidates = unnumbered.filter { reading ->
        val title = compact(reading.body)
        headings.any(title::startsWith) && !sideBookSubtitle.containsMatchIn(seriesKey(reading.body).substringAfter(groupKey, ""))
    }
    if (candidates.size < 2) return candidates.singleOrNull()

    val credits = candidates.associateWith(::authorCredits)
    if (credits.values.any { it.isEmpty() }) return null
    // Different editions of one sequel supply only one volume of author evidence.
    val recurring = matchingSequels.flatMap { (reading, choice) -> authorCredits(reading).map { it to choice.label } }
        .distinct().groupingBy { it.first }.eachCount().filterValues { it >= 2 }.keys
    return candidates.singleOrNull { credits.getValue(it).any(recurring::contains) }
}

private fun volumeLabels(group: String?, readings: List<VolumeReading>, overrides: Map<String, String>): Map<String, String> {
    val variants = if (group == null) emptyMap() else readings.flatMap { it.choices }
        .groupBy { it.position }.mapValues { (_, choices) -> choices.map { it.label }.toSet().size }
    val labels = mutableMapOf<String, String>()
    val sequels = mutableMapOf<VolumeReading, Choice>()
    val unnumbered = mutableListOf<VolumeReading>()
    for (reading in readings) {
        fun rank(choice: Choice): Int = when {
            choice.explicit -> 4
            choice.subdivision -> if ((variants[choice.position] ?: 0) >= 2) 1 else 0
            (variants[choice.position] ?: 0) >= 2 -> 3
            choice.ordinary -> 2
            else -> 0
        }
        val best = reading.choices.groupBy(::rank).maxByOrNull { it.key }
        // If equally strong positions disagree, the title does not identify a single volume.
        val choice = best?.takeIf { it.key > 0 && it.value.distinctBy(Choice::label).size == 1 }?.value?.first()
        val override = overrides[reading.book.id]?.trim()
        val label = override ?: reading.fixed ?: listOfNotNull(choice?.label, reading.part).joinToString(" ")
        if (label.isNotEmpty()) labels[reading.book.id] = label
        if (choice != null) {
            val number = (override?.let(::foldSeriesText) ?: choice.label).substringBefore(' ').toBigDecimalOrNull()
            if (number != null && number > BigDecimal.ONE) {
                sequels[reading] = if (override == null) choice else choice.copy(label = number.stripTrailingZeros().toPlainString())
            }
        }
        if (override == null && label.isEmpty() && !reading.supplemental && (best == null || best.key == 0)) unnumbered.add(reading)
    }
    if (group == null || sequels.isEmpty() || unnumbered.isEmpty()) return labels
    val firstAlreadyPresent = labels.values.any { label ->
        val match = seriesVolumeLabelPattern.matchEntire(foldSeriesText(label)) ?: return@any false
        val start = match.groupValues[1].toBigDecimal()
        val end = match.groups[2]?.value?.toBigDecimal() ?: start
        BigDecimal.ONE in start..end
    }
    if (firstAlreadyPresent) return labels

    inferFirstVolume(group, unnumbered, sequels)?.let { labels[it.book.id] = "1" }
    return labels
}

internal fun discoverVolumes(
    books: List<DiscoveryBook>,
    groups: Map<String, DiscoverySeries>,
    volumeOverrides: Map<String, String> = emptyMap(),
): Map<String, String> = buildMap {
    for ((series, members) in books.groupBy { groups[it.id] }) {
        val readings = members.map { readVolume(it, series?.name) }
        putAll(volumeLabels(series?.name, readings, volumeOverrides))
    }
}
