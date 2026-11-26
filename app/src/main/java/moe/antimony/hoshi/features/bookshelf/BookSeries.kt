package moe.antimony.hoshi.features.bookshelf

import java.math.BigDecimal
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.features.sync.syncKey

internal data class BookSeriesCatalog(
    val groups: List<BookSeriesGroup> = emptyList(),
    val byBookId: Map<String, BookSeriesInfo> = emptyMap(),
)

internal data class BookSeriesGroup(
    val key: String,
    val name: String,
    val books: List<BookEntry>,
    val author: String? = null,
    val displayName: String = name,
)

internal fun List<BookSeriesGroup>.withDisplayNames(names: Map<String, String>): List<BookSeriesGroup> {
    if (names.isEmpty()) return this
    return map { group -> names[group.key]?.let { group.copy(displayName = it) } ?: group }
        .sortedWith(compareBy({ it.displayName }, { it.key }))
}

internal fun List<BookSeriesGroup>.seriesNameTaken(group: BookSeriesGroup, name: String): Boolean =
    any { it.key != group.key && it.author == group.author && (it.name.syncKey() == name || it.displayName.syncKey() == name) }

internal data class BookSeriesInfo(
    val seriesName: String?,
    val volumeLabel: String?,
)

private data class SeriesBook(val entry: BookEntry, val title: SeriesTitle, val author: String)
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
    val name = (book.entry.metadata.seriesNameOverride ?: automaticName).trim().takeIf(String::isNotEmpty)
    val manuallyNamed = !book.entry.metadata.seriesNameOverride.isNullOrBlank()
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

private val sideBookSubtitle = Regex("""^[-~〜:・「(]*(?:外伝|番外編|短編集|画集|イラスト集|another-|extra-)""")
private val splitSequences = listOf(listOf("上", "中", "下"), listOf("上", "下"), listOf("前", "後"))

private val memberOrder = compareBy<Member> { it.start == null }
    .thenBy { it.start }.thenBy { it.end }.thenBy { it.part }
    .thenBy { it.label == null }.thenBy { if (it.start == null) it.label else null }
    .thenBy { it.book.entry.displayTitle }.thenBy { it.book.entry.metadata.id }

internal fun resolveBookSeries(books: List<BookEntry>): BookSeriesCatalog {
    val parsed = books.map { book ->
        SeriesBook(book, parseSeriesTitle(book.displayTitle), foldSeriesText(book.metadata.author.orEmpty()))
    }
    return groupSeries(parsed)
}

internal fun automaticSeriesForEditor(
    entry: BookEntry,
    books: List<BookEntry>,
    catalog: BookSeriesCatalog,
    nameOverride: String?,
    volumeOverride: String?,
): BookSeriesInfo? {
    val metadata = entry.metadata
    if (nameOverride == metadata.seriesNameOverride && volumeOverride == metadata.seriesVolumeOverride) {
        return catalog.byBookId[metadata.id]
    }
    val draft = entry.copy(metadata = metadata.copy(seriesNameOverride = nameOverride, seriesVolumeOverride = volumeOverride))
    return resolveBookSeries(books.map { if (it.metadata.id == metadata.id) draft else it }).byBookId[metadata.id]
}

