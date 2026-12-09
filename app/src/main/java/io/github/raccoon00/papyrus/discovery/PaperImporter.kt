package io.github.raccoon00.papyrus.discovery

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.raccoon00.papyrus.data.AddResult
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class PaperImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val scanner: PaperScanner,
) {
    suspend fun import(uri: Uri): AddResult? = withContext(Dispatchers.IO) {
        val displayName = queryName(uri) ?: "imported-${System.currentTimeMillis()}.pdf"
        val safeName = displayName.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").take(120)
        val dir = File(context.filesDir, "imports").apply { mkdirs() }
        val target = File(dir, "${System.currentTimeMillis()}-$safeName")
        openInput(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return@withContext null
        scanner.forceAdd(target, requireStorageAccess = false)
    }

    suspend fun importFile(source: File, displayName: String): AddResult? =
        withContext(Dispatchers.IO) {
            val safeName = displayName.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").take(120)
            val dir = File(context.filesDir, "imports").apply { mkdirs() }
            val target = File(dir, "${System.currentTimeMillis()}-$safeName")
            runCatching { source.copyTo(target, overwrite = true) }
                .onFailure { return@withContext null }
            source.delete()
            scanner.forceAdd(target, requireStorageAccess = false)
        }

    private fun openInput(uri: Uri): java.io.InputStream? {
        return if (uri.scheme.equals("file", ignoreCase = true)) {
            uri.path?.let { path -> runCatching { File(path).inputStream() }.getOrNull() }
        } else {
            context.contentResolver.openInputStream(uri)
        }
    }

    private fun queryName(uri: Uri): String? {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            return uri.path?.let { File(it).name }
        }
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }
}
