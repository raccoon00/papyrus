package io.github.raccoon00.papyrus.metadata

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.raccoon00.papyrus.core.db.PaperReferenceEntity
import io.github.raccoon00.papyrus.data.AddResult
import io.github.raccoon00.papyrus.discovery.PaperImporter
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
class ReferenceDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val importer: PaperImporter,
) {
    suspend fun download(
        reference: PaperReferenceEntity,
        online: ReferenceOnlineResult,
    ): AddResult? = withContext(Dispatchers.IO) {
        val url = online.pdfUrl ?: return@withContext null
        if (!url.startsWith("https://", ignoreCase = true)) return@withContext null
        val temp = File(
            context.cacheDir,
            "reference-${System.currentTimeMillis()}.pdf",
        )
        try {
            val downloadClient = client.newBuilder()
                .callTimeout(120, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body ?: return@withContext null
                if (body.contentLength() > MAX_BYTES) return@withContext null
                body.byteStream().use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_BYTES) return@withContext null
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
            val header = temp.inputStream().use { input ->
                ByteArray(5).also { bytes -> input.read(bytes) }
            }
            if (!header.contentEquals("%PDF-".toByteArray())) {
                return@withContext null
            }
            val name = sanitizeName(
                reference.title ?: online.title ?: "reference",
            ) + ".pdf"
            importer.importFile(temp, name)
        } finally {
            temp.delete()
        }
    }

    private fun sanitizeName(value: String): String =
        value.replace(Regex("""[^\p{L}\p{N}._ -]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(100)
            .ifBlank { "reference" }

    companion object {
        private const val MAX_BYTES = 90L * 1024 * 1024
        private const val USER_AGENT =
            "Papyrus/0.1 (Android; mailto:raccoon00@users.noreply.github.com)"
    }
}
