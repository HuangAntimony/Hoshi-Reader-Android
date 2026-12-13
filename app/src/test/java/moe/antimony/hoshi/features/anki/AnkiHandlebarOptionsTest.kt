package moe.antimony.hoshi.features.anki

import moe.antimony.hoshi.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnkiHandlebarOptionsTest {
    private val choices = AnkiHandlebarOptions.choices(listOf("JMdict", "日中辞典", "JMdict")) {
        if (it == R.string.anki_handle_reading) "读音" else it.toString()
    }

    @Test
    fun allOptionsAreAvailableOncePerCategoryAndDictionary() {
        val all = choices.matching(HandlebarGroup.All, "", GlossaryStyle.Full)
        assertEquals(30, all.size)
        assertEquals(all.size, all.distinctBy { it.token }.size)
        val terms = all.filter { it.group == HandlebarGroup.Term }
        val context = all.filter { it.group == HandlebarGroup.Context }
        assertEquals(12, terms.size)
        assertEquals(9, context.size)
        assertTrue(terms.any { it.token == "{pitch-accent-graphs-first}" })
        assertTrue(context.map { it.token }.containsAll(listOf("{cloze-prefix}", "{cloze-body}", "{cloze-suffix}")))
        assertEquals(28, AnkiHandlebarOptions.choices(emptyList(), Int::toString).size)
    }

    @Test
    fun formatOnlyChangesTheSevenDefinitionsAndNamedDictionaries() {
        val definitions = listOf(
            "glossary", "glossary-first", "selected-glossary",
            "monolingual-definition", "bilingual-definition",
            "monolingual-definition-fallback", "bilingual-definition-fallback",
        )
        val dictionaries = listOf("single-glossary-JMdict", "single-glossary-日中辞典")
        for (style in GlossaryStyle.entries) {
            val all = choices.matching(HandlebarGroup.All, "", style)
            for ((group, names) in listOf(HandlebarGroup.Glossary to definitions, HandlebarGroup.Dictionaries to dictionaries)) {
                val matches = choices.matching(group, "", style)
                assertEquals(names.map { "{$it${style.suffix}}" }, matches.map { it.token })
                assertEquals(matches, all.filter { it.group == group })
            }
            for (group in listOf(HandlebarGroup.Term, HandlebarGroup.Context)) {
                assertEquals(choices.filter { it.group == group }, choices.matching(group, "", style))
            }
        }
    }

    @Test
    fun searchMatchesLocalizedTitlesAndTokensAndRespectsTheCategory() {
        fun search(query: String, group: HandlebarGroup = HandlebarGroup.All) =
            choices.matching(group, query, GlossaryStyle.Brief).map { it.token }
        assertEquals(listOf("{furigana}", "{furigana-plain}"), search("furigana"))
        assertEquals(listOf("{reading}"), search(" 读音 "))
        assertEquals(listOf("{reading}"), search("READing", HandlebarGroup.Term))
        assertEquals(listOf("{single-glossary-JMdict-brief}"), search("jmd"))
        assertEquals(listOf("{single-glossary-日中辞典-brief}"), search("日中", HandlebarGroup.Dictionaries))
        assertTrue(search("jmd", HandlebarGroup.Glossary).isEmpty())
    }

    @Test
    fun explicitSuffixSearchFindsTheMatchingStyleWithoutDuplicateRows() {
        val brief = choices.matching(HandlebarGroup.All, "BRIEF", GlossaryStyle.Full)
        assertEquals(9, brief.size)
        assertTrue(brief.all { it.token.endsWith("-brief}") })
        val exact = "{monolingual-definition-fallback-no-dictionary}"
        assertEquals(exact, choices.matching(HandlebarGroup.All, exact, GlossaryStyle.Brief).single().token)
        assertEquals("{glossary}", choices.matching(HandlebarGroup.All, "{glossary}", GlossaryStyle.Brief).single().token)
        assertTrue(choices.matching(HandlebarGroup.Term, "brief", GlossaryStyle.Full).isEmpty())
    }

    @Test
    fun formattingRetainsTheGestureHintAndUnrelatedChoicesUseTheirOwnHelp() {
        for (style in GlossaryStyle.entries) {
            val selected = choices.matching(HandlebarGroup.Glossary, "selected-glossary", style).single()
            assertEquals(R.string.anki_handle_selected_hint.toString(), selected.help)
        }
        val hints = choices.filter { it.group != HandlebarGroup.Dictionaries }.mapNotNull { it.help }
        assertEquals(hints.size, hints.distinct().size)
        assertTrue(choices.filter { it.group == HandlebarGroup.Dictionaries }.all { it.help == null })
    }

    @Test
    fun fallbackOptionsMatchIosAdvancedSettings() {
        assertEquals(
            listOf(
                "",
                "{glossary-first}",
                "{monolingual-definition}",
                "{bilingual-definition}",
                "{monolingual-definition-fallback}",
                "{bilingual-definition-fallback}",
            ),
            AnkiHandlebarOptions.fallbackOptions,
        )
    }
}
