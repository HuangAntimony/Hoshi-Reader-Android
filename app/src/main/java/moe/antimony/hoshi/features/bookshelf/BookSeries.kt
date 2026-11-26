package moe.antimony.hoshi.features.bookshelf

import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.StoredSeries
import moe.antimony.hoshi.features.sync.syncKey

internal data class BookSeriesCatalog(
    val groups: List<BookSeriesGroup> = emptyList(),
    val byBookId: Map<String, BookSeriesInfo> = emptyMap(),
    val parsedTitles: Map<String, CatalogTitle> = emptyMap(),
    val discovery: CatalogDiscovery = CatalogDiscovery(),
    val unassignedDiscovery: CatalogDiscovery = discovery,
    val editorEvidence: Map<String, VolumeEvidence> = emptyMap(),
)

internal data class BookSeriesGroup(
    val key: String,
    val name: String,
    val books: List<BookEntry>,
    val author: String? = null,
    val displayName: String = name,
    private val identityAuthor: String? = author,
) {
    val definition get() = StoredSeries(name, identityAuthor)
}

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

internal val sideBookSubtitle = Regex("""^[-~〜:・「(]*(?:外伝|番外編|短編集|画集|イラスト集|another-|extra-)""")

internal class CatalogTitle(raw: String) {
    val discovery = DiscoveryTitle(raw)
    val legacy by lazy { parseSeriesTitle(raw) }
}

internal data class CatalogDiscovery(
    val books: List<DiscoveryBook> = emptyList(),
    val groups: Map<String, DiscoverySeries> = emptyMap(),
) {
    fun recognize(current: List<DiscoveryBook>): CatalogDiscovery =
        if (current == books) this else CatalogDiscovery(current, discoverSeries(current))
}

private data class CatalogBook(
    val entry: BookEntry,
    val input: DiscoveryBook,
    val title: CatalogTitle,
    val assignment: String?,
) {
    val id get() = input.id
    val author = foldSeriesText(input.author.orEmpty())
    val authorKey = compactAuthorSpaces(author)
}

private data class SeriesSource(val key: String, val name: String, val author: String? = null)

/** Both generations of inferred keys store the name length before the name and optional contributor. */
private data class SavedSeries(
    val key: String, val name: String, val encodedName: String, val suffix: String, val author: String?,
) {
    val nameKey = seriesKey(foldSeriesText(name))
    val authorKey = compactAuthorSpaces(suffix)

    companion object {
        fun from(key: String, stored: StoredSeries?): SavedSeries? {
            val separator = key.indexOf(':')
            if (separator < 1) return null
            val length = key.take(separator).toIntOrNull() ?: return null
            val payload = key.substring(separator + 1)
            if (length !in 1..payload.length) return null
            val encoded = payload.take(length)
            return SavedSeries(key, stored?.name ?: encoded, encoded, payload.drop(length), stored?.author)
        }
    }
}

