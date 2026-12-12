package moe.antimony.hoshi.dictionary

import moe.antimony.hoshi.profiles.ProfileRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DictionaryStorageDataSourceTest {
    @Test
    fun unchangedIndexesReuseParsingButSameSizeReplacementAndRemovalAreVisible() {
        withTempDir { root ->
            val storage = DictionaryStorageDataSource(root, ProfileRepository(root))
            val type = DictionaryType.Term
            val directory = storage.typeDirectory(type)
            writeDictionary(directory, "dict", "First")
            val index = directory.resolve("dict/index.json")
            val originalTime = index.lastModified()
            val first = storage.loadDictionaries(type).single().index
            assertTrue(first === storage.loadDictionaries().getValue(type).single().index)
            index.writeText(index.readText().replace("First", "Other"))
            index.setLastModified(originalTime)
            assertEquals("Other", storage.loadDictionaries(type).single().index.title)
            index.writeText("invalid")
            assertTrue(storage.loadDictionaries(type).isEmpty())
            index.delete()
            assertTrue(storage.loadDictionaries(type).isEmpty())
        }
    }

    @Test
    fun loadDictionariesMergesStoredDirectoriesWithIosConfigOrder() {
        withTempDir { root ->
            val storage = DictionaryStorageDataSource(root, ProfileRepository(root))
            writeDictionary(storage.typeDirectory(DictionaryType.Term), "First", "First Title")
            writeDictionary(storage.typeDirectory(DictionaryType.Term), "Second", "Second Title")
            writeDictionary(storage.typeDirectory(DictionaryType.Term), "Unconfigured", "Unconfigured Title")
            storage.saveConfig(
                DictionaryConfig(
                    termDictionaries = listOf(
                        DictionaryConfig.DictionaryEntry("Second", isEnabled = false, order = 0),
                        DictionaryConfig.DictionaryEntry(
                            "First",
                            isEnabled = true,
                            order = 1,
                            category = DictionaryCategory.Bilingual,
                        ),
                    ),
                    frequencyDictionaries = emptyList(),
                    pitchDictionaries = emptyList(),
                ),
            )

            val dictionaries = storage.loadDictionaries(DictionaryType.Term)

            assertEquals(listOf("Second", "First", "Unconfigured"), dictionaries.map { it.path.name })
            assertEquals(listOf(false, true, true), dictionaries.map { it.isEnabled })
            assertEquals(listOf(0, 1, 2), dictionaries.map { it.order })
            assertEquals(
                listOf(DictionaryCategory.None, DictionaryCategory.Bilingual, DictionaryCategory.None),
                dictionaries.map { it.category },
            )
        }
    }

    @Test
    fun currentConfigUsesStoredOrderAndEnabledStateWithoutChangingJsonShape() {
        withTempDir { root ->
            val storage = DictionaryStorageDataSource(root, ProfileRepository(root))
            writeDictionary(storage.typeDirectory(DictionaryType.Term), "JMdict", "JMdict")
            writeDictionary(storage.typeDirectory(DictionaryType.Frequency), "Freq", "Freq")
            storage.saveConfig(
                DictionaryConfig(
                    termDictionaries = listOf(DictionaryConfig.DictionaryEntry("JMdict", isEnabled = false, order = 0)),
                    frequencyDictionaries = listOf(DictionaryConfig.DictionaryEntry("Freq", isEnabled = true, order = 0)),
                    pitchDictionaries = emptyList(),
                ),
            )

            val config = storage.currentConfig()

            assertEquals(listOf(DictionaryConfig.DictionaryEntry("JMdict", isEnabled = false, order = 0)), config.termDictionaries)
            assertEquals(listOf(DictionaryConfig.DictionaryEntry("Freq", isEnabled = true, order = 0)), config.frequencyDictionaries)
            assertEquals(emptyList<DictionaryConfig.DictionaryEntry>(), config.pitchDictionaries)
            val configText = ProfileRepository(root).dictionaryConfigFile().readText()
            assertTrue(configText.contains("\"termDictionaries\""))
            assertTrue(configText.contains("\"frequencyDictionaries\""))
            assertTrue(configText.contains("\"pitchDictionaries\""))
            assertFalse(configText.contains("term_dictionaries"))
        }
    }

    @Test
    fun categoryAndKanjiConfigurationPersistAcrossReload() {
        withTempDir { root ->
            val storage = DictionaryStorageDataSource(root, ProfileRepository(root))
            writeDictionary(storage.typeDirectory(DictionaryType.Term), "JMdict", "JMdict")
            writeDictionary(storage.typeDirectory(DictionaryType.Kanji), "KANJIDIC", "KANJIDIC")
            storage.saveConfig(storage.currentConfig())

            storage.saveConfig(
                storage.configWithDictionaryCategory(
                    fileName = "JMdict",
                    category = DictionaryCategory.Exclude,
                ),
            )

            assertEquals(DictionaryCategory.Exclude, storage.loadDictionaries(DictionaryType.Term).single().category)
            assertEquals(listOf("KANJIDIC"), storage.loadDictionaries(DictionaryType.Kanji).map { it.path.name })
            assertEquals(listOf("KANJIDIC"), storage.currentConfig().kanjiDictionaries.map { it.fileName })
        }
    }

    @Test
    fun deleteDictionaryRemovesOnlyRequestedTypeDirectory() {
        withTempDir { root ->
            val storage = DictionaryStorageDataSource(root, ProfileRepository(root))
            val term = writeDictionary(storage.typeDirectory(DictionaryType.Term), "Shared", "Term")
            val pitch = writeDictionary(storage.typeDirectory(DictionaryType.Pitch), "Shared", "Pitch")

            storage.deleteDictionary(DictionaryType.Term, "Shared")

            assertFalse(term.exists())
            assertTrue(pitch.exists())
        }
    }

    @Test
    fun hasDictionaryWithIndexMatchesSameTypeTitleRegardlessOfRevision() {
        withTempDir { root ->
            val storage = DictionaryStorageDataSource(root, ProfileRepository(root))
            writeDictionary(storage.typeDirectory(DictionaryType.Term), "JMdict", "JMdict", revision = "rev1")
            writeDictionary(storage.typeDirectory(DictionaryType.Frequency), "JMdict", "JMdict", revision = "rev1")

            assertTrue(
                storage.hasDictionaryWithIndex(
                    DictionaryType.Term,
                    DictionaryIndex(title = "JMdict", format = 3, revision = "rev1"),
                ),
            )
            assertTrue(
                storage.hasDictionaryWithIndex(
                    DictionaryType.Term,
                    DictionaryIndex(title = "JMdict", format = 3, revision = "rev2"),
                ),
            )
            assertFalse(
                storage.hasDictionaryWithIndex(
                    DictionaryType.Pitch,
                    DictionaryIndex(title = "JMdict", format = 3, revision = "rev1"),
                ),
            )
        }
    }

    private fun writeDictionary(
        typeDirectory: File,
        fileName: String,
        title: String,
        revision: String = "rev",
    ): File {
        val dictionaryDir = typeDirectory.resolve(fileName)
        dictionaryDir.mkdirs()
        dictionaryDir.resolve("index.json").writeText(
            """
            {
              "title": "$title",
              "format": 3,
              "revision": "$revision"
            }
            """.trimIndent(),
        )
        return dictionaryDir
    }

    private fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("hoshi-dictionary-storage-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }
}
