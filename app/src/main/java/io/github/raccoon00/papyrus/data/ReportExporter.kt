package io.github.raccoon00.papyrus.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.raccoon00.papyrus.core.db.DiscoveryLogDao
import io.github.raccoon00.papyrus.core.db.PaperCopyDao
import io.github.raccoon00.papyrus.core.db.PaperDao
import io.github.raccoon00.papyrus.core.db.ScannedFileDao
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

@Singleton
class ReportExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val paperDao: PaperDao,
    private val copyDao: PaperCopyDao,
    private val scannedFileDao: ScannedFileDao,
    private val logDao: DiscoveryLogDao,
    private val json: Json,
) {
    suspend fun export(): File = withContext(Dispatchers.IO) {
        val papers = paperDao.getAllPapers()
        val scanned = scannedFileDao.getAll()
        val logs = logDao.getAll()
        val root = buildJsonObject {
            put("app", "Papyrus")
            put("exportedAt", System.currentTimeMillis())
            put("papers", buildJsonArray {
                papers.forEach { paper ->
                    add(buildJsonObject {
                        put("id", paper.id)
                        put("title", paper.title)
                        put("authors", buildJsonArray { paper.authors.forEach { add(it) } })
                        put("keywords", buildJsonArray { paper.keywords.forEach { add(it) } })
                        put("doi", paper.doi)
                        put("arxivId", paper.arxivId)
                        put("metadataSource", paper.metadataSource)
                        put("metadataStatus", paper.metadataStatus)
                        put("discoveredAt", paper.discoveredAt)
                        put("preferredCopyId", paper.preferredCopyId)
                        put("copies", buildJsonArray {
                            copyDao.getForPaper(paper.id).forEach { copy ->
                                add(buildJsonObject {
                                    put("id", copy.id)
                                    put("uri", copy.uri)
                                    put("displayName", copy.displayName)
                                    put("sizeBytes", copy.sizeBytes)
                                    put("pageCount", copy.pageCount)
                                    put("fingerprint", copy.fingerprint)
                                    put("metadataTitle", copy.metadataTitle)
                                    put("metadataAuthors", buildJsonArray { copy.metadataAuthors.forEach { add(it) } })
                                    put("metadataKeywords", buildJsonArray { copy.metadataKeywords.forEach { add(it) } })
                                })
                            }
                        })
                    })
                }
            })
            put("scannedFiles", buildJsonArray {
                scanned.forEach { file ->
                    add(buildJsonObject {
                        put("uri", file.uri)
                        put("name", file.displayName)
                        put("sizeBytes", file.sizeBytes)
                        put("pageCount", file.pageCount)
                        put("score", file.score)
                        put("decision", file.decision)
                        put("reasons", buildJsonArray { file.reasons.forEach { add(it) } })
                        put("detectedTitle", file.detectedTitle)
                        put("detectedAuthors", buildJsonArray { file.detectedAuthors.forEach { add(it) } })
                        put("arxivId", file.arxivId)
                        put("doi", file.doi)
                        put("paperId", file.paperId)
                        put("copyId", file.copyId)
                        put("forced", file.forced)
                        put("error", file.error)
                    })
                }
            })
            put("logs", buildJsonArray {
                logs.forEach { entry ->
                    add(buildJsonObject {
                        put("timestamp", entry.timestamp)
                        put("event", entry.event)
                        put("file", entry.displayName)
                        put("uri", entry.uri)
                        put("decision", entry.decision)
                        put("score", entry.score)
                        put("reasons", buildJsonArray { entry.reasons.forEach { add(it) } })
                        put("message", entry.message)
                        put("paperId", entry.paperId)
                        put("copyId", entry.copyId)
                    })
                }
            })
        }
        val dir = File(context.filesDir, "reports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(dir, "discovery-report-$stamp.json")
        file.writeText(json.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), root))
        file
    }

    fun shareIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(intent, "Share discovery report")
    }
}
