package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.common.net.CleartextPolicy
import dev.anilbeesetti.nextplayer.core.data.openlist.SecretStore
import dev.anilbeesetti.nextplayer.core.database.entities.OpenListAccountEntity
import dev.anilbeesetti.nextplayer.core.database.entities.rootList

/**
 * One saved OpenList server.
 *
 * [roots] are the directories the user picked after logging in; an empty list means "index the
 * whole server from /", which is what a freshly bound account gets before the picker runs.
 */
data class OpenListAccount(
    val id: Long,
    val name: String,
    val baseUrl: String,
    val username: String = "",
    val password: String = "",
    val token: String = "",
    val roots: List<String> = emptyList(),
) {
    fun toEntity(createdAt: Long = 0L): OpenListAccountEntity = OpenListAccountEntity(
        id = id,
        name = name,
        baseUrl = baseUrl,
        username = username,
        password = password,
        token = token,
        roots = roots.joinToString(separator = "\n"),
        createdAt = createdAt,
    )
}

/** Decrypts the stored secrets; an untagged legacy value passes through unchanged. */
fun OpenListAccountEntity.toAccount(secretStore: SecretStore): OpenListAccount = OpenListAccount(
    id = id,
    name = name,
    baseUrl = baseUrl,
    username = username,
    password = secretStore.decrypt(password),
    token = secretStore.decrypt(token),
    roots = rootList(),
).also { account -> CleartextPolicy.declareBaseUrl(account.baseUrl) }
