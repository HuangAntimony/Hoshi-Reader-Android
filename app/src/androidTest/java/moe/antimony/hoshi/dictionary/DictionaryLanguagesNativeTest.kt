package moe.antimony.hoshi.dictionary

import de.manhhao.hoshi.HoshiDicts
import de.manhhao.hoshi.LookupResult
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** Generated dictionaries and native sessions only; never touches the installed dictionary store. */
class DictionaryLanguagesNativeTest {
    @get:Rule val temporaryFolder = TemporaryFolder()
    @Test fun chineseNormalizesRadicalsAndGroupsPinyinWithoutChangingDisplayedReading() = withScratch { root ->
        val first = dictionary(root, "汉语𠀀", """[
            ["日文","Rì wén","","",0,["first"],1,""],
            ["一","yī","","",0,["one"],2,""],
            ["𠀀","hē","","",0,["supplementary"],3,""],
            ["汉语","hànyǔ","","",0,["simplified"],4,""],
            ["漢語","hànyǔ","","",0,["traditional"],5,""]
        ]""")
        val second = dictionary(root, "Second", """[["日文","rìwén","","",0,["second"],1,""]]""")
        withSession("zh", arrayOf(first, second)) { session ->
            val result = lookup(session, "日文").single { it.term.expression == "日文" }
            assertEquals("Rì wén", result.term.reading)
            assertEquals(listOf("汉语𠀀", "Second"), result.term.glossaries.map { it.dictName })
            assertEquals("一", lookup(session, "⼀").first().term.expression)
            assertEquals("𠀀", lookup(session, "𠀀").first().matched)
            assertTrue(lookup(session, "Rì wén").any { it.term.expression == "日文" })
            assertEquals("汉语", lookup(session, "汉语").first().term.expression)
            assertEquals("漢語", lookup(session, "漢語").first().term.expression)
        }
    }

    @Test fun koreanDeinflectsCompatibleVerbsAndKeepsUntaggedExactMatches() = withScratch { root ->
        val verb = dictionary(root, "한국어", """[["읽다","","","v",0,["read"],1,""]]""")
        val untagged = dictionary(root, "Untagged", """[["읽다","","","",0,["read"],1,""]]""")
        withSession("ko", arrayOf(verb)) { session ->
            val result = lookup(session, "읽었어요").first { it.term.expression == "읽다" }
            assertEquals("읽었어요", result.matched)
            assertTrue(result.traceCandidates.any { it.deinflected == "읽다" && it.trace.isNotEmpty() })
        }
        withSession("ko", arrayOf(untagged)) { session ->
            assertTrue(lookup(session, "읽었어요").none { it.term.expression == "읽다" })
            assertEquals("읽다", lookup(session, "읽다").first().term.expression)
        }
    }

    @Test fun japaneseAndEnglishSessionsStillDeinflectIndependently() = withScratch { root ->
        val terms = dictionary(root, "Regression", """[
            ["食べる","たべる","","v1",0,["eat"],1,""],
            ["read","","","v",0,["read"],2,""]
        ]""")
        withSession("ja", arrayOf(terms)) { session ->
            assertTrue(lookup(session, "食べた").any { it.term.expression == "食べる" })
        }
        withSession("en", arrayOf(terms)) { session ->
            assertTrue(lookup(session, "reading").any { it.term.expression == "read" })
        }
    }

    @Test fun historicalKanaResolveToModernHeadwordsWithTheOriginalSpan() = withScratch { root ->
        val terms = dictionary(root, "Historical", """[
            ["思う","おもう","","v5",0,["think"],1,""],
            ["美しい","うつくしい","","adj-i",0,["beautiful"],2,""],
            ["読む","よむ","","v5",0,["read"],3,""],
            ["食べる","たべる","","v1",0,["eat"],4,""]
        ]""")
        withSession("ja", arrayOf(terms)) { session ->
            assertJapaneseMatch(session, "思ふ", "思う", "-ふ")
            assertJapaneseMatch(session, "思へば", "思う", "-ば")
            assertJapaneseMatch(session, "思はない", "思う", "negative")
            assertJapaneseMatch(session, "思ひたい", "思う", "-たい")
            assertJapaneseMatch(session, "美しさう", "美しい", "-そう")
            assertJapaneseMatch(session, "食べやう", "食べる", "volitional")
            assertJapaneseMatch(session, "読んでゐる", "読む", "-いる", "-て")
            assertJapaneseMatch(session, "読みませう", "読む", "volitional", "-ます")
            assertJapaneseMatch(session, "読んでいる", "読む", "-いる", "-て")
        }
    }

