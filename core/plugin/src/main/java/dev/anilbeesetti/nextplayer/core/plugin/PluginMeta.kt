package dev.anilbeesetti.nextplayer.core.plugin

import org.json.JSONObject

/** Parsed manifest.json of an installed plugin. */
data class PluginMeta(
    val id: String,
    val name: String,
    val version: Int,
    val minAppVersion: Int,
    val baseUrl: String,
    val capabilities: List<String>,
    val language: String? = null,
    val icon: String? = null,
    val requiresWebview: Boolean = false,
    val imageCipherKey: String? = null,
    val imageCipherIv: String? = null,
    val imageCipherHosts: List<String> = emptyList(),
) {
    companion object {
        fun fromJson(json: JSONObject): PluginMeta {
            val caps = json.optJSONArray("capabilities")
            return PluginMeta(
                id = json.optString("id").also {
                    require(it.isNotEmpty()) { "manifest: id required" }
                },
                name = json.optString("name").also {
                    require(it.isNotEmpty()) { "manifest: name required" }
                },
                version = json.optInt(
                    "version",
                    0,
                ),
                minAppVersion = json.optInt(
                    "minAppVersion",
                    0,
                ),
                baseUrl = json.optString("baseUrl").also {
                    require(it.isNotEmpty()) { "manifest: baseUrl required" }
                },
                capabilities = (0 until (caps?.length() ?: 0)).map { caps!!.getString(it) },
                language = json.optString("language").takeIf { it.isNotEmpty() },
                icon = json.optString("icon").takeIf { it.isNotEmpty() },
                requiresWebview = json.optBoolean(
                    "requiresWebview",
                    false,
                ),
                imageCipherKey = json.optString("imageCipherKey").takeIf { it.isNotEmpty() },
                imageCipherIv = json.optString("imageCipherIv").takeIf { it.isNotEmpty() },
                imageCipherHosts = json.optJSONArray("imageCipherHosts")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i ->
                        arr.optString(i).takeIf { s -> s.isNotEmpty() }
                    }
                } ?: emptyList(),
            )
        }
    }
}
