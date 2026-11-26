package moe.antimony.hoshi.features.bookshelf

import java.text.Normalizer
import java.util.Locale

internal fun foldSeriesText(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFKC).trim()

private val insignificant = Regex("""[\s\p{Z}]+""")
internal fun seriesKey(name: String): String = insignificant.replace(name.lowercase(Locale.ROOT), "")

internal data class SeriesTitle(
    val whole: String,
    val name: String = whole,
    val volume: String? = null,
    val part: String = "",
    val regular: Boolean = true,
    val bareNumber: Boolean = false,
    val bonus: Boolean = false,
)

private const val decimal = """[0-9]+(?:\.[0-9]+)?"""
private const val kanji = "[一二三四五六七八九十壱弐参肆伍陸漆捌玖拾]+"
private const val numeral = "(?:$decimal|$kanji)"
private val storeTags = Regex(
    """【[^【】]*(?:電子|特典|限定|特装|完全版|新装版|文庫|BOOK☆WALKER)[^【】]*】""" +
        """|〈[^〈〉]*(?:電子|特典|限定)[^〈〉]*〉""" +
        """|\([^()]*(?:文庫|ノベル|コミックス|ブックス|BOOKS|DIGITAL)[^()]*\)""" +
        """|\((?:Kindle|Amazon|BW|Kobo|DMM|honto)\)|電子特典付き""",
    RegexOption.IGNORE_CASE,
)
private val spaces = Regex("""\s+""")
private val bonus = Regex("""『([^『』]+)』.*(?:書き下ろし|ショートストーリー|特典\s*SS)""", RegexOption.IGNORE_CASE)
private val storeBonus = Regex("""BOOK☆WALKER限定.*(?:ショートストーリー|特典\s*SS)""", RegexOption.IGNORE_CASE)
private val bonusIncluded = Regex("""(?:ショートストーリー|特典\s*SS|書き下ろし)[^】』]*?(?:付[きく]?|収録|同梱)""", RegexOption.IGNORE_CASE)
private val omnibusTag = Regex("""【(?:合本版?|セット版?)】""")
private val omnibus = Regex("""(?:合本版?|セット版?|全[0-9]+巻)""")
private val volumeRange = Regex("""(?:第\s*)?($decimal)\s*巻?\s*[-–—~〜]\s*(?:第\s*)?($decimal)\s*巻?(?:\s*(?:合本版?|セット版?))?$""")
private val partSuffix = Regex("""(?:\s+|[(【〈\[]|(?<=[0-9巻]))([上中下前後])(?:巻|編)?[)】〉\]]?$""")
private val novelVolumeTag = Regex("""【小説\s*第?\s*($numeral)\s*巻】""")
private val novelPart = Regex("""第$numeral\s*部""")
private val leadingBrackets = mapOf('【' to '】', '(' to ')', '[' to ']', '<' to '>', '〈' to '〉', '〔' to '〕')
private val leadingVolumeTag = Regex(
    """^(?:【|\[|\()\s*(?:(?:漫画|コミック)\s*)?(?:第?\s*($numeral)\s*巻|vol(?:ume)?\.?\s*($decimal))\s*(?:】|\]|\))""",
    RegexOption.IGNORE_CASE,
)
private val endsInVolume = Regex("""$numeral\s*巻\s*$""")