private fun correctEmbeddedNumbers(books: List<SeriesBook>): List<SeriesBook> {
    // An explicit volume such as "ジタンヌ90 Vol.2" identifies the whole preceding name.
    val witnesses = books.filter {
        val title = it.title
        title.regular && title.volume != null && !title.bareNumber && it.entry.metadata.seriesVolumeOverride?.isBlank() != true
    }.groupBy {
        val manualName = it.entry.metadata.seriesNameOverride
        seriesKey(foldSeriesText(manualName ?: it.title.name))
    }.mapValues { (_, siblings) -> siblings.map { it.author }.filter(String::isNotEmpty).toSet() }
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
        it.book.title.regular && it.start != null && it.name != null && it.book.author.isNotEmpty() &&
            (it.book.title.volume != null || it.book.title.part.isNotEmpty() || it.manuallyNamed)
    }.groupBy { it.book.author }.mapValues { (_, numbered) ->
        numbered.mapNotNull { it.name }.associateBy(::seriesKey).entries.sortedByDescending { it.key.length }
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
        val metadata = it.entry.metadata
        it.title.volume == null && it.title.part.isNotEmpty() && metadata.seriesVolumeOverride?.isBlank() != true &&
            (metadata.seriesNameOverride == null || seriesKey(foldSeriesText(metadata.seriesNameOverride)) == seriesKey(it.title.name))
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

private fun groupSeries(books: List<SeriesBook>): BookSeriesCatalog {
    val groups = mutableListOf<BookSeriesGroup>()
    val info = mutableMapOf<String, BookSeriesInfo>()
    val members = matchUnnumberedSeries(membersWithVolumes(correctEmbeddedNumbers(books)))
    val byName = members.groupBy { seriesKey(foldSeriesText(it.name.orEmpty())) }
    val buckets = mutableMapOf<SeriesIdentity, List<Member>>()
    for ((key, sameName) in byName) {
        val authors = sameName.filter { it.book.title.regular }.map { it.book.author }
            .filter(String::isNotEmpty).distinct()
        val byAuthor = sameName.groupBy {
            if (it.book.author.isEmpty() || it.book.title.bonus) authors.singleOrNull() ?: it.book.author
            else it.book.author
        }
        for ((author, candidates) in byAuthor) buckets[SeriesIdentity(key, author)] = candidates
    }

    // A book may keep its inferred volume after a name-only edit. Look up the evidence under
    // its original name, using its siblings' current overrides for both name and number.
    fun firstCandidate(member: Member): Boolean {
        val book = member.book
        val suffix = seriesKey(book.title.whole).removePrefix(seriesKey(member.automaticName))
        return book.author.isNotEmpty() && book.title.regular && book.title.volume == null &&
            book.title.part.isEmpty() && book.entry.metadata.seriesVolumeOverride == null &&
            !sideBookSubtitle.containsMatchIn(suffix)
    }
    val firstVolumes = mutableSetOf<String>()
    val candidatesByTitle = members.filter(::firstCandidate).groupBy {
        SeriesIdentity(seriesKey(it.automaticName), it.book.author)
    }
    for ((identity, candidates) in candidatesByTitle) {
        val siblings = buckets[identity] ?: continue
        if (siblings.none { it.book.author == identity.author && it.book.title.regular &&
                it.start != null && it.start > BigDecimal.ONE }) continue
        if (siblings.any { it.start != null && it.start <= BigDecimal.ONE && it.end!! >= BigDecimal.ONE }) continue
        val currentIds = siblings.mapTo(HashSet()) { it.book.entry.metadata.id }
        val currentCandidates = candidates.count { it.book.entry.metadata.id in currentIds }
        val exactIds = candidates.filter { seriesKey(it.book.title.whole) == identity.name }.mapTo(HashSet()) { it.book.entry.metadata.id }
        val currentExact = exactIds.count { it in currentIds }
        for (candidate in candidates) {
            val id = candidate.book.entry.metadata.id
            val competing = if (id in exactIds) currentExact else currentCandidates
            if (competing == (if (id in currentIds) 1 else 0)) firstVolumes += id
        }
    }

    for ((identity, candidates) in buckets) {
        val resolved = candidates.map { if (it.book.entry.metadata.id in firstVolumes) it.copy(label = "1") else it }
        val numbered = resolved.filter { it.book.title.regular }.mapNotNull { it.start?.stripTrailingZeros() }
        val show = identity.name.isNotEmpty() && (resolved.any { it.manuallyNamed } || numbered.distinct().size >= 2)
        val name = if (show) resolved.firstOrNull { it.manuallyNamed }?.name ?: resolved.first().name else null
        if (name != null) {
            groups += BookSeriesGroup(identity.key, name, resolved.sortedWith(memberOrder).map { it.book.entry },
                identity.author.ifEmpty { null })
        }
        for (member in resolved) {
            val title = member.book.title
            val recognized = name ?: member.name.takeIf { title.volume != null || !title.regular }
            info[member.book.entry.metadata.id] = BookSeriesInfo(recognized, member.label)
        }
    }
    return BookSeriesCatalog(groups.sortedWith(compareBy({ it.name }, { it.key })), info)
}
