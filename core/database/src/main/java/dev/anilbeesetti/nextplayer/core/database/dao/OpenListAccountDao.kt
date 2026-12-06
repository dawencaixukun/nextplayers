package dev.anilbeesetti.nextplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import dev.anilbeesetti.nextplayer.core.database.entities.OpenListAccountEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OpenListAccountDao {

    @Query("SELECT * FROM openlist_account ORDER BY created_at, id")
    fun observeAccounts(): Flow<List<OpenListAccountEntity>>

    @Query("SELECT * FROM openlist_account ORDER BY created_at, id")
    suspend fun accounts(): List<OpenListAccountEntity>

    @Query("SELECT * FROM openlist_account WHERE id = :id")
    suspend fun byId(id: Long): OpenListAccountEntity?

    @Insert
    suspend fun insert(account: OpenListAccountEntity): Long

    @Update
    suspend fun update(account: OpenListAccountEntity)

    @Delete
    suspend fun delete(account: OpenListAccountEntity)

    @Query("DELETE FROM openlist_account WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM openlist_account")
    suspend fun count(): Int
}