private val markedVolume = Regex(
    """(?:第\s*($numeral)\s*(?:巻|話|章|分冊|幕)|(?:その|巻[ノ之]|其ノ|(?<![a-z])vol(?:ume)?\.?|#)\s*($numeral)(?=$|\s|[~:〜])|($numeral)(?:の)?巻(?!の))""",
    RegexOption.IGNORE_CASE,
)
private val brackets = Regex("""[(【〈<\[]\s*($numeral)\s*[)】〉>\]]$""")
private val bareVolume = Regex("""(?<![0-9.])($decimal)(?=$|\s)""")
private val quantity = Regex("""^(?:歳|才|年|月|日|人|冊|巻分|つ|円|億|万|千|兆|倍|ページ|kg|km|cm|%|[0-9.:/])""", RegexOption.IGNORE_CASE)
private val yearFloor = 1900.toBigDecimal()
private val ambiguousPrefix = Regex("""(?:(?:レベル|level|lv\.?|年齢|西暦|[.:/–—~-])\s*|[0-9])$""", RegexOption.IGNORE_CASE)
private val romanNumerals = (1..39).associateBy { number ->
    "X".repeat(number / 10) + listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX")[number % 10]
}
private val roman = Regex("""(?<![a-zA-Z0-9])([IVX]+)(?=$|\s)""")
private val japaneseSubtitleStart = Regex("""^[\s\p{P}]*[\p{sc=Han}\p{sc=Hiragana}\p{sc=Katakana}]""")

/** Put a publisher's leading volume label after its work title for title-first discovery. */
internal fun alignLeadingVolumeTag(title: String): String {
    val closing = leadingBrackets[title.firstOrNull()] ?: return title
    val end = title.indexOf(closing)
    if (end < 1 || end == title.lastIndex) return title
    val tag = title.substring(0, end + 1)
    if (novelVolumeTag.matches(tag) || leadingVolumeTag.matches(tag)) {
        val parsed = parseRegularTitle(title)
        val volume = parsed.volume ?: return title
        return "${parsed.name} 第${volume}巻${parsed.part}"
    }
    // Numbers in an unrecognized publisher label are not evidence about the work after it.
    return if (endsInVolume.containsMatchIn(tag.dropLast(1))) title.substring(end + 1).trimStart() else title
}

private fun numberLabel(value: String): String? {
    value.toBigDecimalOrNull()?.let { return it.stripTrailingZeros().toPlainString() }
    val digits = "一二三四五六七八九十"
    val formal = "壱弐参肆伍陸漆捌玖拾"
    val normalized = value.map { if (it in formal) digits[formal.indexOf(it)] else it }.joinToString("")
    if (normalized.length == 1) return digits.indexOf(normalized[0]).takeIf { it >= 0 }?.plus(1)?.toString()
    val tens = normalized.split('十')
    if (tens.size != 2 || tens.any { it.length > 1 }) return null
    return ((tens[0].firstOrNull()?.let { digits.indexOf(it) + 1 } ?: 1) * 10 +
        (tens[1].firstOrNull()?.let { digits.indexOf(it) + 1 } ?: 0)).toString()
}

internal fun parseSeriesTitle(raw: String): SeriesTitle {
    val folded = foldSeriesText(raw)
    bonus.find(folded)?.takeUnless { bonusIncluded.containsMatchIn(folded.substring(it.range.first)) }?.let {
        val source = parseRegularTitle(it.groupValues[1])
        return source.copy(volume = null, part = "", regular = false, bareNumber = false, bonus = true)
    }
    storeBonus.find(folded)?.takeUnless { bonusIncluded.containsMatchIn(folded.substring(it.range.first)) }?.let {
        val source = parseRegularTitle(folded.take(it.range.first).trimEnd(' ', '【', '(', '〈'))
        return source.copy(volume = null, part = "", regular = false, bareNumber = false, bonus = true)
    }
    return parseRegularTitle(folded)
}

