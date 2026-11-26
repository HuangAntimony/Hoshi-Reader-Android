package moe.antimony.hoshi.features.bookshelf

import java.math.BigDecimal
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.StoredSeries
import moe.antimony.hoshi.features.sync.syncKey

internal data class BookSeriesCatalog(
    val groups: List<BookSeriesGroup> = emptyList(),
    val byBookId: Map<String, BookSeriesInfo> = emptyMap(),
    val parsedTitles: Map<String, SeriesTitle> = emptyMap(),
)

internal data class BookSeriesGroup(
    val key: String,
    val name: String,
    val books: List<BookEntry>,
    val author: String? = null,
    val displayName: String = name,
)

private val BookSeriesGroup.authorKey get() = author?.let(::compactAuthorSpaces)

internal fun List<BookSeriesGroup>.seriesNameTaken(group: BookSeriesGroup, name: String): Boolean =
    any { it.key != group.key && it.authorKey == group.authorKey && it.displayName.syncKey() == name }

internal fun List<BookSeriesGroup>.seriesDetails(duplicatesOnly: Boolean = false): Map<String, String?> = buildMap {
    val byName = this@seriesDetails.groupBy { foldSeriesText(it.displayName).lowercase() }
    for (sameName in byName.values) {
        if (duplicatesOnly && sameName.size == 1) continue
        val authorCounts = sameName.groupingBy { it.authorKey }.eachCount()
        for (group in sameName) {
            val author = group.author?.takeIf { it.isNotBlank() && authorCounts[group.authorKey] == 1 }
            put(group.key, author ?: group.books.firstOrNull()?.displayTitle ?: group.author)
        }
    }
}

internal data class BookSeriesInfo(
    val seriesName: String?,
    val volumeLabel: String?,
    val groupKey: String? = null,
)

private const val japaneseNameLetter = """[\p{sc=Han}\p{sc=Hiragana}\p{sc=Katakana}ー]"""
private val japaneseNameSpace = Regex("""($japaneseNameLetter)[\s\p{Z}]+(?=$japaneseNameLetter)""")
private fun compactAuthorSpaces(text: String): String = japaneseNameSpace.replace(text, "$1")

private data class SeriesBook(val entry: BookEntry, val title: SeriesTitle, val authorSpelling: String, val assignment: String?) {
    val author = compactAuthorSpaces(authorSpelling)

    fun supportsSource(name: String): Boolean {
        if (assignment == null) return true
        val key = seriesKey(name)
        return compactAuthorSpaces(assignment) == SeriesIdentity(key, author).key || assignment == SeriesIdentity(key, "").key
    }
}

private data class SeriesIdentity(val name: String, val author: String) {
    val key get() = "${name.length}:$name$author"
}

private val numericVolume = Regex("""([0-9]+(?:\.[0-9]+)?)(?:\s*[-–—~〜]\s*([0-9]+(?:\.[0-9]+)?))?\s*([上中下前後])?""")

private data class Member(
    val book: SeriesBook,
    val label: String?,
    private val splitPosition: Int? = null,
    val automaticName: String = book.title.name,
) {
    private val number = label?.let { numericVolume.matchEntire(foldSeriesText(it)) }
    val start = number?.groupValues?.get(1)?.toBigDecimalOrNull() ?: splitPosition?.toBigDecimal()
    val end = number?.groupValues?.get(2)?.toBigDecimalOrNull() ?: start
    val part = when (number?.groupValues?.get(3) ?: label) {
        "上", "前" -> 1
        "中" -> 2
        "下", "後" -> 3
        else -> 0
    }
}

internal val sideBookSubtitle = Regex("""^[-~〜:・「(]*(?:外伝|番外編|短編集|画集|イラスト集|another-|extra-)""")
private val splitSequences = listOf(listOf("上", "中", "下"), listOf("上", "下"), listOf("前", "後"))

private val memberOrder = compareBy<Member> { it.start == null }
    .thenBy { it.start }.thenBy { it.end }.thenBy { it.part }
    .thenBy { it.label == null }.thenBy { if (it.start == null) it.label else null }
    .thenBy { it.book.entry.displayTitle }.thenBy { it.book.entry.metadata.id }

internal fun resolveBookSeries(
    books: List<BookEntry>,
    library: SeriesLibrary = SeriesLibrary(),
    previousTitles: Map<String, SeriesTitle> = emptyMap(),
): BookSeriesCatalog {
    val titles = mutableMapOf<String, SeriesTitle>()
    val parsed = books.map { book ->
        val name = book.displayTitle
        val title = titles.getOrPut(name) { previousTitles[name] ?: parseSeriesTitle(name) }
        SeriesBook(book, title, foldSeriesText(book.metadata.author.orEmpty()),
            library.assignments[book.metadata.seriesMembershipKey])
    }
    return groupSeries(parsed, library).copy(parsedTitles = titles)
}

