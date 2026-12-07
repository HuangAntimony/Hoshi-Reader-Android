package moe.antimony.hoshi.epub

import uniffi.hoshiepub.EpubBook as NativeEpubBook
import uniffi.hoshiepub.TocNode as NativeTocNode
import uniffi.hoshiepub.ManifestItem
import uniffi.hoshiepub.parseExtractedEpub
import java.io.File
import java.net.URI
import java.nio.file.Files
import javax.inject.Inject
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.serialization.json.Json
import moe.antimony.hoshi.di.CacheDir
import org.w3c.dom.Document

// rbook can read package metadata directly from the ZIP without extracting the reader's resources.
internal fun readPackedEpubAuthor(epub: File): String? =
    parseExtractedEpub(epub.absolutePath).use { it.trimmedAuthor() }

private fun NativeEpubBook.trimmedAuthor(): String? = author()?.trim()?.takeIf { it.isNotEmpty() }

data class EpubBook(
    val title: String,
    val language: String? = null,
    val chapters: List<EpubChapter>,
    val toc: List<EpubTocItem> = emptyList(),
    val coverHref: String? = null,
    val resources: Map<String, EpubResource> = emptyMap(),
    val rootDirectory: File? = null,
    val bookInfo: BookInfo = buildBookInfo(chapters),
    val author: String? = null,
    internal val packedExtractionKey: String? = null,
) {
    internal val imageReferenceCounts: Map<String, Int> by lazy { countImageReferences() }
    // Directory boundaries belong to this immutable book snapshot, not a page or timer tick.
    internal val tocChapterStarts: List<Int> by lazy { buildTocChapterStarts() }
    internal val contentsEntries: List<EpubContentsEntry> by lazy { buildContentsEntries() }
    internal val tocHrefIndex: EpubTocHrefIndex by lazy { EpubTocHrefIndex(chapters) }

    fun readResource(path: String): ByteArray? {
        val normalized = path.normalizeResourceHref()
        return resources[normalized]?.readBytes()
            ?: rootDirectory
                ?.resolve(normalized)
                ?.takeIf { it.isFile }
                ?.readBytes()
    }

    fun mediaType(path: String): String =
        resources[path.normalizeResourceHref()]?.mediaType ?: path.fallbackMimeType()

    fun characterCountAt(chapterIndex: Int, progress: Double): Int {
        val chapter = chapters.getOrNull(chapterIndex) ?: return 0
        val info = bookInfo.chapterInfo[chapter.href] ?: return 0
        val chapterOffset = (info.chapterCount.toDouble() * progress.coerceIn(0.0, 1.0)).toInt()
        return (info.currentTotal + chapterOffset).coerceIn(0, bookInfo.characterCount)
    }
}

data class EpubChapter(
    val id: String,
    val href: String,
    val mediaType: String,
    val html: String,
    val spineIndex: Int? = null,
    val linear: Boolean = true,
    val properties: String? = null,
    val isGuideToc: Boolean = false,
    val originalHref: String? = null,
)

data class EpubTocItem(
    val label: String,
    val href: String?,
    val children: List<EpubTocItem> = emptyList(),
)

data class EpubResource(
    val mediaType: String,
    private val bytes: ByteArray? = null,
    private val file: File? = null,
) {
    fun readBytes(): ByteArray? = bytes ?: file?.takeIf { it.isFile }?.readBytes()

    companion object {
        fun file(mediaType: String, file: File): EpubResource =
            EpubResource(mediaType = mediaType, file = file)
    }
}

