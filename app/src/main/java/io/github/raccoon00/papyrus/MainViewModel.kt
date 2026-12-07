package io.github.raccoon00.papyrus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.raccoon00.papyrus.core.db.TabRow
import io.github.raccoon00.papyrus.data.PaperRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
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
) : ViewModel() {
    private val activeCopyId = MutableStateFlow<Long?>(null)

    val state: StateFlow<MainUiState> = combine(
        repository.tabs,
        activeCopyId,
    ) { tabs, active ->
        MainUiState(
            tabs = tabs,
            activeCopyId = active?.takeIf { id -> tabs.any { it.copyId == id } },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    fun openCopy(paperId: Long, copyId: Long) {
        viewModelScope.launch {
            repository.openCopy(paperId, copyId)
            activeCopyId.value = copyId
        }
    }

    fun selectLibrary() {
        activeCopyId.value = null
    }

    fun selectTab(copyId: Long) {
        if (state.value.tabs.any { it.copyId == copyId }) {
            activeCopyId.value = copyId
        }
    }

    fun closeTab(copyId: Long) {
        val tabs = state.value.tabs
        val index = tabs.indexOfFirst { it.copyId == copyId }
        if (activeCopyId.value == copyId) {
            activeCopyId.value = tabs.getOrNull(index - 1)?.copyId
                ?: tabs.getOrNull(index + 1)?.copyId
        }
        viewModelScope.launch { repository.closeTab(copyId) }
    }
}
