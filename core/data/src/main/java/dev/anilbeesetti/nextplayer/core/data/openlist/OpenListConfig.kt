package dev.anilbeesetti.nextplayer.core.data.openlist

import android.content.Context
import org.koin.core.annotation.Single

/**
 * Local (on-device) OpenList connection settings.
 *
 * Nothing about the account is baked into the APK: address, account, password, token and both
 * roots are edited from the app (home feed header, the cloud button in the top bar, or
 * 设置 → OpenList 云盘) and stored in plain SharedPreferences, which never leaves the device.
 */
@Single
class OpenListConfig(context: Context) {

    private val prefs = context.getSharedPreferences(
        "openlist_aggregate",
        Context.MODE_PRIVATE,
    )

    var baseUrl: String
        get() = prefs.getString(
            KEY_BASE_URL,
            DEFAULT_BASE_URL,
        ) ?: DEFAULT_BASE_URL
        set(value) = prefs.edit().putString(
            KEY_BASE_URL,
            value,
        ).apply()

    var username: String
        get() = prefs.getString(
            KEY_USERNAME,
            DEFAULT_USERNAME,
        ) ?: DEFAULT_USERNAME
        set(value) = prefs.edit().putString(
            KEY_USERNAME,
            value,
        ).apply()

    var password: String
        get() = prefs.getString(
            KEY_PASSWORD,
            DEFAULT_PASSWORD,
        ) ?: DEFAULT_PASSWORD
        set(value) = prefs.edit().putString(
            KEY_PASSWORD,
            value,
        ).apply()

    var token: String
        get() = prefs.getString(
            KEY_TOKEN,
            DEFAULT_TOKEN,
        ) ?: DEFAULT_TOKEN
        set(value) = prefs.edit().putString(
            KEY_TOKEN,
            value,
        ).apply()

    /**
     * Primary drive, e.g. OneDrive. Its rows win every duplicate resolution.
     *
     * Empty by default: a build must never carry someone's personal cloud path, otherwise a
     * fresh install (or a cleared account) would still look bound to that library.
     */
    var primaryRoot: String
        get() = prefs.getString(
            KEY_PRIMARY_ROOT,
            DEFAULT_PRIMARY_ROOT,
        ) ?: DEFAULT_PRIMARY_ROOT
        set(value) = prefs.edit().putString(
            KEY_PRIMARY_ROOT,
            value,
        ).apply()

    /** Secondary drive, e.g. Google Drive. Only files the primary drive does not have survive. */
    var backupRoot: String
        get() = prefs.getString(
            KEY_BACKUP_ROOT,
            DEFAULT_BACKUP_ROOT,
        ) ?: DEFAULT_BACKUP_ROOT
        set(value) = prefs.edit().putString(
            KEY_BACKUP_ROOT,
            value,
        ).apply()

    fun roots(): List<String> = listOf(
        primaryRoot,
        backupRoot,
    ).map(String::trim).filter { it.isNotEmpty() }

    /**
     * Drops every stored value.
     *
     * Only the one-time migration into the account table calls this: keeping a plain-text copy of
     * a password next to its encrypted row would defeat the encryption.
     */
    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val DEFAULT_BASE_URL = ""
        const val DEFAULT_TOKEN = ""
        const val DEFAULT_PRIMARY_ROOT = ""
        const val DEFAULT_BACKUP_ROOT = ""
        const val DEFAULT_USERNAME = ""
        const val DEFAULT_PASSWORD = ""
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_TOKEN = "token"
        private const val KEY_PRIMARY_ROOT = "primary_root"
        private const val KEY_BACKUP_ROOT = "backup_root"
    }
}