class EpubBookParser internal constructor(
    private val cacheDir: File,
    private val rasterDimensions: (File) -> Pair<Int, Int>?,
) {
    @Inject constructor(@CacheDir cacheDir: File) : this(cacheDir, ::readEpubRasterDimensions)

    constructor() : this(File(System.getProperty("java.io.tmpdir"), "hoshi-epub-parser-cache"))

    internal fun removePackedExtraction(epub: File) {
        val extracted = cacheDir.resolve("epub-open").resolve(epub.stableExtractionDirectoryName())
        check(extracted.deleteRecursively()) { "Unable to remove cached EPUB." }
    }

    fun parse(root: File, fallbackTitle: String? = null, cachedBookInfo: BookInfo? = null): EpubBook {
        if (root.isFile && root.extension.equals("epub", ignoreCase = true)) {
            return parsePacked(root, fallbackTitle = fallbackTitle ?: root.nameWithoutExtension, cachedBookInfo = cachedBookInfo)
        }
        root.packedEpubFileFromBookRoot()?.let { epubFile ->
            return parsePacked(
                epubFile = epubFile,
                fallbackTitle = fallbackTitle ?: root.name,
                cachedBookInfo = cachedBookInfo,
            )
        }
        return parseExtracted(root, fallbackTitle, cachedBookInfo)
    }

    fun parsePacked(
        epubFile: File,
        cacheRoot: File = File(cacheDir, "epub-open"),
        fallbackTitle: String? = null,
        cachedBookInfo: BookInfo? = null,
    ): EpubBook {
        require(epubFile.isFile) { "Packed EPUB does not exist: ${epubFile.absolutePath}" }
        cacheRoot.mkdirs()
        val extractedRoot = cacheRoot.resolve(epubFile.stableExtractionDirectoryName()).canonicalFile
        return runCatching {
            if (!extractedRoot.resolve("META-INF/container.xml").isFile) {
                extractPackedEpubFresh(epubFile, extractedRoot)
            }
            var book = parseExtracted(extractedRoot, fallbackTitle ?: epubFile.nameWithoutExtension, cachedBookInfo)
            if (book.hasMissingChapterFiles()) {
                extractPackedEpubFresh(epubFile, extractedRoot)
                book = parseExtracted(extractedRoot, fallbackTitle ?: epubFile.nameWithoutExtension, cachedBookInfo)
            }
            check(!book.hasMissingChapterFiles()) {
                "Packed EPUB extraction is missing reader chapter resources."
            }
            // Rebuilding a missing extraction also replaces its container descriptor.
            val extractionTime = extractedRoot.resolve("META-INF/container.xml").lastModified()
            book.copy(packedExtractionKey = "${epubFile.absolutePath}\u0000${extractedRoot.path}\u0000$extractionTime")
        }.onFailure {
            extractedRoot.deleteRecursively()
        }.getOrThrow()
    }

    internal fun readPackedBookInfo(epub: File): BookInfo {
        val scratch = Files.createTempDirectory(Files.createDirectories(cacheDir.toPath()), "downloaded-epub-").toFile()
        try {
            EpubArchiveExtractor().extract(epub, scratch)
            return parseExtracted(scratch).bookInfo
        } finally {
            scratch.deleteRecursively()
        }
    }

    private fun parseExtracted(root: File, fallbackTitle: String? = null, cachedBookInfo: BookInfo? = null): EpubBook {
        require(root.isDirectory) { "Extracted EPUB directory does not exist: ${root.absolutePath}" }

        val nativeBook = parseExtractedEpub(root.absolutePath)
        return try {
            nativeBook.toReaderBook(root, fallbackTitle, cachedBookInfo)
        } finally {
            nativeBook.destroy()
        }
    }

    private fun NativeEpubBook.toReaderBook(root: File, fallbackTitle: String?, cachedBookInfo: BookInfo?): EpubBook {
        val manifest = manifest().associateBy { it.id }
        val coverCandidates = coverHrefs().distinct().ifEmpty {
            listOfNotNull(manifest.values.firstOrNull { item ->
                item.id.contains("cover", ignoreCase = true) && item.mediaType.isCoverFallbackImageType()
            }?.href)
        }
        val contentDirectory = File(contentDir())
        val contentDirectoryPrefix = contentDirectory.relativeDirectoryHref(root)
        val guideTocHrefs = root.readGuideTocHrefs()
        val chapterShells = spine().mapIndexedNotNull { index, spineItem ->
            val originalItem = manifest[spineItem.idref] ?: return@mapIndexedNotNull null
            val manifestItem = originalItem.readerFallback(manifest) ?: return@mapIndexedNotNull null
            val href = contentDirectoryPrefix.resolveManifestHref(manifestItem.href)
            val originalHref = contentDirectoryPrefix.resolveManifestHref(originalItem.href)
            EpubChapter(
                id = originalItem.id,
                href = href,
                mediaType = manifestItem.mediaType,
                html = "",
                spineIndex = index,
                linear = spineItem.linear,
                properties = manifestItem.properties,
                isGuideToc = guideTocHrefs.contains(manifestItem.href.normalizeResourceHref()) ||
                    guideTocHrefs.contains(href.normalizeResourceHref()) ||
                    guideTocHrefs.contains(originalHref.normalizeResourceHref()),
                originalHref = originalHref.takeIf { it != href },
            )
        }

        require(chapterShells.isNotEmpty()) { "EPUB spine contains no readable chapters" }
        val hrefAliases = chapterShells.mapNotNull { chapter -> chapter.originalHref?.let { it to chapter.href } }.toMap()
        val tocItems = toc().children.map { it.toReaderTocItem(hrefAliases) }
        val reusableBookInfo = cachedBookInfo?.takeIf { it.matchesReaderFacts(chapterShells, tocItems) }
        val chapters = if (reusableBookInfo != null) {
            chapterShells
        } else {
            chapterShells.map { chapter ->
                val source = requireNotNull(root.canonicalFile.safeChildFile(chapter.href)) { "Chapter path escapes EPUB root: ${chapter.href}" }
                chapter.copy(html = source.readText())
            }
        }

        val resources = manifest.values.mapNotNull { manifestItem ->
            val href = contentDirectoryPrefix.resolveManifestHref(manifestItem.href)
            val file = root.resolve(href)
            href to EpubResource.file(manifestItem.mediaType, file)
        }.toMap()

        return EpubBook(
            title = title()?.ifBlank { null } ?: fallbackTitle?.takeIf { it.isNotBlank() } ?: root.nameWithoutExtension,
            language = language()?.ifBlank { null },
            coverHref = selectCover(root, contentDirectoryPrefix, coverCandidates, manifest.values),
            toc = tocItems,
            chapters = chapters,
            resources = resources,
            rootDirectory = root,
            bookInfo = reusableBookInfo ?: buildBookInfo(chapters, tocItems, root),
            author = trimmedAuthor(),
        )
    }

    private fun selectCover(root: File, contentPrefix: String, candidates: List<String>, manifest: Collection<ManifestItem>): String? {
        var unsupportedSvg: String? = null
        for (candidate in candidates) {
            val uri = runCatching { URI(candidate.trim().replace(" ", "%20")) }.getOrNull() ?: continue
            if (uri.isAbsolute || uri.rawAuthority != null || uri.path.orEmpty().startsWith('/') ||
                uri.rawQuery != null || uri.rawFragment != null) continue
            val href = contentPrefix.resolveManifestHref(candidate)
            val file = root.canonicalFile.safeChildFile(href)?.takeIf { it.isFile && it.length() > 0 } ?: continue
            val mediaType = manifest.firstOrNull { it.href == candidate }?.mediaType?.lowercase()
            if (mediaType == "image/svg+xml") {
                unwrapEpubSvgCover(root, href, rasterDimensions)?.let { return it }
                // Preserve complex SVGs when no explicitly declared bitmap is usable.
                if (unsupportedSvg == null) unsupportedSvg = href
            } else {
                val dimensions = runCatching { rasterDimensions(file) }.getOrNull() ?: continue
                if (dimensions.first > 0 && dimensions.second > 0) return href
            }
        }
        return unsupportedSvg
    }
}

