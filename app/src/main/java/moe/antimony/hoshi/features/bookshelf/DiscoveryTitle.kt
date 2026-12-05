package moe.antimony.hoshi.features.bookshelf

internal data class DiscoveryBook(
    val id: String,
    val title: String,
    val author: String?,
    val parsedTitle: DiscoveryTitle = DiscoveryTitle(title),
)
internal data class DiscoverySeries(val name: String, val contributor: String? = null) {
    val key: String get() = "${name.length}:$name${contributor.orEmpty()}"
}

private val whitespace = Regex("""[\s\p{Z}]+""")
internal val pairedTitleText = Regex("""【([^】]+)】|〈([^〉]+)〉|「([^」]+)」|『([^』]+)』|\[([^\]]+)]|\(([^)]+)\)""")
private val edition = Regex("""版$|特典|電子限定|小冊子|文庫|ノベルス|ブックス|\bedition\b""", RegexOption.IGNORE_CASE)
private val supplement = Regex("""購入特典|店舗特典|劇場特典|書き下ろし|ショートストーリー|特典\s*SS""")
private val included = Regex("""付[きく]?|同梱|収録""")
private val quoted = Regex("""[『「]([^『「』」]+)[』」]""")

/** A separately catalogued bonus can join an established group but cannot establish one. */
internal class DiscoveryTitle(raw: String) {
    private val title = whitespace.replace(foldSeriesText(raw), " ")
    private val standaloneTag = pairedTitleText.find(title)?.takeIf {
        it.range.first == 0 && supplement.containsMatchIn(it.value) && !included.containsMatchIn(it.value)
    }
    private val plain = pairedTitleText.replace(title) {
        val content = it.value.drop(1).dropLast(1).trim()
        if (it.value.first() !in "『「" && !content.contains("合本") && edition.containsMatchIn(content)) " " else it.value
    }.trim()
    private val source = quoted.find(plain)?.takeIf {
        supplement.containsMatchIn(plain.substring(it.range.last + 1))
    }
    val quotedSource = source?.groupValues?.get(1)
    val bonus = standaloneTag != null || quotedSource != null || plain.startsWith("購入特典")
    val text = alignLeadingVolumeTag(whitespace.replace(quotedSource ?: plain, " ").trim())
}
