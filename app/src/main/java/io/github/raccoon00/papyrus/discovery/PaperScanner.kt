package io.github.raccoon00.papyrus.discovery

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.raccoon00.papyrus.core.AllFilesAccess
import io.github.raccoon00.papyrus.core.db.Decision
import io.github.raccoon00.papyrus.core.db.ScannedFileDao
import io.github.raccoon00.papyrus.core.db.ScannedFileEntity
import io.github.raccoon00.papyrus.core.settings.SettingsRepository
import io.github.raccoon00.papyrus.data.AddResult
import io.github.raccoon00.papyrus.data.DiscoveryLogger
import io.github.raccoon00.papyrus.data.PaperRepository
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class DiscoveryProgress(
    val phase: String,
    val scanned: Int,
    val total: Int,
    val currentFile: String?,
    val added: Int = 0,
)

data class ScanSummary(
    val scanned: Int,
    val papers: Int,
    val copies: Int = 0,
    val rejected: Int,
    val errors: Int,
    val skipped: Int,
    val cancelled: Boolean = false,
    val noPermission: Boolean = false,
)

@Singleton
class PaperScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val access: AllFilesAccess,
    private val analyzer: PdfAnalyzer,
    private val classifier: PaperClassifier,
    private val repository: PaperRepository,
    private val referenceExtractor: ReferenceExtractor,
    private val scannedFileDao: ScannedFileDao,
    private val logger: DiscoveryLogger,
) {
    private val mutex = Mutex()
    private val _progress = MutableStateFlow<DiscoveryProgress?>(null)
    val progress: StateFlow<DiscoveryProgress?> = _progress.asStateFlow()

    suspend fun scan(force: Boolean = false): ScanSummary = mutex.withLock {
        if (!access.hasAccess()) {
            logger.log("scan_blocked", message = "All files access not granted")
            return@withLock ScanSummary(0, 0, 0, 0, 0, 0, noPermission = true)
        }
        val config = settings.current()
        val roots = distinctRoots(config.scanTargets.map(::File).filter { it.isDirectory })
        val candidates = withContext(Dispatchers.IO) { collectPdfs(roots, config.hiddenUris) }
        var scanned = 0
        var papers = 0
        var copies = 0
        var rejected = 0
        var errors = 0
        var skipped = 0
        _progress.value = DiscoveryProgress("Scanning", 0, candidates.size, null)
        logger.log("scan_start", message = "roots=${roots.joinToString("|") { it.absolutePath }} candidates=${candidates.size}")
        try {
            for (file in candidates) {
                _progress.value = DiscoveryProgress("Scanning", scanned, candidates.size, file.name, papers)
                val existing = scannedFileDao.get(file.absolutePath)
                if (!force && existing != null &&
                    existing.sizeBytes == file.length() &&
                    existing.lastModified == file.lastModified()
                ) {
                    skipped++
                    scanned++
                    continue
                }
                try {
                    val analysis = analyzer.analyze(file)
                    val classification = classifier.classify(analysis, file.name)
                    var result: AddResult? = null
                    if (classification.decision == Decision.PAPER) {
                        result = repository.addAnalysis(file, analysis, classification, forced = false)
                        when {
                            result.newPaper -> papers++
                            result.duplicate -> copies++
                        }
                        runCatching {
                            val references = referenceExtractor.extract(file)
                            repository.saveReferences(result.paperId, result.copyId, references)
                            logger.log(
                                event = "references",
                                file = file,
                                message = "count=${references.size}",
                                paperId = result.paperId,
                                copyId = result.copyId,
                            )
                        }.onFailure { error ->
                            logger.log(
                                event = DiscoveryLogger.EVENT_ERROR,
                                file = file,
                                message = "reference extraction: ${error.message ?: error.javaClass.simpleName}",
                            )
                        }
                    } else {
                        rejected++
                        logger.logResult(
                            event = DiscoveryLogger.EVENT_SCAN,
                            file = file,
                            decision = classification.decision,
                            score = classification.score,
                            reasons = classification.reasons,
                        )
                    }
                    scannedFileDao.upsert(
                        ScannedFileEntity(
                            uri = file.absolutePath,
                            displayName = file.name,
                            sizeBytes = file.length(),
                            lastModified = file.lastModified(),
                            pageCount = analysis.pageCount,
                            score = classification.score,
                            decision = classification.decision,
                            reasons = classification.reasons,
                            detectedTitle = analysis.title,
                            detectedAuthors = analysis.authors,
                            arxivId = analysis.arxivId,
                            doi = analysis.doi,
                            paperId = result?.paperId,
                            copyId = result?.copyId,
                            scannedAt = System.currentTimeMillis(),
                        ),
                    )
                } catch (t: Throwable) {
                    errors++
                    Log.e(DiscoveryLogger.TAG, "Failed to analyze ${file.name}", t)
                    scannedFileDao.upsert(
                        ScannedFileEntity(
                            uri = file.absolutePath,
                            displayName = file.name,
                            sizeBytes = file.length(),
                            lastModified = file.lastModified(),
                            decision = Decision.ERROR,
                            reasons = listOf(t.message ?: t.javaClass.simpleName),
                            scannedAt = System.currentTimeMillis(),
                            error = t.message ?: t.javaClass.simpleName,
                        ),
                    )
                    logger.log(
                        event = DiscoveryLogger.EVENT_ERROR,
                        file = file,
                        decision = Decision.ERROR,
                        message = t.message ?: t.javaClass.simpleName,
                    )
                }
                scanned++
            }
        } finally {
            _progress.value = null
            settings.setLastScanAt(System.currentTimeMillis())
        }
        logger.log(
            "scan_finish",
            message = "scanned=$scanned new_papers=$papers duplicate_copies=$copies " +
                "rejected=$rejected errors=$errors skipped=$skipped",
        )
        ScanSummary(scanned, papers, copies, rejected, errors, skipped)
    }

    suspend fun forceAdd(
        file: File,
        requireStorageAccess: Boolean = true,
    ): AddResult? = mutex.withLock {
        if (requireStorageAccess && !access.hasAccess()) return@withLock null
        settings.unhideUri(file.absolutePath)
        return@withLock try {
            _progress.value = DiscoveryProgress("Adding document", 0, 1, file.name)
            val analysis = analyzer.analyze(file)
            val classification = classifier.classify(analysis, file.name)
            val forcedClassification = classification.copy(
                decision = Decision.FORCED,
                reasons = classification.reasons + "+forced_by_user",
            )
            val result = repository.addAnalysis(file, analysis, classification, forced = true)
            scannedFileDao.upsert(
                ScannedFileEntity(
                    uri = file.absolutePath,
                    displayName = file.name,
                    sizeBytes = file.length(),
                    lastModified = file.lastModified(),
                    pageCount = analysis.pageCount,
                    score = classification.score,
                    decision = Decision.FORCED,
                    reasons = forcedClassification.reasons,
                    detectedTitle = analysis.title,
                    detectedAuthors = analysis.authors,
                    arxivId = analysis.arxivId,
                    doi = analysis.doi,
                    paperId = result.paperId,
                    copyId = result.copyId,
                    scannedAt = System.currentTimeMillis(),
                    forced = true,
                ),
            )
            logger.log(
                event = DiscoveryLogger.EVENT_FORCED,
                file = file,
                decision = Decision.FORCED,
                score = classification.score,
                reasons = forcedClassification.reasons,
                message = "User forced this document into the library",
                paperId = result.paperId,
                copyId = result.copyId,
            )
            result
        } catch (t: Throwable) {
            logger.log(
                event = DiscoveryLogger.EVENT_ERROR,
                file = file,
                decision = Decision.ERROR,
                message = t.message ?: t.javaClass.simpleName,
            )
            null
        } finally {
            _progress.value = null
        }
    }

    private fun distinctRoots(targets: List<File>): List<File> {
        val canonical = targets.mapNotNull { runCatching { it.canonicalFile }.getOrNull() }
            .distinct()
            .sortedBy { it.absolutePath.length }
        val result = ArrayList<File>()
        for (candidate in canonical) {
            if (result.none { candidate.startsWith(it) }) result += candidate
        }
        return result
    }

    private fun collectPdfs(roots: List<File>, hiddenUris: Set<String>): List<File> {
        val result = LinkedHashSet<File>()
        for (root in roots) {
            if (!root.canRead()) continue
            root.walkTopDown()
                .onEnter { dir ->
                    val name = dir.name
                    dir.canRead() &&
                        !name.startsWith(".") &&
                        name != "Android" &&
                        name != "node_modules" &&
                        name != "System Volume Information"
                }
                .filter { file ->
                    file.isFile && file.canRead() &&
                        file.extension.equals("pdf", ignoreCase = true) &&
                        file.absolutePath !in hiddenUris
                }
                .forEach { result += it }
        }
        return result.sortedBy { it.absolutePath }
    }
}
