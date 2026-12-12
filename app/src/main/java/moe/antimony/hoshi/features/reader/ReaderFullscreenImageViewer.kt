package moe.antimony.hoshi.features.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup.LayoutParams
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.waterfall
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.HoshiFabAction
import moe.antimony.hoshi.ui.HoshiFabVisibility
import moe.antimony.hoshi.ui.HoshiFabMenuItem
import moe.antimony.hoshi.ui.HoshiFabMenuToggle
import moe.antimony.hoshi.ui.HoshiInkMotion
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.theme.HoshiWebView
import moe.antimony.hoshi.ui.theme.LocalSystemDarkTheme
import moe.antimony.hoshi.ui.withErrorDetails
import moe.antimony.hoshi.webview.applyHoshiWebViewSecurityDefaults

internal data class ReaderFullscreenImage(
    val sourceUrl: String,
    val resource: ReaderWebResource,
)

internal class ReaderImageControls {
    var visible by mutableStateOf(true)
        private set
    var expanded by mutableStateOf(false)
    private var visibleBeforeZoom: Boolean? = null

    fun toggleVisibility() {
        if (expanded) expanded = false else visible = !visible
    }

    fun choose(action: () -> Unit) {
        if (!expanded) return
        expanded = false
        action()
    }

    fun setZoomed(zoomed: Boolean) {
        if (zoomed == (visibleBeforeZoom != null)) return
        if (zoomed) {
            visibleBeforeZoom = visible
            expanded = false
            visible = false
        } else {
            visible = checkNotNull(visibleBeforeZoom)
            visibleBeforeZoom = null
        }
    }
}