private fun savedSources(
    books: List<CatalogBook>,
    groups: Map<String, DiscoverySeries>,
    saved: List<SavedSeries>,
): Map<String, SeriesSource> {
    if (saved.isEmpty()) return emptyMap()
    val bySpelling = saved.groupBy { discoveryNameKey(it.name) }
    val currentNames = groups.values.mapTo(mutableSetOf()) { discoveryNameKey(it.name) }
    // Older keys discarded all spaces and case. Use that fallback only for an encoded
    // legacy spelling that has no exact title family of its own in this library.
    val byLegacyName = saved.filter { it.encodedName == it.nameKey && discoveryNameKey(it.name) !in currentNames }
        .groupBy { it.nameKey }
    fun candidates(name: String): List<SavedSeries>? =
        bySpelling[discoveryNameKey(name)] ?: byLegacyName[seriesKey(name)]
    val matches = books.associateWith { book ->
        val found = groups[book.id]
        if (found != null) candidates(found.name) else {
            // With one surviving book a title family may only be identifiable from its
            // previous key. An independently recognized branch keeps its own identity.
            candidates(book.title.legacy.name) ?: candidates(book.title.legacy.whole)
                ?: bySpelling.values.filter { book.input.matchesSeriesName(it.first().name) }.singleOrNull()
        }
    }
    val authorsBySeries = matches.entries.filter { (book, options) ->
        options != null && book.authorKey.isNotEmpty() && !book.title.discovery.bonus &&
            (book.assignment == null || options.any { it.key == book.assignment })
    }.groupBy({ it.value }, { it.key.authorKey }).mapValues { it.value.toSet() }
    return buildMap {
        for ((book, options) in matches) {
            if (options == null) continue
            val found = groups[book.id]
            val authors = authorsBySeries[options].orEmpty()
            val authorless = options.singleOrNull { it.suffix.isEmpty() }
            val credits = if (found == null) discoveryCredits(book.input.author) else setOfNotNull(found.contributor)
            val useSourceAuthor = book.authorKey.isEmpty() && authorless == null ||
                book.title.discovery.bonus && found != null && options.size == 1
            val author = if (useSourceAuthor) authors.singleOrNull() ?: book.authorKey else book.authorKey
            val qualified = options.filter { it.suffix.isNotEmpty() && (it.authorKey == author || it.suffix in credits) }
            val match = qualified.singleOrNull() ?: qualified.firstOrNull { it.suffix == book.author }
                ?: qualified.firstOrNull { it.suffix == book.authorKey }
                ?: authorless?.takeIf {
                    book.authorKey.isEmpty() || book.authorKey == it.author?.let(::compactAuthorSpaces) ||
                        (it.author == null && (authors.size == 1 || options.size == 1 && found?.key == it.key))
                } ?: continue
            val name = found?.name ?: match.name
            put(book.id, SeriesSource(match.key, name, match.author ?: match.suffix.ifEmpty { null }))
        }
    }
}

internal class VolumeEvidence(
    private val books: List<DiscoveryBook>,
    private val group: DiscoverySeries?,
    private val overrides: Map<String, String>,
) {
    fun labels(automaticBook: String? = null): Map<String, String> {
        val groups = if (group == null) emptyMap() else books.associate { it.id to group }
        return discoverVolumes(books, groups, if (automaticBook == null) overrides else overrides - automaticBook)
    }
}

private fun catalogVolumes(
    books: List<CatalogBook>,
    sources: Map<String, SeriesSource>,
    editor: MutableMap<String, VolumeEvidence>,
): Map<String, String> = buildMap {
    for ((source, siblings) in books.groupBy { sources[it.id] }) {
        // A moved book keeps evidence from its title family. Books still at the source use
        // only siblings that stayed there. Unrelated titles selected into one shelf stay independent.
        val destinations = siblings.groupBy { book -> book.assignment?.takeUnless { it == source?.key } }
        val unassigned = destinations[null].orEmpty()
        for ((destination, members) in destinations) {
            val evidence = if (source != null && destination != null) unassigned + members else members
            val overrides = evidence.mapNotNull { book -> book.entry.metadata.seriesVolumeOverride?.let { book.id to it } }.toMap()
            val context = VolumeEvidence(evidence.map { it.input }, source?.let { DiscoverySeries(it.name) }, overrides)
            val labels = context.labels()
            for (book in members) {
                labels[book.id]?.let { put(book.id, it) }
                if (book.id in overrides) {
                    editor[book.id] = if (source == null) VolumeEvidence(listOf(book.input), null, emptyMap()) else context
                }
            }
        }
    }
}

private val splitSequences = listOf(listOf("上", "中", "下"), listOf("上", "下"), listOf("前", "後"))

private class OrderedMember(val book: CatalogBook, val label: String?, parts: Set<String>) {
    private val number = label?.let { seriesVolumeLabelPattern.matchEntire(foldSeriesText(it)) }
    private val split = splitSequences.firstOrNull { label in it && parts.containsAll(it) }
    val start = number?.groupValues?.get(1)?.toBigDecimalOrNull() ?: split?.let { (it.indexOf(label) + 1).toBigDecimal() }
    val end = number?.groupValues?.get(2)?.toBigDecimalOrNull() ?: start
    val part = when (number?.groupValues?.get(3) ?: label) {
        "上", "前" -> 1
        "中" -> 2
        "下", "後" -> 3
        else -> 0
    }
}

private val memberOrder = compareBy<OrderedMember> { it.start == null }
    .thenBy { it.start }.thenBy { it.end }.thenBy { it.part }
    .thenBy { it.label == null }.thenBy { if (it.start == null) it.label else null }
    .thenBy { it.book.entry.displayTitle }.thenBy { it.book.id }

