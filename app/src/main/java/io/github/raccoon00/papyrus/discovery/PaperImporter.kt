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
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return@withContext null
        scanner.forceAdd(target)
    }

    private fun queryName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }
}
