package moe.antimony.hoshi.features.dictionary

import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.manhhao.hoshi.GlossaryEntry
import de.manhhao.hoshi.LookupOptions
import de.manhhao.hoshi.LookupResult
import de.manhhao.hoshi.TermResult
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import moe.antimony.hoshi.features.audio.AudioSettings
import moe.antimony.hoshi.features.reader.ReaderLookupPopupBridgeCallbacks
import moe.antimony.hoshi.features.reader.ReaderLookupPopupBridgeMessage
import moe.antimony.hoshi.features.reader.ReaderLookupPopupIframeSync
import moe.antimony.hoshi.features.reader.ReaderLookupPopupViewport
import moe.antimony.hoshi.features.reader.ReaderLookupPopupWebBridge
import moe.antimony.hoshi.features.reader.ReaderPopupHistoryCounts
import moe.antimony.hoshi.features.reader.ReaderSelectionData
import moe.antimony.hoshi.features.reader.ReaderSelectionRect
import moe.antimony.hoshi.features.reader.readerLookupPopupIframeUrl
import moe.antimony.hoshi.navigation.RetainedTabContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** In-memory pages only; does not read or change the installed app's data. */
@RunWith(AndroidJUnit4::class)
class DictionarySearchSessionTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun tabRoundTripPreservesCurrentPageAndForwardHistory() {
        val visible = mutableStateOf(true)
        val shellVisible = mutableStateOf(true)
        lateinit var current: WebView
        lateinit var session: DictionarySearchSession
        composeRule.setContent {
            if (!shellVisible.value) return@setContent
            session = rememberDictionarySearchSession()
            if (visible.value) {
                DictionarySearchSessionWebView(
                    session = session,
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            loadDataWithBaseURL(null, """
                                <html><body style="min-height:6000px"><div id="word">A</div><script>
                                let back = [], forward = [];
                                function show(word) { document.getElementById('word').textContent = word; }
                                function redirect() { back.push('A'); show('B'); }
                                function goBack() { forward.push('B'); show(back.pop()); }
                                function goForward() { back.push('A'); show(forward.pop()); }
                                </script></body></html>
                            """.trimIndent(), "text/html", "utf-8", null)
                        }
                    },
                    update = { current = it },
                )
            }
        }
        composeRule.waitUntil(10_000) { evaluate(current, "document.getElementById('word')?.textContent") == "\"A\"" }
        evaluate(current, "redirect(); goBack(); window.scrollTo(0, 100); true")
        assertEquals("\"A\"", evaluate(current, "document.getElementById('word').textContent"))
        composeRule.runOnIdle { visible.value = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { visible.value = true }
        composeRule.waitForIdle()
        composeRule.waitUntil(10_000) { evaluate(current, "document.getElementById('word')?.textContent") == "\"A\"" }
        assertEquals("scroll position must survive leaving the Dictionary tab", 100.0, evaluate(current, "window.scrollY").toDouble(), 1.0)
        assertEquals("history must survive leaving the Dictionary tab", "1", evaluate(current, "forward.length"))
        evaluate(current, "goForward(); true")
        assertEquals("\"B\"", evaluate(current, "document.getElementById('word').textContent"))
        composeRule.runOnIdle { visible.value = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { visible.value = true }
        composeRule.waitForIdle()
        assertEquals("\"B\"", evaluate(current, "document.getElementById('word').textContent"))
        evaluate(current, "goBack(); true")
        assertEquals("\"A\"", evaluate(current, "document.getElementById('word').textContent"))
        composeRule.runOnIdle { shellVisible.value = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertNull(session.webView) }
    }

    @Test
    fun rendererExitRestoresTheActiveResult() = assertRendererRecovery(activeAtExit = true)

    @Test
    fun rendererExitDefersRecreationUntilTheInactiveTabReopens() = assertRendererRecovery(activeAtExit = false)

    @Test
    fun secondRendererExitBeforeResultsAreReadyWaitsForRetry() {
        lateinit var session: DictionarySearchSession
        var creations = 0
        composeRule.setContent {
            session = rememberDictionarySearchSession()
            DictionarySearchSessionWebView(
                session = session,
                factory = { context -> WebView(context).also { creations++ } },
                update = {},
            )
        }
        composeRule.runOnIdle { session.recoverRenderer(requireNotNull(session.webView)) }
        composeRule.runOnIdle {
            assertEquals(2, creations)
            val second = requireNotNull(session.webView)
            session.markRendererReady(second)
            session.recoverRenderer(second)
        }
        composeRule.runOnIdle {
            assertEquals(2, creations)
            assertNull(session.webView)
            session.allowRendererRetry()
        }
        composeRule.runOnIdle {
            assertEquals(3, creations)
            val third = requireNotNull(session.webView)
            session.markRootContentReady(third)
            session.recoverRenderer(third)
        }
        composeRule.runOnIdle { assertEquals(4, creations) }
    }

    private fun assertRendererRecovery(activeAtExit: Boolean) {
        var lookups = 0
        val repository = object : DictionarySearchRepository {
            override val dictionarySettings = MutableStateFlow(DictionarySettings())
            override val audioSettings = MutableStateFlow(AudioSettings())

            override suspend fun ensureLookupQueryReady() = Unit
            override fun dictionaryStyles() = mapOf("Fixture" to "p { margin: 0; }")
            override fun lookup(query: String, maxResults: Int, scanLength: Int, options: LookupOptions): List<LookupResult> {
                lookups++
                return listOf(
                    LookupResult(
                        matched = query,
                        term = TermResult(
                            query, query, "", arrayOf(GlossaryEntry("Fixture", "fixture glossary", "", "")),
                            emptyArray(), emptyArray(),
                        ),
                        traceCandidates = emptyArray(),
                    ),
                )
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val history = DictionaryLookupHistoryRepository(DictionaryHistoryDeviceStore(), scope, Dispatchers.Unconfined)
        val model = DictionarySearchViewModel(repository, history, scope, Dispatchers.Unconfined)
        val assets = LookupPopupAssets.load(InstrumentationRegistry.getInstrumentation().targetContext)
        val document = LookupPopupHtml.renderIframeDocument(assets = assets)
        val active = mutableStateOf(true)
        lateinit var session: DictionarySearchSession
        lateinit var rendered: DictionarySearchUiState
        var creations = 0
        @Suppress("DEPRECATION")
        val rendererExit = object : RenderProcessGoneDetail() {
            override fun didCrash() = false
            override fun rendererPriorityAtExit() = WebView.RENDERER_PRIORITY_WAIVED
        }
        try {
            model.applyExternalLookup("黒い猫")
            composeRule.setContent {
                session = rememberDictionarySearchSession()
                RetainedTabContent(active.value) {
                    LaunchedEffect(active.value) {
                        if (active.value) session.allowRendererRetry()
                    }
                    session.bridge.callbacks = ReaderLookupPopupBridgeCallbacks { message ->
                        if (message is ReaderLookupPopupBridgeMessage.ContentReady &&
                            message.popupId == DictionarySearchRootPopupId
                        ) {
                            session.webView?.let(session::markRootContentReady)
                        }
                    }
                    val state by rememberDictionarySearchState(session, model)
                    rendered = state
                    if (state.hasLookupContent) {
                        DictionarySearchSessionWebView(
                            session = session,
                            isActive = active.value,
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                creations++
                                WebView(context).apply {
                                    settings.javaScriptEnabled = true
                                    ReaderLookupPopupWebBridge.install(this, session.bridge, isActive = { session.ownsWebView(this) })
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                                            val (mime, body) = when (request.url.path) {
                                                "/popup/reader-popup-host.js" -> "text/javascript" to assets.readerPopupHostJs
                                                "/popup/iframe.html" -> "text/html" to document
                                                else -> "text/plain" to ""
                                            }
                                            return WebResourceResponse(mime, "UTF-8", ByteArrayInputStream(body.toByteArray()))
                                        }

                                        override fun onPageFinished(view: WebView, url: String?) {
                                            if (url == "https://appassets.androidplatform.net/dictionary/iframe-host.html") {
                                                session.markRendererReady(view)
                                            }
                                        }

                                        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail) =
                                            session.recoverRenderer(view)
                                    }
                                    loadDataWithBaseURL(
                                        "https://appassets.androidplatform.net/dictionary/iframe-host.html",
                                        lookupPopupIframeHostHtml(),
                                        "text/html",
                                        "UTF-8",
                                        null,
                                    )
                                }
                            },
                            update = {},
                        )
                        ReaderLookupPopupIframeSync(
                            webView = session.webView.takeIf { session.readyToSync },
                            payloads = dictionarySearchIframePayloads(
                                rootContent = state.rootContent,
                                sourceSentenceOffset = state.sentenceOffset,
                                rootHistory = ReaderPopupHistoryCounts(state.backCount, state.forwardCount),
                                childPopups = state.popups,
                                childHistories = session.childHistories.value,
                                viewport = ReaderLookupPopupViewport(390.0, 600.0),
                                searchBarBottomDp = 80.0,
                                darkMode = false,
                                eInkMode = false,
                                iframeUrl = readerLookupPopupIframeUrl(),
                            ),
                            rootHighlight = null,
                            isCurrentWebView = session::ownsWebView,
                        )
                    }
                }
            }
            val first = composeRule.runOnIdle {
                assertEquals(1, creations)
                model.commitRootRedirect(model.uiState.value.rootContent, requireNotNull(model.prepareRootRedirect("猫")))
                val results = model.uiState.value.results
                model.dismissRootPopup()
                model.setPopups(
                    listOf(
                        LookupPopupItem(
                            id = "child",
                            state = LookupPopupState(
                                selection = ReaderSelectionData("猫", "猫", ReaderSelectionRect(1.0, 2.0, 3.0, 4.0), null),
                                results = results,
                            ),
                        ),
                    ),
                )
                model.restoreRootPopupHistory(backCount = 1, forwardCount = 1)
                model.restoreRootSourceHistory(null)
                session.rootAtTop.value = false
                session.childHistories.value = mapOf("child" to ReaderPopupHistoryCounts(1, 1))
                requireNotNull(session.webView)
            }
            composeRule.runOnIdle {
                assertEquals(1, rendered.backCount)
                assertEquals(1, rendered.forwardCount)
                assertNull(rendered.sentenceOffset)
                assertEquals("child", rendered.popups.single().id)
                active.value = activeAtExit
            }
            val firstClient = composeRule.runOnIdle {
                model.updateQuery("draft")
                first.webViewClient
            }
            composeRule.runOnIdle {
                assertTrue(firstClient.onRenderProcessGone(first, rendererExit))
                assertNull(first.parent)
            }
            if (!activeAtExit) {
                composeRule.runOnIdle {
                    assertEquals(1, creations)
                    assertNull(session.webView)
                    active.value = true
                }
            }
            val replacement = composeRule.runOnIdle {
                assertEquals(2, creations)
                assertEquals("draft", rendered.query)
                assertEquals("黒い猫", rendered.lastQuery)
                assertEquals("猫", rendered.results.single().matched)
                assertEquals(2, rendered.sentenceOffset)
                assertEquals(mapOf("Fixture" to "p { margin: 0; }"), rendered.dictionaryStyles)
                assertTrue(rendered.popups.isEmpty())
                assertEquals(0, rendered.resultClearSelectionSignal)
                assertEquals(0, rendered.backCount)
                assertEquals(0, rendered.forwardCount)
                assertTrue(session.rootAtTop.value)
                assertTrue(session.childHistories.value.isEmpty())
                assertEquals(2, lookups)
                requireNotNull(session.webView).also { assertNotSame(first, it) }
            }
            val rootFrame = "document.querySelector('iframe')?.contentWindow"
            composeRule.waitUntil(10_000) {
                evaluate(replacement, """
                    (() => {
                        const shell = document.querySelector('.hoshi-reader-popup-shell');
                        const frame = shell?.querySelector('iframe');
                        const root = frame?.contentDocument;
                        const header = root?.querySelector('.entry-header .expression');
                        return shell?.dataset.contentReady === 'true' &&
                            frame?.getBoundingClientRect().height > 0 &&
                            header?.getBoundingClientRect().height > 0 &&
                            header.textContent === '猫';
                    })()
                """.trimIndent()) == "true"
            }
            assertEquals("\"黒い猫\"", evaluate(replacement, "$rootFrame?.document.querySelector('#search-text')?.textContent"))
            assertEquals("1", evaluate(replacement, "document.querySelectorAll('iframe').length"))
            composeRule.runOnIdle {
                model.restoreRootPopupHistory(backCount = 1, forwardCount = 0)
                assertTrue(firstClient.onRenderProcessGone(first, rendererExit))
                active.value = false
            }
            composeRule.runOnIdle { active.value = true }
            composeRule.runOnIdle {
                assertSame(replacement, session.webView)
                assertEquals(1, rendered.backCount)
                assertEquals(2, creations)
            }
        } finally {
            scope.cancel()
        }
    }

    private fun evaluate(webView: WebView, script: String): String {
        val latch = CountDownLatch(1)
        var result = ""
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            webView.evaluateJavascript(script) { result = it; latch.countDown() }
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        return result
    }
}
