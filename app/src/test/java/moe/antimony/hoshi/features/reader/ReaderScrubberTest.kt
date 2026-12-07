package moe.antimony.hoshi.features.reader

import moe.antimony.hoshi.epub.BookInfo
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubChapter
import moe.antimony.hoshi.epub.EpubTocItem
import moe.antimony.hoshi.epub.buildBookInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderScrubberTest {
    private val book = EpubBook(
        title = "Fixture",
        chapters = listOf("a", "b").map { EpubChapter(it, "$it.xhtml", "application/xhtml+xml", "") },
        toc = listOf(
            EpubTocItem("First", "a.xhtml", listOf(EpubTocItem("First section", "a.xhtml#section"))),
            EpubTocItem("Second", "b.xhtml"),
        ),
        bookInfo = BookInfo(200, mapOf(
            "a.xhtml" to BookInfo.ChapterInfo(0, 0, 100, mapOf("section" to 40)),
            "b.xhtml" to BookInfo.ChapterInfo(1, 100, 100),
        )),
    )

    @Test
    fun dragMovesFromTheOriginAndClampsInBothWritingDirections() {
        assertEquals(120, readerScrubCharacter(100, 10f, 100f, 200, verticalWriting = false))
        assertEquals(120, readerScrubCharacter(100, -10f, 100f, 200, verticalWriting = true))
        assertEquals(0, readerScrubCharacter(100, -80f, 100f, 200, verticalWriting = false))
        assertEquals(199, readerScrubCharacter(100, -80f, 100f, 200, verticalWriting = true))
        assertEquals(199, readerScrubCharacter(200, 0f, 100f, 200, verticalWriting = false))
    }

    @Test
    fun previewUsesTheDestinationTocAnchorAndAvailablePageCounts() {
        val pageIndex = requireNotNull(ReaderPageIndex.create(book, listOf(listOf(0, 30, 60), listOf(0, 40))))
        val scrubber = ReaderScrubIndex(book)
        val pages = ReaderSettings(progressCount = ReaderProgressCount.Pages, showPercentage = false)
        val display = ReaderProgressDisplay.word()

        val preview = requireNotNull(scrubber.previewAt(40, pages, display, ReaderPageCounts(pageIndex)))
        assertEquals("First section", preview.title)
        assertEquals("2 / 5 20.00%", preview.progress)
        assertEquals(ReaderChapterPosition(0, 0.4), scrubber.positionAt(40))
        assertEquals("… 20.00%", scrubber.previewAt(40, pages, display, ReaderPageCounts())?.progress)
        assertEquals("8 / 40 20.00%", scrubber.previewAt(40, pages, display, ReaderPageCounts(failed = true))?.progress)
        assertEquals("8 / 40 20.00%", scrubber.previewAt(
            40, pages.copy(viewMode = ReaderViewMode.Continuous), display, ReaderPageCounts(pageIndex),
        )?.progress)
        assertEquals("First", scrubber.previewAt(39, pages, display, ReaderPageCounts(pageIndex))?.title)
        assertEquals("Second", scrubber.previewAt(100, pages, display, ReaderPageCounts(pageIndex))?.title)
    }

    @Test
    fun imageOnlyChapterOpenersNameTheFollowingTextUntilTheNextTocBoundary() {
        val divider = """<body><div id="heading"><svg><image href="title.jpg"/></svg></div></body>"""
        val chapters = listOf(
            "contents" to "目次",
            "first-title" to divider,
            "first-body" to "ABCDE",
            "second-title" to divider,
            "second-body" to """<body>XY<span id="part">Z</span></body>""",
        ).map { (id, html) -> EpubChapter(id, "$id.xhtml", "application/xhtml+xml", html) }
        val toc = listOf(
            EpubTocItem("目次", "contents.xhtml"),
            EpubTocItem("First", "first-title.xhtml#heading"),
            EpubTocItem("Second", "second-title.xhtml#heading", listOf(EpubTocItem("Part", "second-body.xhtml#part"))),
        )
        val scrubber = ReaderScrubIndex(EpubBook("Fixture", chapters = chapters, toc = toc,
            bookInfo = buildBookInfo(chapters, toc)))
        fun titleAt(character: Int) = scrubber.previewAt(
            character, ReaderSettings(), ReaderProgressDisplay.characters(), ReaderPageCounts(),
        )?.title

        assertEquals("目次", titleAt(1))
        assertEquals("First", titleAt(2))
        assertEquals("First", titleAt(6))
        assertEquals("Second", titleAt(7))
        assertEquals("Second", titleAt(8))
        assertEquals("Part", titleAt(9))
        assertEquals(ReaderChapterPosition(4, 0.0), scrubber.positionAt(7))
    }

    @Test
    fun fullPreviewSurvivesHiddenProgressAndEmptyBooksHaveNoTarget() {
        val hidden = ReaderSettings(showProgress = false, progressCount = ReaderProgressCount.Off, showPercentage = false)
        val display = ReaderProgressDisplay.characters()
        assertEquals("125 / 200 62.50%", ReaderScrubIndex(book).previewAt(125, hidden, display, ReaderPageCounts())?.progress)
        assertNull(ReaderScrubIndex(EpubBook("Empty", chapters = emptyList())).previewAt(0, hidden, display, ReaderPageCounts()))
    }

    @Test
    fun zeroPreviewsAndOpensTheCoverWhenTheFirstTextChapterSharesItsStart() {
        val bookWithCover = book.copy(
            chapters = listOf(EpubChapter("cover", "cover.xhtml", "application/xhtml+xml", "")) + book.chapters,
            toc = listOf(EpubTocItem("表紙", "cover.xhtml")) + book.toc,
            bookInfo = book.bookInfo.copy(
                chapterInfo = mapOf("cover.xhtml" to BookInfo.ChapterInfo(0, 0, 0)) + book.bookInfo.chapterInfo,
            ),
        )
        val scrubber = ReaderScrubIndex(bookWithCover)
        assertEquals(ReaderChapterPosition(0, 0.0), scrubber.positionAt(0))
        assertEquals("表紙", scrubber.previewAt(
            0, ReaderSettings(), ReaderProgressDisplay.characters(), ReaderPageCounts(),
        )?.title)
        assertEquals(1, scrubber.positionAt(1).index)
        assertEquals("First", scrubber.previewAt(
            1, ReaderSettings(), ReaderProgressDisplay.characters(), ReaderPageCounts(),
        )?.title)
    }

    @Test
    fun previewUsesTheNextChapterLabelAtThePreviousSpineEnd() {
        val bookWithEndAnchor = book.copy(
            toc = listOf(book.toc.first().copy(children = listOf(EpubTocItem("End of first", "a.xhtml#end"))), book.toc.last()),
            bookInfo = book.bookInfo.copy(chapterInfo = book.bookInfo.chapterInfo + (
                "a.xhtml" to BookInfo.ChapterInfo(0, 0, 100, mapOf("end" to 100))
            )),
        )
        assertEquals("Second", ReaderScrubIndex(bookWithEndAnchor).previewAt(
            100, ReaderSettings(), ReaderProgressDisplay.characters(), ReaderPageCounts(),
        )?.title)
    }
}
