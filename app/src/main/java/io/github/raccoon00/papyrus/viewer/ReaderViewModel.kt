package io.github.raccoon00.papyrus.viewer

import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.raccoon00.papyrus.core.db.PaperReferenceEntity
import io.github.raccoon00.papyrus.data.AddResult
import io.github.raccoon00.papyrus.data.LocalReferenceMatch
import io.github.raccoon00.papyrus.data.PaperRepository
import io.github.raccoon00.papyrus.discovery.ReferenceExtractor
import io.github.raccoon00.papyrus.metadata.ReferenceDownloader
import io.github.raccoon00.papyrus.metadata.ReferenceOnlineResult
import io.github.raccoon00.papyrus.metadata.ReferenceSearch
import io.github.raccoon00.papyrus.pdf.PdfChar
import io.github.raccoon00.papyrus.pdf.PdfHighlight
import io.github.raccoon00.papyrus.pdf.PdfNormalizedRect
import io.github.raccoon00.papyrus.pdf.PdfPageLink
import io.github.raccoon00.papyrus.pdf.MuPdfDocument
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CitationGroup(
    val label: String,
    val references: List<PaperReferenceEntity>,
    val rects: List<PdfNormalizedRect>,
)

sealed interface ReaderUiState {
    data object Idle : ReaderUiState
    data object Loading : ReaderUiState
    data class Ready(
        val copyId: Long,
        val paperId: Long,
        val title: String,
        val copyName: String,
        val pageCount: Int,
        val pageAspectRatios: List<Float>,
        val initialPage: Int,
        val initialOffset: Int,
        val initialZoom: Float,
        val initialPanX: Int,
    ) : ReaderUiState
    data class Error(val copyId: Long?, val message: String) : ReaderUiState
}

