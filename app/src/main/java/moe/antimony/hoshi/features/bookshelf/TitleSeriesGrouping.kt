package moe.antimony.hoshi.features.bookshelf

import java.math.BigDecimal
import java.util.SortedMap

private val standalonePart = Regex("""(?:\s+|[〈(【\[])[上中下前後](?:巻|編)?[〉)】\]]?$""")
private val tailOfDecimal = Regex("""[0-9]+(?:\.[0-9]+)?$""")
private val tailOfRoman = Regex("""(?<![a-zA-Z])[IVXLCDM]+$""")
private val volumeMarker = Regex("""(?:第|その|(?<![a-z])vol(?:ume)?\.?)\s*$""", RegexOption.IGNORE_CASE)
private val word = Regex("""\S+""")
private val creditsSeparator = Regex("""[、,;/&]""")
private fun Char.isLatinLetter() = isLetter() && Character.UnicodeScript.of(code) == Character.UnicodeScript.LATIN
private fun String.cutsLatinWord(offset: Int) =
    getOrNull(offset - 1)?.isLatinLetter() == true && getOrNull(offset)?.isLatinLetter() == true
private fun positions(text: String) = text.indices.filter { i ->
    !text[i].isWhitespace() || (i > 0 && i < text.lastIndex && text[i - 1].isLatinLetter() && text[i + 1].isLatinLetter())
}
private fun key(text: String) = buildString { for (i in positions(text)) append(text[i].lowercaseChar()) }
internal fun discoveryNameKey(text: String): String = key(foldSeriesText(text))

internal fun discoveryCredits(author: String?): Set<String> =
    creditsSeparator.split(foldSeriesText(author.orEmpty())).map(::key).filter(String::isNotEmpty).toSet()

private data class Work(val book: DiscoveryBook) {
    val title = book.parsedTitle
    val identity = key(title.text)
    val workWithoutPart = key(standalonePart.replace(title.text, ""))
    val credits = discoveryCredits(book.author)
    private val sourceOffsets by lazy(LazyThreadSafetyMode.NONE) { positions(title.text) }

    fun textAfter(spelling: String): String? {
        var index = identity.indexOf(spelling)
        while (index >= 0) {
            val end = index + spelling.length
            if (!identity.cutsLatinWord(index) && !identity.cutsLatinWord(end)) {
                return title.text.substring(sourceOffsets[end - 1] + 1).trimStart()
            }
            index = identity.indexOf(spelling, index + 1)
        }
        return null
    }
}

/** Retain the original spelling when a shared string is used as the display name. */
private class Edge(val work: Work, val text: String, val reverse: Boolean = false) {
    private val oriented = if (reverse) text.reversed() else text
    private val positions = positions(oriented)
    val index = key(oriented)

    fun name(length: Int): String {
        val piece = oriented.take(positions[length - 1] + 1)
        return if (reverse) piece.reversed() else piece
    }

    fun cutsWord(length: Int): Boolean = oriented.cutsLatinWord(positions[length - 1] + 1)

    fun followingNumber(length: Int): String? {
        if (reverse) return null
        val last = positions[length - 1]
        // A decimal continuation belongs to the number already in the candidate.
        val rest = text.substring(last + 1)
        if (text[last].isDigit() && (rest.firstOrNull()?.isDigit() == true ||
                rest.startsWith('.') && rest.getOrNull(1)?.isDigit() == true)) return null
        return leadingVolume(rest.dropWhile { !it.isLetterOrDigit() && it != '#' })?.number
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
        if (core.isNotEmpty() && core != text) add(Edge(work, core))
    }
}

/** A saved series may have just one book left, too few to discover a new group. */
internal fun DiscoveryBook.matchesSeriesName(name: String): Boolean {
    val normalized = key(foldSeriesText(name))
    if (normalized.isEmpty()) return false
    return edges(Work(this)).any { edge ->
        val prefix = if (edge.reverse) normalized.reversed() else normalized
        edge.index.startsWith(prefix) && !edge.cutsWord(prefix.length)
    }
}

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
    val hits = mutableMapOf<Work, MutableSet<String>>()
    // Read after indexing so duplicate copies of a normalized title count once.
    val titles by lazy { hits.keys.filterNot { it.title.bonus }.mapTo(mutableSetOf()) { it.identity } }
    fun add(work: Work, number: String?) {
        val observed = hits.getOrPut(work) { mutableSetOf() }
        if (number != null) observed.add(number)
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
            patterns.getOrPut(key(name)) { Pattern(name) }.add(edge.work, edge.followingNumber(length))
        }
    }
}

