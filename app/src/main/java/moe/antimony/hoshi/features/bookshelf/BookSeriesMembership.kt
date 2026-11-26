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
        SeriesChoice.Automatic -> return copy(assignments = assignments - bookKeys)
        SeriesChoice.None -> ""
        is SeriesChoice.Existing -> choice.key.also { key ->
            if (key !in series) {
                val group = catalog.groups.find { it.key == key } ?: return this
                definitions = series + (key to StoredSeries(group.name, group.author))
            }
        }
        is SeriesChoice.New -> {
            val name = choice.name.trim().syncKey()
            if (name.isEmpty()) return this
            // A second submission may arrive before the picker sees the first one's new series.
            val existing = series.keys.firstOrNull { key ->
                key.startsWith(ManualSeriesKeyPrefix) &&
                    foldSeriesText(names[key] ?: series.getValue(key).name).equals(foldSeriesText(name), ignoreCase = true)
            }
            existing ?: "$ManualSeriesKeyPrefix${UUID.randomUUID()}".also { key ->
                definitions = series + (key to StoredSeries(name))
            }
        }
    }
    return copy(series = definitions, assignments = assignments + bookKeys.associateWith { key })
}
