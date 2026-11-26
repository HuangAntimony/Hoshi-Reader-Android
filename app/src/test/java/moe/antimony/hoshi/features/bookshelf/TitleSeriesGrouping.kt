package moe.antimony.hoshi.features.bookshelf

private val standalonePart = Regex("""(?:\s+|[〈(【\[])[上中下前後](?:巻|編)?[〉)】\]]?$""")
private val tailOfDecimal = Regex("""[0-9]+(?:\.[0-9]+)?$""")
private val tailOfRoman = Regex("""(?<![a-zA-Z])[IVXLCDM]+$""")
private val romanAtStart = Regex("""^[IVXLCDM]+(?![A-Za-z])""")
private val volumeMarker = Regex("""(?:第|その|(?<![a-z])vol(?:ume)?\.?)\s*$""", RegexOption.IGNORE_CASE)
private val word = Regex("""\S+""")
private val creditsSeparator = Regex("""[、,;/&]""")
private fun Char.isLatinLetter() = isLetter() && Character.UnicodeScript.of(code) == Character.UnicodeScript.LATIN
private fun positions(text: String) = text.indices.filter { i ->
    !text[i].isWhitespace() || (i > 0 && i < text.lastIndex && text[i - 1].isLatinLetter() && text[i + 1].isLatinLetter())
}
private fun key(text: String) = buildString { for (i in positions(text)) append(text[i].lowercaseChar()) }
private data class Work(val book: DiscoveryBook, val title: DiscoveryTitle) {
    val identity = key(title.text)
    val workWithoutPart = key(standalonePart.replace(title.text, ""))
    val credits = creditsSeparator.split(foldSeriesText(book.author.orEmpty())).map(::key).filter(String::isNotEmpty).toSet()
}

/** Keep the spelling for display and the original boundaries for assessing a match. */
private class Edge(val work: Work, val text: String, val reverse: Boolean = false, val isolatedWord: Boolean = false) {
    private val oriented = if (reverse) text.reversed() else text
    private val positions = positions(oriented)
    val index = key(oriented)

    fun name(length: Int): String {
        val piece = oriented.take(positions[length - 1] + 1)
        return if (reverse) piece.reversed() else piece
    }

    fun cutsWord(length: Int): Boolean {
        val pos = positions[length - 1]
        return oriented[pos].isLatinLetter() && oriented.getOrNull(pos + 1)?.isLatinLetter() == true
    }

    fun evidence(length: Int): Evidence {
        val last = positions[length - 1]
        val rest = oriented.substring(last + 1)
        val remaining = rest.trimStart()
        val next = remaining.firstOrNull() ?: return if (isolatedWord) Evidence.Boundary else Evidence.Delimited
        val roman = romanAtStart.find(remaining)?.value
        if (!reverse && (next.isDigit() || leadingOrdinal.containsMatchIn(remaining) || roman != null && romanNumeral.matches(roman))) {
            return Evidence.Numbered
        }
        val separated = !rest.first().isLetter() &&
            !(rest.first().isWhitespace() && next.isLatinLetter() && oriented[last].isLatinLetter())
        return if (separated) Evidence.Boundary else Evidence.Substring
    }
}

private fun edges(work: Work): List<Edge> = buildList {
    val text = work.title.text
    add(Edge(work, text))
    val beforePart = standalonePart.replace(text, "").trimEnd()
    if (beforePart != text) add(Edge(work, beforePart))
    add(Edge(work, beforePart, reverse = true))
    // Whole titles and independently delimited fragments share the same index.
    // A repeated word in a space-delimited language alone is weak evidence.
    for (tag in pairedTitleText.findAll(text)) {
        val core = tag.value.drop(1).dropLast(1).trim()
        if (core.isNotEmpty()) add(Edge(work, core))
    }
    for (fragment in word.findAll(text).map { it.value }.distinct()) {
        if (fragment.none { it.isLetter() && !it.isLatinLetter() }) continue
        val unwrapped = pairedTitleText.matchEntire(fragment)?.value?.let { it.drop(1).dropLast(1) } ?: fragment
        val core = unwrapped.trim { it in " -~〜—–" }
        if (core.isNotEmpty() && core != text) add(Edge(work, core, isolatedWord = core == fragment))
    }
}

private enum class Evidence { Substring, Boundary, Delimited, Numbered }

private fun withoutOrdinalSeparator(value: String): String {
    val trimmed = value.trimEnd { it in " ([〈【#:" }
    val last = trimmed.lastOrNull()
    // A paired dash or tilde belongs to the subtitle even when it touches the number.
    return if (last != null && last in "-~〜" && trimmed.count { it == last } % 2 == 1) {
        trimmed.dropLast(1).trimEnd()
    } else trimmed
}

private class Pattern(val name: String) {
    // A title can expose the same phrase in multiple ways. Each book gets only one vote.
    val hits = mutableMapOf<Work, Evidence>()
    fun add(work: Work, evidence: Evidence) {
        hits[work] = maxOf(evidence, hits[work] ?: Evidence.Substring)
    }
}