internal fun automaticSeriesForEditor(
    entry: BookEntry,
    books: List<BookEntry>,
    catalog: BookSeriesCatalog,
    library: SeriesLibrary,
): BookSeriesInfo? {
    val metadata = entry.metadata
    if (metadata.seriesVolumeOverride == null) return catalog.byBookId[metadata.id]
    val draft = entry.copy(metadata = metadata.copy(seriesVolumeOverride = null))
    return resolveBookSeries(books.map { if (it.metadata.id == metadata.id) draft else it }, library, catalog.parsedTitles).byBookId[metadata.id]
}

private fun correctEmbeddedNumbers(books: List<SeriesBook>): List<SeriesBook> {
    // An explicit volume such as "ジタンヌ90 Vol.2" identifies the whole preceding name.
    val witnesses = books.filter {
        val title = it.title
        title.regular && title.volume != null && !title.bareNumber && it.entry.metadata.seriesVolumeOverride?.isBlank() != true
    }.groupBy { seriesKey(it.title.name) }.mapValues { (_, siblings) -> siblings.map { it.author }.filter(String::isNotEmpty).toSet() }
    return books.map { book ->
        val title = book.title
        val authors = witnesses[seriesKey(title.whole)]
        val compatible = authors != null && (authors.isEmpty() || book.author in authors ||
            (authors.size == 1 && (book.author.isEmpty() || title.bonus)))
        if (compatible && (title.bareNumber || title.bonus)) {
            book.copy(title = title.copy(name = title.whole, volume = null, bareNumber = false))
        } else book
    }
}

private fun matchUnnumberedSeries(members: List<Member>): List<Member> {
    // Only numbered works establish a prefix. Prefer the most specific match by the same author.
    val namesByAuthor = members.filter {
        it.book.title.regular && it.start != null && it.book.author.isNotEmpty() &&
            (it.book.title.volume != null || it.book.title.part.isNotEmpty())
    }.groupBy { it.book.author }.mapValues { (_, numbered) ->
        numbered.map { it.automaticName }.associateBy(::seriesKey).entries.sortedByDescending { it.key.length }
    }
    return members.map { member ->
        val title = member.book.title
        if (title.volume != null || title.part.isNotEmpty() || (!title.regular && !title.bonus)) return@map member
        val key = seriesKey(title.name)
        val match = namesByAuthor[member.book.author]?.firstOrNull { (prefix) ->
            key.startsWith(prefix) && (key == prefix || prefix.codePointCount(0, prefix.length) >= 4)
        }
        if (match == null) member else member.copy(automaticName = match.value)
    }
}

private fun membersWithVolumes(books: List<SeriesBook>): List<Member> {
    fun splitIdentity(book: SeriesBook) = SeriesIdentity(seriesKey(book.title.name), book.author)
    val splitParts = books.filter {
        it.title.volume == null && it.title.part.isNotEmpty() && it.entry.metadata.seriesVolumeOverride?.isBlank() != true
    }.groupBy(::splitIdentity)
        .mapValues { (_, parts) -> parts.map { it.title.part }.toSet() }

    return books.map { book ->
        val title = book.title
        val label = book.entry.metadata.seriesVolumeOverride?.trim() ?: when {
            title.volume == null -> title.part
            title.part.isEmpty() -> title.volume
            else -> "${title.volume} ${title.part}"
        }
        val splitPosition = if (title.volume == null && title.part.isNotEmpty() && label == title.part) {
            val parts = splitParts[splitIdentity(book)].orEmpty()
            splitSequences.firstOrNull { title.part in it && parts.containsAll(it) }
                ?.let { it.indexOf(title.part) + 1 }
        } else null
        Member(book, label.takeIf(String::isNotEmpty), splitPosition)
    }
}

private data class InferredSeries(val identity: SeriesIdentity, val key: String)

private fun inferredBuckets(members: List<Member>, library: SeriesLibrary): Map<InferredSeries, List<Member>> {
    val buckets = mutableMapOf<InferredSeries, MutableList<Member>>()
    // In an inferred key the title is already space-free. Only the author suffix can change.
    val savedKeys = (library.names.keys + library.series.keys).groupBy(::compactAuthorSpaces)
    for ((name, sameName) in members.groupBy { seriesKey(it.automaticName) }) {
        val authors = sameName.filter { it.book.title.regular && it.book.supportsSource(it.automaticName) }
            .map { it.book.author }.filter(String::isNotEmpty).distinct()
        val authorlessKey = SeriesIdentity(name, "").key
        val savedAuthor = library.series[authorlessKey]?.author?.let(::compactAuthorSpaces)
        val onlyAuthor = (authors + listOfNotNull(savedAuthor)).distinct().singleOrNull()
        val knownKey = onlyAuthor?.let { SeriesIdentity(name, it).key }
        val hasSeparateKeys = knownKey != null && authorlessKey in savedKeys && knownKey in savedKeys
        for (member in sameName) {
            val book = member.book
            val author = when {
                book.author.isEmpty() && hasSeparateKeys -> ""
                book.author.isEmpty() || book.title.bonus -> onlyAuthor ?: book.author
                else -> book.author
            }
            val identity = SeriesIdentity(name, author)
            val spellings = savedKeys[identity.key].orEmpty()
            val key = when {
                spellings.size == 1 -> spellings.single()
                // Two separately saved groups can each have their own name and explicit members.
                spellings.size > 1 -> SeriesIdentity(name, book.authorSpelling).key.takeIf { it in spellings }
                    ?: identity.key.takeIf { it in spellings } ?: spellings.min()
                author == (savedAuthor ?: onlyAuthor) && authorlessKey in savedKeys -> authorlessKey
                else -> identity.key
            }
            buckets.getOrPut(InferredSeries(identity, key), ::mutableListOf).add(member)
        }
    }
    return buckets
}

