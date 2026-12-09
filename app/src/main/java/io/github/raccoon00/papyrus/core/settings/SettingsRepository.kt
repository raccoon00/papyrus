package io.github.raccoon00.papyrus.core.settings

import android.content.Context
import android.os.Environment
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "papyrus_settings")

data class AppSettings(
    val scanTargets: List<String>,
    val onlineMetadata: Boolean,
    val lastScanAt: Long,
    val hiddenUris: Set<String> = emptySet(),
    val thumbnailVersion: Int = 0,
)

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val stringList = ListSerializer(String.serializer())

    private val scanTargetsKey = stringPreferencesKey("scan_targets")
    private val onlineMetadataKey = booleanPreferencesKey("online_metadata")
    private val lastScanKey = longPreferencesKey("last_scan_at")
    private val hiddenUrisKey = androidx.datastore.preferences.core.stringSetPreferencesKey("hidden_uris")
    private val thumbnailVersionKey = intPreferencesKey("thumbnail_version")

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            scanTargets = prefs[scanTargetsKey]
                ?.let { runCatching { json.decodeFromString(stringList, it) }.getOrNull() }
                ?: defaultScanTargets(),
            onlineMetadata = prefs[onlineMetadataKey] ?: true,
            lastScanAt = prefs[lastScanKey] ?: 0L,
            hiddenUris = prefs[hiddenUrisKey] ?: emptySet(),
            thumbnailVersion = prefs[thumbnailVersionKey] ?: 0,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setScanTargets(targets: List<String>) {
        val cleaned = targets
            .map { it.trim().trimEnd('/') }
            .filter { it.isNotBlank() }
            .distinct()
        context.settingsDataStore.edit { prefs ->
            prefs[scanTargetsKey] = json.encodeToString(stringList, cleaned)
        }
    }

    suspend fun resetScanTargets() {
        context.settingsDataStore.edit { prefs ->
            prefs[scanTargetsKey] = json.encodeToString(stringList, defaultScanTargets())
        }
    }

    suspend fun setOnlineMetadata(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[onlineMetadataKey] = enabled }
    }

    suspend fun setLastScanAt(value: Long) {
        context.settingsDataStore.edit { prefs -> prefs[lastScanKey] = value }
    }

    suspend fun setThumbnailVersion(value: Int) {
        context.settingsDataStore.edit { prefs -> prefs[thumbnailVersionKey] = value }
    }

    suspend fun hideUris(uris: Collection<String>) {
        if (uris.isEmpty()) return
        context.settingsDataStore.edit { prefs ->
            val current = prefs[hiddenUrisKey] ?: emptySet()
            prefs[hiddenUrisKey] = current + uris
        }
    }

    suspend fun unhideUri(uri: String) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[hiddenUrisKey] ?: emptySet()
            prefs[hiddenUrisKey] = current - uri
        }
    }

    companion object {
        fun defaultScanTargets(): List<String> {
            val root = Environment.getExternalStorageDirectory().absolutePath
            return listOf(
                "$root/Download",
                "$root/Download/Telegram",
                "$root/Documents",
            ).distinct()
        }

        fun validateTarget(path: String): String? {
            val file = File(path)
            return when {
                path.isBlank() -> "Path is empty"
                !file.exists() -> "Folder does not exist"
                !file.isDirectory -> "Not a folder"
                else -> null
            }
        }
    }
}
