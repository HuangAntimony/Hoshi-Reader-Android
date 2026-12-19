package moe.antimony.hoshi.features.tts

import android.content.ContextWrapper
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TtsAudioRepositoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val preferences = TtsPreferences(TtsSettings(online = mapOf(TtsOnlineSource.GoogleCloud.id to TtsOnlineConfig(encryptedKey = "fixture")))
        .selectSource(TtsOnlineSource.GoogleCloud.id)
        .withOptions(TtsSynthesisOptions(format = TtsAudioFormat.Wav)))
    private val next = TtsSentence(0, 0, 3, "次です。")
    private val later = TtsSentence(0, 4, 4, "三つです。")

    @Test fun sameTextAndMultilingualVoiceCannotReuseAudioFromAnotherLanguage() = runBlocking {
        val requests = mutableListOf<String>()
        val client = client { requests += it }
        val repository = repository(client)
        try {
            val japanese = repository.audio(next, "book", preferences)
            val englishConfig = preferences.copy(settings = preferences.settings.copy(languageId = "en")
                .selectSource(preferences.settings.engine).withOptions(preferences.settings.options()))
            val english = repository.audio(next, "book", englishConfig)
            assertNotEquals(japanese, english)
            assertEquals(english, repository.audio(next, "book", englishConfig))
            assertEquals(japanese, repository.audio(next, "book", preferences))
            assertEquals(2, requests.size)
            assertEquals(listOf("ja-JP", "en-US"), requests.map {
                Json.parseToJsonElement(it).jsonObject.getValue("voice").jsonObject.getValue("languageCode").jsonPrimitive.content
            })
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun replayedMultipartAudioSurvivesMaximumPrefetchAndAvoidsNewSynthesis() = runBlocking {
        val syntheses = AtomicInteger()
        val client = client { syntheses.incrementAndGet() }
        val repository = repository(client)
        val configured = preferences.copy(settings = preferences.settings.withRouting(
            TtsVoiceRouting(true, "ja-JP-Neural2-B", "ja-JP-Neural2-C")))
        val repeated = selectedSentence("彼は「こんにちは」と言った。")
        fun sentence(index: Int) = TtsSentence(0, index * 10, 4, "文章${index}です。")
        try {
            val playing = repository.audio(repeated, "book", configured)
            val oldestUnused = repository.audio(sentence(1), "book", configured)
            for (index in 2..31) repository.audio(sentence(index), "book", configured)
            assertEquals(playing, repository.audio(repeated, "book", configured))
            for (index in 32..51) repository.audio(sentence(index), "book", configured)
            assertTrue("All playlist fragments must survive prefetch after a cache hit", playing.all { it.isFile })
            assertFalse(oldestUnused.any { it.exists() })
            assertEquals(playing, repository.audio(repeated, "book", configured))
            assertEquals(54, syntheses.get())
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun dialogueRequestsUseOrderedVoicesAndExportTheWholeSentence() = runBlocking {
        val requests = mutableListOf<Pair<String, String>>()
        val client = client { body ->
            val json = Json.parseToJsonElement(body).jsonObject
            requests += json.getValue("voice").jsonObject.getValue("name").jsonPrimitive.content to
                json.getValue("input").jsonObject.getValue("text").jsonPrimitive.content
        }
        val repository = repository(client)
        val sentence = selectedSentence("彼は「こんにちは」と言った。")
        val configured = preferences.copy(settings = preferences.settings.withRouting(TtsVoiceRouting(true, "ja-JP-Neural2-B", "ja-JP-Neural2-C")))
        try {
            val files = repository.audio(sentence, "book", configured)
            assertEquals(3, files.size)
            assertEquals(listOf("ja-JP-Neural2-B" to "彼は", "ja-JP-Neural2-C" to "「こんにちは」", "ja-JP-Neural2-B" to "と言った。"), requests)
            assertEquals(files, repository.audio(sentence, "book", configured))
            repository.export(sentence, "book", configured).also { output ->
                assertEquals("wav", output.extension)
                assertEquals(56, output.length().toInt())
                output.delete()
            }
            assertEquals(requests.take(3), requests.drop(3))
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun identicalEffectiveVoicesKeepWholeSentenceAndInvalidDialogueNeverFallsBack() = runBlocking {
        val requests = mutableListOf<String>()
        val client = client { requests += it }
        val repository = repository(client)
        val sentence = selectedSentence("「こんにちは」と言った。")
        try {
            val same = preferences.copy(settings = preferences.settings.withRouting(TtsVoiceRouting(true, "", "ja-JP-Neural2-B")))
            assertEquals(1, repository.audio(sentence, "book", same).size)
            assertEquals(1, requests.size)
            assertTrue(requests.single().contains(sentence.text))
            val invalid = same.copy(settings = same.settings.withRouting(TtsVoiceRouting(true, "ja-JP-Neural2-B", "missing")))
            try { repository.audio(sentence, "book", invalid); fail("Invalid voice must not fall back") }
            catch (error: TtsException) { assertEquals(TtsFailure.MissingLanguage, error.failure) }
            assertEquals(1, requests.size)
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun rubyPreferenceAppliesToPlaybackAndExportAndSeparatesCachedAudio() = runBlocking {
        val requests = mutableListOf<String>()
        val client = client { body ->
            requests += Json.parseToJsonElement(body).jsonObject.getValue("input").jsonObject.getValue("text").jsonPrimitive.content
        }
        val repository = repository(client)
        val sentence = TtsText.chapter(0, "<p><ruby>今日<rt>キヨウ</rt></ruby>です。</p>").single()
        val disabled = preferences.copy(settings = preferences.settings.copy(useRubyReadings = false))
        try {
            val ruby = repository.audio(sentence, "book", preferences)
            val original = repository.audio(sentence, "book", disabled)
            assertNotEquals(ruby, original)
            assertEquals(original, repository.audio(sentence, "book", disabled))
            repository.export(sentence, "book", disabled).delete()
            val custom = disabled.copy(words = listOf(TtsWord("reading", "今日", "きょう")))
            repository.audio(sentence, "other", custom)
            repository.export(sentence, "other", custom).delete()
            assertEquals(listOf("キヨウです。", "今日です。", "今日です。", "きょうです。", "きょうです。"), requests)
            assertEquals("今日です。", sentence.text)
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun playbackRateAndPrefetchCountReuseAudioButPitchChangesRequireNewSynthesis() = runBlocking {
        val syntheses = AtomicInteger()
        val client = client { syntheses.incrementAndGet() }
        val repository = repository(client)
        try {
            val first = repository.audio(next, "book", preferences)
            val deeper = preferences.copy(settings = preferences.settings.updateSource { it.copy(prefetchSentences = 6) })
            assertEquals(first, repository.audio(next, "book", deeper))
            assertEquals(first, repository.audio(next, "book", deeper.copy(settings = deeper.settings.updateSource { it.copy(playbackRate = 3f) })))
            assertEquals(1, syntheses.get())
            val newPitch = repository.audio(next, "book", deeper.copy(settings = deeper.settings.updateSource { it.copy(pitch = 2f) }))
            assertNotEquals(first, newPitch)
            assertEquals(2, syntheses.get())
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun appPlaybackRateDoesNotChangeExportSynthesisParametersOrAudio() = runBlocking {
        val requests = mutableListOf<String>()
        val client = client { requests += it }
        val repository = repository(client)
        try {
            val normal = repository.export(next, "book", preferences)
            val fast = repository.export(next, "book", preferences.copy(settings = preferences.settings.updateSource { it.copy(playbackRate = 3f) }))
            try {
                assertEquals(2, requests.size)
                assertEquals(requests.first(), requests.last())
                assertArrayEquals(normal.readBytes(), fast.readBytes())
            } finally { normal.delete(); fast.delete() }
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun sentencePauseReusesSynthesizedAudio() = runBlocking {
        val syntheses = AtomicInteger()
        val client = client { syntheses.incrementAndGet() }
        val repository = repository(client)
        try {
            val first = repository.audio(next, "book", preferences)
            val changed = preferences.copy(settings = preferences.settings.updateSource { it.copy(sentencePauseMs = 700) })
            assertEquals(first, repository.audio(next, "book", changed))
            assertEquals(1, syntheses.get())
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun deletingEntireSentenceSkipsSynthesisAndRejectsEmptyExport() = runBlocking {
        var requests = 0
        val client = client { requests++ }
        val repository = repository(client)
        val sentence = TtsSentence(0, 0, 2, "削除。")
        val configured = preferences.copy(words = listOf(TtsWord("delete", "削除。", "")))
        try {
            assertTrue(repository.audio(sentence, "book", configured).isEmpty())
            val routed = configured.copy(settings = configured.settings.withRouting(TtsVoiceRouting(true)))
            assertTrue(repository.audio(sentence, "book", routed).isEmpty())
            try { repository.export(sentence, "book", configured); fail("Empty audio must not be exported") }
            catch (error: TtsException) { assertEquals(TtsFailure.EmptyText, error.failure) }
            assertEquals(0, requests)
            assertFalse(folder.root.walkTopDown().any { it.isFile })
            assertTrue(repository.audio(sentence, "book", preferences).isNotEmpty())
            assertEquals(1, requests)
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun playbackAndExportUseTheSameLiteralReplacementsAndEditsInvalidateCachedAudio() = runBlocking {
        val requests = mutableListOf<String>()
        val client = client { body ->
            requests += Json.parseToJsonElement(body).jsonObject.getValue("input").jsonObject.getValue("text").jsonPrimitive.content
        }
        val repository = repository(client)
        val sentence = TtsText.chapter(0, "<p>待って――まだ……続く。</p>").single()
        val rules = listOf(TtsWord("dash", "――", "、"), TtsWord("ellipsis", "……", "。"))
        val configured = preferences.copy(words = rules)
        try {
            val first = repository.audio(sentence, "book", configured)
            assertEquals(first, repository.audio(sentence, "book", configured))
            repository.export(sentence, "book", configured).also { assertTrue(it.isFile); it.delete() }
            val changed = repository.audio(sentence, "book", configured.copy(words = rules.map {
                if (it.id == "dash") it.copy(replacement = "。") else it
            }))
            assertNotEquals(first, changed)
            assertEquals(listOf("待って、まだ。続く。", "待って、まだ。続く。", "待って。まだ。続く。"), requests)
            assertEquals("待って――まだ……続く。", sentence.text)
        } finally { repository.clearPlaybackCache(); close(client) }
    }


    @Test fun regexPreviewPlaybackAndExportShareTextAndToggleInvalidatesAudio() = runBlocking {
        val requests = mutableListOf<String>()
        val client = client { body ->
            requests += Json.parseToJsonElement(body).jsonObject.getValue("input").jsonObject.getValue("text").jsonPrimitive.content
        }
        val repository = repository(client)
        val sentence = TtsSentence(0, 0, 5, "時々東京。", listOf(TtsRuby(2, 4, "とうきょう")))
        val rule = TtsWord("regex", "(時)々", "\$1\$1", regex = true)
        val preview = prepareTtsWordPreview(rule, sentence, "book", preferences)
        try {
            val first = repository.audio(sentence, "book", preview.preferences)
            assertEquals(first, repository.audio(sentence, "book", preview.preferences))
            repository.export(sentence, "book", preview.preferences).also { assertTrue(it.isFile); it.delete() }
            val changed = repository.audio(sentence, "book", preview.preferences.copy(words = listOf(rule.copy(regex = false))))
            assertNotEquals(first, changed)
            assertEquals("時時とうきょう。", preview.text)
            assertEquals(listOf("時時とうきょう。", "時時とうきょう。", "時々とうきょう。"), requests)
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun routedPlaybackRecoversFromATemporaryCatalogFailure() = runBlocking {
        val catalogs = AtomicInteger()
        val base = client { }
        val builder = base.newBuilder()
        builder.interceptors().add(0, Interceptor { chain ->
            if (chain.request().url.encodedPath.endsWith("voices") && catalogs.incrementAndGet() == 1) {
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(503)
                    .message("temporary catalog outage").body("unavailable".toResponseBody()).build()
            } else chain.proceed(chain.request())
        })
        val http = builder.build()
        val repository = repository(http)
        val routed = preferences.copy(settings = preferences.settings.withRouting(TtsVoiceRouting(true, "ja-JP-Neural2-B", "ja-JP-Neural2-C")))
        try {
            assertTrue(repository.audio(next, "book", routed).all { it.isFile })
            assertEquals(2, catalogs.get())
        } finally { repository.clearPlaybackCache(); close(http) }
    }

    @Test fun cachedNextSentenceReturnsWhileLaterSynthesisIsStillPending() = runBlocking {
        val pending = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val client = client {
            if (it.contains("三つです")) {
                pending.complete(Unit)
                check(release.await(10, TimeUnit.SECONDS))
            }
        }
        val repository = repository(client)
        var prefetch: Deferred<*>? = null
        try {
            val cached = repository.audio(next, "book", preferences)
            prefetch = async { repository.audio(later, "book", preferences) }
            withTimeout(5000) { pending.await() }
            val available = withTimeout(1000) { repository.audio(next, "book", preferences) }
            assertEquals(cached, available)
            assertTrue(available.single().isFile)
            assertFalse(prefetch.isCompleted)
        } finally {
            release.countDown()
            prefetch?.cancelAndJoin()
            repository.clearPlaybackCache()
            close(client)
        }
    }

    @Test fun distinctSentencesSynthesizeConcurrentlyWhileIdenticalRequestsShareAudio() = runBlocking {
        val started = CountDownLatch(ttsSynthesisConcurrency)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val client = client {
            calls.incrementAndGet(); started.countDown()
            check(release.await(10, TimeUnit.SECONDS))
        }
        val repository = repository(client)
        try {
            coroutineScope {
                val requests = listOf(next, next, later, later.copy(text = "最後です。"))
                    .map { sentence -> async(Dispatchers.IO) { repository.audio(sentence, "book", preferences) } }
                val concurrent = withContext(Dispatchers.IO) { started.await(2, TimeUnit.SECONDS) }
                release.countDown()
                val results = requests.awaitAll()
                assertTrue("Distinct requests must reach the transport together", concurrent)
                assertEquals(3, calls.get())
                assertEquals(results[0], results[1])
            }
        } finally { release.countDown(); repository.clearPlaybackCache(); close(client) }
    }

    @Test fun concurrentRequestsShareCompletedAudioAndClearingForcesNewSynthesis() = runBlocking {
        val syntheses = AtomicInteger()
        val client = client { syntheses.incrementAndGet() }
        val repository = repository(client)
        try {
            val files = coroutineScope {
                List(3) { async { repository.audio(next, "book", preferences) } }.awaitAll()
            }
            assertEquals(1, syntheses.get())
            assertTrue(files.all { it == files.first() })
            repository.clearPlaybackCache()
            assertFalse(files.first().single().exists())
            val regenerated = repository.audio(next, "book", preferences)
            assertTrue(regenerated.single().isFile)
            assertNotEquals(files.first(), regenerated)
            assertEquals(2, syntheses.get())
        } finally { repository.clearPlaybackCache(); close(client) }
    }

    @Test fun clearingDrainsConcurrentWritersBeforeNewRequestsUseTheCache() = runBlocking {
        val started = CountDownLatch(ttsSynthesisConcurrency)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val active = AtomicInteger()
        val peak = AtomicInteger()
        val client = client {
            val running = active.incrementAndGet()
            peak.updateAndGet { maxOf(it, running) }
            try {
                if (calls.incrementAndGet() <= ttsSynthesisConcurrency) {
                    started.countDown()
                    check(release.await(10, TimeUnit.SECONDS))
                }
            } finally { active.decrementAndGet() }
        }
        val repository = repository(client)
        try {
            coroutineScope {
                val old = (1..ttsSynthesisConcurrency).map { index ->
                    async(Dispatchers.IO) { repository.audio(next.copy(text = "文章${index}。"), "old", preferences) }
                }
                assertTrue(withContext(Dispatchers.IO) { started.await(5, TimeUnit.SECONDS) })
                val clear = async(start = CoroutineStart.UNDISPATCHED) { repository.clearPlaybackCache() }
                val fresh = async { repository.audio(later, "new", preferences) }
                release.countDown()
                val previousFiles = old.awaitAll().flatten()
                clear.await()
                assertFalse(previousFiles.any { it.exists() })
                assertTrue(fresh.await().all { it.isFile })
                assertEquals(ttsSynthesisConcurrency, peak.get())
            }
        } finally { release.countDown(); repository.clearPlaybackCache(); close(client) }
    }

    private fun selectedSentence(text: String) = TtsText.selection(TtsText.chapter(0, "<p>$text</p>"), text, 0, 0)

    private fun repository(client: OkHttpClient): TtsAudioRepository {
        val online = OnlineTtsEngine(OnlineTtsTransport(client), { _, _ -> "fixture-key" }, Dispatchers.IO)
        return TtsAudioRepository(TtsEngineRouter(AndroidTtsEngine(ContextWrapper(null)), online, CustomTtsEngine(OnlineTtsTransport(), { _, _ -> throw TtsException(TtsFailure.Configuration) }, kotlinx.coroutines.Dispatchers.IO)), folder.root, Dispatchers.IO, TtsExportFallback { _, _ -> throw AssertionError("Unexpected format normalization") })
    }

    private fun client(onSynthesis: (String) -> Unit): OkHttpClient {
        val wav = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(40); put("WAVEfmt ".toByteArray()); putInt(16)
            putShort(1); putShort(1); putInt(24000); putInt(48000); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(4); putInt(0)
        }.array()
        return OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = if (request.url.encodedPath.endsWith("voices")) {
                """{"voices":[{"name":"ja-JP-Neural2-B","languageCodes":["ja-JP","en-US"]},{"name":"ja-JP-Neural2-C","languageCodes":["ja-JP"]}]}"""
            } else {
                val buffer = okio.Buffer()
                request.body!!.writeTo(buffer)
                onSynthesis(buffer.readUtf8())
                """{"audioContent":"${Base64.getEncoder().encodeToString(wav)}"}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(body.toResponseBody()).build()
        }.build()
    }

    private fun close(client: OkHttpClient) {
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }
}