private fun inferredFirst(identity: SeriesIdentity, siblings: List<Member>): Member? {
    if (siblings.none { it.book.author == identity.author && it.book.title.regular &&
            it.start != null && it.start > BigDecimal.ONE }) return null
    if (siblings.any { it.start != null && it.start <= BigDecimal.ONE && it.end!! >= BigDecimal.ONE }) return null

    val candidates = siblings.filter { member ->
        val book = member.book
        val suffix = seriesKey(book.title.whole).removePrefix(identity.name)
        book.author.isNotEmpty() && book.author == identity.author && book.title.regular && book.title.volume == null &&
            book.title.part.isEmpty() && book.entry.metadata.seriesVolumeOverride == null &&
            !sideBookSubtitle.containsMatchIn(suffix)
    }
    return candidates.singleOrNull() ?: candidates.singleOrNull { seriesKey(it.book.title.whole) == identity.name }
}

private fun inferFirstVolumes(sourceSeries: InferredSeries, members: List<Member>): List<Member> {
    // Moving books together preserves their shared volume evidence. Books left in the source
    // series only use siblings that stayed there.
    val byAssignment = members.groupBy { it.book.assignment?.takeUnless { key -> key == sourceSeries.key } }
    val source = byAssignment[null].orEmpty()
    return byAssignment.flatMap { (assignment, assigned) ->
        val evidence = if (assignment == null || source.isEmpty()) assigned else source + assigned
        val first = inferredFirst(sourceSeries.identity, evidence)
        assigned.map { if (it === first) it.copy(label = "1") else it }
    }
}

private fun groupSeries(books: List<SeriesBook>, library: SeriesLibrary): BookSeriesCatalog {
    val members = matchUnnumberedSeries(membersWithVolumes(correctEmbeddedNumbers(books)))
    val definitions = library.series.toMutableMap()
    val byGroup = mutableMapOf<String, MutableList<Member>>()
    val info = mutableMapOf<String, BookSeriesInfo>()
    for ((sourceSeries, candidates) in inferredBuckets(members, library)) {
        val identity = sourceSeries.identity
        val inferredKey = sourceSeries.key.takeIf { identity.name.isNotEmpty() }
        if (inferredKey != null) {
            val stored = library.series[inferredKey]
            val displayAuthor = stored?.author ?: candidates.firstOrNull { it.book.author == identity.author }
                ?.book?.authorSpelling?.ifEmpty { null } ?: identity.author.ifEmpty { null }
            definitions[inferredKey] = StoredSeries(stored?.name ?: candidates.first().automaticName, displayAuthor)
        }
        for (member in inferFirstVolumes(sourceSeries, candidates)) {
            val book = member.book
            val key = book.assignment ?: inferredKey
            if (!key.isNullOrEmpty()) byGroup.getOrPut(key, ::mutableListOf).add(member)
            val recognized = member.automaticName.takeIf { it.isNotEmpty() && book.assignment == null &&
                (book.title.volume != null || !book.title.regular) }
            info[book.entry.metadata.id] = BookSeriesInfo(recognized, member.label)
        }
    }
    val groups = byGroup.mapNotNull { (key, assigned) ->
        val definition = definitions[key] ?: return@mapNotNull null
        val explicit = key in library.series || key in library.names || assigned.any { it.book.assignment == key }
        if (!explicit) {
            val volumes = assigned.filter { it.book.title.regular }.mapNotNull { it.start?.stripTrailingZeros() }
            if (volumes.distinct().size < 2) return@mapNotNull null
        }
        val displayName = library.names[key] ?: definition.name
        val ordered = assigned.sortedWith(memberOrder).map { member ->
            info[member.book.entry.metadata.id] = BookSeriesInfo(displayName, member.label, key)
            member.book.entry
        }
        BookSeriesGroup(key, definition.name, ordered, definition.author, displayName)
    }
    return BookSeriesCatalog(groups.sortedWith(compareBy({ it.displayName }, { it.key })), info)
}