private fun ManifestItem.readerFallback(manifest: Map<String, ManifestItem>): ManifestItem? {
    var item = this
    val visited = mutableSetOf<String>()
    while (visited.add(item.id)) {
        if (item.mediaType.isHtmlMediaType()) return item
        item = manifest[item.fallbackId] ?: return null
    }
    return null
}

private fun String.isCoverFallbackImageType(): Boolean =
    lowercase() in setOf("image/jpeg", "image/png", "image/gif", "image/svg+xml")

private fun extractPackedEpubFresh(epubFile: File, extractedRoot: File) {
    extractedRoot.deleteRecursively()
    EpubArchiveExtractor().extract(epubFile, extractedRoot)
}

private fun EpubBook.hasMissingChapterFiles(): Boolean {
    val root = rootDirectory ?: return false
    return chapters.any { chapter ->
        !root.resolve(chapter.href.normalizeResourceHref()).isFile
    }
}

private fun File.packedEpubFileFromBookRoot(): File? {
    if (!isDirectory) return null
    val root = canonicalFile
    val metadata = runCatching {
        val metadataFile = resolve("metadata.json")
        if (!metadataFile.isFile) return@runCatching null
        epubParserJson.decodeFromString(BookMetadata.serializer(), metadataFile.readText())
    }.getOrNull()
    check(metadata?.epubRemoved != true) { "The EPUB has been removed." }
    metadata?.epub
        ?.takeIf { it.isNotBlank() }
        ?.let { root.safeChildFile(it) }
        ?.takeIf(File::isFile)
        ?.let { return it }

    val conventional = root.safeChildFile("$name.epub")?.takeIf(File::isFile) ?: return null
    return if (resolve("META-INF/container.xml").isFile) null else conventional
}

private fun File.safeChildFile(relativePath: String): File? {
    val candidate = resolve(relativePath).canonicalFile
    return if (candidate.path == path || candidate.path.startsWith(path + File.separator)) {
        candidate
    } else {
        null
    }
}

private fun File.stableExtractionDirectoryName(): String {
    val canonical = canonicalFile
    val prefix = nameWithoutExtension.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "book" }
    val pathHash = canonical.absolutePath.hashCode().toUInt().toString(16)
    return "$prefix-$pathHash-${lastModified()}-${length()}".fitUtf8PathComponent(MAX_PATH_COMPONENT_UTF8_BYTES)
}

private val epubParserJson = Json {
    ignoreUnknownKeys = true
}

