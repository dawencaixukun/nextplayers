package dev.anilbeesetti.nextplayer.core.data.repository

import android.content.Context
import dev.anilbeesetti.nextplayer.core.data.openlist.OpenListConfig
import dev.anilbeesetti.nextplayer.core.data.openlist.SecretStore
import dev.anilbeesetti.nextplayer.core.database.dao.OpenListAccountDao
import dev.anilbeesetti.nextplayer.core.database.entities.OpenListAccountEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single

/**
 * Saved OpenList servers plus the one the home feed is currently showing.
 *
 * The app used to keep exactly one server in [OpenListConfig]; [importLegacy] moves that single
 * account into the table on first launch so the switcher starts with the server the user already
 * had instead of an empty list.
 */
@Single
class OpenListAccountRepository(
    context: Context,
    private val dao: OpenListAccountDao,
    private val legacyConfig: OpenListConfig,
    private val secretStore: SecretStore,
) {

    private val prefs = context.getSharedPreferences(
        "openlist_accounts",
        Context.MODE_PRIVATE,
    )

    private val activeIdInternal = MutableStateFlow(
        value = prefs.getLong(
            KEY_ACTIVE_ID,
            0L,
        ),
    )

    /** Id of the account the home feed shows, or 0 when nothing is bound. */
    val activeId: StateFlow<Long> = activeIdInternal.asStateFlow()

    val accounts: Flow<List<OpenListAccount>> = dao.observeAccounts().map { rows ->
        rows.map { row -> row.toAccount(secretStore) }
    }

    suspend fun byId(id: Long): OpenListAccount? = withContext(Dispatchers.IO) {
        dao.byId(id)?.toAccount(secretStore)
    }

    /** The account the feed should read, or null when the user never bound one. */
    suspend fun activeAccount(): OpenListAccount? = withContext(Dispatchers.IO) {
        val direct = activeIdInternal.value.takeIf { it > 0L }?.let { dao.byId(it) }
        val resolved = direct ?: dao.accounts().firstOrNull()
        resolved?.toAccount(secretStore)?.also { account ->
            if (account.id != activeIdInternal.value) setActive(account.id)
        }
    }

    fun setActive(id: Long) {
        activeIdInternal.value = id
        prefs.edit().putLong(
            KEY_ACTIVE_ID,
            id,
        ).apply()
    }

    /**
     * Inserts or updates one account and makes it active.
     *
     * A brand-new account becomes the visible one: binding a server is always meant to show it.
     */
    suspend fun save(account: OpenListAccount): OpenListAccount = withContext(Dispatchers.IO) {
        val encrypted = account.copy(
            password = secretStore.encrypt(account.password),
            token = secretStore.encrypt(account.token),
        )
        if (account.id == 0L) {
            val id = dao.insert(encrypted.toEntity(createdAt = System.currentTimeMillis()))
            setActive(id)
            account.copy(id = id)
        } else {
            val existing = dao.byId(account.id)
            dao.update(
                encrypted.toEntity(createdAt = existing?.createdAt ?: System.currentTimeMillis()),
            )
            account
        }
    }

    suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteById(id)
        if (activeIdInternal.value == id) {
            setActive(dao.accounts().firstOrNull()?.id ?: 0L)
        }
    }

    suspend fun count(): Int = withContext(Dispatchers.IO) { dao.count() }

    /**
     * Moves the single account the previous build kept in SharedPreferences into the table.
     *
     * Runs once: afterwards the table is the only source of truth, so editing or deleting that
     * account cannot be undone by a later start.
     */
    suspend fun importLegacy() = withContext(Dispatchers.IO) {
        if (dao.count() > 0) return@withContext
        val baseUrl = legacyConfig.baseUrl.trim()
        if (baseUrl.isEmpty()) return@withContext
        val roots = legacyConfig.roots()
        val id = dao.insert(
            OpenListAccountEntity(
                name = baseUrl.substringAfter("://").trimEnd('/'),
                baseUrl = baseUrl,
                username = legacyConfig.username,
                // The old build kept these in plain SharedPreferences; they go into the table
                // encrypted, and the plain copy is dropped below.
                password = secretStore.encrypt(legacyConfig.password),
                token = secretStore.encrypt(legacyConfig.token),
                roots = roots.joinToString(separator = "\n"),
                createdAt = System.currentTimeMillis(),
            ),
        )
        setActive(id)
        // The plain copy must not survive next to the encrypted one.
        legacyConfig.clear()
    }

    private companion object {
        const val KEY_ACTIVE_ID = "active_id"
    }
}
