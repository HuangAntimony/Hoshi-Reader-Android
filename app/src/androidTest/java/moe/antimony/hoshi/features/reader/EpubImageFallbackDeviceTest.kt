package moe.antimony.hoshi.features.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Base64
import android.util.Log
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyChild
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.BookMetadata
import moe.antimony.hoshi.epub.Bookmark
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubBookParser
import moe.antimony.hoshi.features.bookshelf.AndroidBookCoverThumbnailEncoder
import moe.antimony.hoshi.features.bookshelf.BookCoverSource
import moe.antimony.hoshi.features.bookshelf.BookCoverThumbnailStore
import moe.antimony.hoshi.features.sync.SyncFileType
import moe.antimony.hoshi.navigation.ReaderRouteLoadState
import moe.antimony.hoshi.navigation.ReaderRouteStateHolder
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Generated pages and opt-in EPUB copies only. Does not access library stores or preferences. */
@RunWith(AndroidJUnit4::class)
class EpubImageFallbackDeviceTest {
    @get:Rule val composeRule = createComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun openingBooksRestoresLegacyCoversAndLeavesCoverlessBooksAlone() = runBlocking {
        val scratch = File(instrumentation.targetContext.cacheDir, "epub-cover-open-${System.nanoTime()}").apply { mkdirs() }
        try {
            val repository = BookRepository(scratch)
            val parser = EpubBookParser(scratch.resolve("parser"))
            val holder = ReaderRouteStateHolder(repository, parser::parse)
            val bitmap = Bitmap.createBitmap(20, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            bitmap.recycle()
            for (hasCover in listOf(true, false)) {
                val root = repository.createBookDirectory(if (hasCover) "covered" else "coverless")
                val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 30"><image href="image.png" width="20" height="30"/></svg>"""
                val manifestCover = if (hasCover) """<item id="cover" href="cover.svg" media-type="image/svg+xml" properties="cover-image"/>""" else ""
                val entries = mapOf(
                    "mimetype" to "application/epub+zip",
                    "META-INF/container.xml" to """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="package.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
                    "package.opf" to """<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="uid">fixture</dc:identifier><dc:title>Fixture</dc:title><dc:language>en</dc:language></metadata><manifest><item id="text" href="text.xhtml" media-type="application/xhtml+xml"/><item id="illustration" href="image.png" media-type="image/png"/>$manifestCover</manifest><spine><itemref idref="text"/></spine></package>""",
                    "text.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Text</title></head><body><p>abcdefghij</p><img src="image.png"/></body></html>""",
                    "cover.svg" to svg,
                )
                ZipOutputStream(root.resolve("book.epub").outputStream()).use { zip ->
                    (entries.mapValues { it.value.toByteArray() } + ("image.png" to png)).forEach { (name, bytes) ->
                        zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
                    }
                }
                val metadata = BookMetadata(UUID.randomUUID().toString(), "Fixture", folder = root.name, lastAccess = 0.0,
                    cover = if (hasCover) "Books/${root.name}/cover.svg" else null, epub = "book.epub")
                if (hasCover) root.resolve("cover.svg").writeText(svg)
                repository.saveMetadata(root, metadata)
                val parsed = parser.parse(BookEntry(root, metadata))
                repository.saveBookInfo(root, parsed.bookInfo)
                val bookmark = Bookmark(0, 0.4, 4, 123.0)
                repository.saveBookmark(root, bookmark)
                val changes = mutableListOf<SyncFileType?>()
                repository.onBookChange = { _, type -> changes += type }
                val ready = holder.load(metadata.id) as ReaderRouteLoadState.Ready
                assertEquals(bookmark, ready.bookmark)
                if (hasCover) {
                    val cover = requireNotNull(ready.bookCoverFile)
                    assertArrayEquals(png, cover.readBytes())
                    val thumbnails = BookCoverThumbnailStore(scratch, AndroidBookCoverThumbnailEncoder(), Dispatchers.IO)
                    val thumbnail = requireNotNull(thumbnails.thumbnail(BookCoverSource(cover.path, "restored"), 320))
                    val decoded = BitmapFactory.decodeFile(thumbnail.path)
                    assertNotNull(decoded)
                    decoded?.recycle()
                    assertEquals(listOf(SyncFileType.cover), changes)
                } else {
                    assertNull(parsed.coverHref)
                    assertNull(ready.bookCoverFile)
                    assertNull(ready.entry.metadata.cover)
                    assertTrue(changes.isEmpty())
                }
                changes.clear()
                holder.load(metadata.id)
                assertTrue(changes.isEmpty())
            }
        } finally { scratch.deleteRecursively() }
    }

    @Test fun imageParagraphsAreVisibleAndClickableAcrossReadingModes() {
        val bitmap = Bitmap.createBitmap(2048, 1028, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
        val image = "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        withWebView { webView ->
            for (mode in ReaderViewMode.entries) for (vertical in listOf(true, false)) {
                renderAndCheck(webView, "<div><p><img src='$image'/></p></div>",
                    mode, vertical, "generated-${mode.name}-$vertical")
            }
        }
    }

    @Test fun onlyTheIllustrationAloneOnItsPageMovesToTheCenter() {
        withWebView { webView ->
            for (vertical in listOf(true, false)) {
                val settings = ReaderSettings(verticalWriting = vertical, horizontalPadding = 8, verticalPadding = 12)
                val label = "vertical=$vertical"
                val width = if (vertical) 60 else 300
                val height = if (vertical) 300 else 60
                val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="$width" height="$height">
                    <rect width="100%" height="100%" fill="blue"/></svg>"""
                val image = "<img src='data:image/svg+xml;base64,${Base64.encodeToString(svg.toByteArray(), Base64.NO_WRAP)}'>"
                val page = "<div style='break-after:column'>"
                val content = "${page}前</div>$page<a id='art'></a>$image</div><div>後</div>"
                for (blur in listOf(false, true)) {
                    loadFixture(webView, content, settings.copy(blurImages = blur), "$label blur=$blur")
                    assertEquals(label, "[0,1,1]", evaluate(webView, "hoshiReader.calculatePageStarts()"))
                    assertEquals(label, "\"scrolled\"", evaluate(webView, "hoshiReader.paginate('forward')"))
                    val result = JSONObject(evaluate(webView, """
                        (() => {
                            const image = document.images[0], rect = image.getBoundingClientRect();
                            const tapped = document.elementFromPoint(innerWidth / 2, innerHeight / 2);
                            tapped.click();
                            if ($blur) tapped.click();
                            return { dx: rect.left + rect.width / 2 - innerWidth / 2,
                                dy: rect.top + rect.height / 2 - innerHeight / 2, opened: !!window.testImageTapped };
                        })()
                    """.trimIndent()))
                    assertEquals("$label $result", 0.0, result.getDouble("dx"), 1.0)
                    assertEquals("$label $result", 0.0, result.getDouble("dy"), 1.0)
                    assertTrue("$label $result", result.getBoolean("opened"))
                }

                // A neighboring caption or a second image must keep the publisher's flow.
                for (shared in listOf("前$image", "${image}後", image + image)) {
                    loadFixture(webView, "<div>$shared</div>", settings, label)
                    val distance = evaluate(webView, """
                        (() => {
                            const r = document.images[0].getBoundingClientRect();
                            return $vertical ? r.left + r.width / 2 - innerWidth / 2 : innerHeight / 2 - r.top - r.height / 2;
                        })()
                    """.trimIndent()).toDouble()
                    assertTrue("$label shared page distance=$distance", distance > 1)
                }
            }
        }
    }

    @Test fun verticalStandaloneImageUsesFullPageWidthUnlessItsMarginsWereSet() {
        val bitmap = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
        val image = "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        val content = "<div><p><img src='$image'><a id='image-end'></a></p></div>"
        withWebView { webView ->
            val settings = ReaderSettings(verticalWriting = true, horizontalPadding = 4, fontSize = 24)
            loadFixture(webView, "<div><img src='$image'></div>", settings, "reference cover")
            val referenceWidth = evaluate(webView, "document.images[0].getBoundingClientRect().width").toDouble()
            val publisherStyle = "<style>@layer publisher { :where(p) { margin-block: 1.25em; } }</style>"
            val advancedSettings = settings.copy(layoutAdvanced = true, paragraphSpacing = 1.5, blurImages = true)
            for ((fixture, fixtureSettings, margin) in listOf(
                Triple(content, settings, "0px"),
                Triple(publisherStyle + content, settings, "30px"),
                Triple(content, advancedSettings, "36px"),
            )) {
                for (progress in listOf(0.0, 1.0)) {
                    val label = "margin=$margin progress=$progress"
                    loadFixture(webView, fixture, fixtureSettings, label, progress)
                    val result = JSONObject(evaluate(webView, """
                        (() => {
                            const image = document.images[0];
                            const rect = image.getBoundingClientRect();
                            const paragraph = getComputedStyle(image.closest('p'));
                            return { width: rect.width, visible: rect.width > 0 && rect.top >= -1 && rect.bottom <= innerHeight + 1,
                                pages: hoshiReader.calculatePageStarts().length,
                                leftMargin: paragraph.marginLeft, rightMargin: paragraph.marginRight };
                        })()
                    """.trimIndent()))
                    assertTrue("$label $result", result.getBoolean("visible"))
                    assertEquals("$label $result", 1, result.getInt("pages"))
                    assertEquals(label, margin, result.getString("leftMargin"))
                    assertEquals(label, margin, result.getString("rightMargin"))
                    if (margin == "0px") assertEquals(label, referenceWidth, result.getDouble("width"), 0.5)
                }
            }
            loadFixture(webView, "<p>Caption<img src='$image'></p>", settings, "caption")
            assertEquals("\"24px\"", evaluate(webView, "getComputedStyle(document.querySelector('p')).marginLeft"))
        }
    }

    @Test fun conflictingCoverSamplesRecoverThroughExistingOpenFlowOnce() = runBlocking {
        val directory = InstrumentationRegistry.getArguments().getString("coverSamplesDir")
        assumeTrue("Requires task-owned EPUB copies supplied through coverSamplesDir", directory != null)
        val scratch = File(instrumentation.targetContext.cacheDir, "epub-cover-candidates-${System.nanoTime()}").apply { mkdirs() }
        try {
            val parser = EpubBookParser(scratch.resolve("parser"))
            val repository = BookRepository(scratch.resolve("library"))
            val holder = ReaderRouteStateHolder(repository, parser::parse)
            val thumbnails = BookCoverThumbnailStore(scratch, AndroidBookCoverThumbnailEncoder(), Dispatchers.IO)
            for ((name, image, chapters) in listOf(Triple("front", "o_c01.jpg", 17), Triple("back", "o_c02.jpg", 20))) {
                val root = repository.createBookDirectory(name)
                File(directory, "$name.epub").copyTo(root.resolve("book.epub"))
                val original = root.resolve("book.epub").readBytes()
                val parsed = parser.parsePacked(root.resolve("book.epub"))
                assertEquals("OEBPS/image/$image", parsed.coverHref)
                assertEquals(chapters, parsed.chapters.size)
                val expected = requireNotNull(parsed.readResource("OEBPS/image/$image"))
                // Fresh imports use the same selected resource as existing-book recovery.
                val importedRoot = repository.createBookDirectory("imported-$name")
                val importedCover = requireNotNull(repository.metadataCoverPath(importedRoot, parsed))
                assertArrayEquals(expected, importedRoot.resolve(File(importedCover).name).readBytes())
                val metadata = BookMetadata(UUID.randomUUID().toString(), "Cover fixture", folder = root.name,
                    cover = "Books/${root.name}/cover.svg", lastAccess = 0.0, epub = "book.epub")
                root.resolve("cover.svg").writeBytes(byteArrayOf())
                repository.saveMetadata(root, metadata)
                repository.saveBookInfo(root, parsed.bookInfo)
                val bookmark = Bookmark(0, 0.0, 0, 123.0)
                repository.saveBookmark(root, bookmark)
                val changes = mutableListOf<SyncFileType?>()
                repository.onBookChange = { _, type -> changes += type }

                val ready = holder.load(metadata.id) as ReaderRouteLoadState.Ready
                val cover = requireNotNull(ready.bookCoverFile)
                assertArrayEquals(expected, cover.readBytes())
                assertEquals(bookmark, ready.bookmark)
                assertEquals(listOf(SyncFileType.cover), changes)
                val decoded = BitmapFactory.decodeFile(cover.path)
                assertNotNull("$name restored bitmap", decoded)
                decoded?.recycle()
                val thumbnail = requireNotNull(thumbnails.thumbnail(BookCoverSource(cover.path, name), 320))
                val decodedThumbnail = BitmapFactory.decodeFile(thumbnail.path)
                assertNotNull("$name thumbnail", decodedThumbnail)
                decodedThumbnail?.recycle()

                val modified = cover.lastModified()
                changes.clear()
                val reopened = holder.load(metadata.id) as ReaderRouteLoadState.Ready
                assertEquals(cover, reopened.bookCoverFile)
                assertEquals(modified, cover.lastModified())
                assertTrue(changes.isEmpty())
                assertEquals(bookmark, reopened.bookmark)
                assertArrayEquals(original, root.resolve("book.epub").readBytes())
                assertEquals(parsed.bookInfo, reopened.book.bookInfo)
                Log.i("HoshiEpubFallback", "$name recovered=${cover.name} bytes=${cover.length()} chapters=$chapters repeatedOpenUnchanged=true")
                repository.onBookChange = null
            }
        } finally { scratch.deleteRecursively() }
    }

    @Test fun sampleCopiesRestoreChaptersGalleryAndImportableCovers() = runBlocking {
        val directory = InstrumentationRegistry.getArguments().getString("epubSamplesDir")
        assumeTrue("Requires task-owned copies supplied through epubSamplesDir", directory != null)
        val scratch = File(instrumentation.targetContext.cacheDir, "epub-fallback-${System.nanoTime()}").apply { mkdirs() }
        try {
            val parser = EpubBookParser(scratch)
            val repository = BookRepository(scratch.resolve("library"))
            val thumbnails = BookCoverThumbnailStore(scratch, AndroidBookCoverThumbnailEncoder(), Dispatchers.IO)
            val samples = listOf(Triple("saekano", 37, 15), Triple("sakurasou", 24, 21), Triple("collab", 9, 3))
            samples.forEach { (name, chapters, images) ->
                val book = parser.parsePacked(File(directory, "$name.epub"))
                assertEquals(name, chapters, book.chapters.size)
                assertEquals(name, images, book.bookInfo.images!!.size)
                book.bookInfo.images.forEach { path ->
                    val bytes = requireNotNull(book.readResource(path))
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    assertNotNull("$name $path", bitmap)
                    bitmap?.recycle()
                }
                val root = repository.createBookDirectory(name)
                val cover = requireNotNull(repository.metadataCoverPath(root, book))
                val bitmap = BitmapFactory.decodeFile(root.resolve(File(cover).name).path)
                assertNotNull("$name cover", bitmap)
                bitmap?.recycle()
                val thumbnail = requireNotNull(thumbnails.thumbnail(BookCoverSource(root.resolve(File(cover).name).path, name), 320))
                val thumbnailBitmap = BitmapFactory.decodeFile(thumbnail.path)
                assertNotNull("$name thumbnail", thumbnailBitmap)
                thumbnailBitmap?.recycle()
                val warm = parser.parsePacked(File(directory, "$name.epub"), cachedBookInfo = book.bookInfo)
                assertEquals(book.bookInfo, warm.bookInfo)
                assertTrue(warm.chapters.all { it.html.isEmpty() })
                Log.i("HoshiEpubFallback", "$name chapters=$chapters images=$images cover=$cover")
            }
        } finally { scratch.deleteRecursively() }
    }

    @Test fun sampleGalleryShowsAndSelectsFirstAndLastImages() {
        val directory = InstrumentationRegistry.getArguments().getString("epubSamplesDir")
        assumeTrue("Requires task-owned copies supplied through epubSamplesDir", directory != null)
        val scratch = File(instrumentation.targetContext.cacheDir, "epub-gallery-${System.nanoTime()}").apply { mkdirs() }
        val currentBook = mutableStateOf<EpubBook?>(null)
        var selected: String? = null
        composeRule.setContent {
            MaterialTheme {
                currentBook.value?.let { book ->
                    ReaderGalleryTab(book, onImageSelected = { selected = it }, modifier = Modifier.fillMaxSize())
                }
            }
        }
        try {
            val parser = EpubBookParser(scratch)
            val description = instrumentation.targetContext.getString(R.string.reader_gallery_image)
            for (name in listOf("saekano", "sakurasou", "collab")) {
                val book = parser.parsePacked(File(directory, "$name.epub"))
                composeRule.runOnIdle { currentBook.value = book }
                val images = book.bookInfo.images!!
                for (index in listOf(0, images.lastIndex)) {
                    val strip = composeRule.onNode(hasScrollToIndexAction() and hasAnyChild(isSelectable()))
                    strip.performScrollToIndex(index)
                    val thumbnails = strip.onChildren()
                    (if (index == 0) thumbnails.onFirst() else thumbnails.onLast()).performClick()
                    composeRule.waitUntil(10_000) {
                        val nodes = composeRule.onAllNodesWithContentDescription(description)
                        if (nodes.fetchSemanticsNodes().isEmpty()) false else {
                            (if (index == 0) nodes.onFirst() else nodes.onLast()).performClick()
                            selected == images[index]
                        }
                    }
                    composeRule.runOnIdle { assertEquals("$name gallery $index", images[index], selected) }
                    val screenshot = composeRule.onRoot().captureToImage().asAndroidBitmap()
                    val evidence = File(instrumentation.targetContext.cacheDir, "epub-fallback-evidence").apply { mkdirs() }
                    evidence.resolve("$name-gallery-$index.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        } finally { scratch.deleteRecursively() }
    }

    private fun withWebView(test: (WebView) -> Unit) {
        lateinit var webView: WebView
        composeRule.setContent {
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { context ->
                WebView(context).also { webView = it; it.settings.javaScriptEnabled = true }
            })
        }
        composeRule.waitForIdle()
        try { test(webView) } finally {
            instrumentation.runOnMainSync {
                (webView.parent as? android.view.ViewGroup)?.removeView(webView)
                webView.destroy()
            }
        }
    }

    private fun loadFixture(webView: WebView, content: String, settings: ReaderSettings, label: String, progress: Double = 0.0) {
        val assets = ReaderWebAssets.load(instrumentation.targetContext)
        val loaded = CountDownLatch(1)
        instrumentation.runOnMainSync {
            val density = webView.resources.displayMetrics.density
            val viewport = readerViewportCssLayout(settings, (webView.width / density).toInt(), (webView.height / density).toInt()).cssVariables()
            val styles = ReaderContentStyles.styleTag(settings = settings, readerCssTemplate = assets.readerCss)
            val script = ReaderPaginationScripts.shellScript(settings = settings, initialProgress = progress, assets = assets)
            val setup = "<script>window.HoshiReaderRestore={postMessage:()=>window.testRestored=true};window.HoshiReaderImage={postMessage:src=>window.testImageTapped=src};</script>$styles<style>$viewport</style>$script"
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) { loaded.countDown() }
            }
            val html = "<!doctype html><html><head>$setup</head>${readerFixtureBody(settings.viewMode, content)}</html>"
            webView.loadDataWithBaseURL("https://appassets.androidplatform.net/epub/fixture.xhtml", html, "text/html", "UTF-8", null)
        }
        assertTrue("$label load", loaded.await(15, TimeUnit.SECONDS))
        composeRule.waitUntil(15_000) { evaluate(webView, "Boolean(window.testRestored)") == "true" }
    }

    private fun renderAndCheck(webView: WebView, content: String, mode: ReaderViewMode, vertical: Boolean, label: String) {
        val settings = ReaderSettings(viewMode = mode, verticalWriting = vertical, horizontalPadding = 3, verticalPadding = 0, fontSize = 27)
        loadFixture(webView, content, settings, label)
        val state = JSONObject(evaluate(webView, """
            (() => { const image = [...document.images].find(img => img.getBoundingClientRect().width > 0);
                if (!image) return {visible:false}; const r = image.getBoundingClientRect();
                image.dispatchEvent(new MouseEvent('click', {bubbles:true, cancelable:true}));
                return {visible: image.naturalWidth > 0 && r.width > 0 && r.height > 0 &&
                    r.left >= -1 && r.top >= -1 && r.right <= innerWidth + 1 && r.bottom <= innerHeight + 1,
                    tapped: !!window.testImageTapped, x:r.x, y:r.y, width:r.width, height:r.height, viewportHeight:innerHeight}; })()
        """.trimIndent()))
        assertTrue("$label $state", state.getBoolean("visible"))
        assertTrue("$label tap $state", state.getBoolean("tapped"))
        val painted = CountDownLatch(1)
        instrumentation.runOnMainSync {
            webView.postVisualStateCallback(0, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) { webView.postOnAnimation { webView.postOnAnimation { painted.countDown() } } }
            })
        }
        assertTrue("$label painted", painted.await(10, TimeUnit.SECONDS))
        val reference = JSONArray(evaluate(webView, """
            (() => { const image = [...document.images].find(img => img.getBoundingClientRect().width > 0);
                const r = image.getBoundingClientRect(), canvas = document.createElement('canvas');
                canvas.width = image.naturalWidth; canvas.height = image.naturalHeight;
                const context = canvas.getContext('2d'); context.drawImage(image, 0, 0);
                const samples = [];
                for (let x = 0; x < 7; x++) for (let y = 0; y < 7; y++) {
                    const fx = (x + .5) / 7, fy = (y + .5) / 7;
                    const pixel = context.getImageData(Math.floor(fx * canvas.width), Math.floor(fy * canvas.height), 1, 1).data;
                    samples.push([r.left + fx * r.width, r.top + fy * r.height, pixel[0], pixel[1], pixel[2]]);
                } return samples; })()
        """.trimIndent()))
        val pixelScale = webView.width / evaluate(webView, "innerWidth").toDouble()
        val location = IntArray(2)
        instrumentation.runOnMainSync { webView.getLocationOnScreen(location) }
        composeRule.waitUntil(10_000) {
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            val viewport = Bitmap.createBitmap(screenshot, location[0], location[1], webView.width, webView.height)
            var difference = 0
            for (index in 0 until reference.length()) {
                val sample = reference.getJSONArray(index)
                val pixel = viewport.getPixel((sample.getDouble(0) * pixelScale).toInt(), (sample.getDouble(1) * pixelScale).toInt())
                difference += abs(Color.red(pixel) - sample.getInt(2)) + abs(Color.green(pixel) - sample.getInt(3)) + abs(Color.blue(pixel) - sample.getInt(4))
            }
            // Reject both blank frames and a still-painted image from the previous chapter.
            val hasContent = difference.toDouble() / (reference.length() * 3) < 20
            if (hasContent) {
                val dir = File(instrumentation.targetContext.cacheDir, "epub-fallback-evidence").apply { mkdirs() }
                dir.resolve("$label.png").outputStream().use { viewport.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            viewport.recycle()
            screenshot.recycle()
            hasContent
        }
        Log.i("HoshiEpubFallback", "$label $state")
    }

    private fun evaluate(webView: WebView, script: String): String {
        val complete = CountDownLatch(1)
        var result = "null"
        instrumentation.runOnMainSync { webView.evaluateJavascript(script) { result = it; complete.countDown() } }
        assertTrue("JavaScript callback", complete.await(10, TimeUnit.SECONDS))
        return result
    }
}
