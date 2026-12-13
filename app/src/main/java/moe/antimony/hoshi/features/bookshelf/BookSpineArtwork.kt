package moe.antimony.hoshi.features.bookshelf

import android.graphics.Matrix
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.withSave
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import kotlin.math.cos
import moe.antimony.hoshi.ui.HoshiLinearProgressIndicator
import kotlin.math.sin

@Composable
private fun BookSpine(
    book: SpineBook, title: SpineTitleLayout, colors: SpineColors, statusHeight: Dp, ink: Boolean, modifier: Modifier,
) {
    val selected = book.selected
    val face = modifier.hoshiContainerOutline(RectangleShape)
    if (selected == null) {
        BookSpineArtwork(book, title, colors, statusHeight, ink, face)
        return
    }

    val palette = MaterialTheme.colorScheme
    Box(face) {
        val artwork = Modifier.fillMaxSize().then(
            if (selected) Modifier else Modifier.drawWithContent {
                drawContent()
                // Shade toward the E-ink foreground in both polarities while keeping the lettering legible.
                drawRect(if (ink) palette.onSurface else Color.Black, alpha = if (ink) 0.18f else 0.30f)
            },
        )
        BookSpineArtwork(book, title, colors, statusHeight, ink, artwork)
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = SpineBottomInset).height(statusHeight),
            contentAlignment = Alignment.Center,
        ) {
            BookSelectionIcon(selected, Modifier.size(16.dp).background(palette.surface, RoundedCornerShape(100)))
        }
    }
}

