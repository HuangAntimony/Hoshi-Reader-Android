package moe.antimony.hoshi.features.bookshelf

import java.util.Locale

internal data class DiscoveryBook(val id: String, val title: String, val author: String?)

private val storeNote = Regex("""【[^】]*(?:電子|特典|特装版|小冊子|BOOK☆WALKER|通常版)[^】]*】|(?:小冊子付)?特装版\s*:?|\([^()]*(?:文庫|ノベルス|ブックス|BOOKS)[^()]*\)""", RegexOption.IGNORE_CASE)
private val bonusQuote = Regex("""『([^『』]+)』.*(?:特典|書き下ろし|ショートストーリー)""")
private val bonusAfterTitle = Regex("""(?:購入特典|BOOK☆WALKER限定).*(?:ショートストーリー|特典SS)""")
private val white = Regex("""[\s\p{Z}]+""")
private val creditBoundary = Regex("""[、,;/&]""")
private val digitRun = Regex("""[0-9]+(?:\.[0-9]+)?$""")
private val romanRun = Regex("""(?<![A-Za-z])[IVX]+$""")
private val endMarker = Regex("""(?:第|その|(?<![A-Za-z])vol(?:ume)?\.?)[\s]*$""", RegexOption.IGNORE_CASE)
private val terminalPart = Regex("""(?:\s+|[〈(【])(?:[上中下前後](?:巻|編)?|[黒白])[〉)】]?$""")
private val separateTail = Regex("""(?:\s+|[。!?][ \-~]*)([^\s]+)$""")
private val titleSegment = Regex("""【[^】]+】|「[^」]+」|『[^』]+』|〈[^〉]+〉|\[[^\]]+]|\([^)]+\)|(?<= )[^ ]+(?= )""")
private val segmentWrappers = "【】「」『』〈〉()[]-~〜"
private val editionSegment = Regex("""特典|限定版|通常版|特装版|電子版|改訂版|新装版|完全版|増補版|小冊子|書き下ろし|文庫|ノベルス|ブックス|edition""", RegexOption.IGNORE_CASE)
private val followingRoman = Regex("""^[ivx]+(?:$|[^a-z])""")
private val breaksBeforeNumeral = "([〈【#"
private val wrappers = " -~〜"
private fun compact(text: String) = white.replace(text, "").lowercase(Locale.ROOT)

private data class Work(val book: DiscoveryBook, val title: String, val bonus: Boolean) {
    val key = compact(title)
    val credits = creditBoundary.split(foldSeriesText(book.author.orEmpty())).map(::compact).filter(String::isNotBlank)
}

private fun work(book: DiscoveryBook): Work {
    val folded = foldSeriesText(book.title)
    val quote = bonusQuote.find(storeNote.replace(folded, ""))
    val bonusTail = bonusAfterTitle.find(folded)
    val bonus = quote != null || bonusTail != null || folded.startsWith("【劇場特典】")
    val source = quote?.groupValues?.get(1) ?: folded.take(bonusTail?.range?.first ?: folded.length)
    val cleaned = white.replace(storeNote.replace(source, ""), " ").trim().let {
        if (bonus) it.trimStart('「', '『') else it
    }
    return Work(book, cleaned, bonus)
}

private enum class Form { Prefix, Tail, Suffix, Segment }

private data class View(val work: Work, val text: String, val form: Form, val head: String = "") {
    private val spaced = if (form == Form.Suffix) text.reversed() else text
    val key = compact(spaced)
    fun display(length: Int): String {
        var count = 0
        val segment = spaced.takeWhile { if (!it.isWhitespace()) count++; count <= length }.trim()
        return if (form == Form.Suffix) segment.reversed() else segment
    }
}

private fun views(work: Work): List<View> = buildList {
    add(View(work, work.title, Form.Prefix))
    val end = terminalPart.replace(work.title, "").trim()
    add(View(work, end, Form.Suffix))
    for (match in titleSegment.findAll(end)) {
        val head = compact(end.take(match.range.first))
        if (head.isEmpty() || match.range.last == end.lastIndex) continue
        val segment = match.value.trim { it in segmentWrappers }.trim()
        val letters = segment.count(Char::isLetter)
        if (letters >= 4 && (segment.any { it.code > 127 } || letters >= 8) &&
            !editionSegment.containsMatchIn(segment)) add(View(work, segment, Form.Segment, head))
    }
    separateTail.find(end)?.groupValues?.get(1)?.let { raw ->
        val tail = raw.trim { it in wrappers }
        if (tail.any(Char::isLetter)) add(View(work, tail, Form.Tail))
    }
}