internal fun resolveBookSeries(
    books: List<BookEntry>,
    library: SeriesLibrary = SeriesLibrary(),
    previous: BookSeriesCatalog = BookSeriesCatalog(),
): BookSeriesCatalog {
    val titles = mutableMapOf<String, CatalogTitle>()
    val parsed = books.map { entry ->
        val name = entry.displayTitle
        val title = titles.getOrPut(name) { previous.parsedTitles[name] ?: CatalogTitle(name) }
        val input = DiscoveryBook(entry.metadata.id, name, entry.metadata.author, title.discovery)
        CatalogBook(entry, input, title, library.assignments[entry.metadata.seriesMembershipKey])
    }
    val discovery = previous.discovery.recognize(parsed.map { it.input })
    val unassigned = parsed.filter { it.assignment == null }
    val free = if (unassigned.size == parsed.size) discovery else previous.unassignedDiscovery.recognize(unassigned.map { it.input })
    val savedKeys = library.series.keys + library.names.keys + parsed.mapNotNull { it.assignment }
    val saved = savedKeys.mapNotNull { SavedSeries.from(it, library.series[it]) }
    val retained = savedSources(parsed, discovery.groups + free.groups, saved)
    fun automatic(book: CatalogBook, groups: Map<String, DiscoverySeries>): SeriesSource? {
        retained[book.id]?.let { return it }
        val group = groups[book.id] ?: return null
        // An authorless historical key can coexist with a different saved edition of this title.
        val key = if (group.key in savedKeys) DiscoverySeries(group.name, book.authorKey).key else group.key
        return SeriesSource(key, group.name, group.contributor)
    }
    val sources = parsed.mapNotNull { book ->
        automatic(book, if (book.assignment == null && book.id in free.groups) free.groups else discovery.groups)
            ?.let { book.id to it }
    }.toMap()
    val editor = mutableMapOf<String, VolumeEvidence>()
    val labels = catalogVolumes(parsed, sources, editor)
    val members = parsed.groupBy { book -> book.assignment ?: automatic(book, free.groups)?.key }
    val definitions = library.series.toMutableMap()
    for (source in sources.values) definitions.putIfAbsent(source.key, StoredSeries(source.name, source.author))
    for (series in saved) definitions.putIfAbsent(series.key, StoredSeries(series.name, series.author ?: series.suffix.ifEmpty { null }))

    val info = mutableMapOf<String, BookSeriesInfo>()
    val groups = mutableListOf<BookSeriesGroup>()
    for ((key, assigned) in members) {
        val definition = definitions[key]
        val visible = definition != null && key != null && (key in library.series || key in library.names ||
            assigned.any { it.assignment == key } || assigned.asSequence().filterNot { it.title.discovery.bonus }
                .map { it.title.discovery.text }.distinct().take(2).count() == 2)
        if (visible) {
            val displayName = library.names[key] ?: definition.name
            val parts = assigned.mapNotNullTo(mutableSetOf()) { labels[it.id] }
            val ordered = assigned.map { book ->
                info[book.id] = BookSeriesInfo(displayName, labels[book.id], key)
                OrderedMember(book, labels[book.id], parts)
            }.sortedWith(memberOrder).map { it.book.entry }
            val authors = assigned.filter { it.author.isNotEmpty() && (it.assignment == null || sources[it.id]?.key == key) }
                .distinctBy { it.authorKey }
            val displayAuthor = definition.author ?: authors.singleOrNull()?.author
            groups.add(BookSeriesGroup(key, definition.name, ordered, displayAuthor, displayName, definition.author))
        } else {
            for (book in assigned) {
                val hint = if (book.assignment == null) book.title.legacy.takeIf { it.volume != null || !it.regular }?.name else null
                info[book.id] = BookSeriesInfo(hint, labels[book.id])
            }
        }
    }
    return BookSeriesCatalog(groups.sortedWith(compareBy({ it.displayName }, { it.key })), info, titles, discovery, free, editor)
}

internal fun automaticSeriesForEditor(entry: BookEntry, catalog: BookSeriesCatalog): BookSeriesInfo? {
    val id = entry.metadata.id
    val current = catalog.byBookId[id] ?: return null
    val evidence = catalog.editorEvidence[id] ?: return current
    return current.copy(volumeLabel = evidence.labels(automaticBook = id)[id])
}
