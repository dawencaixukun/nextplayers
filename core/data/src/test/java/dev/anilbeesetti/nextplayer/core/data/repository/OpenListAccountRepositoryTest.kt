package dev.anilbeesetti.nextplayer.core.data.repository

import android.content.Context
import dev.anilbeesetti.nextplayer.core.data.openlist.OpenListConfig
import dev.anilbeesetti.nextplayer.core.data.openlist.SecretStore
import dev.anilbeesetti.nextplayer.core.data.openlist.SecretStoreException
import dev.anilbeesetti.nextplayer.core.database.dao.OpenListAccountDao
import dev.anilbeesetti.nextplayer.core.database.entities.OpenListAccountEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class OpenListAccountRepositoryTest {

    private lateinit var context: Context
    private lateinit var legacyConfig: OpenListConfig

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        legacyConfig = OpenListConfig(context)
    }

    @Test
    fun saveRejectsWhenEncryptionFails() {
        val dao = FakeOpenListAccountDao()
        val repository = OpenListAccountRepository(
            context,
            dao,
            legacyConfig,
            failingSecretStore(),
        )

        assertThrows(SecretStoreException::class.java) {
            runBlocking {
                repository.save(
                    OpenListAccount(
                        id = 0,
                        name = "x",
                        baseUrl = "https://example.com",
                        username = "u",
                        password = "p",
                        token = "t",
                    ),
                )
            }
        }
        assertEquals(
            0,
            dao.insertCalls,
        )
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun importLegacyRejectsWhenEncryptionFails() {
        val dao = FakeOpenListAccountDao()
        legacyConfig.baseUrl = "https://legacy.example.com"
        legacyConfig.password = "legacy-password"
        legacyConfig.token = "legacy-token"
        val repository = OpenListAccountRepository(
            context,
            dao,
            legacyConfig,
            failingSecretStore(),
        )

        assertThrows(SecretStoreException::class.java) {
            runBlocking { repository.importLegacy() }
        }
        assertEquals(
            0,
            dao.insertCalls,
        )
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun saveEncryptsStoredSecrets() {
        val dao = FakeOpenListAccountDao()
        val repository = OpenListAccountRepository(
            context,
            dao,
            legacyConfig,
            reversibleSecretStore(),
        )

        val saved = runBlocking {
            repository.save(
                OpenListAccount(
                    id = 0,
                    name = "x",
                    baseUrl = "https://example.com",
                    username = "u",
                    password = "p",
                    token = "t",
                ),
            )
        }

        assertEquals(
            1L,
            saved.id,
        )
        assertEquals(
            1,
            dao.insertCalls,
        )
        val row = dao.rows.single()
        assertNotEquals(
            "p",
            row.password,
        )
        assertNotEquals(
            "t",
            row.token,
        )
        assertTrue(row.password.startsWith("v1:enc:"))
        assertTrue(row.token.startsWith("v1:enc:"))
    }

    private fun failingSecretStore(): SecretStore = object : SecretStore() {
        override fun encrypt(plain: String): String = throw SecretStoreException()
    }

    private fun reversibleSecretStore(): SecretStore = object : SecretStore() {
        override fun encrypt(plain: String): String = if (plain.isEmpty()) "" else "v1:enc:$plain"

        override fun decrypt(stored: String): String = stored.removePrefix("v1:enc:")
    }

    private class FakeOpenListAccountDao : OpenListAccountDao {
        private val items = MutableStateFlow<List<OpenListAccountEntity>>(emptyList())
        private var nextId = 1L
        var insertCalls = 0

        val rows: List<OpenListAccountEntity>
            get() = items.value

        override fun observeAccounts(): Flow<List<OpenListAccountEntity>> = items

        override suspend fun accounts(): List<OpenListAccountEntity> = items.value

        override suspend fun byId(id: Long): OpenListAccountEntity? =
            items.value.firstOrNull { it.id == id }

        override suspend fun insert(account: OpenListAccountEntity): Long {
            insertCalls++
            val id = nextId++
            items.value = items.value + account.copy(id = id)
            return id
        }

        override suspend fun update(account: OpenListAccountEntity) {
            items.value = items.value.map { if (it.id == account.id) account else it }
        }

        override suspend fun delete(account: OpenListAccountEntity) {
            items.value = items.value.filterNot { it.id == account.id }
        }

        override suspend fun deleteById(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }

        override suspend fun count(): Int = items.value.size
    }
}
