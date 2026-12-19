package moe.antimony.hoshi.features.tts

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OnlineTtsEngineTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun oldMicrosoftDiskCatalogsAreRefetchedWithCurrentMetadata() = runBlocking {
        val store = TtsVoiceCatalogStore(folder.newFolder())
        val config = TtsOnlineConfig()
        val key = TtsVoiceCatalogKey.online(TtsOnlineSource.Edge, config)
        var requests = 0
        val engine = engine(store) {
            requests++
            200 to """[{"Locale":"en-US","ShortName":"english","FriendlyName":"English voice"}]""".toByteArray()
        }
        val settings = TtsSettings(languageId = "en").selectSource(TtsOnlineSource.Edge.id)
        for (previous in listOf("\u0000", "languages-v2\u0000\u0000")) {
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(previous.toByteArray())
                .joinToString("") { "%02x".format(it) }
            store.write(key.copy(configuration = hash), listOf(TtsVoiceInfo("old-voice", true, languages = listOf("en-US"))))
            assertNull(engine.cachedCatalog(settings))
        }
        val voice = engine.catalog(settings).voices.single()
        assertEquals("english", voice.id)
        assertEquals("English voice", voice.label)
        assertEquals(voice, engine.cachedCatalog(settings)?.voices?.single())
        assertEquals(1, requests)
    }

    @Test fun rawCatalogIsSharedAcrossLanguagesAndSynthesisUsesSelectedRegionalLocale() = runBlocking {
        var catalogs = 0
        val requests = mutableListOf<String>()
        val engine = engine { request ->
            if (request.url.encodedPath.endsWith("list")) {
                catalogs++
                200 to """[{"ShortName":"japanese","Locale":"ja-JP"},{"ShortName":"british","Locale":"en-GB"},
                    {"ShortName":"cantonese","Locale":"yue-HK"},{"ShortName":"korean","Locale":"ko-KR"}]""".toByteArray()
            } else {
                val buffer = okio.Buffer(); request.body!!.writeTo(buffer); requests += buffer.readUtf8()
                200 to wav
            }
        }
        val settings = TtsSettings(online = mapOf(TtsOnlineSource.Azure.id to TtsOnlineConfig("eastasia", "key"))).selectSource(TtsOnlineSource.Azure.id)
            .withOptions(TtsSynthesisOptions(format = TtsAudioFormat.Wav, style = "unsupported", role = "Girl"))
        for ((language, voice, locale) in listOf(Triple("ja", "japanese", "ja-JP"), Triple("en", "british", "en-GB"),
            Triple("zh", "cantonese", "yue-HK"), Triple("ko", "korean", "ko-KR"))) {
            val config = settings.copy(languageId = language).selectSource(settings.engine).withOptions(settings.options())
            assertEquals(voice, engine.catalog(config).voices.single().id)
            engine.synthesize("sample", config, folder.root)
            assertTrue(requests.last().contains("xml:lang=\"$locale\""))
            assertFalse(requests.last().contains("express-as"))
        }
        assertEquals(1, catalogs)
        assertEquals("unsupported", settings.options().style)
        val invalid = settings.copy(languageId = "en").selectSource(settings.engine).withVoice("japanese")
        assertEquals(TtsFailure.MissingLanguage, (runCatching { engine.synthesize("text", invalid, folder.root) }.exceptionOrNull() as TtsException).failure)
        assertEquals(4, requests.size)
    }

    @Test fun edgeCatalogAndSynthesisSendV2TokensAndMatchingVersion() = runBlocking {
        val requests = mutableListOf<Request>()
        val engine = engine { request ->
            requests += request
            if (request.url.encodedPath.endsWith("/voices/list"))
                200 to """[{"Locale":"ja-JP","ShortName":"ja-JP-NanamiNeural"}]""".toByteArray()
            else 403 to ByteArray(0)
        }
        val error = runCatching {
            engine.synthesize("接続テスト。", TtsSettings().selectSource(TtsOnlineSource.Edge.id), folder.root)
        }.exceptionOrNull() as TtsException
        assertEquals(TtsFailure.Authentication, error.failure)
        assertEquals(listOf("/consumer/speech/synthesize/readaloud/voices/list",
            "/consumer/speech/synthesize/readaloud/edge/v1"), requests.map { it.url.encodedPath })
        for (request in requests) {
            assertEquals("2-143.0.3650.75", request.url.queryParameter("Sec-MS-GEC-Version"))
            assertTrue(request.url.queryParameter("Sec-MS-GEC")!!.matches(Regex("[0-9A-F]{16}-[0-9A-F]{64}")))
        }
    }

    private val wav: ByteArray get() = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(40); put("WAVEfmt ".toByteArray()); putInt(16)
        putShort(1); putShort(1); putInt(24000); putInt(48000); putShort(2); putShort(16)
        put("data".toByteArray()); putInt(4); putInt(0)
    }.array()

    private fun engine(store: TtsVoiceCatalogStore? = null, handler: (Request) -> Pair<Int, ByteArray>): OnlineTtsEngine {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val (code, body) = handler(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("test")
                .body(body.toResponseBody()).build()
        }.build()
        return OnlineTtsEngine(OnlineTtsTransport(client), { _, _ -> "test-key" }, Dispatchers.IO, catalogs = TtsVoiceCatalogCache(store, 32))
    }

    @Test fun repeatedCatalogLoadsReuseVoicesForEveryOnlineSourceDespitePlaybackChanges() = runBlocking {
        for (source in TtsOnlineSource.entries) {
            var authorizations = 0
            var catalogs = 0
            val engine = engine { request ->
                if (request.url.host == "dev.microsofttranslator.com") {
                    authorizations++
                    200 to """{"r":"eastasia","t":"${translatorToken("cache")}"}""".toByteArray()
                } else {
                    catalogs++
                    200 to (if (source == TtsOnlineSource.GoogleCloud)
                        """{"voices":[{"name":"ja-JP-Neural2-B","languageCodes":["ja-JP"]}]}"""
                    else """[{"Locale":"ja-JP","ShortName":"ja-JP-NanamiNeural"}]""").toByteArray()
                }
            }
            val settings = TtsSettings(online = mapOf(source.id to TtsOnlineConfig("eastasia", "fixture"))).selectSource(source.id)
            val first = engine.catalog(settings)
            val tuned = settings.updateSource { it.copy(playbackRate = 2f, rate = 1.5f) }.withVoice(first.voices.first().id)
            assertEquals(first, engine.catalog(tuned))
            assertEquals(first, engine.catalog(settings))
            assertEquals(if (source == TtsOnlineSource.GoogleTranslate) 0 else 1, catalogs)
            assertEquals(if (source == TtsOnlineSource.MicrosoftTranslator) 1 else 0, authorizations)
        }
    }

    @Test fun concurrentCatalogRequestsShareOneSuccessfulLoad() = runBlocking {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val engine = engine { calls.incrementAndGet(); 200 to """[{"Locale":"ja-JP","ShortName":"ja-JP-NanamiNeural"}]""".toByteArray() }
        val settings = TtsSettings().selectSource(TtsOnlineSource.Edge.id)
        val results = (1..12).map { async { engine.catalog(settings) } }.awaitAll()
        assertTrue(results.all { it == results.first() })
        assertEquals(1, calls.get())
    }

    @Test fun failedCatalogLoadsAreNotCachedAndCanBeRetried() = runBlocking {
        var calls = 0
        val engine = engine { if (++calls == 1) 503 to "temporary".toByteArray()
            else 200 to """[{"Locale":"ja-JP","ShortName":"ja-JP-NanamiNeural"}]""".toByteArray() }
        val settings = TtsSettings().selectSource(TtsOnlineSource.Edge.id)
        try { engine.catalog(settings); fail("Expected failure") } catch (_: TtsException) { }
        val recovered = engine.catalog(settings)
        assertEquals(recovered, engine.catalog(settings))
        assertEquals(2, calls)
    }

    @Test fun storedCatalogSurvivesEngineRecreationAndOnlyExplicitRefreshFetchesAgain() = runBlocking {
        var calls = 0
        val directory = folder.newFolder("voice-catalogs")
        val settings = TtsSettings().selectSource(TtsOnlineSource.Edge.id)
        val firstEngine = engine(TtsVoiceCatalogStore(directory)) {
            calls++
            200 to """[{"Locale":"ja-JP","ShortName":"ja-JP-NanamiNeural"}]""".toByteArray()
        }
        val first = firstEngine.catalog(settings)
        assertEquals(1, calls)
        val recreated = engine(TtsVoiceCatalogStore(directory)) {
            calls++
            200 to """[{"Locale":"ja-JP","ShortName":"ja-JP-KeitaNeural"}]""".toByteArray()
        }
        assertEquals(first, recreated.cachedCatalog(settings))
        assertEquals(first, recreated.catalog(settings))
        assertEquals(1, calls)
        val refreshed = recreated.catalog(settings, force = true)
        assertEquals("ja-JP-KeitaNeural", refreshed.voices.single().id)
        assertEquals(refreshed, recreated.catalog(settings))
        assertEquals(2, calls)
    }

    @Test fun changingCloudConfigurationRequiresANewCatalogButOtherSourcesRemainCached() = runBlocking {
        val calls = mutableListOf<String>()
        val directory = folder.newFolder("configuration-catalogs")
        val engine = engine(TtsVoiceCatalogStore(directory)) {
            calls += it.url.host
            200 to """[{"Locale":"ja-JP","ShortName":"ja-JP-NanamiNeural"}]""".toByteArray()
        }
        val edge = TtsSettings().selectSource(TtsOnlineSource.Edge.id)
        val azure = TtsSettings(online = mapOf(TtsOnlineSource.Azure.id to TtsOnlineConfig("eastasia", "first"))).selectSource(TtsOnlineSource.Azure.id)
        engine.catalog(edge); engine.catalog(azure)
        val changed = azure.copy(online = mapOf(TtsOnlineSource.Azure.id to TtsOnlineConfig("eastus", "second")))
        assertNull(engine.cachedCatalog(changed))
        engine.catalog(changed); engine.catalog(edge)
        assertEquals(listOf("speech.platform.bing.com", "eastasia.tts.speech.microsoft.com", "eastus.tts.speech.microsoft.com"), calls)
        val files = directory.listFiles()!!.map { it.readText() }
        assertTrue(files.none { it.contains("test-key") || it.contains("first") || it.contains("second") })
    }

    @Test fun corruptDiskCatalogIsRefetchedWithoutLosingOtherSources() = runBlocking {
        val directory = folder.newFolder("corrupt-catalog")
        File(directory, "Edge.json").writeText("incomplete")
        var calls = 0
        val engine = engine(TtsVoiceCatalogStore(directory)) { calls++; 200 to """[{"Locale":"ja-JP","ShortName":"ja-JP-NanamiNeural"}]""".toByteArray() }
        val settings = TtsSettings().selectSource(TtsOnlineSource.Edge.id)
        assertNull(engine.cachedCatalog(settings))
        val voices = engine.catalog(settings)
        assertEquals(1, calls)
        assertEquals(voices, engine.catalog(settings))
    }

    @Test fun microsoftTranslatorUsesAutomaticAuthorizationAndAzureSpeechParameters() = runBlocking {
        var authentications = 0
        val token = translatorToken("first")
        val text = "東京……へ行く。"
        val engine = engine { request ->
            if (request.url.host == "dev.microsofttranslator.com") {
                authentications++
                assertEquals("POST", request.method)
                assertTrue(request.header("X-MT-Signature")!!.startsWith("MSTranslatorAndroidApp::"))
                200 to """{"r":"eastasia","t":"$token"}""".toByteArray()
            } else {
                assertEquals("eastasia.tts.speech.microsoft.com", request.url.host)
                assertEquals("Bearer $token", request.header("Authorization"))
                assertNull(request.header("Ocp-Apim-Subscription-Key"))
                if (request.url.encodedPath.endsWith("list")) {
                    200 to """[{"Locale":"ja-JP","ShortName":"ja-JP-NanamiNeural","StyleList":["cheerful"]}]""".toByteArray()
                } else {
                    assertEquals("riff-24khz-16bit-mono-pcm", request.header("X-Microsoft-OutputFormat"))
                    val buffer = okio.Buffer(); request.body!!.writeTo(buffer)
                    val document = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(buffer.readByteArray().inputStream())
                    assertEquals(text, document.documentElement.textContent)
                    assertEquals("cheerful", document.getElementsByTagName("mstts:express-as").item(0).attributes.getNamedItem("style").nodeValue)
                    assertEquals("+2st", document.getElementsByTagName("prosody").item(0).attributes.getNamedItem("pitch").nodeValue)
                    assertEquals("300ms", document.getElementsByTagName("mstts:silence").item(0).attributes.getNamedItem("value").nodeValue)
                    200 to wav
                }
            }
        }
        val settings = TtsSettings().selectSource(TtsOnlineSource.MicrosoftTranslator.id)
            .updateSource { it.copy(pitch = 2f, rate = 1.5f) }
            .withOptions(TtsSynthesisOptions(style = "cheerful", commaMs = 300, format = TtsAudioFormat.Wav))
        assertArrayEquals(wav, engine.synthesize(text, settings, folder.root).single().readBytes())
        assertArrayEquals(wav, engine.synthesize(text, settings, folder.root).single().readBytes())
        assertEquals(1, authentications)
    }

    @Test fun microsoftTranslatorRefreshesRejectedTokenOnceWithoutChangingSource() = runBlocking {
        var authentications = 0
        var syntheses = 0
        val tokens = listOf(translatorToken("first"), translatorToken("second"))
        val engine = engine { request ->
            when {
                request.url.host == "dev.microsofttranslator.com" -> {
                    val token = tokens[authentications++]
                    200 to """{"r":"eastasia","t":"$token"}""".toByteArray()
                }
                request.url.encodedPath.endsWith("list") -> 200 to """[{"Locale":"ja-JP","ShortName":"ja-JP-NanamiNeural"}]""".toByteArray()
                ++syntheses == 1 -> 401 to "expired".toByteArray()
                else -> {
                    assertEquals("Bearer ${tokens[1]}", request.header("Authorization"))
                    200 to wav
                }
            }
        }
        val settings = TtsSettings().selectSource(TtsOnlineSource.MicrosoftTranslator.id)
            .withOptions(TtsSynthesisOptions(format = TtsAudioFormat.Wav))
        assertArrayEquals(wav, engine.synthesize("日本語。", settings, folder.root).single().readBytes())
        assertEquals(2, authentications)
        assertEquals(2, syntheses)
    }

    private fun translatorToken(signature: String): String = "fixture." + Base64.getUrlEncoder().withoutPadding()
        .encodeToString("""{"exp":${System.currentTimeMillis() / 1000 + 3600}}""".toByteArray()) + ".$signature"

    @Test fun azureSendsCredentialsRegionVoiceRateAndPitchAndReturnsWav() = runBlocking {
        val requests = mutableListOf<Request>()
        val engine = engine { request ->
            requests += request
            if (request.url.encodedPath.endsWith("list")) 200 to """[{"Locale":"ja-JP","ShortName":"ja-JP-NanamiNeural"}]""".toByteArray()
            else 200 to wav
        }
        val settings = TtsSettings(online = mapOf(TtsOnlineSource.Azure.id to TtsOnlineConfig("eastus", "encrypted")))
            .selectSource(TtsOnlineSource.Azure.id).updateSource { it.copy(pitch = 2f, rate = 1.5f) }
            .withOptions(TtsSynthesisOptions(format = TtsAudioFormat.Wav))
        val text = "東京……へ‥‥行く...。<x>"
        val files = engine.synthesize(text, settings, folder.root)
        assertArrayEquals(wav, files.single().readBytes())
        val request = requests.last()
        assertEquals("eastus.tts.speech.microsoft.com", request.url.host)
        assertEquals("test-key", request.header("Ocp-Apim-Subscription-Key"))
        assertEquals("riff-24khz-16bit-mono-pcm", request.header("X-Microsoft-OutputFormat"))
        val buffer = okio.Buffer(); request.body!!.writeTo(buffer)
        val document = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(buffer.readByteArray().inputStream())
        assertEquals(text, document.documentElement.textContent)
        val prosody = document.getElementsByTagName("prosody").item(0)
        assertEquals("+2st", prosody.attributes.getNamedItem("pitch").nodeValue)
        assertEquals("+50%", prosody.attributes.getNamedItem("rate").nodeValue)
    }

    @Test fun cloudDecodesBase64AndUsesConfiguredKeyWithoutPuttingItInUrl() = runBlocking {
        val engine = engine { request ->
            assertFalse(request.url.toString().contains("test-key"))
            assertEquals("test-key", request.header("X-Goog-Api-Key"))
            if (request.url.encodedPath.endsWith("voices")) 200 to """{"voices":[{"name":"ja-JP-Neural2-B","languageCodes":["ja-JP"]}]}""".toByteArray()
            else 200 to buildJsonObject { put("audioContent", Base64.getEncoder().encodeToString(wav)) }.toString().toByteArray()
        }
        val settings = TtsSettings(online = mapOf(TtsOnlineSource.GoogleCloud.id to TtsOnlineConfig(encryptedKey = "encrypted")))
            .selectSource(TtsOnlineSource.GoogleCloud.id)
            .withOptions(TtsSynthesisOptions(format = TtsAudioFormat.Wav))
        assertArrayEquals(wav, engine.synthesize("日本", settings, folder.root).single().readBytes())
    }

    @Test fun failedLaterChunkCleansEarlierFilesAndDoesNotFallBack() = runBlocking {
        var calls = 0
        val engine = engine { request ->
            if (request.url.encodedPath.endsWith("voices")) 200 to """{"voices":[{"name":"ja-JP-Neural2-B","languageCodes":["ja-JP"]}]}""".toByteArray()
            else if (++calls == 1) 200 to buildJsonObject { put("audioContent", Base64.getEncoder().encodeToString(wav)) }.toString().toByteArray()
            else 429 to "quota".toByteArray()
        }
        val settings = TtsSettings(online = mapOf(TtsOnlineSource.GoogleCloud.id to TtsOnlineConfig(encryptedKey = "encrypted")))
            .selectSource(TtsOnlineSource.GoogleCloud.id)
            .withOptions(TtsSynthesisOptions(format = TtsAudioFormat.Wav))
        try { engine.synthesize("日本語。".repeat(400), settings, folder.root); fail("Expected quota error") }
        catch (error: TtsException) { assertEquals(TtsFailure.RateLimited, error.failure) }
        assertEquals(2, calls)
        assertTrue(folder.root.listFiles().orEmpty().isEmpty())
    }

    @Test fun missingConfigurationDoesNotMakeNetworkRequests() = runBlocking {
        val engine = engine { error("No network request allowed") }
        for (source in listOf(TtsOnlineSource.Azure, TtsOnlineSource.GoogleCloud)) {
            try { engine.catalog(TtsSettings().selectSource(source.id)); fail("Expected configuration error") }
            catch (error: TtsException) { assertEquals(TtsFailure.Configuration, error.failure) }
        }
    }
}
