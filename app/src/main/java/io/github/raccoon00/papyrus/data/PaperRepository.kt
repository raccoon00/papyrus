package io.github.raccoon00.papyrus.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.raccoon00.papyrus.core.db.CopyViewStateEntity
import io.github.raccoon00.papyrus.core.db.Decision
import io.github.raccoon00.papyrus.core.db.MetadataStatus
import io.github.raccoon00.papyrus.core.db.OpenTabEntity
import io.github.raccoon00.papyrus.core.db.PapyrusDatabase
import io.github.raccoon00.papyrus.core.db.PaperCopyEntity
import io.github.raccoon00.papyrus.core.db.PaperEntity
import io.github.raccoon00.papyrus.core.db.PaperReferenceEntity
import io.github.raccoon00.papyrus.core.db.ReferenceDao
import io.github.raccoon00.papyrus.core.db.ReferenceRects
import io.github.raccoon00.papyrus.core.db.TabRow
import io.github.raccoon00.papyrus.core.settings.SettingsRepository
import io.github.raccoon00.papyrus.core.util.buildSearchText
import io.github.raccoon00.papyrus.core.util.normalizedTitleKey
import io.github.raccoon00.papyrus.discovery.Classification
import io.github.raccoon00.papyrus.discovery.ExtractedReference
import io.github.raccoon00.papyrus.metadata.MetadataScheduler
import io.github.raccoon00.papyrus.core.util.normalizeForSearch
import io.github.raccoon00.papyrus.pdf.PdfAnalysis
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class LibraryPaper(
    val paper: PaperEntity,
    val copies: List<PaperCopyEntity>,
    val preferredCopy: PaperCopyEntity?,
    val copyCount: Int,
) {
    val iconPath: String?
        get() = paper.iconPath ?: preferredCopy?.thumbnailPath ?: copies.firstOrNull()?.thumbnailPath
}

data class AddResult(
    val paperId: Long,
    val copyId: Long,
    val newPaper: Boolean,
    val duplicate: Boolean,
)

data class LocalReferenceMatch(
    val paperId: Long,
    val copyId: Long,
    val title: String,
    val exactIdentifier: Boolean,
)

