package dev.anilbeesetti.nextplayer.settings.screens.plugin

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.anilbeesetti.nextplayer.core.data.repository.PreferencesRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.koin.core.annotation.KoinViewModel

sealed interface PluginSettingsAction {
    data object NavigateUp : PluginSettingsAction
    data object Import : PluginSettingsAction
    data class Delete(val id: String) : PluginSettingsAction
}

data class PluginUiState(
    val id: String,
    val name: String,
    val version: Int,
    val enabled: Boolean = true,
)

@KoinViewModel
class PluginSettingsViewModel(
    private val application: Application,
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    var output: Output? = null

    var plugins by mutableStateOf<List<PluginUiState>>(emptyList())
        private set

    var error by mutableStateOf<String?>(null)
        private set

    init {
        reload()
    }

    fun onAction(action: PluginSettingsAction) {
        when (action) {
            is PluginSettingsAction.NavigateUp -> output?.navigateUp()

            is PluginSettingsAction.Import -> Unit

            // handled by the SAF launcher in the UI
            is PluginSettingsAction.Delete -> deletePlugin(action.id)
        }
    }

    /** Removes the plugin directory and falls the home feed back when it was the active source. */
    private fun deletePlugin(id: String) {
        val dir = runCatching {
            PluginFiles.pluginDir(
                File(
                    application.filesDir,
                    "plugins",
                ),
                id,
            )
        }.getOrElse {
            error = it.message ?: "invalid plugin id"
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            dir.deleteRecursively()
            if (preferencesRepository.applicationPreferences.value.pluginSourceId == id) {
                preferencesRepository.updateApplicationPreferences {
                    it.copy(pluginSourceId = null)
                }
            }
            reload()
        }
    }

    fun importZip(uri: Uri) {
        viewModelScope.launch {
            runCatching { install(uri) }
                .onSuccess {
                    error = null
                    reload()
                }
                .onFailure { error = it.message ?: "import failed" }
        }
    }

    private suspend fun install(uri: Uri) = withContext(Dispatchers.IO) {
        val manifest = readManifest(uri)
        val id = manifest.getString("id")
        val target = PluginFiles.pluginDir(
            File(
                application.filesDir,
                "plugins",
            ),
            id,
        )
        val tmp = File(
            application.cacheDir,
            "plugin_import_${System.currentTimeMillis()}",
        )
        tmp.mkdirs()
        try {
            application.contentResolver.openInputStream(uri)?.use { input ->
                PluginFiles.extractZip(
                    input,
                    tmp,
                )
            } ?: throw IllegalStateException("cannot open selected file")
            require(
                File(
                    tmp,
                    "manifest.json",
                ).isFile,
            ) { "manifest.json missing" }
            target.deleteRecursively()
            target.parentFile?.mkdirs()
            val moved = tmp.renameTo(target) || (target.deleteRecursively() && tmp.renameTo(target))
            check(moved) { "install: rename failed" }
        } finally {
            if (tmp.exists()) tmp.deleteRecursively()
        }
        true
    }

    private fun readManifest(uri: Uri): JSONObject {
        val text = application.contentResolver.openInputStream(uri)?.use { input ->
            PluginFiles.readZipEntry(
                input,
                "manifest.json",
            )
        } ?: throw IllegalArgumentException("manifest.json not found in zip")
        return JSONObject(text)
    }

    private fun reload() {
        val root = File(
            application.filesDir,
            "plugins",
        )
        plugins = root.listFiles()?.filter { it.isDirectory }?.mapNotNull { dir ->
            val mf = File(
                dir,
                "manifest.json",
            ).takeIf { it.isFile } ?: return@mapNotNull null
            runCatching {
                val json = JSONObject(mf.readText())
                PluginUiState(
                    id = json.getString("id"),
                    name = json.optString(
                        "name",
                        dir.name,
                    ),
                    version = json.optInt(
                        "version",
                        1,
                    ),
                )
            }.getOrNull()
        } ?: emptyList()
    }

    data class Output(val navigateUp: () -> Unit)
}