/** In "A B" and "A 2 B", the recurring B (or the end of both titles) locates the optional volume after A. */
private fun titlesWithPairedVolume(
    spelling: String,
    works: List<Work>,
    recurringPhrases: SortedMap<Int, Set<String>>,
): Set<String> {
    val numbered = mutableMapOf<String, MutableSet<String>>()
    val unnumbered = mutableMapOf<String, MutableSet<String>>()
    for (work in works) {
        val rest = work.textAfter(spelling) ?: continue
        val volume = leadingVolume(rest, allowBareYear = false)
        if (volume != null && volume.number.toBigDecimal() <= BigDecimal.ONE) continue
        val examples = if (volume == null) unnumbered else numbered
        val following = if (volume == null) rest else rest.drop(volume.length).removePrefix("巻")
        val tail = key(following).trim { !it.isLetterOrDigit() }
        if (tail.isEmpty()) examples.getOrPut("") { mutableSetOf() }.add(work.identity)
        for ((length, phrases) in recurringPhrases) {
            if (length > tail.length) break
            if (tail.cutsLatinWord(length)) continue
            val prefix = tail.take(length)
            if (prefix != spelling && prefix in phrases) examples.getOrPut(prefix) { mutableSetOf() }.add(work.identity)
        }
    }
    return buildSet {
        for ((tail, titles) in numbered) {
            val peers = unnumbered[tail] ?: continue
            addAll(titles)
            addAll(peers)
        }
    }
}

private data class Match(
    val series: DiscoverySeries,
    val text: String,
    val completeTitle: Boolean,
    val numbered: Boolean,
    val starts: Int,
    val differentHeads: Boolean,
    val support: Int,
    val matchesVolume: Boolean,
    val pairedTitles: Lazy<Set<String>>?,
) {
    val nameLength = text.count(Char::isLetter)
}

private fun mostSpecific(title: String, options: List<Match>, retired: Set<DiscoverySeries>): DiscoverySeries? {
    val eligible = options.filter { it.series !in retired }
    eligible.singleOrNull()?.let { return it.series }
    fun hasPairedVolume(match: Match) = match.pairedTitles?.value?.contains(title) == true
    val available = if (eligible.any(::hasPairedVolume)) {
        eligible.filter { it.matchesVolume || hasPairedVolume(it) }
    } else eligible
    // A recurring name inside two identically formatted editions can also be
    // witnessed by other, differently titled works.
    val active = available.filterNot { outer ->
        !outer.completeTitle && available.any { inner ->
            inner.differentHeads && inner.support > outer.support && inner.nameLength < outer.nameLength &&
                outer.text.indexOf(inner.text) > 0 && !outer.text.endsWith(inner.text)
        }
    }
    val numbered = active.filter { it.matchesVolume }
    val contenders = numbered.ifEmpty { active }
    return contenders.firstOrNull { candidate ->
        contenders.none { longer ->
            val extension = longer.nameLength - candidate.nameLength
            // Reusing an unnumbered branch should account for at least as much
            // shared text as the extra series name costs to introduce.
            extension > 0 && longer.text.startsWith(candidate.text) &&
                (longer.completeTitle || longer.numbered || extension.toLong() * longer.support >= longer.nameLength)
        }
    }?.series
}

