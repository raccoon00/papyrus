package io.github.raccoon00.papyrus.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raccoon00.papyrus.MainViewModel
import io.github.raccoon00.papyrus.browser.WebBrowserScreen
import io.github.raccoon00.papyrus.library.DiscoveryReportScreen
import io.github.raccoon00.papyrus.library.LibraryScreen
import io.github.raccoon00.papyrus.library.LibraryViewModel
import io.github.raccoon00.papyrus.library.SettingsScreen
import io.github.raccoon00.papyrus.tabs.TabStrip
import io.github.raccoon00.papyrus.viewer.PdfViewerScreen
import io.github.raccoon00.papyrus.viewer.ReaderUiState
import io.github.raccoon00.papyrus.viewer.ReaderViewModel

private enum class LibraryDestination { Library, Settings, Report }

@Composable
fun PapyrusRoot(
    externalPdfUri: Uri? = null,
    onExternalPdfHandled: () -> Unit = {},
    mainViewModel: MainViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    readerViewModel: ReaderViewModel = hiltViewModel(),
) {
    val mainState by mainViewModel.state.collectAsStateWithLifecycle()
    val libraryState by libraryViewModel.state.collectAsStateWithLifecycle()
    val readerState by readerViewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var libraryDestination = rememberSaveable { mutableStateOf(LibraryDestination.Library) }
    var viewerChromeVisible by rememberSaveable { mutableStateOf(false) }
    val tabListState = rememberLazyListState()
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        libraryViewModel.onPermissionMayHaveChanged()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                libraryViewModel.onPermissionMayHaveChanged()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        libraryViewModel.events.collect { snackbarHostState.showSnackbar(it) }
    }

    LaunchedEffect(Unit) {
        libraryViewModel.imported.collect { result ->
            mainViewModel.openCopy(result.paperId, result.copyId)
        }
    }

    LaunchedEffect(externalPdfUri) {
        val uri = externalPdfUri ?: return@LaunchedEffect
        onExternalPdfHandled()
        libraryViewModel.importAndOpen(uri)
    }

    LaunchedEffect(Unit) {
        libraryViewModel.onAppLaunched()
    }

    LaunchedEffect(mainState.activeCopyId, mainState.activeWebTabId) {
        readerViewModel.open(mainState.activeCopyId)
        if (mainState.activeCopyId != null || mainState.activeWebTabId != null) {
            viewerChromeVisible = false
        }
    }

    BackHandler(enabled = mainState.activeCopyId != null) {
        mainViewModel.selectLibrary()
    }
    BackHandler(enabled = mainState.activeCopyId == null && libraryDestination.value != LibraryDestination.Library) {
        libraryDestination.value = LibraryDestination.Library
    }

    val activeWebTab = mainState.webTabs.firstOrNull { it.id == mainState.activeWebTabId }
    val tabStrip: @Composable () -> Unit = {
        TabStrip(
            tabs = mainState.tabs,
            webTabs = mainState.webTabs,
            listState = tabListState,
            activeCopyId = mainState.activeCopyId,
            activeWebTabId = mainState.activeWebTabId,
            onLibraryClick = {
                libraryDestination.value = LibraryDestination.Library
                mainViewModel.selectLibrary()
            },
            onTabClick = mainViewModel::selectTab,
            onTabClose = mainViewModel::closeTab,
            onWebTabClick = mainViewModel::selectWebTab,
            onWebTabClose = mainViewModel::closeWebTab,
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when {
                mainState.activeCopyId != null -> {
                    PdfViewerScreen(
                        state = readerState,
                        viewModel = readerViewModel,
                        chromeVisible = viewerChromeVisible,
                        onToggleChrome = { viewerChromeVisible = !viewerChromeVisible },
                        onHideChrome = { viewerChromeVisible = false },
                        onRetry = { copyId -> readerViewModel.retry(copyId) },
                        onOpenLocalPaper = { paperId, copyId ->
                            mainViewModel.openCopy(paperId, copyId)
                        },
                        onOpenWebTab = mainViewModel::openWebTab,
                    )
                    AnimatedVisibility(
                        visible = viewerChromeVisible,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.TopCenter),
                    ) {
                        tabStrip()
                    }
                }
                activeWebTab != null -> {
                    Column(Modifier.fillMaxSize()) {
                        tabStrip()
                        WebBrowserScreen(
                            tab = activeWebTab,
                            savedState = mainViewModel.savedWebState(activeWebTab.id),
                            onSaveState = mainViewModel::saveWebState,
                            onTitleChange = mainViewModel::updateWebTabTitle,
                            onUrlChange = mainViewModel::updateWebTabUrl,
                            onExit = {
                                libraryDestination.value = LibraryDestination.Library
                                mainViewModel.selectLibrary()
                            },
                        )
                    }
                }
                else -> {
                    Column(Modifier.fillMaxSize()) {
                        tabStrip()
                        Box(Modifier.weight(1f)) {
                            when (libraryDestination.value) {
                                LibraryDestination.Library -> LibraryScreen(
                                    state = libraryState,
                                    onQueryChange = libraryViewModel::setQuery,
                                    onScan = libraryViewModel::scan,
                                    onOpenPaper = { paper, copyId ->
                                        mainViewModel.openCopy(paper.paper.id, copyId)
                                    },
                                    onChangeIcon = libraryViewModel::changeIcon,
                                    onSetPreferredCopy = libraryViewModel::setPreferredCopy,
                                    onRefreshMetadata = libraryViewModel::refreshMetadata,
                                    onDeletePaper = libraryViewModel::deletePaper,
                                    onImportDocuments = libraryViewModel::importDocuments,
                                    onGrantAccess = {
                                        permissionLauncher.launch(libraryViewModel.permissionIntent())
                                    },
                                    onOpenSettings = { libraryDestination.value = LibraryDestination.Settings },
                                    onOpenReport = { libraryDestination.value = LibraryDestination.Report },
                                )
                                LibraryDestination.Settings -> SettingsScreen(
                                    onBack = { libraryDestination.value = LibraryDestination.Library },
                                    onGrantAccess = {
                                        permissionLauncher.launch(libraryViewModel.permissionIntent())
                                    },
                                    onOpenReport = { libraryDestination.value = LibraryDestination.Report },
                                )
                                LibraryDestination.Report -> DiscoveryReportScreen(
                                    onBack = { libraryDestination.value = LibraryDestination.Library },
                                    onShare = { intent -> context.startActivity(intent) },
                                    onMessage = { message ->
                                        uiScope.launch { snackbarHostState.showSnackbar(message) }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