private fun prefixName(a: View, b: View): String {
    val length = a.key.commonPrefixWith(b.key).length
    var display = a.display(length)
    if (a.form == Form.Suffix) return display.trimStart { !it.isLetterOrDigit() }
    // A lexical interval for volumes 1, 10 and 11 ends inside a number. Keep all its books
    // in the parent interval. A fixed numeral inside the actual name can remain.
    val following = listOf(a.key.getOrNull(length), b.key.getOrNull(length))
    if (following.any { it?.isDigit() == true }) display = digitRun.replace(display, "")
    if (following.any { it in listOf('i', 'v', 'x') }) display = romanRun.replace(display, "")
    return endMarker.replace(display.trimEnd { it in breaksBeforeNumeral || it.isWhitespace() }, "").trimEnd()
}

private class Candidate(val name: String, val form: Form, val seeds: List<Work>) {
    val key = compact(name)
    val distinctiveSuffix = form == Form.Suffix && key.length >= 6 && seeds.count { it.key.length <= key.length * 3 } >= 2
    // Weak endings such as 物語 need different title heads from the same contributor.
    val suffixCredits = if (form == Form.Suffix) seeds
        .flatMap { work -> work.credits.map { it to compact(terminalPart.replace(work.title, "")) } }
        .distinct().groupingBy { it.first }.eachCount().filterValues { it >= 3 }.keys else emptySet()
    val distinct = seeds.map { it.key }.toSet().size
}

private fun buildCandidates(views: List<View>, form: Form): List<Candidate> {
    val sorted = views.filter { !it.work.bonus && it.form == form && it.key.isNotEmpty() }
        .distinctBy { it.work.key to it.key }.sortedWith(compareBy({ it.key }, { it.text }, { it.work.book.id }))
    if (form == Form.Segment) {
        // A complete title segment can recur between different heads and subtitles.
        return sorted.groupBy { it.key }.mapNotNull { (_, repetitions) ->
            if (repetitions.distinctBy { it.head }.size >= 2) {
                Candidate(repetitions.first().text, form, repetitions.map { it.work })
            } else null
        }
    }
    val names = mutableMapOf<String, String>()
    for ((left, right) in sorted.zipWithNext()) {
        val name = prefixName(left, right)
        val key = compact(if (form == Form.Suffix) name.reversed() else name)
        if (key.length >= 2 && name.count(Char::isLetter) >= 2) names.putIfAbsent(key, name)
    }
    val output = mutableListOf<Candidate>()
    for ((key, name) in names) {
        val offset = sorted.binarySearchBy(key) { it.key }
        var i = if (offset < 0) -offset - 1 else offset
        while (i > 0 && sorted[i - 1].key == key) i--
        val matches = mutableListOf<View>()
        while (i < sorted.size && sorted[i].key.startsWith(key)) matches.add(sorted[i++])
        val distinct = matches.map { it.work.key }.distinct().size
        if (distinct < 2) continue
        val roots = matches.map { it.work }
        val sameCredit = roots.flatMap { it.credits }.groupingBy { it }.eachCount().values.any { it >= 2 }
        val hasBoundary = matches.any { it.key.length == key.length || it.key.getOrNull(key.length)?.isDigit() == true }
        when (form) {
            Form.Segment -> error("Segments use exact matching")
            Form.Suffix -> {
                // A short recurring title ending needs distinct heads in the same author's work.
                val substantial = matches.count { it.key.length <= key.length * 3 }
                val strong = key.length >= 6 && substantial >= 2
                if (!strong && (distinct < 3 || !sameCredit || substantial < 3)) continue
            }
            Form.Tail -> {
                if (key.length < 4 || !hasBoundary) continue
                val heads = roots.map { seed ->
                    val tail = separateTail.find(terminalPart.replace(seed.title, "")) ?: return@map ""
                    val head = seed.title.take(tail.range.first).trimEnd()
                    digitRun.replace(romanRun.replace(head, ""), "").trimEnd()
                }.distinct()
                if (heads.size < 2) continue
            }
            Form.Prefix -> {
                if (key.length < 4 && !hasBoundary && (distinct < 3 || !sameCredit)) continue
                if (key.length < 5 && !hasBoundary && !sameCredit) continue
            }
        }
        output.add(Candidate(name, form, roots))
    }
    return output
}