@Composable
private fun BookSpineArtwork(
    book: SpineBook, title: SpineTitleLayout, colors: SpineColors, statusHeight: Dp, ink: Boolean, modifier: Modifier,
) {
    val paper = colors.paper
    val lettering = colors.lettering
    val trim = lettering.copy(alpha = if (ink) 0.65f else 0.26f)
    Column(
        modifier.background(paper)
            .drawWithCache {
                val shading = if (ink) null else Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.12f), 0.11f to Color.White.copy(alpha = 0.17f),
                    0.32f to Color.Transparent, 0.88f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.13f),
                )
                val hairline = 0.65.dp.toPx()
                onDrawBehind {
                    if (shading != null) drawRect(shading)
                    drawLine(trim, Offset(0f, 7.dp.toPx()), Offset(size.width, 7.dp.toPx()), hairline)
                    drawLine(trim, Offset(0f, 9.dp.toPx()), Offset(size.width, 9.dp.toPx()), hairline)
                }
            }
            .padding(bottom = SpineBottomInset),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (book.volumeLabel != null) {
            SpineVolumeBookmark(book.volumeLabel, colors, ink)
            Spacer(Modifier.height(book.titleTopInset - SpineBookmarkHeight))
        } else {
            Spacer(Modifier.height(book.titleTopInset))
        }
        Spacer(Modifier.fillMaxWidth().weight(1f).drawWithCache {
            val color = lettering.toArgb()
            val titleScale = title.scaleToFit(size.width, size.height, 18.sp.toPx())
            val top = (size.height - title.height) / 2f
            onDrawBehind {
                scale(titleScale) { title.draw(drawContext.canvas.nativeCanvas, center.x, top, color) }
            }
        })
        if (book.selected != null) {
            Spacer(Modifier.height(statusHeight))
        } else Box(Modifier.fillMaxWidth().height(statusHeight), contentAlignment = Alignment.Center) {
            when {
                book.downloadProgress != null -> HoshiLinearProgressIndicator(
                    progress = { book.downloadProgress.coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth(0.78f),
                )
                book.archived -> Icon(Icons.Rounded.Inventory2, androidx.compose.ui.res.stringResource(moe.antimony.hoshi.R.string.bookshelf_archive_icon), Modifier.size(13.dp), tint = lettering)
                book.cloudOnly -> Icon(Icons.Rounded.CloudDownload, null, Modifier.size(13.dp), tint = lettering)
                book.progress > 0 -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spineProgressGap(ink)),
                ) {
                    val progress = if (isBookCompleted(book.progress)) 1f else book.progress.toFloat().coerceIn(0f, 1f)
                    if (ink) {
                        EInkSpineProgress(progress, colors)
                    } else {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(0.52f).height(spineProgressThickness(ink)).clearAndSetSemantics {},
                            color = lettering,
                            trackColor = trim,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                    }
                    Text(bookshelfProgressText(book.progress, wholePercent = true),
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = lettering,
                        style = MaterialTheme.typography.labelMedium, letterSpacing = 0.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun EInkSpineProgress(progress: Float, colors: SpineColors) {
    Spacer(
        Modifier.fillMaxWidth(0.68f).height(spineProgressThickness(ink = true)).clearAndSetSemantics {}
            .drawWithCache {
                val rim = 1.dp.toPx()
                val trackWidth = (size.width - 2 * rim).coerceAtLeast(0f)
                val trackHeight = (size.height - 2 * rim).coerceAtLeast(0f)
                // Once a book is started, keep its fill visible even at very small percentages.
                val filled = (trackWidth * progress).coerceAtLeast(2.dp.toPx()).coerceAtMost(trackWidth)
                val remaining = trackWidth - filled
                val emptyLeft = rim + if (layoutDirection == LayoutDirection.Rtl) 0f else filled
                onDrawBehind {
                    drawRoundRect(colors.lettering, cornerRadius = CornerRadius(size.height / 2f))
                    if (remaining > 0f) {
                        drawRoundRect(
                            colors.paper,
                            topLeft = Offset(emptyLeft, rim),
                            size = Size(remaining, trackHeight),
                            cornerRadius = CornerRadius(trackHeight / 2f),
                        )
                    }
                }
            },
    )
}

@Composable
private fun SpineVolumeBookmark(label: String, colors: SpineColors, ink: Boolean) {
    val textColor = if (ink) colors.paper else SpineRibbonText
    Box(
        Modifier.padding(horizontal = 2.dp).widthIn(min = 25.dp).height(SpineBookmarkHeight)
            .drawWithCache {
                val fill = if (ink) colors.lettering else spineRibbonColor(colors.paper)
                val thread = textColor.copy(alpha = if (ink) 0.75f else 0.5f)
                val inset = 2.5.dp.toPx()
                val stroke = 0.7.dp.toPx()
                val ribbon = Path().apply {
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(size.width / 2f, size.height - 4.dp.toPx())
                    lineTo(0f, size.height)
                    close()
                }
                onDrawBehind {
                    drawPath(ribbon, fill)
                    clipPath(ribbon) {
                        drawLine(thread, Offset(inset, 0f), Offset(inset, size.height), stroke)
                        val right = size.width - inset
                        drawLine(thread, Offset(right, 0f), Offset(right, size.height), stroke)
                    }
                }
            }.padding(start = 4.dp, end = 4.dp, bottom = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = textColor, fontFamily = FontFamily.Serif, maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelLarge, letterSpacing = 0.sp,
            autoSize = SpineVolumeTextSize)
    }
}

private data object SpineVolumeTextSize : TextAutoSize {
    private val standard = 15.sp
    private val smallerSizes = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = standard)

    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        // Most volume numbers already fit at full size. This layout also accounts for font scaling.
        if (!performLayout(constraints, text, standard).hasVisualOverflow) return standard
        return with(smallerSizes) { getFontSize(constraints, text) }
    }
}

// Both faces use coordinates relative to the resting spine. Its left edge is the
// hinge and its centre is the perspective origin. One CSS pixel maps to one dp.
internal const val SpineCoverAspectRatio = 2f / 3f
private val spinePullEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private val restingPull: State<Float> = mutableFloatStateOf(0f)

private fun spinePullSpec(open: Boolean, ink: Boolean) =
    if (ink) snap<Float>() else tween(if (open) 500 else 700, easing = spinePullEasing)

/** The shelf, its moving overlay and the landed slot draw the same in-flight pose. */
@Composable
internal fun rememberShelfSpinePulls(ink: Boolean, revealedBook: () -> String?): (String) -> State<Float> {
    val pulls = remember { mutableStateMapOf<String, Animatable<Float, AnimationVector1D>>() }
    AnimateShelfSpinePulls(pulls, ink, revealedBook)
    return remember { { id -> pulls[id]?.asState() ?: restingPull } }
}

@Composable
private fun AnimateShelfSpinePulls(
    pulls: SnapshotStateMap<String, Animatable<Float, AnimationVector1D>>, ink: Boolean, revealedBook: () -> String?,
) {
    val revealed = revealedBook()
    LaunchedEffect(revealed) {
        if (revealed != null) pulls.getOrPut(revealed) { Animatable(0f) }
    }
    for ((id, pull) in pulls) key(id) {
        val open = id == revealed
        LaunchedEffect(open, ink) {
            pull.animateTo(if (open) 1f else 0f, spinePullSpec(open, ink))
            if (!open) pulls.remove(id)
        }
    }
}

internal class PulledBookGeometry(
    bindingWidth: Float, private val height: Float, progress: Float,
    rowLeft: Float = Float.NEGATIVE_INFINITY, rowRight: Float = Float.POSITIVE_INFINITY,
) {
    private val pull = progress.coerceIn(0f, 1f)
    private val halfHeight = height / 2f
    private val halfWidth = bindingWidth / 2f
    private val angle = Math.toRadians(52.0 * pull)
    private val sinYaw = sin(angle).toFloat()
    private val cosYaw = cos(angle).toFloat()
    private val depth = height * SpineCoverAspectRatio

    private data class Edge(val x: Float, val top: Float, val bottom: Float)

    private fun edge(x: Float, z: Float): Edge {
        val rotatedX = x * cosYaw + z * sinYaw
        val rotatedZ = z * cosYaw - x * sinYaw
        val scale = 1100f / (1100f - rotatedZ - 70f * pull)
        val projectedX = halfWidth + (rotatedX + 28f * pull) * scale
        return Edge(projectedX, halfHeight + (-halfHeight - 12f * pull) * scale,
            halfHeight + (halfHeight - 12f * pull) * scale)
    }

    private val hinge = edge(-halfWidth, 0f)
    private val outerCover = edge(-halfWidth, -depth)
    private val outerSpine = edge(halfWidth, 0f)

    // Keep the two projected faces rigidly joined as they clear either end of the row.
    private val leftX = minOf(outerCover.x, hinge.x)
    private val width = outerSpine.x - leftX
    private val scale = minOf(1f, (rowRight - rowLeft) / width)
    private val fittedLeft = leftX.coerceIn(rowLeft, maxOf(rowLeft, rowRight - width * scale))

    private fun fittedY(value: Float) = height + (value - height) * scale

    fun bounds() = Rect(
        fittedLeft, fittedY(minOf(outerCover.top, hinge.top, outerSpine.top)),
        fittedLeft + width * scale, fittedY(maxOf(outerCover.bottom, hinge.bottom, outerSpine.bottom)),
    )

    fun corners(cover: Boolean): FloatArray {
        val left = if (cover) outerCover else hinge
        val right = if (cover) hinge else outerSpine
        val x1 = fittedLeft + (left.x - leftX) * scale
        val x2 = fittedLeft + (right.x - leftX) * scale
        return floatArrayOf(x1, fittedY(left.top), x2, fittedY(right.top), x2, fittedY(right.bottom), x1, fittedY(left.bottom))
    }
}

@Composable
internal fun SpineSlot(
    book: SpineBook, id: String, title: SpineTitleLayout, width: Dp, height: Dp, statusHeight: Dp,
    slotLeftDp: Int, rowWidthDp: Int, revealed: Boolean, ink: Boolean,
    coverMode: BookshelfCoverMode, modifier: Modifier, sharedPull: State<Float>?, menuFocused: Boolean,
    menu: @Composable (FocusedBookPreview?) -> Unit,
) {
    val colors = rememberSpineColors(id, book.cover, coverMode, ink)
    val binding = (width - SpineSlotGap).coerceAtLeast(1.dp)
    val pull = sharedPull ?: animateFloatAsState(if (revealed) 1f else 0f, spinePullSpec(revealed, ink), label = "Book pull")
    // The shelf keeps a pose until its return finishes. Only the projection needs its frame-by-frame value.
    val returning = if (sharedPull != null) sharedPull !== restingPull else remember(pull) {
        derivedStateOf { pull.value > 0f }
    }.value
    // Keep the menu at the fully pulled pose even as the live book begins returning on dismissal.
    val menuGeometry = remember(binding, height, slotLeftDp, rowWidthDp) {
        lazy(LazyThreadSafetyMode.NONE) {
            PulledBookGeometry(binding.value, height.value, 1f, -slotLeftDp.toFloat(), (rowWidthDp - slotLeftDp).toFloat())
        }
    }
    val (menuAnchor, menuBounds) = rememberBookMenuAnchor(menuFocused, if (menuFocused) menuGeometry.value.bounds() else null)
    Box(Modifier.width(width).height(height).zIndex(if (revealed) 2f else if (returning) 1f else 0f)
        .then(modifier).then(menuAnchor)) {
        if (revealed || returning) {
            val geometry = remember(binding, height, pull, slotLeftDp, rowWidthDp) {
                derivedStateOf {
                    PulledBookGeometry(binding.value, height.value, pull.value,
                        -slotLeftDp.toFloat(), (rowWidthDp - slotLeftDp).toFloat())
                }
            }
            PulledSpineFaces(book, title, colors, statusHeight, ink, coverMode, binding, height, geometry::value)
        } else {
            BookSpine(book, title, colors, statusHeight, ink, Modifier.align(AbsoluteAlignment.TopLeft).size(binding, height))
        }
        if (revealed) Spacer(Modifier.matchParentSize().testTag("spine-preview:$id"))
        menu(menuBounds?.let {
            FocusedBookPreview(it) {
                val geometry = menuGeometry.value
                Box(Modifier.fillMaxSize()) {
                    PulledSpineFaces(book, title, colors, statusHeight, ink, coverMode, binding, height,
                        { geometry }, origin = geometry.bounds().topLeft)
                }
            }
        })
    }
}

@Composable
private fun BoxScope.PulledSpineFaces(
    book: SpineBook, title: SpineTitleLayout, colors: SpineColors, statusHeight: Dp, ink: Boolean,
    coverMode: BookshelfCoverMode, binding: Dp, height: Dp, geometry: () -> PulledBookGeometry, origin: Offset = Offset.Zero,
) {
    val face = Modifier.align(AbsoluteAlignment.TopLeft).size(binding, height)
    Box(face.projectedBookFace(height * SpineCoverAspectRatio, height, geometry, cover = true, origin)) {
        val coverFace = Modifier.fillMaxSize().hoshiContainerOutline(RectangleShape).dimBookCover(book.selected == false)
        BookCoverFace(book.title, book.author, book.cover, coverMode, coverFace, colors)
    }
    BookSpine(book, title, colors, statusHeight, ink, face.projectedBookFace(binding, height, geometry, cover = false, origin))
}

private fun Modifier.projectedBookFace(
    width: Dp, height: Dp, geometry: () -> PulledBookGeometry, cover: Boolean, origin: Offset,
): Modifier {
    // Isolate the moving projection from the shelf and reuse the face's drawing as it turns.
    return clearAndSetSemantics {}.graphicsLayer().drawWithCache {
        val w = width.roundToPx().toFloat()
        val h = height.roundToPx().toFloat()
        val source = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
        val quad = geometry().corners(cover)
        for (i in quad.indices step 2) {
            quad[i] = (quad[i] - origin.x) * density
            quad[i + 1] = (quad[i + 1] - origin.y) * density
        }
        val transform = Matrix()
        val visible = quad[0] < quad[2] && transform.setPolyToPoly(source, 0, quad, 0, 4)
        onDrawWithContent {
            if (visible) drawContext.canvas.nativeCanvas.withSave {
                concat(transform)
                clipRect(0f, 0f, w, h)
                this@onDrawWithContent.drawContent()
            }
        }
    }.wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true).size(width, height).graphicsLayer()
}