@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val repository: PaperRepository,
    private val referenceExtractor: ReferenceExtractor,
    private val referenceSearch: ReferenceSearch,
    private val referenceDownloader: ReferenceDownloader,
) : ViewModel() {
    private val _state = MutableStateFlow<ReaderUiState>(ReaderUiState.Idle)
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    private val _references = MutableStateFlow<List<PaperReferenceEntity>>(emptyList())
    val references: StateFlow<List<PaperReferenceEntity>> = _references.asStateFlow()

    private val _annotationRevision = MutableStateFlow(0)
    val annotationRevision: StateFlow<Int> = _annotationRevision.asStateFlow()

    private var document: MuPdfDocument? = null
    private var currentCopyId: Long? = null
    private var openJob: Job? = null
    private val pageLinkCache = mutableMapOf<Int, List<PdfPageLink>>()
    private val citationCache = mutableMapOf<String, List<CitationGroup>>()
    private val pageCharCache = mutableMapOf<Int, List<PdfChar>>()
    private val pageHighlightCache = mutableMapOf<Int, List<PdfHighlight>>()
    private val onlineReferenceCache = mutableMapOf<Long, ReferenceOnlineResult?>()
    private val cache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun open(copyId: Long?) {
        if (copyId == null) {
            closeDocument()
            _state.value = ReaderUiState.Idle
            return
        }
        if (copyId == currentCopyId && document != null && _state.value is ReaderUiState.Ready) return
        openJob?.cancel()
        openJob = viewModelScope.launch {
            closeDocument()
            currentCopyId = copyId
            _state.value = ReaderUiState.Loading
            try {
                val pair = repository.getPaperForCopy(copyId)
                    ?: return@launch fail(copyId, "This document is no longer in the library")
                val (paper, copy) = pair
                val file = File(copy.uri)
                if (!file.isFile) return@launch fail(copyId, "The PDF file cannot be found: ${copy.displayName}")
                val opened = withContext(Dispatchers.IO) { MuPdfDocument.open(copy.uri) }
                document = opened
                val storedRatios = if (copy.pageWidths.size == copy.pageCount &&
                    copy.pageHeights.size == copy.pageCount
                ) {
                    copy.pageWidths.indices.map { index ->
                        val width = copy.pageWidths[index]
                        val height = copy.pageHeights[index]
                        if (width > 0f) height / width else 1.294f
                    }
                } else {
                    emptyList()
                }
                val fallback = if (copy.pageWidths.isNotEmpty() && copy.pageWidths[0] > 0f) {
                    copy.pageHeights[0] / copy.pageWidths[0]
                } else {
                    1.294f
                }
                val ratios = if (storedRatios.size == opened.pageCount) {
                    storedRatios
                } else {
                    List(opened.pageCount) { index -> storedRatios.getOrNull(index) ?: fallback }
                }
                val view = repository.getViewState(copyId)
                _state.value = ReaderUiState.Ready(
                    copyId = copyId,
                    paperId = paper.id,
                    title = paper.title,
                    copyName = copy.displayName,
                    pageCount = opened.pageCount,
                    pageAspectRatios = ratios,
                    initialPage = (view?.pageIndex ?: 0).coerceIn(0, (opened.pageCount - 1).coerceAtLeast(0)),
                    initialOffset = view?.pageOffset ?: 0,
                    initialZoom = (view?.zoom ?: 1f).coerceIn(1f, 6f),
                    initialPanX = view?.panX ?: 0,
                )
                val existing = withContext(Dispatchers.IO) { repository.getReferences(copyId) }
                _references.value = existing
                Log.d("PapyrusReferences", "copy=$copyId existing refs=${existing.size}")
                if (existing.isEmpty()) {
                    val extracted = withContext(Dispatchers.IO) {
                        runCatching { referenceExtractor.extract(file) }.getOrDefault(emptyList())
                    }
                    Log.d("PapyrusReferences", "copy=$copyId extracted refs=${extracted.size}")
                    if (extracted.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            repository.saveReferences(paper.id, copyId, extracted)
                        }
                        _references.value = withContext(Dispatchers.IO) {
                            repository.getReferences(copyId)
                        }
                    }
                }
            } catch (t: Throwable) {
                closeDocument()
                fail(copyId, t.message ?: "Could not open this PDF")
            }
        }
    }

    suspend fun pageLinks(index: Int): List<PdfPageLink> {
        pageLinkCache[index]?.let { return it }
        val doc = document ?: return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching { doc.pageLinks(index) }.getOrDefault(emptyList())
        }.also {
            pageLinkCache[index] = it
            Log.d("PapyrusLinks", "page=$index links=${it.size} uris=${it.map { link -> link.uri }}")
        }
    }

    suspend fun citationGroups(
        pageIndex: Int,
        references: List<PaperReferenceEntity>,
    ): List<CitationGroup> {
        if (references.isEmpty()) return emptyList()
        val key = "$pageIndex:${references.hashCode()}"
        citationCache[key]?.let { return it }
        val doc = document ?: return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching {
                val text = doc.pageText(pageIndex)
                val charMatcher = runCatching {
                    CitationTextMatcher(doc.pageChars(pageIndex))
                }.getOrNull()
                val groups = ArrayList<CitationGroup>()

                CitationMatcher.findNumericCitations(text, references).forEach { match ->
                    val rects = citationRects(doc, pageIndex, match.marker, charMatcher)
                    if (rects.isNotEmpty()) {
                        groups += CitationGroup(
                            label = match.label,
                            references = match.references,
                            rects = rects,
                        )
                    }
                }

                CitationMatcher.findAuthorYearCitations(text, references).forEach { match ->
                    val rects = citationRects(doc, pageIndex, match.marker, charMatcher)
                    if (rects.isNotEmpty()) {
                        groups += CitationGroup(
                            label = match.label,
                            references = match.references,
                            rects = rects,
                        )
                    }
                }
                groups.distinctBy { group ->
                    group.label to group.rects.firstOrNull()
                }
            }.getOrDefault(emptyList())
        }.also {
            citationCache[key] = it
            Log.d(
                "PapyrusCitations",
                "page=$pageIndex refs=${references.size} groups=${it.size} " +
                    "details=${it.map { group -> group.label }}",
            )
        }
    }

    private fun citationRects(
        doc: MuPdfDocument,
        pageIndex: Int,
        marker: String,
        charMatcher: CitationTextMatcher?,
    ): List<PdfNormalizedRect> {
        val candidates = LinkedHashSet<String>()
        candidates += marker.replace(Regex("""\s+"""), " ")
        candidates += marker.replace(Regex("""\s+"""), "")
        marker.lineSequence()
            .map { it.trim() }
            .filter { it.length > 1 }
            .forEach { candidates += it }
        val fromSearch = candidates
            .flatMap { candidate -> doc.searchPage(pageIndex, candidate) }
            .distinct()
        if (fromSearch.isNotEmpty()) return fromSearch
        return charMatcher?.rects(marker).orEmpty()
    }

    suspend fun pageChars(index: Int): List<PdfChar> {
        pageCharCache[index]?.let { return it }
        val doc = document ?: return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching { doc.pageChars(index) }.getOrDefault(emptyList())
        }.also {
            pageCharCache[index] = it
            Log.d("PapyrusSelection", "page=$index chars=${it.size}")
        }
    }

    suspend fun pageHighlights(index: Int): List<PdfHighlight> {
        pageHighlightCache[index]?.let { return it }
        val doc = document ?: return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching { doc.pageHighlights(index) }.getOrDefault(emptyList())
        }.also {
            pageHighlightCache[index] = it
            Log.d("PapyrusHighlights", "page=$index highlights=${it.size}")
        }
    }

    suspend fun saveHighlight(
        pageIndex: Int,
        rects: List<PdfNormalizedRect>,
        text: String,
    ): Boolean {
        val doc = document ?: return false
        val saved = withContext(Dispatchers.IO) {
            runCatching { doc.addHighlight(pageIndex, rects, text) }.getOrDefault(false)
        }
        if (saved) {
            cache.evictAll()
            pageHighlightCache.clear()
            _annotationRevision.value++
            Log.d(
                "PapyrusHighlights",
                "page=$pageIndex saved quads=${rects.size} chars=${text.length}",
            )
        }
        return saved
    }

    suspend fun removeHighlight(pageIndex: Int, annotationIndex: Int): Boolean {
        val doc = document ?: return false
        val removed = withContext(Dispatchers.IO) {
            runCatching { doc.removeHighlight(pageIndex, annotationIndex) }
                .getOrDefault(false)
        }
        if (removed) {
            cache.evictAll()
            pageHighlightCache.clear()
            _annotationRevision.value++
            Log.d(
                "PapyrusHighlights",
                "page=$pageIndex removed annotation=$annotationIndex",
            )
        }
        return removed
    }

    suspend fun findLocalMatch(
        reference: PaperReferenceEntity,
        excludePaperId: Long?,
    ): LocalReferenceMatch? =
        withContext(Dispatchers.IO) { repository.findLocalMatch(reference, excludePaperId) }

    suspend fun findOnlineMatch(reference: PaperReferenceEntity): ReferenceOnlineResult? {
        if (onlineReferenceCache.containsKey(reference.id)) {
            return onlineReferenceCache[reference.id]
        }
        val result = runCatching {
            referenceSearch.find(reference)
        }.getOrNull()
        onlineReferenceCache[reference.id] = result
        Log.d(
            "PapyrusReferenceSearch",
            "ref=${reference.id} online=${result?.source} pdf=${result?.pdfUrl}",
        )
        return result
    }

    suspend fun downloadReference(
        reference: PaperReferenceEntity,
        online: ReferenceOnlineResult,
    ): AddResult? = withContext(Dispatchers.IO) {
        runCatching {
            referenceDownloader.download(reference, online)
        }.getOrNull()
    }

    suspend fun renderPage(index: Int, targetWidth: Int): Bitmap? {
        val doc = document ?: return null
        val widthBucket = (targetWidth / 64).coerceAtLeast(1)
        val key = "$index:$widthBucket"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                doc.renderPage(index, widthBucket * 64)
            }.onSuccess { cache.put(key, it) }.getOrNull()
        }
    }

    suspend fun saveView(copyId: Long, page: Int, offset: Int, zoom: Float, panX: Int) {
        repository.saveViewState(copyId, page, offset, zoom, panX)
    }

    fun saveViewNow(copyId: Long, page: Int, offset: Int, zoom: Float, panX: Int) {
        viewModelScope.launch {
            repository.saveViewState(copyId, page.coerceAtLeast(0), offset.coerceAtLeast(0), zoom, panX)
        }
    }

    fun retry(copyId: Long) {
        currentCopyId = null
        open(copyId)
    }

    fun closeDocument() {
        document?.close()
        document = null
        currentCopyId = null
        cache.evictAll()
        pageLinkCache.clear()
        citationCache.clear()
        pageCharCache.clear()
        pageHighlightCache.clear()
        onlineReferenceCache.clear()
        _references.value = emptyList()
    }

    override fun onCleared() {
        closeDocument()
        super.onCleared()
    }

    private fun fail(copyId: Long, message: String) {
        document = null
        _state.value = ReaderUiState.Error(copyId, message)
    }
}
