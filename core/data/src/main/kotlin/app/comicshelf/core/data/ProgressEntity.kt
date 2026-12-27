package app.comicshelf.core.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

@Entity(tableName = "reading_progress")
internal data class ProgressEntity(
    @PrimaryKey val fingerprint: String,
    val page: Int,
    val total: Int,
    val finished: Boolean,
    /** Milissegundos UTC. */
    val updatedAt: Long,
    val deviceId: String,
)

@Dao
internal interface ProgressDao {
    @Query("SELECT * FROM reading_progress WHERE fingerprint = :fingerprint")
    suspend fun get(fingerprint: String): ProgressEntity?

    @Upsert
    suspend fun upsert(entity: ProgressEntity)

    @Query("SELECT * FROM reading_progress")
    suspend fun all(): List<ProgressEntity>

    @Query("DELETE FROM reading_progress WHERE fingerprint = :fingerprint")
    suspend fun delete(fingerprint: String)
}
