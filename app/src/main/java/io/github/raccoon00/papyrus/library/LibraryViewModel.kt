package io.github.raccoon00.papyrus.library

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.raccoon00.papyrus.core.AllFilesAccess
import io.github.raccoon00.papyrus.core.db.ScannedFileEntity
import io.github.raccoon00.papyrus.core.settings.SettingsRepository
import io.github.raccoon00.papyrus.core.util.normalizeForSearch
import io.github.raccoon00.papyrus.data.AddResult
import io.github.raccoon00.papyrus.data.LibraryPaper
import io.github.raccoon00.papyrus.data.PaperRepository
import io.github.raccoon00.papyrus.data.ThumbnailStore
import io.github.raccoon00.papyrus.discovery.DiscoveryProgress
import io.github.raccoon00.papyrus.discovery.PaperImporter
import io.github.raccoon00.papyrus.discovery.PaperScanner
import io.github.raccoon00.papyrus.metadata.MetadataScheduler
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val papers: List<LibraryPaper> = emptyList(),
    val query: String = "",
    val progress: DiscoveryProgress? = null,
    val pendingEnrichment: Int = 0,
    val hasAllFilesAccess: Boolean = false,
    val isScanning: Boolean = false,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: PaperRepository,
    private val scanner: PaperScanner,
    private val importer: PaperImporter,
    private val access: AllFilesAccess,
    private val metadataScheduler: MetadataScheduler,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val accessState = MutableStateFlow(access.hasAccess())
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()
    private val _imported = MutableSharedFlow<AddResult>(extraBufferCapacity = 4)
    val imported = _imported.asSharedFlow()
    private var scanJob: Job? = null
    private var launchScanStarted = false
    private var thumbnailRefreshStarted = false

    val state: StateFlow<LibraryUiState> = combine(
        repository.library,
        query,
        scanner.progress,
        repository.pendingEnrichmentCount(),
        accessState,
    ) { papers, queryText, progress, pending, hasAccess ->
        val terms = queryText.normalizeForSearch().split(' ').filter { it.isNotBlank() }
        val filtered = if (terms.isEmpty()) papers else papers.filter { item ->
            terms.all { term -> item.paper.searchText.contains(term) }
        }
        LibraryUiState(
            papers = filtered,
            query = queryText,
            progress = progress,
            pendingEnrichment = pending,
            hasAllFilesAccess = hasAccess,
            isScanning = progress != null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    init {
        refreshPermission()
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun refreshPermission() {
        accessState.value = access.hasAccess()
    }

    fun onAppLaunched() {
        refreshPermission()
        if (accessState.value && !launchScanStarted) {
            launchScanStarted = true
            scan(force = false)
        }
        refreshThumbnailsIfNeeded()
    }

    fun onPermissionMayHaveChanged() {
        refreshPermission()
        if (accessState.value && !launchScanStarted) {
            launchScanStarted = true
            scan(force = false)
        }
        refreshThumbnailsIfNeeded()
    }

    private fun refreshThumbnailsIfNeeded() {
        if (thumbnailRefreshStarted) return
        if (!accessState.value) return
        thumbnailRefreshStarted = true
        viewModelScope.launch {
            val current = settings.current().thumbnailVersion
            if (current >= ThumbnailStore.VERSION) return@launch
            val updated = repository.refreshAllThumbnails()
            settings.setThumbnailVersion(ThumbnailStore.VERSION)
            _events.emit("Updated previews for $updated document(s)")
        }
    }

    fun permissionIntent(): Intent = access.requestIntent()

    fun scan(force: Boolean = false) {
        if (!accessState.value) {
            _events.tryEmit("All files access is required to scan for papers")
            return
        }
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            val summary = scanner.scan(force)
            when {
                summary.noPermission -> _events.emit("All files access is required")
                summary.cancelled -> Unit
                else -> _events.emit(
                    "Scan finished: ${summary.papers} new paper${if (summary.papers == 1) "" else "s"}" +
                        (if (summary.copies > 0) ", ${summary.copies} duplicate cop${if (summary.copies == 1) "y" else "ies"}" else "") +
                        ", ${summary.rejected} rejected, ${summary.errors} errors, ${summary.skipped} skipped",
                )
            }
        }
    }

    fun forceAdd(file: ScannedFileEntity) {
        viewModelScope.launch {
            val result = scanner.forceAdd(File(file.uri))
            _events.emit(if (result != null) "Added ${file.displayName} to the library" else "Could not add ${file.displayName}")
        }
    }

    fun importDocuments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var added = 0
            uris.forEach { uri ->
                if (importer.import(uri) != null) added++
            }
            _events.emit(if (added > 0) "Imported $added document(s)" else "No documents were imported")
        }
    }

    fun importAndOpen(uri: Uri) {
        viewModelScope.launch {
            val result = importer.import(uri)
            if (result != null) {
                _events.emit(if (result.duplicate) "Opened existing copy" else "Imported PDF")
                _imported.emit(result)
            } else {
                _events.emit("Could not open PDF")
            }
        }
    }

    fun changeIcon(paperId: Long, uri: Uri) {
        viewModelScope.launch {
            val path = repository.changeIcon(paperId, uri)
            _events.emit(if (path != null) "Icon updated" else "Could not update icon")
        }
    }

    fun setPreferredCopy(paperId: Long, copyId: Long) {
        viewModelScope.launch { repository.setPreferredCopy(paperId, copyId) }
    }

    fun deletePaper(paperId: Long) {
        viewModelScope.launch {
            repository.deletePaper(paperId)
            _events.emit("Removed paper from library")
        }
    }

    fun removeCopy(paperId: Long, copyId: Long) {
        viewModelScope.launch {
            repository.deleteCopyFromPaper(paperId, copyId)
            _events.emit("Removed copy from library")
        }
    }

    fun refreshMetadata(paperId: Long) {
        metadataScheduler.schedule(paperId)
        _events.tryEmit("Metadata refresh queued")
    }
}
