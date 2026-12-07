package io.github.raccoon00.papyrus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.raccoon00.papyrus.core.db.TabRow
import io.github.raccoon00.papyrus.core.settings.SettingsRepository
import io.github.raccoon00.papyrus.data.PaperRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val tabs: List<TabRow> = emptyList(),
    val activeCopyId: Long? = null,
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: PaperRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    val state: StateFlow<MainUiState> = combine(
        repository.tabs,
        settings.settings,
    ) { tabs, config ->
        val active = config.activeTabCopyId?.takeIf { id -> tabs.any { it.copyId == id } }
        MainUiState(tabs = tabs, activeCopyId = active)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    fun openCopy(paperId: Long, copyId: Long) {
        viewModelScope.launch { repository.openCopy(paperId, copyId) }
    }

    fun selectLibrary() {
        viewModelScope.launch { settings.setActiveTab(null) }
    }

    fun selectTab(copyId: Long) {
        viewModelScope.launch { settings.setActiveTab(copyId) }
    }

    fun closeTab(copyId: Long) {
        viewModelScope.launch { repository.closeTab(copyId) }
    }
}