    @Test fun emphaticNegativesMatchTheEntireVerbBeforeShorterCandidates() = withScratch { root ->
        val terms = dictionary(root, "Negatives", """[
            ["聞く","きく","","v5",0,["listen"],1,""],
            ["聞き","きき","","",0,["listening"],2,""],
            ["食べる","たべる","","v1",0,["eat"],3,""],
            ["来る","くる","","vk",0,["come"],4,""],
            ["する","する","","vs",0,["do"],5,""],
            ["𠮟る","しかる","","v5",0,["scold"],6,""],
            ["思う","おもう","","v5",0,["think"],7,""]
        ]""")
        withSession("ja", arrayOf(terms)) { session ->
            assertJapaneseMatch(session, "聞きやしない", "聞く", "-やしない")
            assertJapaneseMatch(session, "食べやしません", "食べる", "-やしません")
            assertJapaneseMatch(session, "来やしない", "来る", "-やしない")
            assertJapaneseMatch(session, "しやしません", "する", "-やしません")
            assertJapaneseMatch(session, "思ひやしない", "思う", "-やしない")
            assertJapaneseMatch(session, "𠮟りやしません", "𠮟る", "-やしません")
        }
    }

    @Test fun historicalEndingsRespectExactMatchesAndPartOfSpeech() = withScratch { root ->
        val terms = dictionary(root, "Ambiguous", """[
            ["思ふ","おもふ","","",0,["original"],1,""],
            ["思う","おもう","","v5",0,["think"],2,""],
            ["違う","ちがう","","adj-i",0,["incompatible"],3,""]
        ]""")
        withSession("ja", arrayOf(terms)) { session ->
            assertEquals(listOf("思ふ", "思う"), lookup(session, "思ふ").map { it.term.expression })
            assertTrue(lookup(session, "違ふ").none { it.term.expression == "違う" })
        }
    }

    private fun assertJapaneseMatch(session: Long, surface: String, headword: String, vararg trace: String) {
        val source = surface + "。次"
        val results = lookup(session, source)
        assertTrue("No match for $surface", results.isNotEmpty())
        val first = results.first()
        assertEquals(surface, headword, first.term.expression)
        assertEquals(surface, first.matched)
        assertEquals(surface, source.indexOf('。'), first.matched.length)
        assertTrue("Missing trace for $surface: ${trace.toList()}", first.traceCandidates.any { candidate ->
            candidate.deinflected == headword && candidate.trace.map { it.name } == trace.toList()
        })
    }

    @Test fun japanesePosFilteringSharesTaggedConditionsOnlyWithUntaggedEntries() = withScratch { root ->
        val verb = dictionary(root, "Verb", """[["食べる","たべる","","v1",0,["verb"],1,""]]""")
        val untagged = dictionary(root, "Untagged", """[["食べる","たべる","","",0,["untagged"],1,""]]""")
        val incompatible = dictionary(root, "Adjective", """[["食べる","たべる","","adj-i",0,["adjective"],1,""]]""")
        withSession("ja", arrayOf(verb, untagged, incompatible)) { session ->
            val inflected = lookup(session, "食べた").first { it.term.expression == "食べる" }
            assertEquals(listOf("Verb", "Untagged"), inflected.term.glossaries.map { it.dictName })
            val exact = lookup(session, "食べる").first { it.term.expression == "食べる" }
            assertEquals(listOf("Verb", "Untagged", "Adjective"), exact.term.glossaries.map { it.dictName })
        }
    }

    private fun lookup(session: Long, text: String): Array<LookupResult> = HoshiDicts.lookup(session, text, 32, 32)

    private fun withSession(language: String, terms: Array<String>, block: (Long) -> Unit) {
        val session = HoshiDicts.createLookupObject(language)
        try {
            HoshiDicts.rebuildQuery(session, terms, emptyArray(), emptyArray(), emptyArray())
            block(session)
        } finally { HoshiDicts.destroyLookupObject(session) }
    }

    private fun withScratch(block: (File) -> Unit) {
        val root = temporaryFolder.newFolder("languages")
        try { block(root) } finally { root.deleteRecursively() }
    }

    private fun dictionary(root: File, title: String, terms: String): String {
        val zip = File(root, "$title.zip")
        ZipOutputStream(zip.outputStream()).use { output ->
            mapOf("index.json" to """{"title":"$title","revision":"1","format":3}""", "term_bank_1.json" to terms).forEach { (name, text) ->
                output.putNextEntry(ZipEntry(name))
                output.write(text.toByteArray())
                output.closeEntry()
            }
        }
        val result = HoshiDicts.importDictionary(zip.absolutePath, root.absolutePath)
        assertTrue(result.error, result.success)
        return File(root, title).absolutePath
    }
}
