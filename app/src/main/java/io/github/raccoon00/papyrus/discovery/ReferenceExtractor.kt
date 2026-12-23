package io.github.raccoon00.papyrus.discovery

import android.util.Log
import io.github.raccoon00.papyrus.core.db.ReferenceRect
import io.github.raccoon00.papyrus.pdf.MuPdfDocument
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExtractedReference(
    val orderIndex: Int,
    val citationNumber: Int? = null,
    val rawText: String,
    val pageIndex: Int,
    val rects: List<ReferenceRect>,
    val doi: String? = null,
    val arxivId: String? = null,
    val url: String? = null,
    val title: String? = null,
    val year: Int? = null,
)

@Singleton
class ReferenceExtractor @Inject constructor() {
    suspend fun extract(file: File): List<ExtractedReference> = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext emptyList()
        val document = runCatching { MuPdfDocument.open(file.absolutePath) }.getOrNull()
            ?: return@withContext emptyList()
        try {
            val pageCount = document.pageCount
            if (pageCount == 0) return@withContext emptyList()
            val pages = (0 until pageCount).map { index ->
                val (width, height) = document.pageSize(index)
                ReferencePage(
                    index = index,
                    width = width,
                    height = height,
                    lines = document.pageLines(index),
                )
            }
            val result = ReferenceParser.parse(pages)
            Log.d(TAG, "file=${file.name} entries=${result.size}")
            result
        } finally {
            document.close()
        }
    }

    companion object {
        private const val TAG = "PapyrusReferences"
    }
}