@Composable
private fun ReaderImageViewerHost(
    overSheet: Boolean,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (overSheet) {
        // Contents has its own window. Keep it mounted beneath the viewer, including its pager.
        Dialog(
            onDismissRequest = onBack,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            val view = LocalView.current
            LaunchedEffect(view) {
                val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
                WindowCompat.getInsetsController(window, view).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            content()
        }
    } else {
        BackHandler(onBack = onBack)
        content()
    }
}

@Composable
internal fun ReaderFullscreenImageOverlay(
    image: ReaderFullscreenImage,
    resourceBridge: ReaderWebResourceBridge,
    settings: ReaderSettings,
    topSafeAreaPadding: Dp,
    bottomSafeAreaPadding: Dp,
    overSheet: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val metrics = readerBottomChromeMetrics(settings.bottomSafeAreaDp)
    val bottom = metrics.bottomPaddingDp.dp
    val horizontal = metrics.horizontalPaddingDp.dp
    val controls = remember(image.sourceUrl) { ReaderImageControls() }
    var expanded by controls::expanded
    val onBack = { if (expanded) expanded = false else onDismiss() }
    var operationError by remember { mutableStateOf<UiText?>(null) }
    operationError?.let { message ->
        HoshiAlertDialog(
            onDismissRequest = { operationError = null },
            text = { ErrorDetailsText(message.asString()) },
            confirmButton = {
                TextButton(onClick = { operationError = null }) { Text(stringResource(R.string.action_ok)) }
            },
        )
    }
    ReaderImageViewerHost(overSheet, onBack) {
        Box(modifier.background(Color(settings.backgroundColor(LocalSystemDarkTheme.current)))) {
            if (image.resource.mediaType.equals("image/svg+xml", ignoreCase = true)) {
                key(image.sourceUrl) {
                    ReaderFullscreenSvgImage(image, resourceBridge, controls, Modifier.fillMaxSize())
                }
            } else {
                ReaderFullscreenRasterImage(
                    image = image,
                    eInkMode = settings.eInkMode,
                    controls = controls,
                    onLoadError = { operationError = UiText.Resource(R.string.reader_image_load_failed).withErrorDetails(it) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (expanded) {
                Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { expanded = false })
            }
            MaterialExpressiveTheme(
                colorScheme = rememberReaderFabColorScheme(settings),
                motionScheme = if (settings.eInkMode) HoshiInkMotion else MotionScheme.expressive(),
                typography = MaterialTheme.typography,
            ) {
                val safeArea = readerFabInsets(
                    top = topSafeAreaPadding,
                    bottom = maxOf(bottomSafeAreaPadding, metrics.bottomSafeAreaDp.dp),
                ).union(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                HoshiFabVisibility(
                    visible = controls.visible && !expanded,
                    eInkMode = settings.eInkMode,
                    alignment = Alignment.BottomStart,
                    modifier = Modifier.align(Alignment.BottomStart).windowInsetsPadding(safeArea)
                        .padding(start = horizontal, bottom = bottom),
                ) {
                    HoshiFabAction(R.string.action_close, Icons.Rounded.Close) {
                        if (controls.visible && !expanded) onDismiss()
                    }
                }
                FloatingActionButtonMenu(
                    expanded = expanded,
                    // Material supplies the first 16 dp on both edges.
                    modifier = Modifier.align(Alignment.BottomEnd).windowInsetsPadding(safeArea)
                        .padding(end = horizontal - 16.dp, bottom = bottom - 16.dp),
                    button = {
                        HoshiFabVisibility(controls.visible, settings.eInkMode, Alignment.BottomEnd) {
                            HoshiFabMenuToggle(expanded, R.string.action_more, Icons.Rounded.MoreHoriz) {
                                if (controls.visible) expanded = !expanded
                            }
                        }
                    },
                ) {
                    HoshiFabMenuItem(R.string.action_copy, Icons.Rounded.ContentCopy, expanded) {
                        controls.choose {
                            copyReaderImage(context, image) {
                                operationError = UiText.Resource(R.string.reader_image_copy_failed).withErrorDetails(it)
                            }
                        }
                    }
                    HoshiFabMenuItem(R.string.action_save, Icons.Rounded.Download, expanded) {
                        controls.choose {
                            saveReaderImage(context, image) {
                                operationError = UiText.Resource(R.string.reader_image_save_failed).withErrorDetails(it)
                            }
                        }
                    }
                    HoshiFabMenuItem(R.string.action_share, Icons.Rounded.Share, expanded) {
                        controls.choose {
                            shareReaderImage(context, image) {
                                operationError = UiText.Resource(R.string.reader_image_share_failed).withErrorDetails(it)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun readerImagePanMargin(): Size {
    val insets = WindowInsets.displayCutout.union(WindowInsets.waterfall)
    val direction = LocalLayoutDirection.current
    return with(LocalDensity.current) {
        // Mirror the larger inset so rotating a phone with a cutout never biases the drag range.
        fun margin(first: Int, second: Int) = maxOf(24.dp.toPx(), maxOf(first, second) + 8.dp.toPx())
        Size(
            width = margin(insets.getLeft(this, direction), insets.getRight(this, direction)),
            height = margin(insets.getTop(this), insets.getBottom(this)),
        )
    }
}

@Composable
private fun ReaderFullscreenRasterImage(
    image: ReaderFullscreenImage,
    eInkMode: Boolean,
    controls: ReaderImageControls,
    onLoadError: (Throwable) -> Unit,
    modifier: Modifier = Modifier,
) {
    val data = image.resource.data
    var bitmap by remember(data) { mutableStateOf<Bitmap?>(null) }
    var viewportPixels by remember { mutableStateOf(IntSize.Zero) }
    val decodeViewport = viewportPixels
    val reportLoadError by rememberUpdatedState(onLoadError)
    LaunchedEffect(data, decodeViewport) {
        if (decodeViewport.width <= 0 || decodeViewport.height <= 0) return@LaunchedEffect
        try {
            bitmap = decodeReaderFullscreenBitmap(data, decodeViewport)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ensureActive()
            reportLoadError(failure)
        }
    }
    val intrinsicSize = remember(bitmap) {
        bitmap?.let { decoded -> Size(width = decoded.width.toFloat(), height = decoded.height.toFloat()) } ?: Size.Zero
    }
    val viewport = viewportPixels.toSize()
    val fittedImage = readerFullscreenFittedImageSize(intrinsicSize, viewport)
    val panMargin = readerImagePanMargin()
    var transform by remember(image.sourceUrl) { mutableStateOf(ReaderFullscreenImageTransform()) }
    var zoomTarget by remember(image.sourceUrl, viewport, fittedImage) {
        mutableStateOf<ReaderFullscreenImageTransform?>(null)
    }
    fun applyTransform(next: ReaderFullscreenImageTransform) {
        transform = next
        controls.setZoomed(next.scale > ReaderFullscreenImageTransform.MIN_SCALE)
    }
    LaunchedEffect(viewport, fittedImage, panMargin) {
        applyTransform(transform.constrainedTo(viewport, fittedImage, panMargin))
    }
    LaunchedEffect(zoomTarget, eInkMode) {
        val target = zoomTarget ?: return@LaunchedEffect
        val start = transform
        if (!eInkMode) {
            animate(0f, 1f, animationSpec = tween(250)) { fraction, _ ->
                // A pinch or drag can take over before the effect is cancelled on recomposition.
                if (zoomTarget != target) return@animate
                val frame = ReaderFullscreenImageTransform(
                    scale = lerp(start.scale, target.scale, fraction),
                    offset = lerp(start.offset, target.offset, fraction),
                )
                // Only the endpoints are constrained. Clamping each frame delays motion on a letterboxed axis.
                applyTransform(frame)
            }
        }
        if (zoomTarget == target) {
            applyTransform(target)
            zoomTarget = null
        }
    }
    Box(
        modifier = modifier
            .onSizeChanged { viewportPixels = it }
            .pointerInput(image.sourceUrl, viewport, fittedImage) {
                detectTapGestures(
                    onTap = { controls.toggleVisibility() },
                    onDoubleTap = { centroid ->
                        val zoomed = (zoomTarget ?: transform).scale > ReaderFullscreenImageTransform.MIN_SCALE
                        zoomTarget = if (zoomed) ReaderFullscreenImageTransform() else transform.doubleTapZoomTo(
                            targetScale = 3f,
                            centroid = centroid,
                            viewport = viewport,
                            fittedImage = fittedImage,
                        )
                    },
                )
            }
            .pointerInput(image.sourceUrl, viewport, fittedImage, panMargin) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    zoomTarget = null
                    applyTransform(transform.transformBy(centroid, pan, zoom, viewport, fittedImage, panMargin))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let { decoded ->
            Image(
                bitmap = decoded.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = transform.scale
                        scaleY = transform.scale
                        translationX = transform.offset.x
                        translationY = transform.offset.y
                    },
            )
        }
    }
}

@Composable
private fun ReaderFullscreenSvgImage(
    image: ReaderFullscreenImage,
    resourceBridge: ReaderWebResourceBridge,
    controls: ReaderImageControls,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            HoshiWebView(context).apply {
                // WebView needs a fixed viewport for percentage heights and 100vh in the SVG wrapper.
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                applyHoshiWebViewSecurityDefaults()
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.setSupportZoom(true)
                setBackgroundColor(AndroidColor.TRANSPARENT)
                val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
                    override fun onSingleTapConfirmed(event: MotionEvent): Boolean {
                        controls.toggleVisibility()
                        return true
                    }
                })
                setOnTouchListener { _, event ->
                    taps.onTouchEvent(event)
                    false // Let WebView handle native zoom and pan.
                }
                webViewClient = object : WebViewClient() {
                    override fun onScaleChanged(view: WebView, oldScale: Float, newScale: Float) {
                        // The SVG wrapper starts at one CSS pixel per dp.
                        controls.setZoomed(newScale > view.resources.displayMetrics.density * 1.01f)
                    }

                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        request.url?.toString()?.let(resourceBridge::resourceForUrl)?.toWebResourceResponse()
                }
                val escapedSource = image.sourceUrl.htmlAttributeEscaped()
                val html = """
                    <!doctype html>
                    <html>
                    <head>
                      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                      <style>
                        html, body { margin: 0; width: 100%; height: 100%; background: transparent; overflow: hidden; }
                        body { display: flex; align-items: center; justify-content: center; }
                        img { max-width: 100vw; max-height: 100vh; width: auto; height: auto; object-fit: contain; }
                      </style>
                    </head>
                    <body><img src="$escapedSource" /></body>
                    </html>
                """.trimIndent()
                loadDataWithBaseURL("https://appassets.androidplatform.net/", html, "text/html", "UTF-8", null)
            }
        },
        onRelease = { it.destroy() },
    )
}

private fun shareReaderImage(context: Context, image: ReaderFullscreenImage, onError: (Throwable) -> Unit) {
    runCatching {
        val file = readerImageShareFile(context, image)
        file.writeBytes(image.resource.data)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND)
            .setType(image.resource.mediaType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newUri(context.contentResolver, file.name, uri)
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.action_share)))
    }.onFailure { error ->
        onError(error)
    }
}

private fun copyReaderImage(context: Context, image: ReaderFullscreenImage, onError: (Throwable) -> Unit) {
    runCatching {
        val file = readerImageShareFile(context, image)
        file.writeBytes(image.resource.data)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newUri(
            context.contentResolver,
            context.getString(R.string.reader_image_clip_label),
            uri,
        )
        clipboard.setPrimaryClip(clip)
        if (shouldShowReaderImageCopyToast()) {
            Toast.makeText(context, R.string.reader_image_copied, Toast.LENGTH_SHORT).show()
        }
    }.onFailure { error ->
        onError(error)
    }
}

private fun saveReaderImage(context: Context, image: ReaderFullscreenImage, onError: (Throwable) -> Unit) {
    val name = "hoshi_reader_${UUID.randomUUID()}.${readerImageExtension(image.sourceUrl, image.resource.mediaType)}"
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, image.resource.mediaType)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Hoshi Reader")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    } else {
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }
    var uri: Uri? = null
    runCatching {
        uri = resolver.insert(collection, values) ?: error("MediaStore insert failed")
        resolver.openOutputStream(requireNotNull(uri))?.use { output ->
            output.write(image.resource.data)
        } ?: error("MediaStore output stream unavailable")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(requireNotNull(uri), values, null, null)
        }
    }.onSuccess {
        Toast.makeText(context, R.string.reader_image_saved, Toast.LENGTH_SHORT).show()
    }.onFailure { error ->
        uri?.let { failedUri -> runCatching { resolver.delete(failedUri, null, null) } }
        onError(error)
    }
}

private fun readerImageShareFile(context: Context, image: ReaderFullscreenImage): File {
    val dir = File(context.cacheDir, "reader-images").also { it.mkdirs() }
    val extension = readerImageExtension(image.sourceUrl, image.resource.mediaType)
    return File(dir, "hoshi_reader_${UUID.randomUUID()}.$extension")
}

internal fun shouldShowReaderImageCopyToast(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt < Build.VERSION_CODES.TIRAMISU

private fun readerImageExtension(sourceUrl: String, mediaType: String): String {
    val pathExtension = runCatching {
        Uri.parse(sourceUrl).lastPathSegment
            ?.substringAfterLast('.', missingDelimiterValue = "")
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()
    return pathExtension ?: when (mediaType.substringBefore(';').lowercase()) {
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "image/svg+xml" -> "svg"
        else -> "bin"
    }
}

private fun String.htmlAttributeEscaped(): String =
    replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