private fun parseRegularTitle(folded: String): SeriesTitle {
    val omnibusEdition = omnibusTag.containsMatchIn(folded)
    val untagged = if (omnibusEdition) omnibusTag.replace(folded, "") else folded
    val whole = spaces.replace(storeTags.replace(untagged, ""), " ").trim()
    val partMatch = partSuffix.find(whole)
    val part = partMatch?.groupValues?.get(1).orEmpty()
    val text = whole.substring(0, partMatch?.range?.first ?: whole.length).trimEnd()
    fun parsed(match: MatchResult, label: String?, bare: Boolean = false, regular: Boolean = true): SeriesTitle {
        // A number inside an unknown leading label cannot identify the work following that label.
        val closingBracket = leadingBrackets[text.firstOrNull()]
        if (closingBracket != null && text.indexOf(closingBracket) !in 0 until match.range.first) return SeriesTitle(whole)
        val base = text.substring(0, match.range.first).trimEnd()
        if (label == null || base.none(Char::isLetter)) return SeriesTitle(whole)
        return SeriesTitle(whole, base, label, part, regular, bare)
    }
    volumeRange.find(text)?.let {
        val start = numberLabel(it.groupValues[1])!!
        val end = numberLabel(it.groupValues[2])!!
        val prefix = text.take(it.range.first)
        if (start.toBigDecimal() < yearFloor && end.toBigDecimal() < yearFloor &&
            !ambiguousPrefix.containsMatchIn(prefix) && start.toBigDecimal() <= end.toBigDecimal()
        ) return parsed(it, "$start–$end", regular = false)
        return SeriesTitle(whole)
    }
    omnibus.find(text)?.let {
        return SeriesTitle(whole, text.take(it.range.first).trimEnd(' ', '【', '('), regular = false)
    }
    if (omnibusEdition) return SeriesTitle(whole, regular = false)
    novelVolumeTag.find(text)?.let { tag ->
        val work = text.removeRange(tag.range).trim()
        val name = work.take(novelPart.find(work)?.range?.first ?: work.length).trimEnd()
        val volume = numberLabel(tag.groupValues[1])
        if (name.none(Char::isLetter) || volume == null) return SeriesTitle(whole)
        return SeriesTitle(whole, name, volume, part)
    }
    leadingVolumeTag.find(text)?.let { tag ->
        val name = text.substring(tag.range.last + 1).trim()
        val volume = numberLabel(tag.groupValues.drop(1).first(String::isNotEmpty))
        if (name.none(Char::isLetter) || volume == null) return SeriesTitle(whole)
        return SeriesTitle(whole, name, volume, part)
    }
    brackets.find(text)?.let {
        val label = numberLabel(it.groupValues[1])
        if (label?.toIntOrNull() in 1900..9999) return SeriesTitle(whole)
        return parsed(it, label)
    }
    markedVolume.find(text)?.let { match ->
        return parsed(match, numberLabel(match.groupValues.drop(1).first(String::isNotEmpty)))
    }
    val romanVolume = roman.findAll(text).firstOrNull { match ->
        val prefix = text.take(match.range.first)
        val tail = text.substring(match.range.last + 1)
        val latinWord = match.value.length == 1 && tail.isNotEmpty() &&
            prefix.none { it.isLetter() && it.code > 127 } && !japaneseSubtitleStart.containsMatchIn(tail)
        match.value in romanNumerals && prefix.any(Char::isLetter) && !latinWord && tail.none(Char::isDigit)
    }
    if (romanVolume != null && romanVolume.range.last == text.lastIndex) {
        return parsed(romanVolume, romanNumerals.getValue(romanVolume.value).toString())
    }
    for (match in bareVolume.findAll(text)) {
        val prefix = text.take(match.range.first)
        val tail = text.substring(match.range.last + 1).trimStart()
        if (prefix.length <= 1 && prefix.all { ch -> ch in 'A'..'Z' || ch in 'a'..'z' } ||
            prefix.none(Char::isLetter) || ambiguousPrefix.containsMatchIn(prefix) ||
            quantity.containsMatchIn(tail) || match.value.toBigDecimal() >= yearFloor
        ) continue
        return parsed(match, numberLabel(match.value), bare = true)
    }
    if (romanVolume != null) return parsed(romanVolume, romanNumerals.getValue(romanVolume.value).toString())
    if (part.isNotEmpty() && text.any(Char::isLetter)) return SeriesTitle(whole, text, part = part)
    return SeriesTitle(whole)
}
