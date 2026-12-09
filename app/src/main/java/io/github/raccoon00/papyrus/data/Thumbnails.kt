package io.github.raccoon00.papyrus.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.raccoon00.papyrus.pdf.MuPdfDocument
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class ThumbnailStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val dir: File get() = File(context.filesDir, "thumbnails").apply { mkdirs() }

    suspend fun create(copyId: Long, pdfPath: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val document = MuPdfDocument.open(pdfPath)
            try {
                val figure = document.firstFigureRegion()
                val rendered = figure?.let {
                    document.renderRegion(it.pageIndex, it.rect, 512)
                } ?: document.renderPage(0, 360)
                val bitmap = scaleToFit(rendered, 512)
                if (bitmap !== rendered) rendered.recycle()
                val target = File(dir, "copy_${copyId}_v$VERSION.jpg")
                target.outputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                bitmap.recycle()
                File(dir, "copy_$copyId.jpg").delete()
                target.absolutePath
            } finally {
                document.close()
            }
        }.onFailure { it.printStackTrace() }.getOrNull()
    }

    suspend fun saveCustomIcon(paperId: Long, bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: return@runCatching null
            val scaled = scaleToFit(bitmap, 512)
            if (scaled !== bitmap) bitmap.recycle()
            val target = File(dir, "paper_$paperId.jpg")
            target.outputStream().use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, 90, out) }
            scaled.recycle()
            target.absolutePath
        }.onFailure { it.printStackTrace() }.getOrNull()
    }

    fun delete(copyId: Long) {
        File(dir, "copy_$copyId.jpg").delete()
    }

    private fun scaleToFit(bitmap: Bitmap, max: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= max) return bitmap
        val ratio = max.toFloat() / largest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
    }

    companion object {
        const val VERSION = 3
    }
}