@Singleton
class PaperRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: PapyrusDatabase,
    private val settings: SettingsRepository,
    private val thumbnails: ThumbnailStore,
    private val metadataScheduler: MetadataScheduler,
    private val logger: DiscoveryLogger,
) {
    private val paperDao = database.paperDao()
    private val copyDao = database.paperCopyDao()
    private val tabDao = database.tabDao()
    private val viewStateDao = database.viewStateDao()
    private val referenceDao: ReferenceDao = database.referenceDao()

    val library: Flow<List<LibraryPaper>> = paperDao.observePapers().map { rows ->
        rows.map { row ->
            val available = row.copies.filter { it.available }
            val preferred = row.copies.firstOrNull { it.id == row.paper.preferredCopyId }
                ?: available.singleOrNull()
            LibraryPaper(
                paper = row.paper,
                copies = row.copies,
                preferredCopy = preferred,
                copyCount = available.size,
            )
        }
    }

    val tabs: Flow<List<TabRow>> = tabDao.observeTabs()

    fun pendingEnrichmentCount(): Flow<Int> = paperDao.observePendingEnrichmentCount()

    suspend fun getPaper(paperId: Long): PaperEntity? = paperDao.getPaperEntity(paperId)

    suspend fun getPaperWithCopies(paperId: Long): Pair<PaperEntity, List<PaperCopyEntity>>? {
        val row = paperDao.getPaper(paperId) ?: return null
        return row.paper to row.copies
    }

    suspend fun getCopy(copyId: Long): PaperCopyEntity? = copyDao.getById(copyId)

    suspend fun getPaperForCopy(copyId: Long): Pair<PaperEntity, PaperCopyEntity>? {
        val copy = copyDao.getById(copyId) ?: return null
        val paper = paperDao.getPaperEntity(copy.paperId) ?: return null
        return paper to copy
    }

    suspend fun addAnalysis(
        file: File,
        analysis: PdfAnalysis,
        classification: Classification,
        forced: Boolean,
    ): AddResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        var result: AddResult? = null
        var shouldSchedule = false
        database.withTransaction {
            val existingCopy = copyDao.getByUri(file.absolutePath)
            if (existingCopy != null) {
                val paper = paperDao.getPaperEntity(existingCopy.paperId)
                if (paper != null) {
                    val merged = mergePaper(paper, analysis, forced, now)
                    paperDao.update(merged)
                    copyDao.update(
                        existingCopy.copy(
                            sizeBytes = analysis.fileSize,
                            lastModified = analysis.lastModified,
                            pageCount = analysis.pageCount,
                            fingerprint = analysis.fingerprint,
                            metadataTitle = analysis.metadataTitle,
                            metadataAuthors = analysis.metadataAuthors,
                            metadataKeywords = analysis.metadataKeywords,
                            metadataSubject = analysis.metadataSubject,
                            metadataCreator = analysis.metadataCreator,
                            metadataProducer = analysis.metadataProducer,
                            pageWidths = analysis.pageWidths,
                            pageHeights = analysis.pageHeights,
                            lastSeenAt = now,
                            available = true,
                        ),
                    )
                    result = AddResult(paper.id, existingCopy.id, newPaper = false, duplicate = false)
                    shouldSchedule = paper.metadataStatus == MetadataStatus.LOCAL ||
                        paper.metadataStatus == MetadataStatus.FAILED
                }
            }

            if (result == null) {
                val duplicate = copyDao.findByFingerprint(analysis.fingerprint, analysis.pageCount)
                val existingPaper = duplicate?.let { paperDao.getPaperEntity(it.paperId) }
                if (duplicate != null && existingPaper != null) {
                    val copyId = insertCopy(duplicate.paperId, file, analysis, now)
                    val merged = mergePaper(existingPaper, analysis, forced, now)
                    paperDao.update(merged)
                    if (!existingPaper.preferredExplicit) {
                        paperDao.clearPreferredCopy(existingPaper.id, now)
                    }
                    refreshThumbnail(copyId, file)
                    result = AddResult(existingPaper.id, copyId, newPaper = false, duplicate = true)
                    shouldSchedule = existingPaper.metadataStatus == MetadataStatus.LOCAL ||
                        existingPaper.metadataStatus == MetadataStatus.FAILED ||
                        (existingPaper.arxivId == null && analysis.arxivId != null) ||
                        (existingPaper.doi == null && analysis.doi != null)
                } else {
                    val title = analysis.title?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
                    val authors = analysis.authors
                    val keywords = analysis.keywords
                    val searchText = buildSearchText(title, authors, keywords, analysis.doi, analysis.arxivId)
                    val paperId = paperDao.insert(
                        PaperEntity(
                            title = title,
                            normalizedTitle = title.normalizedTitleKey(),
                            authors = authors,
                            keywords = keywords,
                            abstractText = analysis.abstractText,
                            doi = analysis.doi,
                            arxivId = analysis.arxivId,
                            metadataSource = if (analysis.arxivId != null || analysis.doi != null ||
                                analysis.metadataTitle != null
                            ) "local" else null,
                            metadataStatus = MetadataStatus.PENDING,
                            discoveredAt = now,
                            updatedAt = now,
                            searchText = searchText,
                        ),
                    )
                    val copyId = insertCopy(paperId, file, analysis, now)
                    paperDao.setPreferredCopy(paperId, copyId, explicit = false, now = now)
                    refreshThumbnail(copyId, file)
                    result = AddResult(paperId, copyId, newPaper = true, duplicate = false)
                    shouldSchedule = true
                }
            }
        }
        val finalResult = result ?: error("Could not add paper")
        if (shouldSchedule) metadataScheduler.schedule(finalResult.paperId)
        val decision = when {
            forced -> Decision.FORCED
            classification.decision == Decision.PAPER -> Decision.PAPER
            else -> classification.decision
        }
        logger.logResult(
            event = if (forced) "scan_forced" else "scan",
            file = file,
            decision = decision,
            score = classification.score,
            reasons = classification.reasons,
            message = when {
                finalResult.duplicate -> "Added copy to existing paper"
                finalResult.newPaper -> "Added new paper"
                else -> "Updated existing copy"
            },
            paperId = finalResult.paperId,
            copyId = finalResult.copyId,
        )
        finalResult
    }

    private suspend fun insertCopy(paperId: Long, file: File, analysis: PdfAnalysis, now: Long): Long {
        return copyDao.insert(
                PaperCopyEntity(
                    paperId = paperId,
                    uri = file.absolutePath,
                    displayName = file.name,
                    sizeBytes = analysis.fileSize,
                    lastModified = analysis.lastModified,
                    pageCount = analysis.pageCount,
                    fingerprint = analysis.fingerprint,
                    metadataTitle = analysis.metadataTitle,
                    metadataAuthors = analysis.metadataAuthors,
                    metadataKeywords = analysis.metadataKeywords,
                    metadataSubject = analysis.metadataSubject,
                    metadataCreator = analysis.metadataCreator,
                    metadataProducer = analysis.metadataProducer,
                    pageWidths = analysis.pageWidths,
                    pageHeights = analysis.pageHeights,
                    discoveredAt = now,
                    lastSeenAt = now,
                    available = true,
                ),
            )
    }

    private fun mergePaper(
        existing: PaperEntity,
        analysis: PdfAnalysis,
        @Suppress("UNUSED_PARAMETER") forced: Boolean,
        now: Long,
    ): PaperEntity {
        val localTitleIsWeak = existing.title.isBlank() ||
            existing.metadataSource == null ||
            existing.metadataSource == "local"
        val incomingTitle = analysis.title?.takeIf { it.isNotBlank() }
        val title = when {
            incomingTitle == null -> existing.title
            existing.title.isBlank() -> incomingTitle
            localTitleIsWeak && analysis.metadataTitle != null &&
                incomingTitle.length > existing.title.length -> incomingTitle
            else -> existing.title
        }
        val authors = if (existing.authors.isEmpty()) analysis.authors else existing.authors
        val keywords = (existing.keywords + analysis.keywords)
            .distinctBy { it.lowercase() }
            .take(12)
        val doi = existing.doi ?: analysis.doi
        val arxivId = existing.arxivId ?: analysis.arxivId
        val metadataStatus = when (existing.metadataStatus) {
            MetadataStatus.ENRICHED -> MetadataStatus.ENRICHED
            MetadataStatus.ENRICHING -> MetadataStatus.ENRICHING
            else -> MetadataStatus.PENDING
        }
        return existing.copy(
            title = title,
            normalizedTitle = title.normalizedTitleKey(),
            authors = authors,
            keywords = keywords,
            abstractText = existing.abstractText ?: analysis.abstractText,
            doi = doi,
            arxivId = arxivId,
            metadataStatus = metadataStatus,
            updatedAt = now,
            searchText = buildSearchText(title, authors, keywords, doi, arxivId),
        )
    }

    private suspend fun refreshThumbnail(copyId: Long, file: File) {
        val path = thumbnails.create(copyId, file.absolutePath) ?: return
        val copy = copyDao.getById(copyId) ?: return
        if (copy.thumbnailPath != path) copyDao.update(copy.copy(thumbnailPath = path))
    }

    suspend fun refreshAllThumbnails(): Int = withContext(Dispatchers.IO) {
        var updated = 0
        copyDao.getAllAvailable().forEach { copy ->
            val file = File(copy.uri)
            if (!file.isFile) return@forEach
            val path = thumbnails.create(copy.id, file.absolutePath) ?: return@forEach
            if (copy.thumbnailPath != path) {
                copyDao.update(copy.copy(thumbnailPath = path))
            }
            updated++
        }
        updated
    }

    suspend fun openCopy(paperId: Long, copyId: Long): Long {
        val now = System.currentTimeMillis()
        paperDao.touchAccessed(paperId, now)
        if (tabDao.getTab(copyId) == null) {
            tabDao.insert(
                OpenTabEntity(
                    copyId = copyId,
                    paperId = paperId,
                    position = tabDao.maxPosition() + 1,
                    openedAt = now,
                ),
            )
        }
        return copyId
    }

    suspend fun setPreferredCopy(paperId: Long, copyId: Long) {
        paperDao.setPreferredCopy(
            paperId = paperId,
            copyId = copyId,
            explicit = true,
            now = System.currentTimeMillis(),
        )
    }

    suspend fun changeIcon(paperId: Long, uri: Uri): String? = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return@withContext null
        val path = thumbnails.saveCustomIcon(paperId, bytes) ?: return@withContext null
        paperDao.setIconPath(paperId, path, System.currentTimeMillis())
        path
    }

    suspend fun deletePaper(paperId: Long) {
        val copies = paperDao.getPaper(paperId)?.copies.orEmpty()
        copies.forEach { thumbnails.delete(it.id) }
        settings.hideUris(copies.map { it.uri })
        paperDao.delete(paperId)
    }

    suspend fun setMetadataStatus(paperId: Long, status: String, error: String?) {
        paperDao.setMetadataStatus(paperId, status, error, System.currentTimeMillis())
    }

    suspend fun updatePaper(paper: PaperEntity) = paperDao.update(paper)

    suspend fun getViewState(copyId: Long): CopyViewStateEntity? = viewStateDao.get(copyId)

    suspend fun getReferences(copyId: Long): List<PaperReferenceEntity> =
        referenceDao.getForCopy(copyId)

    suspend fun saveReferences(paperId: Long, copyId: Long, references: List<ExtractedReference>) {
        referenceDao.replaceForCopy(
            copyId = copyId,
            references = references.map { reference ->
                PaperReferenceEntity(
                    paperId = paperId,
                    copyId = copyId,
                    orderIndex = reference.orderIndex,
                    citationNumber = reference.citationNumber,
                    rawText = reference.rawText,
                    pageIndex = reference.pageIndex,
                    rectsJson = ReferenceRects.encode(reference.rects),
                    doi = reference.doi,
                    arxivId = reference.arxivId,
                    url = reference.url,
                    title = reference.title,
                    year = reference.year,
                )
            },
        )
    }

    suspend fun findLocalMatch(
        reference: PaperReferenceEntity,
        excludePaperId: Long? = null,
    ): LocalReferenceMatch? {
        val papers = paperDao.getAllPapers().filter { it.id != excludePaperId }
        val exact = reference.doi?.let { doi ->
            papers.firstOrNull { it.doi?.equals(doi, ignoreCase = true) == true }
        } ?: reference.arxivId?.let { arxiv ->
            papers.firstOrNull { it.arxivId?.equals(arxiv, ignoreCase = true) == true }
        }
        if (exact != null) {
            val copy = copyFor(exact)
            if (copy != null) {
                return LocalReferenceMatch(exact.id, copy.id, exact.title, exactIdentifier = true)
            }
        }

        val raw = reference.rawText.normalizeForSearch()
        val probable = papers.mapNotNull { paper ->
            val words = paper.title.normalizeForSearch()
                .split(' ')
                .filter { it.length > 3 }
                .distinct()
            if (words.size < 4) return@mapNotNull null
            val hits = words.count { word -> raw.contains(word) }
            val score = hits.toDouble() / words.size
            if (score >= 0.8) paper to score else null
        }.maxByOrNull { it.second }?.first
        val copy = probable?.let { copyFor(it) }
        return if (probable != null && copy != null) {
            LocalReferenceMatch(probable.id, copy.id, probable.title, exactIdentifier = false)
        } else {
            null
        }
    }

    private suspend fun copyFor(paper: PaperEntity): PaperCopyEntity? {
        val copies = copyDao.getForPaper(paper.id).filter { it.available }
        return copies.firstOrNull { it.id == paper.preferredCopyId } ?: copies.firstOrNull()
    }

    suspend fun saveViewState(copyId: Long, page: Int, offset: Int, zoom: Float, panX: Int) {
        viewStateDao.upsert(
            CopyViewStateEntity(
                copyId = copyId,
                pageIndex = page.coerceAtLeast(0),
                pageOffset = offset.coerceAtLeast(0),
                zoom = zoom,
                panX = panX,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun closeTab(copyId: Long) {
        tabDao.delete(copyId)
    }

    suspend fun setTabPinned(copyId: Long, pinned: Boolean) {
        tabDao.setPinned(copyId, pinned)
    }

    suspend fun closeUnpinnedTabs() {
        tabDao.deleteUnpinned()
    }

    suspend fun deleteCopyFromPaper(paperId: Long, copyId: Long) {
        val copies = copyDao.getForPaper(paperId)
        val paper = paperDao.getPaperEntity(paperId) ?: return
        copyDao.delete(copyId)
        thumbnails.delete(copyId)
        copies.firstOrNull { it.id == copyId }?.uri?.let { settings.hideUris(listOf(it)) }
        if (paper.preferredCopyId == copyId) {
            val replacement = copies.firstOrNull { it.id != copyId }
            if (replacement == null) {
                paperDao.delete(paperId)
            } else {
                paperDao.setPreferredCopy(
                    paperId = paperId,
                    copyId = replacement.id,
                    explicit = false,
                    now = System.currentTimeMillis(),
                )
            }
        }
    }
}
