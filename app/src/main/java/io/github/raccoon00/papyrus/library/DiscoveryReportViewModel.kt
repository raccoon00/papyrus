package io.github.raccoon00.papyrus.library

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.raccoon00.papyrus.core.db.DiscoveryLogDao
import io.github.raccoon00.papyrus.core.db.DiscoveryLogEntity
import io.github.raccoon00.papyrus.core.db.ScannedFileDao
import io.github.raccoon00.papyrus.core.db.ScannedFileEntity
import io.github.raccoon00.papyrus.data.ReportExporter
import io.github.raccoon00.papyrus.discovery.PaperScanner
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DiscoveryReportUiState(
    val files: List<ScannedFileEntity> = emptyList(),
    val logs: List<DiscoveryLogEntity> = emptyList(),
)

@HiltViewModel
class DiscoveryReportViewModel @Inject constructor(
    scannedFileDao: ScannedFileDao,
    discoveryLogDao: DiscoveryLogDao,
    private val scanner: PaperScanner,
    private val exporter: ReportExporter,
) : ViewModel() {
    val state: StateFlow<DiscoveryReportUiState> = combine(
        scannedFileDao.observeAll(),
        discoveryLogDao.observeRecent(),
    ) { files, logs -> DiscoveryReportUiState(files, logs) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiscoveryReportUiState())

    fun forceAdd(file: ScannedFileEntity, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val result = scanner.forceAdd(File(file.uri))
            onDone(if (result != null) "Added ${file.displayName}" else "Could not add ${file.displayName}")
        }
    }

    fun export(onReady: (Intent?) -> Unit) {
        viewModelScope.launch {
            val file = runCatching { exporter.export() }.getOrNull()
            onReady(file?.let(exporter::shareIntent))
        }
    }
}