internal fun BookInfo.matchesChapterShells(chapters: List<EpubChapter>): Boolean {
    if (characterCount < 0) return false
    var total = 0
    for ((chapterIndex, chapter) in chapters.withIndex()) {
        val info = chapterInfo[chapter.href] ?: return false
        if (info.spineIndex != chapterIndex || info.chapterCount < 0 || info.currentTotal != total) {
            return false
        }
        total += info.chapterCount
    }
    return total == characterCount
}

private fun NativeTocNode.toReaderTocItem(hrefAliases: Map<String, String>): EpubTocItem =
    EpubTocItem(
        label = label,
        href = href?.normalizeTocHref()?.let { original ->
            val base = original.substringBefore('#')
            (hrefAliases[base] ?: base) + original.removePrefix(base)
        },
        children = children.map { it.toReaderTocItem(hrefAliases) },
    )

private fun String.normalizeTocHref(): String {
    val raw = trim().replace('\\', '/')
    if (raw.isBlank()) return raw
    val fragment = raw.substringAfter('#', "")
    val base = raw.substringBefore('#').substringBefore('?').removePrefix("/")
    val href = File(base).normalize().invariantSeparatorsPath.normalizeResourceHref()
    return if (fragment.isBlank()) href else "$href#$fragment"
}

private fun File.relativeHref(root: File): String? {
    val normalizedRoot = root.normalize()
    val normalizedFile = normalize()
    return runCatching {
        normalizedFile.relativeTo(normalizedRoot).invariantSeparatorsPath.normalizeResourceHref()
    }.getOrNull()
}

private fun File.relativeDirectoryHref(root: File): String =
    relativeHref(root)
        ?.takeIf { it.isNotBlank() }
        ?.trimEnd('/')
        .orEmpty()

private fun String.resolveManifestHref(href: String): String {
    val normalizedHref = href.normalizeResourceHref()
    val joined = if (isBlank()) {
        normalizedHref
    } else {
        "$this/$normalizedHref"
    }
    return File(joined).normalize().invariantSeparatorsPath.normalizeResourceHref()
}

private fun File.readGuideTocHrefs(): Set<String> =
    runCatching {
        val documentBuilder = DocumentBuilderFactory.newInstance()
            .apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            .newDocumentBuilder()
        val container = documentBuilder.parseGuideXml(resolve("META-INF/container.xml"))
        val rootfiles = container.getElementsByTagNameNS("*", "rootfile")
        val packagePath = (0 until rootfiles.length)
            .asSequence()
            .mapNotNull { index ->
                rootfiles.item(index).attributes?.getNamedItem("full-path")?.nodeValue
            }
            .firstOrNull()
            ?: return@runCatching emptySet()
        val packageFile = resolve(packagePath)
        val packageDir = packageFile.parentFile ?: this
        val packageDocument = documentBuilder.parseGuideXml(packageFile)
        val references = packageDocument.getElementsByTagNameNS("*", "reference")
        buildSet {
            for (index in 0 until references.length) {
                val attributes = references.item(index).attributes ?: continue
                val type = attributes.getNamedItem("type")?.nodeValue.orEmpty()
                if (!type.equals("toc", ignoreCase = true)) continue
                val href = attributes.getNamedItem("href")?.nodeValue?.normalizeResourceHref() ?: continue
                add(href)
                packageDir.resolve(href).relativeHref(this@readGuideTocHrefs)?.let(::add)
            }
        }
    }.getOrDefault(emptySet())

private fun DocumentBuilder.parseGuideXml(file: File): Document = file.inputStream().buffered().use { input ->
    // Leave BOMs and multibyte encodings to the XML parser.
    input.mark(2)
    if (input.read().isXmlWhitespace() && input.read() != 0) {
        input.reset()
        do {
            input.mark(1)
        } while (input.read().isXmlWhitespace())
    }
    input.reset()
    parse(input, file.toURI().toASCIIString())
}

private fun Int.isXmlWhitespace(): Boolean = this == 0x09 || this == 0x0A || this == 0x0D || this == 0x20

private fun String.normalizeResourceHref(): String =
    trim()
        .replace('\\', '/')
        .removePrefix("/")
        .substringBefore('#')
        .substringBefore('?')

private fun String.isHtmlMediaType(): Boolean =
    equals("application/xhtml+xml", ignoreCase = true) ||
        equals("text/html", ignoreCase = true) ||
        endsWith("+html", ignoreCase = true)

private fun String.fallbackMimeType(): String = when (substringAfterLast('.', "").lowercase()) {
    "css" -> "text/css"
    "js" -> "application/javascript"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "svg" -> "image/svg+xml"
    "xhtml", "html" -> "application/xhtml+xml"
    else -> "application/octet-stream"
}