private fun separatesBranch(parent: Candidate, child: Candidate): Boolean {
    val extra = child.key.removePrefix(parent.key)
    // Adjacent words sharing a syllable don't justify a new branch. Repeated longer
    // extensions ending at a title or ordinal boundary can identify a subseries.
    if (extra.count(Char::isLetter) < 2 || extra.any(Char::isDigit)) return false
    val subtitle = extra.trim { !it.isLetterOrDigit() }
    if (child.distinct < parent.distinct && parent.seeds.count { !it.key.startsWith(child.key) &&
            it.key.contains(subtitle) } >= 2) return false
    val structural = child.seeds.count { seed ->
        val tail = seed.key.drop(child.key.length)
        tail.isEmpty() || !tail.first().isLetter() || followingRoman.containsMatchIn(tail)
    }
    return child.distinct == parent.distinct || structural >= 2 || (extra.length >= 4 && child.distinct >= 3)
}

private fun prefixFor(options: List<Candidate>, branches: MutableMap<Pair<Candidate, Candidate>, Boolean>): Candidate? {
    var parent: Candidate? = null
    for (candidate in options.sortedBy { it.key.length }) {
        val current = parent
        if (current == null || branches.getOrPut(current to candidate) { separatesBranch(current, candidate) }) {
            parent = candidate
        }
    }
    return parent
}

internal fun discoverSeries(books: List<DiscoveryBook>): Map<String, String> {
    val works = books.map(::work).sortedBy { it.book.id }
    val allViews = works.flatMap(::views)
    val candidates = Form.entries.flatMap { buildCandidates(allViews, it) }
    val byForm = candidates.groupBy { it.form }.mapValues { (form, group) ->
        group.associateBy { if (form == Form.Suffix) it.key.reversed() else it.key }
    }
    val choices = allViews.groupBy { it.work }.mapValues { (_, views) ->
        views.flatMap { view ->
            val index = byForm[view.form].orEmpty()
            if (view.form == Form.Segment) listOfNotNull(index[view.key])
            else (2..view.key.length).mapNotNull { index[view.key.take(it)] }
        }
    }
    val branches = mutableMapOf<Pair<Candidate, Candidate>, Boolean>()
    val prefixes = works.associateWith { w -> prefixFor(choices[w].orEmpty().filter { it.form == Form.Prefix }, branches) }
    val tails = works.associateWith { w -> choices[w].orEmpty().filter { it.form == Form.Tail }.maxByOrNull { it.key.length } }
    // A repeated subtitle establishes an alias for the common head. A single crossover
    // or special edition can never bridge two series.
    val aliases = works.filter { !it.bonus }.groupBy { prefixes[it] }.mapValues { (prefix, members) ->
        if (prefix == null) return@mapValues null
        val supported = members.groupBy { tails[it] }.filter { (tail, membersWithTail) ->
            tail != null && !prefix.key.contains(tail.key) && tail.key.length > prefix.key.length &&
                membersWithTail.map { it.key.substringBefore(tail.key) }.distinct().size >= 2
        }
        supported.keys.singleOrNull()
    }

    val selected = mutableMapOf<Work, Candidate>()
    for (w in works) {
        val prefix = prefixes[w]
        val tail = tails[w]
        val suffix = choices[w].orEmpty().filter { it.form == Form.Suffix && (it.distinctiveSuffix || w.credits.any(it.suffixCredits::contains)) }
            .maxWithOrNull(compareBy<Candidate> { it.distinct }.thenBy { it.key.length })
        val segment = choices[w].orEmpty().filter { it.form == Form.Segment }.maxByOrNull { it.key.length }
        val alias = aliases[prefix]
        val best = when {
            alias != null && (tail == alias || !w.title.contains(' ')) -> alias
            alias != null && tail == null -> null
            tail != null && (prefix == null || tail.key.length > prefix.key.length && !tail.key.contains(prefix.key)) -> tail
            suffix != null && (prefix == null || prefix.distinct < suffix.distinct &&
                prefix.key.endsWith(suffix.key) && prefix.key.length <= suffix.key.length * 3) -> suffix
            else -> prefix ?: suffix ?: segment
        }
        if (best != null) selected[w] = best
    }
    val live = selected.entries.filter { !it.key.bonus }.groupBy { it.value.key }
        .filterValues { members -> members.map { it.key.key }.distinct().size >= 2 }.keys
    return selected.entries.filter { it.value.key in live }.associate { it.key.book.id to it.value.name }
}
