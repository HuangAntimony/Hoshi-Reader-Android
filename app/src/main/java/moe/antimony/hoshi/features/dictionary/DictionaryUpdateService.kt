package moe.antimony.hoshi.features.dictionary

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.di.IoDispatcher
import moe.antimony.hoshi.dictionary.DictionaryRename
import moe.antimony.hoshi.dictionary.DictionaryRepository
import moe.antimony.hoshi.dictionary.DictionaryType
import moe.antimony.hoshi.dictionary.DictionaryUpdateProgress
import moe.antimony.hoshi.dictionary.DictionaryUpdateSummary
import moe.antimony.hoshi.features.anki.AnkiSettingsRepository

internal interface DictionaryUpdateClock {
    fun currentTimeMillis(): Long
}

private object SystemDictionaryUpdateClock : DictionaryUpdateClock {
    override fun currentTimeMillis(): Long = System.currentTimeMillis()
}

@Singleton
internal class DictionaryUpdateService(
    private val dictionaryRepository: DictionaryRepository,
    private val dictionarySettingsRepository: DictionarySettingsRepository,
    private val ankiSettingsRepository: AnkiSettingsRepository,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: DictionaryUpdateClock,
    private val mutationCoordinator: DictionaryMutationCoordinator,
) {
    @Inject
    constructor(
        dictionaryRepository: DictionaryRepository,
        dictionarySettingsRepository: DictionarySettingsRepository,
        ankiSettingsRepository: AnkiSettingsRepository,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
        mutationCoordinator: DictionaryMutationCoordinator,
    ) : this(
        dictionaryRepository = dictionaryRepository,
        dictionarySettingsRepository = dictionarySettingsRepository,
        ankiSettingsRepository = ankiSettingsRepository,
        ioDispatcher = ioDispatcher,
        clock = SystemDictionaryUpdateClock,
        mutationCoordinator = mutationCoordinator,
    )

    val isMutationInProgress: Boolean
        get() = mutationCoordinator.isMutationInProgress

    suspend fun updateDictionaries(
        onProgress: (DictionaryUpdateProgress) -> Unit = {},
        operation: DictionaryMutationOperation = DictionaryMutationOperation.ManualUpdate,
    ): DictionaryUpdateSummary {
        return mutationCoordinator.runExclusive(operation) {
            val session = this
            withContext(ioDispatcher) {
                val settings = dictionarySettingsRepository.settings.first()
                val renames = mutableListOf<DictionaryRename>()
                var checkedSuccessfully = false
                try {
                    dictionaryRepository.updateDictionaries(
                        lowRamImport = operation == DictionaryMutationOperation.AutoUpdate || settings.lowRamDictionaryImport,
                        onDictionariesChanged = { rename ->
                            session.markDictionariesChanged()
                            if (rename != null) renames += rename
                        },
                        onProgress = { progress ->
                            session.report(progress)
                            onProgress(progress)
                        },
                    ).also { checkedSuccessfully = it.successfulCount > 0 }
                } finally {
                    // A later cancellation cannot undo replacements already committed on disk.
                    if (renames.isNotEmpty() || checkedSuccessfully) {
                        withContext(NonCancellable) { persistUpdateEffects(renames, checkedSuccessfully) }
                    }
                }
            }
        } ?: DictionaryUpdateSummary(
            checkedCount = 0,
            successfulCount = 0,
            updatedCount = 0,
        )
    }

    private suspend fun persistUpdateEffects(renames: List<DictionaryRename>, checkedSuccessfully: Boolean) {
        val termRenames = renames.filter { it.type == DictionaryType.Term }
        val updateDictionarySettings: suspend ((DictionarySettings) -> DictionarySettings) -> Unit =
            if (renames.isEmpty()) {
                dictionarySettingsRepository::update
            } else {
                dictionarySettingsRepository::updateAllProfiles
            }
        updateDictionarySettings { current ->
            val renamed = if (termRenames.isEmpty()) {
                current.collapsedDictionaries
            } else {
                current.collapsedDictionaries.renamedBy(termRenames)
            }
            current.copy(
                collapsedDictionaries = renamed,
                frequencySortDictionary = renames.firstOrNull {
                    it.type == DictionaryType.Frequency && it.oldTitle == current.frequencySortDictionary
                }?.newTitle ?: current.frequencySortDictionary,
                lastDictionaryUpdateEpochMillis = if (checkedSuccessfully) {
                    clock.currentTimeMillis()
                } else {
                    current.lastDictionaryUpdateEpochMillis
                },
            )
        }
        if (termRenames.isNotEmpty()) {
            ankiSettingsRepository.updateAllProfiles { current ->
                current.copy(
                    selectedGlossaryFallback = current.selectedGlossaryFallback.renamedSingleGlossaryHandlebars(termRenames),
                    popupSelectionTextFallback = current.popupSelectionTextFallback.renamedSingleGlossaryHandlebars(termRenames),
                    cardFormats = current.cardFormats.map { format ->
                        format.copy(
                            tags = format.tags.renamedSingleGlossaryHandlebars(termRenames),
                            fieldMappings = format.fieldMappings.mapValues { (_, template) ->
                                template.renamedSingleGlossaryHandlebars(termRenames)
                            },
                        )
                    },
                )
            }
        }
    }
}

private fun String.renamedSingleGlossaryHandlebars(renames: List<DictionaryRename>): String =
    renames.fold(this) { value, rename ->
        value
            .replace(
                oldValue = "{single-glossary-${rename.oldTitle}}",
                newValue = "{single-glossary-${rename.newTitle}}",
            )
            .replace(
                oldValue = "{single-glossary-${rename.oldTitle}-brief}",
                newValue = "{single-glossary-${rename.newTitle}-brief}",
            )
            .replace(
                oldValue = "{single-glossary-${rename.oldTitle}-no-dictionary}",
                newValue = "{single-glossary-${rename.newTitle}-no-dictionary}",
            )
    }

private fun Set<String>.renamedBy(renames: List<DictionaryRename>): Set<String> {
    val renameMap = renames.associate { it.oldTitle to it.newTitle }
    return mapTo(mutableSetOf()) { title -> renameMap[title] ?: title }
}
