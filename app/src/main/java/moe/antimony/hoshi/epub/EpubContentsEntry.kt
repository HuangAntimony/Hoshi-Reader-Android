package moe.antimony.hoshi.epub

internal data class EpubContentsEntry(
    val label: String,
    val spineIndex: Int,
    val fragment: String?,
    val characterStart: Int?,
    val depth: Int,
)

internal fun EpubBook.buildContentsEntries(): List<EpubContentsEntry> = buildList {
    fun visit(item: EpubTocItem, depth: Int) {
        item.href?.let { href ->
            val spineIndex = tocHrefIndex.chapterIndex(href) ?: return@let
            val fragment = href.substringAfter('#', "").ifBlank { null }
            add(EpubContentsEntry(item.label, spineIndex, fragment, tocCharacterStart(spineIndex, fragment), depth))
        }
        item.children.forEach { visit(it, depth + 1) }
    }
    toc.forEach { visit(it, 0) }
    if (isEmpty()) {
        chapters.forEachIndexed { index, chapter ->
            add(
                EpubContentsEntry(
                    label = chapter.href.substringAfterLast('/').substringBeforeLast('.').ifBlank { title },
                    spineIndex = index,
                    fragment = null,
                    characterStart = bookInfo.chapterInfo[chapter.href]?.currentTotal,
                    depth = 0,
                ),
            )
        }
    }
}