internal fun discoverSeries(books: List<DiscoveryBook>): Map<String, DiscoverySeries> {
    val works = books.map(::Work)
    val completeTitles = works.filterNot { it.title.bonus }.mapTo(mutableSetOf()) { it.workWithoutPart }
    val edges = works.flatMap(::edges)
    val patterns = mutableMapOf<String, Pattern>()
    collectPatterns(edges, false, patterns)
    collectPatterns(edges, true, patterns)
    val recurringPhrases = patterns.filterValues { it.titles.size >= 2 }.keys
        .groupBy(String::length).mapValues { it.value.toSet() }.toSortedMap()
    val byText = patterns.values.groupBy { it.name.filter(Char::isLetterOrDigit).lowercase() }
    val spellingVariants = patterns.keys.groupBy { name -> name.trimEnd { !it.isLetterOrDigit() } }
    val choices = mutableMapOf<Work, MutableList<Match>>()
    for ((spelling, pattern) in patterns) {
        val seeds = pattern.hits.keys.filterNot { it.title.bonus }
        val distinct = seeds.distinctBy { it.identity }
        val support = distinct.size
        if (support < 2) continue
        // A title and subtitle present in exactly the same works still identify
        // that family when an edition prints them together before its number.
        val text = spelling.filter(Char::isLetterOrDigit)
        val repeatsSameNames = (1 until text.length).any { i ->
            val headings = byText[text.take(i)] ?: return@any false
            val subtitles = byText[text.drop(i)] ?: return@any false
            headings.any { head -> head.titles.size > support && subtitles.any { it.titles == head.titles } &&
                head.titles.containsAll(pattern.titles) }
        }
        if (repeatsSameNames) continue
        val completeTitle = spelling in completeTitles
        val numberedWorks = distinct.filter { pattern.hits.getValue(it).isNotEmpty() }
        val numbered = numberedWorks.size >= 2 && numberedWorks.flatMap { pattern.hits.getValue(it) }.distinct().size >= 2
        val starts = distinct.count { it.identity.startsWith(spelling) }
        val differentHeads = distinct.asSequence().map { it.identity.substringBefore(spelling).filter(Char::isLetterOrDigit) }
            .distinct().take(2).count() == 2
        val length = spelling.count(Char::isLetter)
        val weak = length < 4 && !completeTitle && !numbered
        // A short common ending needs three works by the same contributor.
        // Two titles can establish a common heading when it accounts for most of each.
        val cohorts = if (weak) seeds.flatMap { w -> w.credits.map { it to w.workWithoutPart } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
            .filterValues { titles -> titles.size >= 3 || titles.size == 2 && titles.all {
                it.startsWith(spelling) && length * 2 > it.count(Char::isLetterOrDigit)
            } } else emptyMap()
        // Keep a shared heading's printed spelling (such as a final exclamation mark)
        // across equivalent text matches. This only sets the display name.
        val variants = spellingVariants.getValue(spelling.trimEnd { !it.isLetterOrDigit() })
        val sharedSpelling = variants.filter { variant ->
            variant.startsWith(spelling) && variant.length > spelling.length && distinct.all { it.identity.startsWith(variant) }
        }.maxByOrNull(String::length)
        val displayName = sharedSpelling?.let { patterns.getValue(it).name } ?: pattern.name
        val pairedTitlesByCredit = mutableMapOf<String?, Lazy<Set<String>>>()
        for ((work, numbers) in pattern.hits) {
            val credit = if (weak) {
                val possible = work.credits.filter(cohorts::containsKey)
                if (possible.map { cohorts.getValue(it) }.distinct().size != 1) continue
                possible.min()
            } else null
            val paired = if (numbered || numberedWorks.isEmpty()) null else pairedTitlesByCredit.getOrPut(credit) {
                lazy(LazyThreadSafetyMode.NONE) {
                    val peers = if (credit == null) distinct else seeds.filter { credit in it.credits }.distinctBy { it.identity }
                    titlesWithPairedVolume(spelling, peers, recurringPhrases)
                }
            }
            val match = Match(DiscoverySeries(displayName, credit), text, completeTitle, numbered,
                starts, differentHeads, cohorts[credit]?.size ?: support, matchesVolume = numbered && numbers.isNotEmpty(),
                pairedTitles = paired)
            choices.getOrPut(work) { mutableListOf() }.add(match)
        }
    }
    // Nested names are resolved by containment. For competing, unrelated phrases,
    // use whole-title or volume evidence from the catalog, then independent support.
    val rank = compareByDescending<Match> { it.completeTitle || it.numbered }
        .thenByDescending { it.support }.thenByDescending { it.starts }.thenByDescending { it.nameLength }.thenBy { it.series.key }
    val ranked = choices.mapValues { (_, matches) -> matches.sortedWith(rank) }
    val retired = mutableSetOf<DiscoverySeries>()
    while (true) {
        val winners = ranked.mapNotNull { (work, options) ->
            mostSpecific(work.identity, options, retired)?.let { work to it }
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
