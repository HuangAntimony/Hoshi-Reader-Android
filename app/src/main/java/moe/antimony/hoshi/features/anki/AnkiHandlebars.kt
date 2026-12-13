package moe.antimony.hoshi.features.anki

import androidx.compose.ui.text.TextRange
import moe.antimony.hoshi.R

internal enum class HandlebarGroup(val label: Int) {
    All(R.string.anki_handles_all),
    Term(R.string.dictionary_type_term),
    Glossary(R.string.anki_handles_definitions),
    Dictionaries(R.string.settings_dictionaries),
    Context(R.string.anki_handles_context),
}

internal enum class GlossaryStyle(val suffix: String, val label: Int, val description: Int) {
    Full("", R.string.anki_glossary_full, R.string.anki_glossary_full_description),
    Brief("-brief", R.string.anki_glossary_brief, R.string.anki_glossary_brief_description),
    WithoutName("-no-dictionary", R.string.anki_glossary_without_name, R.string.anki_glossary_without_name_description),
}

internal data class HandlebarChoice(
    val group: HandlebarGroup,
    val title: String,
    val name: String,
    val help: String? = null,
    val style: GlossaryStyle = GlossaryStyle.Full,
    val canChooseFormat: Boolean = group == HandlebarGroup.Glossary || group == HandlebarGroup.Dictionaries,
) {
    fun tokenFor(format: GlossaryStyle) = "{$name${format.suffix}}"
    val token = tokenFor(style)
}

internal object AnkiHandlebarOptions {
    val fallbackOptions = listOf(
        "",
        "{glossary-first}",
        "{monolingual-definition}",
        "{bilingual-definition}",
        "{monolingual-definition-fallback}",
        "{bilingual-definition-fallback}",
    )

    fun choices(
        dictionaryNames: List<String>,
        label: (Int) -> String,
    ): List<HandlebarChoice> = buildList {
        fun term(name: String, title: Int, help: Int) {
            add(HandlebarChoice(HandlebarGroup.Term, label(title), name, label(help)))
        }
        fun glossary(name: String, title: Int, help: Int) {
            add(HandlebarChoice(HandlebarGroup.Glossary, label(title), name, label(help)))
        }
        fun context(name: String, title: Int, help: Int? = null) {
            add(HandlebarChoice(HandlebarGroup.Context, label(title), name, help?.let(label)))
        }

        term("expression", R.string.anki_handle_expression, R.string.anki_handle_expression_hint)
        term("reading", R.string.anki_handle_reading, R.string.anki_handle_reading_hint)
        term("furigana", R.string.anki_handle_furigana_html, R.string.anki_handle_furigana_html_hint)
        term("furigana-plain", R.string.anki_handle_furigana, R.string.anki_handle_furigana_hint)
        term("audio", R.string.advanced_audio, R.string.anki_handle_audio_hint)
        glossary("glossary", R.string.anki_handle_glossary, R.string.anki_handle_glossary_hint)
        glossary("glossary-first", R.string.anki_handle_first, R.string.anki_handle_first_hint)
        glossary("selected-glossary", R.string.anki_handle_selected, R.string.anki_handle_selected_hint)
        glossary("monolingual-definition", R.string.anki_handle_monolingual, R.string.anki_handle_monolingual_hint)
        glossary("bilingual-definition", R.string.anki_handle_bilingual, R.string.anki_handle_bilingual_hint)
        glossary("monolingual-definition-fallback", R.string.anki_handle_mono_first, R.string.anki_handle_mono_first_hint)
        glossary("bilingual-definition-fallback", R.string.anki_handle_bi_first, R.string.anki_handle_bi_first_hint)
        context("sentence", R.string.anki_handle_sentence, R.string.anki_handle_sentence_hint)
        context("popup-selection-text", R.string.anki_handle_selection, R.string.anki_handle_selection_hint)
        context("cloze-prefix", R.string.anki_handle_prefix, R.string.anki_handle_prefix_hint)
        context("cloze-body", R.string.anki_handle_body, R.string.anki_handle_body_hint)
        context("cloze-suffix", R.string.anki_handle_suffix, R.string.anki_handle_suffix_hint)
        term("frequencies", R.string.anki_handle_frequencies, R.string.anki_handle_frequencies_hint)
        term("frequency-harmonic-rank", R.string.anki_handle_rank, R.string.anki_handle_rank_hint)
        term("pitch-accent-positions", R.string.anki_handle_positions, R.string.anki_handle_positions_hint)
        term("pitch-accent-categories", R.string.anki_handle_categories, R.string.anki_handle_categories_hint)
        term("pitch-accent-graphs", R.string.anki_handle_graphs, R.string.anki_handle_graphs_hint)
        term("pitch-accent-graphs-first", R.string.anki_handle_graph_first, R.string.anki_handle_graph_first_hint)
        term("phonetic-transcriptions", R.string.anki_handle_phonetic, R.string.anki_handle_phonetic_hint)
        context("document-title", R.string.anki_handle_title)
        context("book-cover", R.string.anki_handle_cover)
        context("sasayaki-audio", R.string.anki_handle_sasayaki, R.string.anki_handle_sasayaki_hint)
        context("sentence-audio", R.string.anki_handle_sentence_audio, R.string.anki_handle_sentence_audio_hint)
        for (name in dictionaryNames.distinct()) {
            add(HandlebarChoice(HandlebarGroup.Dictionaries, name, "single-glossary-$name"))
        }
    }
}

internal fun List<HandlebarChoice>.matching(
    group: HandlebarGroup,
    query: String,
    style: GlossaryStyle,
    searchedStyle: GlossaryStyle? = null,
): List<HandlebarChoice> {
    val search = query.trim()
    return mapNotNull { choice ->
        if (group != HandlebarGroup.All && group != choice.group) return@mapNotNull null
        val titleMatches = choice.title.contains(search, ignoreCase = true)
        val tokenMatches = choice.token.contains(search, ignoreCase = true)
        when {
            !choice.canChooseFormat -> choice.takeIf { titleMatches || tokenMatches }
            titleMatches || (tokenMatches && !search.endsWith('}')) ->
                if (style == choice.style) choice else choice.copy(style = style)
            else -> {
                // A format name, suffix or complete token pins the result without changing the picker.
                val pinned = searchedStyle ?: GlossaryStyle.entries.firstOrNull {
                    choice.tokenFor(it).contains(search, ignoreCase = true)
                } ?: return@mapNotNull null
                choice.copy(style = pinned, canChooseFormat = false)
            }
        }
    }
}

internal fun templateInitialSelection(value: String): TextRange =
    if (singleHandlebar.matches(value)) TextRange(0, value.length) else TextRange(value.length)
