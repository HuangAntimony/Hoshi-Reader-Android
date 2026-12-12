package moe.antimony.hoshi.features.bookshelf

import java.io.File
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.SeriesLibrary
import moe.antimony.hoshi.epub.StoredSeries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSeriesTest {
    private fun book(title: String, author: String? = "著者", id: String = title,
                     volume: String? = null) = BookEntry(
        File(id), BookMetadata(id = id, title = title, lastAccess = 0.0, author = author,
            seriesVolumeOverride = volume),
    )

    private val manualId = "manual:baa8a37a-b53e-4338-a26a-aebcca64f7cf"

    private fun manualLibrary(name: String, vararg members: BookEntry) = SeriesLibrary(
        series = mapOf(manualId to StoredSeries(name)),
        assignments = members.associate { it.metadata.seriesMembershipKey to manualId },
    )

    @Test
    fun catalogUsesSharedTitlesEvenWithoutVolumeNumbers() {
        val entries = listOf("海辺の観測所 春の潮", "海辺の観測所 夏の波", "海辺の観測所 秋の風").mapIndexed { i, title ->
            book(title, author = null, id = i.toString())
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
        val entries = listOf(
            book("長いシリーズ名 第1巻", author = null, id = "1", volume = "上"),
            book("長いシリーズ名 第2巻", author = null, id = "2", volume = ""),
            book("長いシリーズ名 第3巻", author = null, id = "3"),
            book("長いシリーズ名 第4巻", author = null, id = "4"),
        )
        val catalog = resolveBookSeries(entries)
        val books = entries.map { DiscoveryBook(it.metadata.id, it.displayTitle, it.metadata.author) }
        val groups = discoverSeries(books)
        val volumes = discoverVolumes(books, groups)

        assertEquals(entries.toSet(), catalog.groups.single().books.toSet())
        assertEquals(1, books.map { groups.getValue(it.id).key }.distinct().size)
        val automatic = listOf("1", "2", "3", "4")
        assertEquals(automatic, books.map { volumes[it.id] })
        assertEquals(automatic, entries.map { automaticSeriesForEditor(it, catalog)?.volumeLabel })
        assertEquals(listOf("上", null, "3", "4"), books.map { catalog.byBookId.getValue(it.id).volumeLabel })
    }

    @Test
    fun reloadReusesInferenceAcrossSortAndUpdatesGroupMembers() {
        val first = book("作品 1")
        val second = book("作品 2")
        val books = listOf(first, second)
        val previous = resolveBookSeries(books)
        val state = BookshelfUiState(bookEntries = books, seriesCatalog = previous, hasLoadedBooks = true)
        val updated = first.copy(metadata = first.metadata.copy(lastAccess = 10.0, cover = "new.jpg"))
        val reloaded = state.seriesForReload(listOf(second, updated), SeriesLibrary())
        assertSame(previous.byBookId, reloaded.byBookId)
        assertEquals(listOf(updated, second), reloaded.groups.single().books)

        val edited = second.copy(metadata = second.metadata.copy(seriesVolumeOverride = "8"))
        assertEquals("8", state.seriesForReload(listOf(first, edited), SeriesLibrary()).byBookId[second.metadata.id]?.volumeLabel)
        val replacement = book("別の作品", id = "replacement")
        assertTrue(state.seriesForReload(listOf(first, replacement), SeriesLibrary()).groups.isEmpty())
        val manual = manualLibrary("変更した名前", first, second)
        assertEquals("変更した名前", state.seriesForReload(books, manual).groups.single().displayName)
    }

    @Test
    fun japaneseAuthorSpacingDoesNotSplitVolumesOrFirstVolumeEvidence() {
        val first = book("Ｒｅ：ゼロから始める異世界生活", "長月達平")
        val second = book("Re：ゼロから始める異世界生活 2", "長月　達平")
        val third = book("Re:ゼロから始める異世界生活 3", "長月 達平")
        val catalog = resolveBookSeries(listOf(second, first, third))
        assertEquals(listOf(first, second, third), catalog.groups.single().books)
        assertEquals("1", catalog.byBookId.getValue(first.metadata.id).volumeLabel)
        assertEquals("長月 達平", catalog.groups.single().author)
        val namesakes = listOf("Ann A", "Anna").flatMap { author ->
            (1..2).map { book("Story $it", author, id = "$author-$it") }
        }
        assertEquals(namesakes.toSet(), resolveBookSeries(namesakes).groups.single().books.toSet())
    }

    @Test
    fun existingSeriesKeepsItsKeyWhenAuthorSpacingChanges() {
        val name = "作品"
        val oldKey = "2:作品長月 達平"
        val compactKey = "2:作品長月達平"
        val first = book("$name 1", "長月達平")
        val second = book("$name 2", "長月達平")
        val extra = book("短編", "別人")
        val library = SeriesLibrary(
            names = mapOf(oldKey to "本編"),
            assignments = mapOf(extra.metadata.seriesMembershipKey to oldKey),
        )
        val books = listOf(first, second, extra)
        val group = resolveBookSeries(books, library).groups.single()
        assertEquals(oldKey, group.key)
        assertEquals("本編", group.displayName)
        assertEquals(books, group.books)

        val withSpace = book("$name 3", "長月　達平")
        val twoSaved = library.copy(names = library.names + (compactKey to "別版"))
        val groups = resolveBookSeries(books + withSpace, twoSaved).groups.associateBy { it.displayName }
        assertEquals(listOf(withSpace, extra), groups.getValue("本編").books)
        assertEquals(listOf(first, second), groups.getValue("別版").books)
    }

    @Test
    fun savedLatinTitlesWithDifferentWordBreaksKeepTheirOwnAliases() {
        val spaced = listOf(book("Sea Bird 1"), book("Sea Bird 2"))
        val joined = listOf(book("Seabird 1"), book("Seabird 2"))
        val original = resolveBookSeries(spaced + joined)
        val names = original.groups.associate { it.key to "My ${it.name}" }
        val catalog = resolveBookSeries(spaced + joined, SeriesLibrary(names = names))
        assertEquals(spaced, catalog.groups.single { it.displayName == "My Sea Bird" }.books)
        assertEquals(joined, catalog.groups.single { it.displayName == "My Seabird" }.books)
    }

    @Test
    fun savingOneWordBreakDoesNotCaptureAnotherTitle() {
        val spaced = listOf(book("Star Fox 1"), book("Star Fox 2"))
        val joined = listOf(book("Starfox 1"), book("Starfox 2"))
        val original = resolveBookSeries(spaced).groups.single()
        val saved = SeriesLibrary(names = mapOf(original.key to "Space"))
        val groups = resolveBookSeries(spaced + joined, saved).groups
        assertEquals(spaced, groups.single { it.displayName == "Space" }.books)
        assertEquals(joined, groups.single { it.name == "Starfox" }.books)
        assertNull(resolveBookSeries(joined.take(1), saved).byBookId.getValue("Starfox 1").groupKey)
        val legacy = SeriesLibrary(names = mapOf("7:starfox著者" to "Space"))
        assertEquals("7:starfox著者", resolveBookSeries(spaced, legacy).groups.single().key)
    }

    @Test
    fun aWeakSeriesCanRecoverItsRemainingBookUsingTheOriginalContributorCredit() {
        for (author in listOf("Ann", "山田 / 絵師")) {
            val first = book("学園朝", author)
            val second = book("学園夜", author)
            val original = resolveBookSeries(listOf(first, second)).groups.single()
            val alias = SeriesLibrary(names = mapOf(original.key to "Collection"))
            val group = resolveBookSeries(listOf(first), alias).groups.single()
            assertEquals(original.key, group.key)
            assertEquals("Collection", group.displayName)
            assertEquals(listOf(first), group.books)
        }
    }

    @Test
    fun savingAStrongTitleDoesNotTurnItsCurrentDisplayAuthorIntoARequirement() {
        val first = book("星空観測所 1")
        val second = book("星空観測所 2")
        val third = book("星空観測所 3", "別の著者")
        val catalog = resolveBookSeries(listOf(first, second))
        val group = catalog.groups.single()
        assertEquals("著者", group.author)
        val saved = SeriesLibrary(names = mapOf(group.key to "観測"))
            .assignBooks(setOf(first.metadata.seriesMembershipKey), SeriesChoice.Existing(group.key), catalog)
        assertEquals(StoredSeries(group.name), saved.series[group.key])
        val observed = resolveBookSeries(listOf(first, second, third), saved).groups.single()
        assertEquals(group.key, observed.key)
        assertEquals(listOf(first, second, third), observed.books)
    }

    @Test
    fun activeLegacyAssignmentCanRecoverItsOriginalSeriesFromTheEncodedKey() {
        val first = book("川の旅 第1巻")
        val extra = book("旅のあと", "他")
        val key = "3:川の旅著者"
        val library = SeriesLibrary(assignments = mapOf(extra.metadata.seriesMembershipKey to key))
        val group = resolveBookSeries(listOf(extra, first), library).groups.single()
        assertEquals(key, group.key)
        assertEquals("川の旅", group.name)
        assertEquals(listOf(first, extra), group.books)
        assertTrue(resolveBookSeries(listOf(first), library).groups.isEmpty())
    }

    @Test
    fun konosubaJoinsTheSubtitledFirstVolumeToTheNumberedSequel() {
        val first = book("この素晴らしい世界に祝福を！　あぁ、駄女神さま", "暁 なつめ")
        val second = book("この素晴らしい世界に祝福を！２　中二病でも魔女がしたい！", "暁 なつめ")
        val catalog = resolveBookSeries(listOf(second, first))
        assertEquals("この素晴らしい世界に祝福を!", catalog.groups.single().name)
        assertEquals(listOf(first, second), catalog.groups.single().books)
        assertEquals("1", catalog.byBookId.getValue(first.metadata.id).volumeLabel)
    }

    @Test
    fun silentWitchRecognizesRomanVolumesBeforeSubtitlesAndKeepsAnotherSeparate() {
        val name = "サイレント・ウィッチ"
        val subtitle = "沈黙の魔女の隠しごと"
        val first = book("$name　$subtitle")
        val second = book("$name II　$subtitle")
        val ninth = book("$name IX -extra-　沈黙の魔女の短編集")
        val bonus = book("『$name $subtitle』BOOK☆WALKER限定書き下ろしショートストーリー")
        val branch = "$name -another-　結界の魔術師の成り上がり"
        val upper = book("$branch〈上〉")
        val lower = book("$branch〈下〉")
        val catalog = resolveBookSeries(listOf(lower, ninth, bonus, upper, first, second))
        val main = catalog.groups.single { it.name == name }
        assertEquals(listOf(first, second, ninth, bonus), main.books)
        assertEquals(listOf("1", "2", "9", null), main.books.map { catalog.byBookId.getValue(it.metadata.id).volumeLabel })
        assertEquals(listOf(upper, lower), catalog.groups.single { it != main }.books)
        assertEquals("上", catalog.byBookId.getValue(upper.metadata.id).volumeLabel)
        assertEquals("下", catalog.byBookId.getValue(lower.metadata.id).volumeLabel)
        val trilogy = resolveBookSeries(listOf(lower, book("$branch〈中〉"), upper))
        assertEquals(listOf("上", "中", "下"), trilogy.groups.single().books.map { trilogy.byBookId.getValue(it.metadata.id).volumeLabel })
        assertNull(parseSeriesTitle("VIVID　物語").volume)
        assertNull(parseSeriesTitle("The Life I Remember").volume)
        assertEquals("2", parseSeriesTitle("The Life I Remember II").volume)
        assertEquals("5", parseSeriesTitle("作品5 魔女の楽章 II 特装版").volume)
        assertEquals("3", parseSeriesTitle("長いシリーズ II 副題 第3巻").volume)
    }

    @Test
    fun singleRomanVolumesBeforeJapaneseSubtitlesSortWithTheOtherVolumes() {
        val name = "Unnamed Memory"
        val books = listOf("I　青き月の魔女と呪われし王", "Ⅱ　玉座に無き女王", "Ⅲ　永遠を誓いし果て",
            "IV　白紙よりもう一度", "V　祈りへと至る沈黙", "VI　名も無き物語に終焉を",
            "Extra 奇跡のような嘘をあなたと").map { book("$name $it", "古宮 九時") }
        val catalog = resolveBookSeries(books.reversed())
        assertEquals(listOf("1", "2", "3", "4", "5", "6", null),
            books.map { catalog.byBookId.getValue(it.metadata.id).volumeLabel })
        assertEquals(books, catalog.groups.single().books)
        assertEquals("10", parseSeriesTitle("$name Ⅹ　「さいごの章」").volume)
        assertNull(parseSeriesTitle("The Life I Remember　日本語版").volume)
    }

    @Test
    fun partBookmarksShowOnlyTheVolumeInformationOnTheBook() {
        val front = book("作品（前編）")
        val back = book("作品（後編）")
        val pair = resolveBookSeries(listOf(back, front))
        assertEquals(listOf(front, back), pair.groups.single().books)
        assertEquals(listOf("前", "後"), pair.groups.single().books.map { pair.byBookId.getValue(it.metadata.id).volumeLabel })
        val lone = resolveBookSeries(listOf(back))
        assertTrue(lone.groups.isEmpty())
        assertEquals("後", lone.byBookId.getValue(back.metadata.id).volumeLabel)

        for ((entry, label) in listOf(book("作品 第3巻〈上〉") to "3 上", book(front.displayTitle, volume = "1 上") to "1 上",
            book(front.displayTitle, volume = "") to null)) {
            assertEquals(label, resolveBookSeries(listOf(entry, back)).byBookId.getValue(entry.metadata.id).volumeLabel)
        }
    }

    @Test
    fun subtitlesNeedIndependentEvidenceForABranchAndPreferAnExactFirst() {
        val short = "魔法使いの旅"
        val long = "$short 再出発"
        val first = book("$long 冬の都")
        val exact = book(long)
        val other = book("$long 夏の国")
        val books = listOf(book("$short 2"), book("$long 2"), first)
        fun label(catalog: BookSeriesCatalog, entry: BookEntry) = catalog.byBookId.getValue(entry.metadata.id).volumeLabel
        val catalog = resolveBookSeries(books)
        assertEquals(short, catalog.groups.single().name)
        assertEquals("1", label(catalog, first))
        val ambiguous = resolveBookSeries(books + other)
        assertNull(label(ambiguous, first))
        assertNull(label(ambiguous, other))
        val preferred = resolveBookSeries(books + other + exact)
        assertEquals("1", label(preferred, exact))
        assertNull(label(preferred, first))
        assertNull(label(resolveBookSeries(books + book("$long 第1巻")), first))
        assertEquals("1", label(resolveBookSeries(listOf(first, book("$long 2", "別人"))), first))
        val selected = resolveBookSeries(listOf(first, book("$long 2")), manualLibrary("自選", first))
        assertEquals(BookSeriesInfo("自選", "1", manualId), selected.byBookId[first.metadata.id])
        val unnumbered = book(first.displayTitle, volume = "")
        assertNull(label(resolveBookSeries(books.dropLast(1) + unnumbered), unnumbered))
        val side = book("$long 外伝 小さな旅")
        assertNull(label(resolveBookSeries(listOf(book("$long 2"), side)), side))
        assertEquals("異修羅", resolveBookSeries(listOf(book("異修羅 副題"), book("異修羅 2"))).groups.single().name)
    }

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
    fun infersOnlyUniqueUnnumberedFirstWithTitleEvidence() {
        val name = "悪役令嬢レベル99"
        val later = "$name その5"
        val pair = listOf(book(name), book(later))
        val catalog = resolveBookSeries(pair)
        assertEquals(listOf(name), catalog.groups.map { it.name })
        assertEquals("1", catalog.byBookId.getValue(name).volumeLabel)
        assertEquals("5", catalog.byBookId.getValue(later).volumeLabel)
        val ambiguous = listOf(
            pair + book(name, id = "copy"),
            pair + book("$name 第1巻"),
        )
        for (library in ambiguous) assertNull(resolveBookSeries(library).byBookId.getValue(name).volumeLabel)
        val glued = resolveBookSeries(listOf(book("ジタンヌ90"), book("ジタンヌ90 Vol.2")))
        assertEquals("ジタンヌ90", glued.groups.single().name)
        assertEquals("1", glued.byBookId.getValue("ジタンヌ90").volumeLabel)
    }

    @Test
    fun distinctNumberedTitlesEstablishOneGroupAcrossCredits() {
        val original = book("作品 2")
        val copy = book("作品 2", id = "copy")
        val sequel = book("作品 3", "B")
        assertTrue(resolveBookSeries(listOf(original, copy)).groups.isEmpty())
        val books = listOf(original, copy, sequel)
        assertEquals(books.toSet(), resolveBookSeries(books).groups.single().books.toSet())
    }

    @Test
    fun bonusAndOmnibusAreNotEvidenceForVolumeOne() {
        val bonus = "『作品3』BOOK☆WALKER限定書き下ろしショートストーリー"
        val omnibus = "作品 1-3巻合本版"
        val books = listOf(book("作品2【電子特典付き】"), book(bonus), book(omnibus))
        val catalog = resolveBookSeries(books)
        assertEquals(listOf(omnibus, "作品2【電子特典付き】", bonus), catalog.groups.single().books.map(BookEntry::displayTitle))
        assertNull(catalog.byBookId.getValue(bonus).volumeLabel)
        val ordered = resolveBookSeries(books + book("作品3 下") + book("作品3 上"))
        assertEquals(listOf(omnibus, "作品2【電子特典付き】", "作品3 上", "作品3 下", bonus),
            ordered.groups.single().books.map(BookEntry::displayTitle))
    }

    @Test
    fun membershipAndVolumeOverridesHaveIndependentAutomaticAndExplicitEmptyValues() {
        val first = book("作品", volume = "")
        val second = book("作品2")
        val third = book("作品3", volume = "序章")
        val books = listOf(first, second, third)
        val selected = manualLibrary("編選", first, third)
        val library = selected.copy(assignments = selected.assignments + (second.metadata.seriesMembershipKey to ""))
        val catalog = resolveBookSeries(books, library)
        assertEquals(BookSeriesInfo("編選", null, manualId), catalog.byBookId[first.metadata.id])
        assertEquals(BookSeriesInfo(null, "2"), catalog.byBookId[second.metadata.id])
        assertEquals(BookSeriesInfo("編選", "序章", manualId), catalog.byBookId[third.metadata.id])
        assertEquals(listOf(third, first), catalog.groups.single().books)

        val automatic = resolveBookSeries(books, library.copy(assignments = emptyMap()))
        val group = automatic.groups.single()
        assertEquals(books.toSet(), group.books.toSet())
        assertEquals(BookSeriesInfo("作品", "序章", group.key), automatic.byBookId[third.metadata.id])
        assertEquals(BookSeriesInfo("作品", null, group.key), automatic.byBookId[first.metadata.id])
    }

    @Test
    fun bulkSelectionKeepsTheFirstVolumesInferredFromSequelsMovingWithThem() {
        val first = book("魔法使いの旅 冬の都")
        val second = book("魔法使いの旅 2")
        val embedded = book("ジタンヌ90")
        val sequel = book("ジタンヌ90 Vol.2")
        val entries = listOf(first, second, embedded, sequel)
        val library = manualLibrary("編選", *entries.toTypedArray())
        val before = resolveBookSeries(entries)
        val after = resolveBookSeries(entries, library)
        assertEquals(listOf("1", "2", "1", "2"), entries.map { before.byBookId.getValue(it.metadata.id).volumeLabel })
        assertEquals(before.byBookId.mapValues { it.value.volumeLabel }, after.byBookId.mapValues { it.value.volumeLabel })
        assertEquals(entries.toSet(), after.groups.single().books.toSet())
    }

    @Test
    fun selectedSeriesKeepsNumericPartAndTextOrderingAcrossAuthorsAndTitles() {
        val labels = listOf("10", "2.5", "4-6", "", "序章", "2", "2 下", "2 上")
        val entries = labels.mapIndexed { index, label -> book("本$index", author = "著者$index", volume = label) }
        val catalog = resolveBookSeries(entries, manualLibrary("編選", *entries.toTypedArray()))
        assertEquals(listOf("2", "2 上", "2 下", "2.5", "4-6", "10", "序章", null),
            catalog.groups.single().books.map { catalog.byBookId.getValue(it.metadata.id).volumeLabel })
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
        val later = book("作品2")
        val selected = manualLibrary("別作品", later)
        for (library in listOf(selected, selected.copy(assignments = mapOf(later.metadata.seriesMembershipKey to "")))) {
            val first = resolveBookSeries(listOf(book("作品"), later), library).byBookId.getValue("作品")
            assertNull(first.volumeLabel)
        }
        assertNull(resolveBookSeries(listOf(book("作品"), book("作品2", volume = ""))).byBookId.getValue("作品").volumeLabel)
        val existingFirst = resolveBookSeries(listOf(book("作品"), book("作品2"), book("作品3", volume = "1")))
        assertNull(existingFirst.byBookId.getValue("作品").volumeLabel)
    }

    @Test
    fun exactSeriesTitleAndSequelIdentifyVolumeOneEvenWhenACreditIsMissing() {
        val name = "ジタンヌ90"
        for ((first, later) in listOf(null to "著者", "著者" to null)) {
            val books = listOf(book(name, first), book("$name Vol.2", later))
            val catalog = resolveBookSeries(books)
            assertEquals(books, catalog.groups.single().books)
            assertEquals("1", catalog.byBookId.getValue(name).volumeLabel)
        }
    }

    @Test
    fun bonusWithGuestAuthorFollowsTheMatchingTitleFamily() {
        val bonus = book("『魔女の旅々3』限定特典SS", "ゲスト")
        val originals = listOf(book("魔女の旅々3 灰の魔女"), book("魔女の旅々4"))
        val catalog = resolveBookSeries(originals + bonus)
        assertEquals(bonus, catalog.groups.single().books.last())
        assertNull(catalog.byBookId.getValue(bonus.metadata.id).volumeLabel)
        val conflicting = listOf(book("魔女の旅々 1", "別人"), book("魔女の旅々 2", "別人"))
        assertEquals((originals + conflicting + bonus).toSet(), resolveBookSeries(originals + conflicting + bonus).groups.single().books.toSet())
    }

    @Test
    fun aGuestBonusFollowsTheOnlyCorroboratedSavedOriginal() {
        val originals = listOf(book("魔女の旅々3 灰の魔女"), book("魔女の旅々4"))
        val bonus = book("『魔女の旅々3』限定特典SS", "ゲスト")
        val name = "魔女の旅々"
        val key = "${name.length}:${name}著者"
        val saved = SeriesLibrary(names = mapOf(key to "本編"))
        assertEquals(originals + bonus, resolveBookSeries(originals + bonus, saved).groups.single().books)

        val others = listOf(book("$name 1", "別人"), book("$name 2", "別人"))
        val twoSaved = saved.copy(names = saved.names + ("${name.length}:${name}別人" to "別版"))
        assertNull(resolveBookSeries(originals + others + bonus, twoSaved).byBookId.getValue(bonus.metadata.id).groupKey)
    }

    @Test
    fun editorPreviewsAutomaticVolumeForTheSelectedSeries() {
        val first = book("作品", volume = "序章")
        val later = book("作品2")
        val entries = listOf(first, later)
        val selected = manualLibrary("編選", first)
        val catalog = resolveBookSeries(entries, selected)
        assertEquals(BookSeriesInfo("編選", "序章", manualId), catalog.byBookId[first.metadata.id])
        assertEquals(BookSeriesInfo("編選", "1", manualId), automaticSeriesForEditor(first, catalog))
        val excluded = selected.copy(assignments = selected.assignments + (later.metadata.seriesMembershipKey to ""))
        assertEquals(BookSeriesInfo("編選", null, manualId),
            automaticSeriesForEditor(first, resolveBookSeries(entries, excluded)))
    }

    @Test
    fun inferredSeriesRetainsIdentityThroughRenamesAssignmentsAndNewVolumes() {
        val first = book("旅路 第1巻")
        val second = book("旅路 第2巻")
        val third = book("旅路 第3巻")
        val other = book("異郷 第4巻", "別人")
        val missing = book("短編集", author = null)
        val homonyms = listOf(book("旅路 第1巻", "他", "b1"), book("旅路 第2巻", "他", "b2"))
        val key = "2:旅路著者"
        val library = SeriesLibrary(
            series = mapOf(key to StoredSeries("旅路", "著者")),
            assignments = mapOf(other.metadata.seriesMembershipKey to key, missing.metadata.seriesMembershipKey to key),
        )
        for (alias in listOf("旅路", "改題", "再改題")) {
            val catalog = resolveBookSeries(homonyms + listOf(missing, second, other, first, third),
                library.copy(names = mapOf(key to alias)))
            val group = catalog.groups.single { it.key == key }
            assertEquals("旅路", group.name)
            assertEquals(alias, group.displayName)
            assertEquals(listOf(first, second, third, other, missing), group.books)
            assertEquals(BookSeriesInfo(alias, "4", key), catalog.byBookId[other.metadata.id])
            assertEquals(BookSeriesInfo(alias, null, key), catalog.byBookId[missing.metadata.id])
            assertEquals(homonyms, catalog.groups.single { it.key != key }.books)
        }
    }

    @Test
    fun savedParentLetsAnEstablishedBranchSplitAndKeepsItsExplicitMembers() {
        val originals = listOf(book("夜の公園1"), book("夜の公園2"))
        val branch = listOf(book("夜の公園 ABC"), book("夜の公園 ABC2"), book("夜の公園 ABC3"))
        val key = resolveBookSeries(originals).groups.single().key
        val library = SeriesLibrary(series = mapOf(key to StoredSeries("夜の公園")), names = mapOf(key to "本編"))
        val split = resolveBookSeries(originals + branch, library)
        assertEquals(originals, split.groups.single { it.key == key }.books)
        assertEquals(branch, split.groups.single { it.key != key }.books)
        val pinned = library.copy(assignments = mapOf(branch.last().metadata.seriesMembershipKey to key))
        assertEquals((originals + branch.last()).toSet(),
            resolveBookSeries(originals + branch, pinned).groups.single { it.key == key }.books.toSet())
    }

    @Test
    fun savedSeriesPrintedAfterTheTitleRecognizesItsLastRemainingBook() {
        val first = book("夏の話 -雨上がり通信-")
        val second = book("冬の日 -雨上がり通信-")
        val original = resolveBookSeries(listOf(first, second)).groups.single()
        val library = SeriesLibrary(names = mapOf(original.key to "季節の便り"))
        val group = resolveBookSeries(listOf(first), library).groups.single()
        assertEquals(original.key, group.key)
        assertEquals("季節の便り", group.displayName)
        assertEquals(listOf(first), group.books)
    }

    @Test
    fun renamedAuthorlessSeriesRetainsItsKeyWhenAnImportOrBackfillAddsTheAuthor() {
        val first = book("川 第1巻", null)
        val second = book("川 第2巻", null)
        val third = book("川 第3巻", "晴")
        val original = BookSeriesGroup("1:川", "川", listOf(first, second))
        val alias = SeriesLibrary(names = mapOf(original.key to "River"))
        for (library in listOf(alias, alias.copy(series = mapOf(original.key to StoredSeries("川"))))) {
            val backfilled = listOf(first, second).map { it.copy(metadata = it.metadata.copy(author = "晴")) }
            for (books in listOf(listOf(first, second, third), backfilled + third)) {
                val group = resolveBookSeries(books, library).groups.single()
                assertEquals(original.key, group.key)
                assertEquals("River", group.displayName)
                assertEquals("晴", group.author)
                assertEquals(books, group.books)
            }
            val conflicting = book("川 第4巻", "雪")
            val ambiguous = resolveBookSeries(listOf(first, second, third, conflicting), library)
            assertEquals(listOf(first, second), ambiguous.groups.single().books)
        }
        val recorded = alias.copy(series = mapOf(original.key to StoredSeries("川", "晴")))
        val known = listOf(first, second).map { it.copy(metadata = it.metadata.copy(author = "晴")) }
        val otherAuthor = book("川 第4巻", "雪")
        val identified = resolveBookSeries(known + listOf(third, otherAuthor), recorded)
        assertEquals(known + third, identified.groups.single { it.key == original.key }.books)
        val fourth = book("川 第4巻", "晴")
        val named = BookSeriesGroup("1:川晴", "川", listOf(third, fourth), "晴")
        val separateAliases = alias.copy(names = alias.names + (named.key to "川の本"))
        val separate = resolveBookSeries(listOf(first, second, third, fourth), separateAliases)
        assertEquals(listOf(first, second), separate.groups.single { it.key == original.key }.books)
        assertEquals(listOf(third, fourth), separate.groups.single { it.key == named.key }.books)
    }

    @Test
    fun retainedInferredIdentityAcceptsOneRemainingVolumeAndIgnoresInactiveAssignments() {
        val first = book("旅路 第1巻")
        val second = book("旅路 第2巻")
        val group = resolveBookSeries(listOf(first, second)).groups.single()
        for (library in listOf(SeriesLibrary(names = mapOf(group.key to "改題")),
            SeriesLibrary(series = mapOf(group.key to StoredSeries(group.name, group.author))))) {
            val remaining = resolveBookSeries(listOf(second), library)
            assertEquals(group.key, remaining.groups.single().key)
            assertEquals(listOf(second), remaining.groups.single().books)
        }
        val archived = book("旅路 第3巻")
        val retained = manualLibrary("旅路", archived)
        val auto = resolveBookSeries(listOf(second), retained)
        assertTrue(auto.groups.isEmpty())
        assertNull(auto.byBookId.getValue(second.metadata.id).groupKey)
        assertTrue(resolveBookSeries(emptyList(), retained).groups.isEmpty())
        val restored = archived.copy(metadata = archived.metadata.copy(id = "restored", seriesMembershipId = archived.metadata.id))
        val restoredCatalog = resolveBookSeries(listOf(restored), retained)
        assertEquals(listOf(restored), restoredCatalog.groups.single().books)
        assertEquals(BookSeriesInfo("旅路", "3", manualId), restoredCatalog.byBookId["restored"])
    }

    @Test
    fun selectingFromTwoManuallyCreatedSeriesOfTheSameNameUsesTheSelectedId() {
        val secondKey = "manual:bcb9666d-d52b-4388-86e2-de729c40dfb2"
        val a = book("甲")
        val b = book("乙")
        val free = book("編選 第3巻")
        val library = SeriesLibrary(
            series = mapOf(manualId to StoredSeries("編選"), secondKey to StoredSeries("編選")),
            assignments = mapOf(a.metadata.seriesMembershipKey to manualId, b.metadata.seriesMembershipKey to secondKey),
        )
        val catalog = resolveBookSeries(listOf(a, b, free), library)
        assertEquals(listOf(a), catalog.groups.single { it.key == manualId }.books)
        assertEquals(listOf(b), catalog.groups.single { it.key == secondKey }.books)
        assertNull(catalog.byBookId.getValue(free.metadata.id).groupKey)
    }

    @Test
    fun movingTheLastMemberRetiresTheManualSeriesAndItsName() {
        val book = book("化物語")
        val key = book.metadata.seriesMembershipKey
        val library = manualLibrary("Old", book).copy(names = mapOf(manualId to "物語"))
        val catalog = resolveBookSeries(listOf(book), library)
        for (choice in listOf(SeriesChoice.None, SeriesChoice.Automatic, SeriesChoice.New("Other"))) {
            val updated = library.assignBooks(setOf(key), choice, catalog)
            assertTrue(manualId !in updated.series)
            assertTrue(manualId !in updated.names)
            assertEquals(updated, updated.assignBooks(setOf(key), SeriesChoice.Existing(manualId), catalog))
            val recreated = updated.assignBooks(setOf(key), SeriesChoice.New("物語"), catalog)
            assertTrue(recreated.assignments[key] != manualId)
        }
        val withArchive = library.copy(assignments = library.assignments + ("archived" to manualId))
        val retained = withArchive.assignBooks(setOf(key), SeriesChoice.None, catalog)
        assertEquals(library.series, retained.series)
        assertEquals(library.names, retained.names)
        val emptyCatalog = resolveBookSeries(listOf(book), retained)
        val recreated = retained.assignBooks(setOf(key), SeriesChoice.New("物語"), emptyCatalog)
        assertTrue(recreated.assignments[key] != manualId)
        assertEquals(manualId, recreated.assignments["archived"])
    }

    @Test
    fun removingOneNamesakeAlsoClearsItsArchivedMembers() {
        val key = "${ManualSeriesKeyPrefix}other"
        val book = book("化物語")
        val other = book("傷物語")
        val library = SeriesLibrary(
            series = mapOf(manualId to StoredSeries("物語"), key to StoredSeries("物語")),
            assignments = mapOf(book.metadata.seriesMembershipKey to manualId, "archived" to manualId,
                other.metadata.seriesMembershipKey to key),
        )
        val group = resolveBookSeries(listOf(book, other), library).groups.single { it.key == manualId }
        val updated = library.removeSeries(group)
        assertEquals(setOf(key), updated.series.keys)
        assertEquals(mapOf(book.metadata.seriesMembershipKey to "", "archived" to "",
            other.metadata.seriesMembershipKey to key), updated.assignments)
        assertEquals(updated, updated.removeSeries(group))
    }

    @Test
    fun seriesNamesRetainPunctuationSharedByTheNumberedTitles() {
        val books = listOf(book("作品！"), book("作品？ 第2巻"), book("作品。 第3巻"))
        assertEquals("作品", resolveBookSeries(books).groups.single().name)
        val match = listOf(book("作品！"), book("作品!2"))
        val catalog = resolveBookSeries(match)
        assertEquals("作品!", catalog.groups.single().name)
        assertEquals("1", catalog.byBookId.getValue("作品！").volumeLabel)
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
        val novelKey = catalog.groups.single { novel in it.books }.key
        assertEquals(BookSeriesInfo(foldSeriesText(name), "24", novelKey), catalog.byBookId[novel.metadata.id])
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
