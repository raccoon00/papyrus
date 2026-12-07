package io.github.raccoon00.papyrus.library

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.raccoon00.papyrus.core.AllFilesAccess
import io.github.raccoon00.papyrus.core.settings.AppSettings
import io.github.raccoon00.papyrus.core.settings.SettingsRepository
import io.github.raccoon00.papyrus.discovery.DiscoveryProgress
import io.github.raccoon00.papyrus.discovery.PaperScanner
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings,
    val hasAllFilesAccess: Boolean,
    val progress: DiscoveryProgress?,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val access: AllFilesAccess,
    private val scanner: PaperScanner,
) : ViewModel() {
    private val accessState = MutableStateFlow(access.hasAccess())

    val state: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        accessState,
        scanner.progress,
    ) { settings, hasAccess, progress ->
        SettingsUiState(settings, hasAccess, progress)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        SettingsUiState(
            settings = AppSettings(SettingsRepository.defaultScanTargets(), null, true, 0),
            hasAllFilesAccess = access.hasAccess(),
            progress = null,
        ),
    )

    fun refreshPermission() {
        accessState.value = access.hasAccess()
    }

    fun permissionIntent(): Intent = access.requestIntent()

    fun addTarget(path: String) {
        viewModelScope.launch {
            val current = settingsRepository.current().scanTargets
            if (SettingsRepository.validateTarget(path) == null && path !in current) {
                settingsRepository.setScanTargets(current + path)
            }
        }
    }

    fun removeTarget(path: String) {
        viewModelScope.launch {
            settingsRepository.setScanTargets(settingsRepository.current().scanTargets - path)
        }
    }

    fun resetTargets() {
        viewModelScope.launch { settingsRepository.resetScanTargets() }
    }

    fun setOnlineMetadata(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setOnlineMetadata(enabled) }
    }

    fun rescanAll() {
        if (!access.hasAccess()) return
        viewModelScope.launch { scanner.scan(force = true) }
    }

    fun existingFolders(): List<File> =
        SettingsRepository.defaultScanTargets().map(::File).filter { it.isDirectory }
}