private fun collectPatterns(edges: List<Edge>, reverse: Boolean, patterns: MutableMap<String, Pattern>) {
    val sorted = edges.filter { it.reverse == reverse && it.index.isNotEmpty() }.sortedWith(compareBy({ it.index }, { it.text }, { it.work.book.id }))
    val seeds = sorted.filterNot { it.work.title.bonus }
    val names = linkedMapOf<String, String>()
    for ((left, right) in seeds.zipWithNext()) {
        var length = left.index.commonPrefixWith(right.index).length
        while (length > 0 && (left.cutsWord(length) || right.cutsWord(length))) length--
        if (length == 0) continue
        var name = left.name(length)
        if (!reverse) {
            val next = listOfNotNull(left.index.getOrNull(length), right.index.getOrNull(length))
            if (next.any(Char::isDigit)) name = tailOfDecimal.replace(name, "")
            if (next.any { it in "ivxlcdm" }) name = tailOfRoman.replace(name, "")
            name = volumeMarker.replace(withoutOrdinalSeparator(name), "").trimEnd()
        } else {
            name = name.trimStart { !it.isLetterOrDigit() }
        }
        if (name.count(Char::isLetter) < 2 || ordinalOnly.matches(name)) continue
        names.putIfAbsent(if (reverse) key(name).reversed() else key(name), name)
    }
    val lengths = names.keys.map(String::length).distinct().sorted()
    for (edge in sorted) {
        for (length in lengths) {
            if (length > edge.index.length) break
            val name = names[edge.index.take(length)] ?: continue
            if (edge.cutsWord(length)) continue
            patterns.getOrPut(key(name)) { Pattern(name) }.add(edge.work, edge.evidence(length))
        }
    }
}

private data class Match(
    val series: DiscoverySeries,
    val spelling: String,
    val evidence: Evidence,
    val support: Int,
    val matchesVolume: Boolean,
) {
    val nameLength = spelling.count(Char::isLetter)
}

private fun mostSpecific(options: List<Match>, retired: Set<DiscoverySeries>): DiscoverySeries? {
    val active = options.filter { it.series !in retired }
    val numbered = active.filter { it.matchesVolume }
    val contenders = numbered.ifEmpty { active }
    return contenders.firstOrNull { candidate ->
        contenders.none { longer ->
            longer.evidence >= Evidence.Boundary && longer.nameLength > candidate.nameLength &&
                longer.spelling.startsWith(candidate.spelling)
        }
    }?.series
}

internal fun discoverSeries(books: List<DiscoveryBook>): Map<String, DiscoverySeries> {
    val works = books.map { Work(it, DiscoveryTitle(it.title)) }
    val completeTitles = works.filterNot { it.title.bonus }.mapTo(mutableSetOf()) { it.identity }
    val edges = works.flatMap(::edges)
    val patterns = mutableMapOf<String, Pattern>()
    collectPatterns(edges, false, patterns)
    collectPatterns(edges, true, patterns)
    val choices = mutableMapOf<Work, MutableList<Match>>()
    for ((spelling, pattern) in patterns) {
        val seeds = pattern.hits.filterKeys { !it.title.bonus }
        val support = seeds.keys.distinctBy { it.identity }.size
        if (support < 2) continue
        val evidence = seeds.entries.groupBy({ it.key.identity }, { it.value }).values
            .map { it.max() }.sortedDescending()[1]
        val length = pattern.name.count(Char::isLetter)
        val weak = length < 4 && evidence == Evidence.Substring
        // A recurring short fragment needs three different works sharing a credit.
        // Keep independent author cohorts apart even if their display names coincide.
        val cohorts = if (weak) seeds.keys.flatMap { w -> w.credits.map { it to w.workWithoutPart } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
            .filterValues { it.size >= 3 } else emptyMap()
        for ((work, local) in pattern.hits) {
            val credit = if (weak) {
                val possible = work.credits.filter(cohorts::containsKey)
                if (possible.map { cohorts.getValue(it) }.distinct().size != 1) continue
                possible.min()
            } else null
            val corroborated = if (spelling in completeTitles) maxOf(evidence, Evidence.Delimited) else evidence
            val match = Match(DiscoverySeries(pattern.name, credit), spelling, corroborated,
                cohorts[credit]?.size ?: support, matchesVolume = local == Evidence.Numbered && evidence == Evidence.Numbered)
            choices.getOrPut(work) { mutableListOf() }.add(match)
        }
    }
    // Nested names are resolved by containment. For competing, unrelated phrases,
    // use whole-title or volume evidence from the catalog, then independent support.
    val rank = compareByDescending<Match> { it.evidence >= Evidence.Delimited }
        .thenByDescending { it.support }.thenByDescending { it.nameLength }.thenBy { it.series.key }
    val ranked = choices.mapValues { (_, matches) -> matches.sortedWith(rank) }
    val retired = mutableSetOf<DiscoverySeries>()
    while (true) {
        val winners = ranked.mapNotNull { (work, options) ->
            mostSpecific(options, retired)?.let { work to it }
        }.toMap()
        val singletons = winners.entries.groupBy { it.value }.filterValues { group ->
            group.filterNot { it.key.title.bonus }.distinctBy { it.key.identity }.size < 2
        }.keys
        if (singletons.isEmpty()) {
            val sources = works.filterNot { it.title.bonus }.groupBy { it.identity }
            val resolved = winners.toMutableMap()
            for (work in works.filter { it.title.quotedSource != null }) {
                val sourceSeries = sources[work.identity]?.map { winners[it] }?.distinct()?.singleOrNull()
                if (sourceSeries != null) resolved[work] = sourceSeries
            }
            return resolved.mapKeys { it.key.book.id }
        }
        retired.addAll(singletons)
    }
}
