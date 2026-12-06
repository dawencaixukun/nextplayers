package dev.anilbeesetti.nextplayer.core.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One saved OpenList (AList) server.
 *
 * The app used to keep exactly one server in SharedPreferences, which made a second gateway
 * impossible. Each account owns its own root list; the index rows and scan states point back at
 * it through [NetworkIndexEntity.accountId].
 */
@Entity(tableName = "openlist_account")
data class OpenListAccountEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    /** Display name in the gateway switcher; defaults to the host when left blank. */
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "base_url")
    val baseUrl: String,
    @ColumnInfo(name = "username")
    val username: String = "",
    @ColumnInfo(name = "password")
    val password: String = "",
    @ColumnInfo(name = "token")
    val token: String = "",
    /** Newline-separated directory roots the user picked for this account. */
    @ColumnInfo(name = "roots")
    val roots: String = "",
    @ColumnInfo(name = "created_at")
    val createdAt: Long = 0,
)

/** Directory roots of one account as a list; blank lines are ignored. */
fun OpenListAccountEntity.rootList(): List<String> = roots
    .split('\n')
    .map(String::trim)
    .filter { path -> path.isNotEmpty() }
