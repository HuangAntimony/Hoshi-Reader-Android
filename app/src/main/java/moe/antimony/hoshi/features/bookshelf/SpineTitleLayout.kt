package moe.antimony.hoshi.features.bookshelf

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.text.BreakIterator
import android.icu.text.UnicodeSet
import android.os.Build
import androidx.core.graphics.withSave
import java.util.Locale

internal const val SpineTitleColumnPitchEm = 1.24f

/** Mixed-orientation title, laid out in reading order from the right-hand column. */
internal class SpineTitleLayout(title: String, textSize: Float, maxHeight: Float, twoColumns: Boolean = false) {
    private val horizontal = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.SERIF
        textLocale = Locale.JAPANESE
        this.textSize = textSize
    }
    private val upright = Paint(horizontal).apply {
        // PaintFlags in the SDK annotation omits the documented Android 16 vertical flag.
        @Suppress("WrongConstant")
        if (Build.VERSION.SDK_INT >= 36) flags = flags or Paint.VERTICAL_TEXT_FLAG
        else {
            fontFeatureSettings = "'vert' 1, 'vrt2' 1"
            textAlign = Paint.Align.CENTER
        }
    }
    private val sidewaysBaseline = -(horizontal.ascent() + horizontal.descent()) / 2f

    private data class Run(val text: String, val sideways: Boolean, val advance: Float)

    private fun runs(clusters: List<String>): List<Run> = buildList {
        var start = 0
        while (start < clusters.size) {
            val sideways = isSideways(clusters[start])
            var end = start + 1
            // Older Canvas versions can shape vertical alternates but only advance horizontally.
            // Position those upright graphemes on the em grid; shape sideways words as whole runs.
            if (sideways || Build.VERSION.SDK_INT >= 36) {
                while (end < clusters.size && isSideways(clusters[end]) == sideways) end++
            }
            val text = clusters.subList(start, end).joinToString("")
            val advance = when {
                sideways -> horizontal.measureText(text)
                Build.VERSION.SDK_INT >= 36 -> upright.measureText(text)
                else -> upright.textSize
            }
            add(Run(text, sideways, advance))
            start = end
        }
    }

    private val transformed = mutableMapOf<String, Boolean>()

    private fun isSideways(cluster: String): Boolean {
        val cp = cluster.codePointAt(0)
        return when (orientation(cp)) {
            UCharacter.VerticalOrientation.ROTATED -> true
            UCharacter.VerticalOrientation.TRANSFORMED_ROTATED -> transformed.getOrPut(cluster) {
                // UAX #50 Tr falls back to a clockwise turn when the font lacks a vertical form.
                val flat = Path().also { horizontal.getTextPath(cluster, 0, cluster.length, 0f, 0f, it) }
                val alternate = Path().also { alternatePaint.getTextPath(cluster, 0, cluster.length, 0f, 0f, it) }
                flat.op(alternate, Path.Op.XOR) && flat.isEmpty
            }
            else -> false
        }
    }

    private val alternatePaint = Paint(horizontal).apply { fontFeatureSettings = "'vert' 1, 'vrt2' 1" }
    private val columns: List<List<Run>>
    private val naturalHeight: Float
    val height: Float

    init {
        val breaks = BreakIterator.getCharacterInstance(Locale.JAPANESE).apply { setText(title) }
        val clusters = buildList {
            var start = breaks.first()
            var end = breaks.next()
            while (end != BreakIterator.DONE) {
                add(title.substring(start, end))
                start = end
                end = breaks.next()
            }
        }
        val full = runs(clusters)
        naturalHeight = extent(full)
        columns = when {
            naturalHeight <= maxHeight -> listOf(full)
            !twoColumns -> listOf(ellipsize(clusters, maxHeight))
            else -> {
                val split = firstColumnEnd(title, clusters, maxHeight)
                if (split == 0) listOf(ellipsize(clusters, maxHeight))
                else listOf(runs(clusters.take(split).dropLastWhile(String::isBlank)),
                    ellipsize(clusters.drop(split).dropWhile(String::isBlank), maxHeight))
            }
        }
        height = columns.maxOf(::extent)
    }

    private fun extent(line: List<Run>): Float = line.sumOf { it.advance.toDouble() }.toFloat()

    fun scaleToFit(availableWidth: Float, availableHeight: Float, maxTextSize: Float): Float {
        if (naturalHeight == 0f || naturalHeight > height) return 1f
        // Leave breathing room around a complete, single-column title.
        return minOf(
            maxTextSize / horizontal.textSize,
            availableWidth * 0.8f / horizontal.textSize,
            availableHeight * 0.85f / naturalHeight,
        ).coerceAtLeast(1f)
    }

    private fun firstColumnEnd(title: String, clusters: List<String>, limit: Float): Int {
        var low = 0
        var high = clusters.size
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (extent(runs(clusters.take(mid))) <= limit) low = mid else high = mid - 1
        }
        // Respect Japanese line-start and line-end punctuation. Fall back to a grapheme
        // boundary only for a word that is too long to fit even in an empty column.
        val lineBreaks = BreakIterator.getLineInstance(Locale.JAPANESE).apply { setText(title) }
        var end = clusters.take(low).sumOf(String::length)
        for (index in low downTo 1) {
            if (lineBreaks.isBoundary(end)) return index
            end -= clusters[index - 1].length
        }
        return low
    }

    private fun ellipsize(clusters: List<String>, limit: Float): List<Run> {
        val full = runs(clusters)
        if (extent(full) <= limit) return full
        var best = runs(listOf("…"))
        if (extent(best) > limit) return emptyList()
        val suffix = clusters.takeLast(2)
        var low = 0
        var high = (clusters.size - suffix.size - 1).coerceAtLeast(0)
        while (low <= high) {
            val mid = (low + high) / 2
            val candidate = runs(clusters.take(mid) + "…" + suffix)
            if (extent(candidate) <= limit) {
                best = candidate
                low = mid + 1
            } else high = mid - 1
        }
        return best
    }

    fun draw(canvas: Canvas, centerX: Float, top: Float, color: Int) {
        horizontal.color = color
        upright.color = color
        for ((index, runs) in columns.withIndex()) {
            val x = centerX + ((columns.size - 1) / 2f - index) * horizontal.textSize * SpineTitleColumnPitchEm
            drawColumn(canvas, x, top, runs)
        }
    }

    private fun drawColumn(canvas: Canvas, centerX: Float, top: Float, runs: List<Run>) {
        var y = top
        for (run in runs) {
            when {
                run.sideways -> canvas.withSave {
                    translate(centerX, y)
                    rotate(90f)
                    drawText(run.text, 0f, sidewaysBaseline, horizontal)
                }
                Build.VERSION.SDK_INT >= 36 -> canvas.drawText(run.text, centerX, y, upright)
                else -> canvas.drawText(run.text, centerX,
                    y + upright.textSize / 2f + sidewaysBaseline, upright)
            }
            y += run.advance
        }
    }
}

// ICU on Android 8 and 9 predates Vertical_Orientation. Use the same Unicode property there.
private val legacyOrientationSets by lazy {
    checkNotNull(SpineTitleLayout::class.java.getResourceAsStream("/moe/antimony/hoshi/features/bookshelf/spine-orientation.txt")).bufferedReader().use {
        UnicodeSet(it.readLine()).freeze() to UnicodeSet(it.readLine()).freeze()
    }
}

// The fallback only returns inlined integer constants. ICU lookup requires API 29 and is guarded below.
@SuppressLint("InlinedApi")
private fun orientation(cp: Int): Int {
    if (Build.VERSION.SDK_INT >= 29) return UCharacter.getIntPropertyValue(cp, UProperty.VERTICAL_ORIENTATION)
    val (upright, transformedRotated) = legacyOrientationSets
    return when {
        transformedRotated.contains(cp) -> UCharacter.VerticalOrientation.TRANSFORMED_ROTATED
        upright.contains(cp) -> UCharacter.VerticalOrientation.UPRIGHT
        else -> UCharacter.VerticalOrientation.ROTATED
    }
}
