package io.github.raccoon00.papyrus

import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.raccoon00.papyrus.core.db.TabRow
import io.github.raccoon00.papyrus.core.util.ReferenceUrl
import io.github.raccoon00.papyrus.data.PaperRepository
import io.github.raccoon00.papyrus.feedback.FeedbackPaper
import io.github.raccoon00.papyrus.tabs.WebTab
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ActiveTab {
    data object Library : ActiveTab
    data class Paper(val copyId: Long) : ActiveTab
    data class Web(val id: Long) : ActiveTab
}

data class MainUiState(
    val tabs: List<TabRow> = emptyList(),
    val webTabs: List<WebTab> = emptyList(),
    val activeTab: ActiveTab = ActiveTab.Library,
) {
    val activeCopyId: Long?
        get() = (activeTab as? ActiveTab.Paper)?.copyId

    val activeWebTabId: Long?
        get() = (activeTab as? ActiveTab.Web)?.id
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: PaperRepository,
) : ViewModel() {
    private val activeTab = MutableStateFlow<ActiveTab>(ActiveTab.Library)
    private val webTabs = MutableStateFlow<List<WebTab>>(emptyList())
    private val savedWebStates = HashMap<Long, Bundle>()
    private var nextWebTabId = 1L

    val state: StateFlow<MainUiState> = combine(
        repository.tabs,
        webTabs,
        activeTab,
    ) { tabs, web, active ->
        val validActive = when (active) {
            ActiveTab.Library -> ActiveTab.Library
            is ActiveTab.Paper -> active.takeIf { candidate ->
                tabs.any { it.copyId == candidate.copyId }
            } ?: ActiveTab.Library
            is ActiveTab.Web -> active.takeIf { candidate ->
                web.any { it.id == candidate.id }
            } ?: ActiveTab.Library
        }
        MainUiState(tabs = tabs, webTabs = web, activeTab = validActive)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    fun openCopy(paperId: Long, copyId: Long) {
        viewModelScope.launch {
            repository.openCopy(paperId, copyId)
            activeTab.value = ActiveTab.Paper(copyId)
        }
    }

    fun selectLibrary() {
        activeTab.value = ActiveTab.Library
    }

    fun selectTab(copyId: Long) {
        if (state.value.tabs.any { it.copyId == copyId }) {
            activeTab.value = ActiveTab.Paper(copyId)
        }
    }

    fun closeTab(copyId: Long) {
        val tabs = state.value.tabs
        val ordered = orderedTabs(tabs, state.value.webTabs)
        val index = ordered.indexOf(ActiveTab.Paper(copyId))
        if (index < 0) return
        if (activeTab.value == ActiveTab.Paper(copyId)) {
            activeTab.value = neighbor(ordered, index)
        }
        viewModelScope.launch { repository.closeTab(copyId) }
    }

    fun togglePinTab(copyId: Long) {
        val tab = state.value.tabs.firstOrNull { it.copyId == copyId } ?: return
        viewModelScope.launch { repository.setTabPinned(copyId, !tab.pinned) }
    }

    fun togglePinWebTab(id: Long) {
        val tabs = webTabs.value
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0) return
        webTabs.value = tabs.toMutableList().also {
            it[index] = tabs[index].copy(pinned = !tabs[index].pinned)
        }
    }

    fun closeAllTabs() {
        val current = state.value
        val closedWeb = current.webTabs.filterNot { it.pinned }
        val active = activeTab.value
        val activePaperCloses = active is ActiveTab.Paper &&
            current.tabs.none { it.copyId == active.copyId && it.pinned }
        val activeWebCloses = active is ActiveTab.Web &&
            current.webTabs.none { it.id == active.id && it.pinned }
        if (activePaperCloses || activeWebCloses) {
            activeTab.value = ActiveTab.Library
        }
        closedWeb.forEach { savedWebStates.remove(it.id) }
        webTabs.value = current.webTabs.filter { it.pinned }
        viewModelScope.launch { repository.closeUnpinnedTabs() }
    }

    fun openWebTab(url: String) {
        val normalized = ReferenceUrl.normalize(url) ?: return
        val tab = WebTab(id = nextWebTabId++, url = normalized)
        webTabs.value = webTabs.value + tab
        activeTab.value = ActiveTab.Web(tab.id)
    }

    fun selectWebTab(id: Long) {
        if (webTabs.value.any { it.id == id }) {
            activeTab.value = ActiveTab.Web(id)
        }
    }

    fun closeWebTab(id: Long) {
        val web = webTabs.value
        val index = web.indexOfFirst { it.id == id }
        if (index < 0) return
        val ordered = orderedTabs(state.value.tabs, web)
        val orderedIndex = ordered.indexOf(ActiveTab.Web(id))
        val wasActive = activeTab.value == ActiveTab.Web(id)
        if (wasActive) {
            activeTab.value = neighbor(ordered, orderedIndex)
        }
        webTabs.value = web.filterNot { it.id == id }
        savedWebStates.remove(id)
    }

    fun updateWebTabUrl(id: Long, url: String) {
        val tabs = webTabs.value
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0 || tabs[index].url == url) return
        webTabs.value = tabs.toMutableList().also { it[index] = tabs[index].copy(url = url) }
    }

    fun updateWebTabTitle(id: Long, title: String) {
        val tabs = webTabs.value
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0 || title.isBlank() || tabs[index].title == title) return
        webTabs.value = tabs.toMutableList().also { it[index] = tabs[index].copy(title = title) }
    }

    suspend fun feedbackPaper(copyId: Long?): FeedbackPaper? {
        if (copyId == null) return null
        val (paper, copy) = repository.getPaperForCopy(copyId) ?: return null
        return FeedbackPaper(
            title = paper.title,
            authors = paper.authors,
            doi = paper.doi,
            arxivId = paper.arxivId,
            fileName = copy.displayName,
        )
    }

    fun savedWebState(id: Long): Bundle? = savedWebStates[id]

    fun saveWebState(id: Long, state: Bundle) {
        // A close can race with the WebView's disposal callback. Only retain
        // state for tabs that are still open.
        if (webTabs.value.any { it.id == id }) {
            savedWebStates[id] = state
        }
    }

    private fun orderedTabs(tabs: List<TabRow>, web: List<WebTab>): List<ActiveTab> =
        tabs.map { ActiveTab.Paper(it.copyId) } + web.map { ActiveTab.Web(it.id) }

    private fun neighbor(ordered: List<ActiveTab>, index: Int): ActiveTab =
        ordered.getOrNull(index - 1)
            ?: ordered.getOrNull(index + 1)
            ?: ActiveTab.Library
}
