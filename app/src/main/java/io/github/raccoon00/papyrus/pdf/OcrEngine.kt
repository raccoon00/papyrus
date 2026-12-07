package io.github.raccoon00.papyrus.pdf

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.googlecode.tesseract.android.TessBaseAPI
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class OcrEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val mutex = Mutex()
    private var api: TessBaseAPI? = null

    suspend fun recognize(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        mutex.withLock {
            val tess = ensureInitialized() ?: return@withLock ""
            try {
                tess.setImage(bitmap)
                tess.utF8Text ?: ""
            } catch (t: Throwable) {
                Log.w(TAG, "OCR failed", t)
                ""
            } finally {
                tess.clear()
            }
        }
    }

    fun close() {
        api?.recycle()
        api = null
    }

    private fun ensureInitialized(): TessBaseAPI? {
        api?.let { return it }
        return try {
            val base = File(context.filesDir, "tesseract")
            val trained = File(base, "tessdata/eng.traineddata")
            if (!trained.exists()) {
                trained.parentFile?.mkdirs()
                context.assets.open("tessdata/eng.traineddata").use { input ->
                    trained.outputStream().use { output -> input.copyTo(output) }
                }
            }
            val tess = TessBaseAPI()
            if (!tess.init(base.absolutePath, "eng")) {
                tess.recycle()
                Log.e(TAG, "Could not initialize Tesseract")
                null
            } else {
                tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                api = tess
                tess
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Could not prepare Tesseract", t)
            null
        }
    }

    companion object {
        private const val TAG = "PapyrusOCR"
    }
}
