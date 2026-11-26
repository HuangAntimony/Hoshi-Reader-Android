package moe.antimony.hoshi.features.bookshelf

import java.util.UUID
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.StoredSeries
import moe.antimony.hoshi.features.sync.syncKey

internal const val ManualSeriesKeyPrefix = "manual:"

internal sealed interface SeriesChoice {
    data object Automatic : SeriesChoice
    data object None : SeriesChoice
    data class Existing(val key: String) : SeriesChoice
    data class New(val name: String) : SeriesChoice
}

internal fun SeriesLibrary.seriesChoiceFor(entry: BookEntry): SeriesChoice =
    when (val key = assignments[entry.metadata.seriesMembershipKey]) {
        null -> SeriesChoice.Automatic
        "" -> SeriesChoice.None
        else -> SeriesChoice.Existing(key)
    }

internal fun SeriesLibrary.assignBooks(
    bookKeys: Set<String>,
    choice: SeriesChoice,
    catalog: BookSeriesCatalog,
): SeriesLibrary {
    if (bookKeys.isEmpty()) return this
    var definitions = series
    val key = when (choice) {
        SeriesChoice.Automatic -> null
        SeriesChoice.None -> ""
        is SeriesChoice.Existing -> choice.key.also { key ->
            val group = catalog.groups.find { it.key == key } ?: return this
            if (key !in series) {
                if (key.startsWith(ManualSeriesKeyPrefix)) return this
                definitions = series + (key to StoredSeries(group.name, group.author))
            }
        }
        is SeriesChoice.New -> {
            val name = choice.name.trim().syncKey()
            if (name.isEmpty()) return this
            // A second submission may arrive before the picker sees the first one's new series.
            val folded = foldSeriesText(name)
            val existing = catalog.groups.firstOrNull { group ->
                group.key.startsWith(ManualSeriesKeyPrefix) && group.key in series &&
                    foldSeriesText(group.displayName).equals(folded, ignoreCase = true)
            }?.key
            existing ?: "$ManualSeriesKeyPrefix${UUID.randomUUID()}".also { key ->
                definitions = series + (key to StoredSeries(name))
            }
        }
    }
    val updated = if (key == null) assignments - bookKeys else assignments + bookKeys.associateWith { key }
    val used = updated.values.toSet()
    val retired = definitions.keys.filter { it.startsWith(ManualSeriesKeyPrefix) && it !in used }
    return copy(series = definitions - retired, names = names - retired, assignments = updated)
}

internal fun SeriesLibrary.removeSeries(group: BookSeriesGroup): SeriesLibrary {
    val key = group.key
    // Archived books with explicit assignments may be absent from the catalog.
    val members = group.books.mapTo(mutableSetOf()) { it.metadata.seriesMembershipKey }
    assignments.filterValues { it == key }.keys.forEach(members::add)
    return copy(series = series - key, names = names - key, assignments = assignments + members.associateWith { "" })
}
