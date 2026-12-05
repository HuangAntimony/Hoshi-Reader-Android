package moe.antimony.hoshi.features.bookshelf

import java.io.File
import kotlin.random.Random
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Replay the catalog entry point and the raw title/volume engine on the same title metadata.
 *
 * Set HOSHI_SERIES_INPUT and HOSHI_SERIES_OUTPUT to distinct JSONL paths, then run
 * :app:testDebugUnitTest --tests '*SeriesDiscoveryReplayTest.replaySnapshot' --rerun.
 * The input contains one ReplayBook per line and assumes no saved series assignments or names.
 * Previous comparison output is also valid input. Its computed columns are ignored.
 */
class SeriesDiscoveryReplayTest {
    @Serializable
    private data class ReplayBook(
        val id: String,
        val title: String,
        val author: String? = null,
        val volumeOverride: String? = null,
    ) {
        fun entry(override: String?) = BookEntry(
            File(id),
            BookMetadata(id = id, title = title, author = author, lastAccess = 0.0, seriesVolumeOverride = override),
        )
    }

    @Serializable
    private data class Comparison(
        val id: String,
        val title: String,
        val author: String?,
        val oldGroup: String?,
        val oldName: String?,
        val oldVolume: String?,
        val newGroup: String?,
        val newName: String?,
        val newVolume: String?,
        val volumeOverride: String?,
        val oldAutoVolume: String?,
        val newAutoVolume: String?,
    )

    private fun compare(rows: List<ReplayBook>): List<Comparison> {
        require(rows.map { it.id }.toSet().size == rows.size) { "Duplicate book ID" }
        val entries = rows.map { it.entry(it.volumeOverride) }
        val baseline = resolveBookSeries(entries)
        val discoveryBooks = rows.map { DiscoveryBook(it.id, it.title, it.author) }
        val groups = discoverSeries(discoveryBooks)
        val volumes = discoverVolumes(discoveryBooks, groups)
        return rows.mapIndexed { index, row ->
            val old = baseline.byBookId.getValue(row.id)
            val oldAutomatic = if (row.volumeOverride == null) old.volumeLabel else {
                automaticSeriesForEditor(entries[index], baseline)?.volumeLabel
            }
            val group = groups[row.id]
            val automatic = volumes[row.id]
            Comparison(
                row.id, row.title, row.author, old.groupKey, old.seriesName.takeIf { old.groupKey != null },
                old.volumeLabel, group?.key, group?.name, (row.volumeOverride?.trim() ?: automatic)?.takeIf(String::isNotEmpty),
                row.volumeOverride, oldAutomatic, automatic,
            )
        }
    }

    @Test
    fun replaySnapshot() {
        val input = System.getenv("HOSHI_SERIES_INPUT")
        val output = System.getenv("HOSHI_SERIES_OUTPUT")
        assumeTrue("Optional local JSONL snapshot", input != null || output != null)
        requireNotNull(input)
        requireNotNull(output)
        require(File(input).canonicalFile != File(output).canonicalFile)
        val decoder = Json { ignoreUnknownKeys = true }
        val rows = File(input).readLines().map { decoder.decodeFromString<ReplayBook>(it) }
        require(rows.isNotEmpty())
        val result = compare(rows)
        val expected = result.associateBy { it.id }
        for (permutation in listOf(rows.reversed(), rows.shuffled(Random(583)))) {
            assertEquals("Discovery depends on import order", expected, compare(permutation).associateBy { it.id })
        }
        File(output).bufferedWriter().use { writer ->
            for (book in result) writer.appendLine(Json.encodeToString(book))
        }
    }

    @Test
    fun catalogUsesSharedTitlesEvenWithoutVolumeNumbers() {
        val entries = listOf("海辺の観測所 春の潮", "海辺の観測所 夏の波", "海辺の観測所 秋の風").mapIndexed { i, title ->
            ReplayBook(i.toString(), title).entry(null)
        }
        val catalog = resolveBookSeries(entries)
        val group = catalog.groups.single()
        assertEquals("海辺の観測所", group.displayName)
        assertEquals(entries.toSet(), group.books.toSet())
        for (book in entries) {
            assertEquals(BookSeriesInfo(group.displayName, null, group.key), catalog.byBookId[book.metadata.id])
        }
    }

    @Test
    fun membershipAndDisplayedVolumesAreComparedIndependently() {
        val books = listOf(
            ReplayBook("1", "長いシリーズ名 第1巻", volumeOverride = "上"),
            ReplayBook("2", "長いシリーズ名 第2巻", volumeOverride = ""),
            ReplayBook("3", "長いシリーズ名 第3巻"),
            ReplayBook("4", "長いシリーズ名 第4巻"),
        )
        val result = compare(books)
        assertEquals(1, result.mapNotNull { it.oldGroup }.distinct().size)
        assertEquals(1, result.mapNotNull { it.newGroup }.distinct().size)
        assertEquals(listOf("1", "2", "3", "4"), result.map { it.oldAutoVolume })
        assertEquals(listOf("1", "2", "3", "4"), result.map { it.newAutoVolume })
        assertEquals(listOf("上", null, "3", "4"), result.map { it.newVolume })
        assertEquals(result.map { it.oldVolume }, result.map { it.newVolume })
    }
}
