package moe.antimony.hoshi.features.bookshelf

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Scale
import coil3.size.Size
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RearCoverCacheTest {
    @Test fun revisitingACappedPortraitReusesItsBitmapWithoutDowngradingTheFrontCover() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "rear-cover-test").toFile()
        val store = BookCoverThumbnailStore(root.resolve("thumbs"), BookCoverThumbnailEncoder { from, to, _ ->
            from.copyTo(to)
            true
        }, Dispatchers.IO, 1_000_000)
        val loader = ImageLoader.Builder(context).components {
            add(BookCoverKeyer)
            add(BookCoverFetcher.Factory(store))
            add(BookCoverRecoveryDecoderFactory(store))
        }.build()
        try {
            val file = root.resolve("portrait.png")
            val bitmap = Bitmap.createBitmap(500, 720, Bitmap.Config.ARGB_8888)
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
            val source = file.toBookCoverSource()
            val request = limitedCoverRequest(context, source, Size(256, 256)).newBuilder()
                .size(480, 677).build()
            val rear = loader.execute(request) as SuccessResult
            assertTrue(rear.image.width < rear.image.height && rear.image.height <= 256)
            assertEquals(DataSource.MEMORY_CACHE, (loader.execute(request) as SuccessResult).dataSource)
            val front = loader.execute(ImageRequest.Builder(context).data(source).size(480, 677).scale(Scale.FILL).build()) as SuccessResult
            assertNotEquals(rear.memoryCacheKey, front.memoryCacheKey)
            assertTrue(front.image.height > rear.image.height)
        } finally {
            loader.shutdown()
            root.deleteRecursively()
        }
        Unit
    }
}
