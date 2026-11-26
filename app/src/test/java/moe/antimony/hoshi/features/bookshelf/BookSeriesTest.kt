package moe.antimony.hoshi.features.bookshelf

import java.io.File
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSeriesTest {
    private fun book(title: String, author: String? = "著者", id: String = title,
                     name: String? = null, volume: String? = null) = BookEntry(
        File(id), BookMetadata(id = id, title = title, lastAccess = 0.0, author = author,
            seriesNameOverride = name, seriesVolumeOverride = volume),
    )

    @Test
    fun readsCommonVolumeFormsAndPreservesTitleNumbers() {
        val forms = mapOf(
            "【電子特典付き】作品８．５（ＧＡ文庫）" to "8.5",
            "作品（四）" to "4", "作品 Ⅻ" to "12", "作品 第拾弐巻 副題" to "12",
            "作品3 灰の魔女" to "3", "作品Vol.03" to "3", "作品その五" to "5", "作品③" to "3",
            "作品 １〜３巻合本版" to "1–3",
        )
        for ((title, number) in forms) {
            val parsed = parseSeriesTitle(title)
            assertEquals(title, "作品", parsed.name)
            assertEquals(title, number, parsed.volume)
        }
        for (title in listOf("14歳とイラストレーター", "作品 40億", "作品 2024", "作品2024-2025", "作品3 歳の冒険", "君がくれた1/2",
            "A君(17)の戦争", "作品1999年", "作品 全5巻", "作品 合本版", "悪役令嬢レベル99")) {
            assertNull(title, parseSeriesTitle(title).volume)
        }
    }

    @Test
    fun infersOnlyUniqueUnnumberedFirstOfSameKnownAuthor() {
        val name = "悪役令嬢レベル99"
        val later = "$name その5"
        val pair = listOf(book(name), book(later))
        val catalog = resolveBookSeries(pair)
        assertEquals(listOf(name), catalog.groups.map { it.name })
        assertEquals("1", catalog.byBookId.getValue(name).volumeLabel)
        assertEquals("5", catalog.byBookId.getValue(later).volumeLabel)
        val ambiguous = listOf(
            pair + book(name, id = "copy"),
            listOf(book(name, null), book(later)),
            listOf(book(name), book(later, "別人")),
            pair + book("$name 第1巻"),
        )
        for (library in ambiguous) assertNull(resolveBookSeries(library).byBookId.getValue(name).volumeLabel)
        val glued = resolveBookSeries(listOf(book("ジタンヌ90"), book("ジタンヌ90 Vol.2")))
        assertEquals("ジタンヌ90", glued.groups.single().name)
        assertEquals("1", glued.byBookId.getValue("ジタンヌ90").volumeLabel)
    }

    @Test
    fun countsDistinctVolumesSeparatelyForEachAuthor() {
        val books = listOf(book("作品 2"), book("作品 2", id = "copy"), book("作品 3", "B"))
        assertTrue(resolveBookSeries(books).groups.isEmpty())
        val groups = resolveBookSeries(books + book("作品 3", id = "three") + book("作品 2", "B", id = "two")).groups
        assertEquals(2, groups.map { it.key }.distinct().size)
        assertTrue(groups.all { it.books.map { book -> book.metadata.author }.distinct().size == 1 })
    }

    @Test
    fun bonusAndOmnibusAreNotEvidenceForVolumeOne() {
        val bonus = "『作品3』BOOK☆WALKER限定書き下ろしショートストーリー"
        val omnibus = "作品 1-3巻合本版"
        val books = listOf(book("作品2【電子特典付き】"), book(bonus), book(omnibus))
        val catalog = resolveBookSeries(books)
        assertTrue(catalog.groups.isEmpty())
        assertNull(catalog.byBookId.getValue(bonus).volumeLabel)
        val ordered = resolveBookSeries(books + book("作品3 下") + book("作品3 上"))
        assertEquals(listOf(omnibus, "作品2【電子特典付き】", "作品3 上", "作品3 下", bonus),
            ordered.groups.single().books.map(BookEntry::displayTitle))
    }

    @Test
    fun overridesHaveIndependentAutomaticAndExplicitEmptyValues() {
        val books = listOf(book("作品2", name = "", volume = ""), book("作品3", name = "編選", volume = "序章"))
        val catalog = resolveBookSeries(books)
        assertEquals(BookSeriesInfo(null, null), catalog.byBookId["作品2"])
        assertEquals(BookSeriesInfo("編選", "序章"), catalog.byBookId["作品3"])
        assertEquals(listOf(books.last()), catalog.groups.single().books)
        val moved = resolveBookSeries(listOf(book("作品", name = "別名"), book("作品2")))
        assertEquals(BookSeriesInfo("別名", "1"), moved.byBookId["作品"])
        val labels = listOf("10", "2.5", "4-6", "", "序章", "2", "2 下", "2 上")
        val custom = resolveBookSeries(labels.mapIndexed { index, label -> book("本$index", name = "編選", volume = label) })
        assertEquals(listOf("2", "2 上", "2 下", "2.5", "4-6", "10", "序章", null),
            custom.groups.single().books.map { custom.byBookId.getValue(it.metadata.id).volumeLabel })
    }
    @Test
    fun editorGetsRecognizedSeriesBelowDirectoryThreshold() {
        val solo = listOf("魔女の旅々 第3巻", "『魔女の旅々3』限定特典SS", "魔女の旅々 1–3巻合本版")
        for (title in solo) {
            val catalog = resolveBookSeries(listOf(book(title)))
            assertTrue(catalog.groups.isEmpty())
            assertEquals("魔女の旅々", catalog.byBookId.getValue(title).seriesName)
        }
        assertNull(resolveBookSeries(listOf(book("単行本"))).byBookId.getValue("単行本").seriesName)
    }

    @Test
    fun siblingCorrectionsInvalidateFirstVolumeEvidence() {
        for (later in listOf(book("作品2", name = ""), book("作品2", name = "別作品"), book("作品2", volume = ""))) {
            val first = resolveBookSeries(listOf(book("作品"), later)).byBookId.getValue("作品")
            assertNull(first.volumeLabel)
        }
        val existingFirst = resolveBookSeries(listOf(book("作品"), book("作品2"), book("作品3", volume = "1")))
        assertNull(existingFirst.byBookId.getValue("作品").volumeLabel)
    }

    @Test
    fun missingAuthorCanCorroborateNameButCannotEstablishFirstVolume() {
        val name = "ジタンヌ90"
        for ((first, later) in listOf(null to "著者", "著者" to null)) {
            val books = listOf(book(name, first), book("$name Vol.2", later))
            val catalog = resolveBookSeries(books)
            assertTrue(catalog.groups.isEmpty())
            assertNull(catalog.byBookId.getValue(name).volumeLabel)
        }
    }

    @Test
    fun bonusWithGuestAuthorJoinsOnlyOneMatchingSourceSeries() {
        val bonus = book("『魔女の旅々3』限定特典SS", "ゲスト")
        val originals = listOf(book("魔女の旅々3 灰の魔女"), book("魔女の旅々4"))
        val catalog = resolveBookSeries(originals + bonus)
        assertEquals(bonus, catalog.groups.single().books.last())
        assertNull(catalog.byBookId.getValue(bonus.metadata.id).volumeLabel)
        val conflicting = listOf(book("魔女の旅々 1", "別人"), book("魔女の旅々 2", "別人"))
        assertTrue(resolveBookSeries(originals + conflicting + bonus).groups.none { bonus in it.books })
    }
    @Test
    fun editorAutomaticValuesHonorSiblingsEvenWhenEditingAManualBook() {
        val first = book("作品", name = "手動", volume = "序章")
        val later = book("作品2")
        fun preview(sibling: BookEntry, draftName: String?, draftVolume: String?): BookSeriesInfo? {
            val entries = listOf(first, sibling)
            return automaticSeriesForEditor(first, entries, resolveBookSeries(entries), draftName, draftVolume)
        }
        assertNull(preview(later, null, "序章")?.seriesName)
        assertEquals("1", preview(later, "手動", null)?.volumeLabel)
        assertEquals(BookSeriesInfo("作品", "1"), preview(later, null, null))
        assertEquals(BookSeriesInfo(null, null), preview(book("作品2", name = ""), null, null))
    }

    @Test
    fun completeSeriesNamesRetainPunctuation() {
        val books = listOf(book("作品！"), book("作品？ 第2巻"), book("作品。 第3巻"))
        assertTrue(resolveBookSeries(books).groups.isEmpty())
        assertNull(resolveBookSeries(books).byBookId.getValue("作品！").volumeLabel)
        val match = listOf(book("作品！"), book("作品!2"))
        assertEquals("1", resolveBookSeries(match).byBookId.getValue("作品！").volumeLabel)
    }

    @Test
    fun bookstoreBonusTagsDistinguishIncludedAndStandaloneStories() {
        val standalone = parseSeriesTitle("作品3【BOOK☆WALKER限定書き下ろしショートストーリー】")
        assertTrue(standalone.bonus)
        assertNull(standalone.volume)
        assertEquals("作品", standalone.name)
        for (tag in listOf("電子特典付き", "BOOK☆WALKER限定ショートストーリー付き",
            "BOOK☆WALKER限定書き下ろしショートストーリー収録")) {
            val edition = parseSeriesTitle("作品 第3巻【$tag】")
            assertTrue(edition.regular)
            assertEquals("3", edition.volume)
        }
        assertNull(parseSeriesTitle("作品 21 歳").volume)
    }

    @Test
    fun omnibusEditionTagCanPrecedeTheName() {
        val ranged = parseSeriesTitle("【合本版】作品 第1–3巻")
        assertEquals("作品", ranged.name)
        assertEquals("1–3", ranged.volume)
        val counted = parseSeriesTitle("【合本版】作品 全3巻")
        assertEquals("作品", counted.name)
        assertNull(counted.volume)
        assertTrue(listOf(ranged, counted).none { it.regular })
    }
    @Test
    fun leadingVolumeTagsNameTheFollowingWork() {
        val name = "本好きの下剋上～司書になるためには手段を選んでいられません～"
        val novel = book("【小説24巻】${name}第五部「女神の化身III」 (TOブックスラノベ)")
        val nextNovel = book("【小説25巻】${name}第五部「女神の化身IV」 (TOブックスラノベ)")
        val distinct = book("【小説5巻】別作品")
        val otherVolume = book("別作品 第6巻")
        val ordinary = book("【第3巻】旅の日記！")
        val catalog = resolveBookSeries(listOf(novel, nextNovel, distinct, otherVolume, ordinary))
        assertEquals(setOf(listOf(novel, nextNovel), listOf(distinct, otherVolume)),
            catalog.groups.map { it.books }.toSet())
        assertEquals(BookSeriesInfo(foldSeriesText(name), "24"), catalog.byBookId[novel.metadata.id])
        assertEquals(BookSeriesInfo("旅の日記!", "3"), catalog.byBookId[ordinary.metadata.id])
        val trailingTag = parseSeriesTitle("本好きの下剋上 第三部 1【小説9巻】")
        assertEquals("本好きの下剋上", trailingTag.name)
        assertEquals("9", trailingTag.volume)
        assertNull(parseSeriesTitle("【未知のラベル3巻】作品").volume)
    }
    @Test
    fun unknownLeadingLabelsCannotJoinUnrelatedWorks() {
        for ((open, close) in listOf("（" to "）", "［" to "］", "〈" to "〉", "＜" to "＞", "〔" to "〕")) {
            val books = listOf(book("${open}小説3巻${close}甲"), book("${open}小説4巻${close}乙"))
            val catalog = resolveBookSeries(books)
            assertTrue(catalog.groups.isEmpty())
            assertTrue(catalog.byBookId.values.all { it == BookSeriesInfo(null, null) })
        }
    }
}
