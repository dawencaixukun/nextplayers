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
import java.util.zip.ZipInputStream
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
        viewModelScope.launch(Dispatchers.IO) {
            File(
                application.filesDir,
                "plugins/$id",
            ).deleteRecursively()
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
        require(id.matches(Regex("[a-zA-Z0-9._-]+"))) { "invalid plugin id: $id" }
        val target = File(
            application.filesDir,
            "plugins/$id",
        )
        val tmp = File(
            application.cacheDir,
            "plugin_import_${System.currentTimeMillis()}",
        )
        tmp.mkdirs()
        application.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input.buffered()).use { zip ->
                var entry = zip.nextEntry
                var extracted = 0
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val out = File(
                            tmp,
                            entry.name,
                        )
                        // zip slip guard
                        if (!out.canonicalPath.startsWith(tmp.canonicalPath)) {
                            throw IllegalArgumentException("bad entry path: ${entry.name}")
                        }
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it) }
                        extracted++
                    }
                    entry = zip.nextEntry
                }
                require(extracted > 0) { "empty zip" }
            }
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
        true
    }

    private fun readManifest(uri: Uri): JSONObject {
        application.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name ==
                        "manifest.json"
                    ) {
                        return JSONObject(zip.readBytes().decodeToString())
                    }
                    entry = zip.nextEntry
                }
            }
        }
        throw IllegalArgumentException("manifest.json not found in zip")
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
