package app.comicshelf.core.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Uma fonte de comics: por agora, uma pasta do tablet (SAF). [config] é o Uri da árvore. */
@Entity(tableName = "sources")
data class SourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val name: String,
    val config: String,
    val addedAt: Long,
)

/** Um comic, identificado pelo conteúdo. Os campos `parsed*` vêm do nome; os `info*` do ComicInfo.xml. */
@Entity(tableName = "comics")
data class ComicEntity(
    @PrimaryKey val fingerprint: String,
    val fileName: String,
    val folderName: String,
    val parsedSeries: String,
    val parsedNumber: String?,
    val parsedVolume: Int?,
    val parsedYear: Int?,
    val parsedTitle: String?,
    val infoSeries: String?,
    val infoNumber: String?,
    val infoVolume: Int?,
    val infoTitle: String?,
    val pageCount: Int,
    val format: String,
    val addedAt: Long,
    @ColumnInfo(defaultValue = "0") val parserVersion: Int,
)

/** Onde está um comic. O mesmo comic pode estar em várias fontes (tablet e NAS). */
@Entity(
    tableName = "locations",
    primaryKeys = ["sourceId", "path"],
    indices = [Index("fingerprint")],
)
data class LocationEntity(
    val sourceId: Long,
    val path: String,
    val fingerprint: String,
    val size: Long,
    val modified: Long,
    /** Pasta onde está: cada subpasta é uma coleção. Vazio = ainda por preencher (BD v2). */
    @ColumnInfo(defaultValue = "") val folderId: String = "",
    @ColumnInfo(defaultValue = "") val folderName: String = "",
    @ColumnInfo(defaultValue = "0") val inRoot: Boolean = false,
)

/** Série e número corrigidos à mão; ligam-se ao fingerprint e têm prioridade sobre tudo. */
@Entity(tableName = "manual_overrides")
data class ManualOverrideEntity(
    @PrimaryKey val fingerprint: String,
    val series: String,
    val number: String?,
    val updatedAt: Long,
)

/** Cópia de um comic da NAS transferida para o tablet (em `filesDir/downloads`). */
@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val fingerprint: String,
    val fileName: String,
    val size: Long,
    /** Mantida à mão: nunca é apagada para libertar espaço. */
    val pinned: Boolean,
    val downloadedAt: Long,
    val lastOpenedAt: Long,
)

/** Onde ir buscar um comic à NAS. */
data class RemoteLocation(val sourceId: Long, val path: String, val size: Long, val config: String)

/** Linha da biblioteca: comic + correção + progresso + a melhor localização (prefere a do tablet). */
data class LibraryRow(
    val fingerprint: String,
    val fileName: String,
    val parsedSeries: String,
    val parsedNumber: String?,
    val parsedVolume: Int?,
    val parsedYear: Int?,
    val parsedTitle: String?,
    val infoSeries: String?,
    val infoNumber: String?,
    val infoVolume: Int?,
    val infoTitle: String?,
    val pageCount: Int,
    val overrideSeries: String?,
    val overrideNumber: String?,
    val progressPage: Int?,
    val progressTotal: Int?,
    val progressFinished: Boolean?,
    val progressUpdatedAt: Long?,
    val sourceId: Long,
    val path: String,
    val sourceConfig: String,
    val folderId: String,
    val folderName: String,
    val inRoot: Boolean,
    /** Existe numa pasta do tablet. */
    val hasLocal: Boolean,
    /** Cópia transferida da NAS (nome do ficheiro em `downloads`), se houver. */
    val downloadFile: String?,
    val downloadPinned: Boolean?,
)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM sources ORDER BY name")
    fun sources(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources")
    suspend fun allSources(): List<SourceEntity>

    @Insert
    suspend fun insertSource(source: SourceEntity): Long

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun deleteSource(id: Long)

    @Query("DELETE FROM locations WHERE sourceId = :sourceId")
    suspend fun deleteLocationsOf(sourceId: Long)

    @Query("SELECT * FROM locations WHERE sourceId = :sourceId")
    suspend fun locationsOf(sourceId: Long): List<LocationEntity>

    @Upsert
    suspend fun upsertLocation(location: LocationEntity)

    @Query("DELETE FROM locations WHERE sourceId = :sourceId AND path = :path")
    suspend fun deleteLocation(sourceId: Long, path: String)

    @Query("SELECT * FROM comics WHERE fingerprint = :fingerprint")
    suspend fun comic(fingerprint: String): ComicEntity?

    @Upsert
    suspend fun upsertComic(comic: ComicEntity)

    @Query("SELECT * FROM comics WHERE parserVersion < :version")
    suspend fun comicsParsedBefore(version: Int): List<ComicEntity>

    @Query("SELECT * FROM manual_overrides WHERE fingerprint = :fingerprint")
    suspend fun override(fingerprint: String): ManualOverrideEntity?

    @Query("SELECT * FROM manual_overrides")
    suspend fun allOverrides(): List<ManualOverrideEntity>

    @Upsert
    suspend fun upsertOverride(o: ManualOverrideEntity)

    @Query("DELETE FROM manual_overrides WHERE fingerprint = :fingerprint")
    suspend fun deleteOverride(fingerprint: String)

    /** Só comics com pelo menos uma localização numa fonte que ainda existe. */
    @Query(
        """
        SELECT c.fingerprint, c.fileName, c.parsedSeries, c.parsedNumber, c.parsedVolume, c.parsedYear, c.parsedTitle,
               c.infoSeries, c.infoNumber, c.infoVolume, c.infoTitle, c.pageCount,
               o.series AS overrideSeries, o.number AS overrideNumber,
               p.page AS progressPage, p.total AS progressTotal, p.finished AS progressFinished, p.updatedAt AS progressUpdatedAt,
               l.sourceId AS sourceId, l.path AS path, s.config AS sourceConfig,
               l.folderId AS folderId, l.folderName AS folderName, l.inRoot AS inRoot,
               EXISTS(SELECT 1 FROM locations l3 JOIN sources s3 ON s3.id = l3.sourceId
                      WHERE l3.fingerprint = c.fingerprint AND s3.type = 'local') AS hasLocal,
               d.fileName AS downloadFile, d.pinned AS downloadPinned
        FROM comics c
        JOIN locations l ON l.rowid = (
            SELECT l2.rowid FROM locations l2 JOIN sources s2 ON s2.id = l2.sourceId
            WHERE l2.fingerprint = c.fingerprint
            ORDER BY CASE s2.type WHEN 'local' THEN 0 ELSE 1 END LIMIT 1)
        JOIN sources s ON s.id = l.sourceId
        LEFT JOIN manual_overrides o ON o.fingerprint = c.fingerprint
        LEFT JOIN reading_progress p ON p.fingerprint = c.fingerprint
        LEFT JOIN downloads d ON d.fingerprint = c.fingerprint
        """,
    )
    fun library(): Flow<List<LibraryRow>>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun source(id: Long): SourceEntity?

    @Query(
        """
        SELECT l.sourceId, l.path, l.size, s.config FROM locations l JOIN sources s ON s.id = l.sourceId
        WHERE l.fingerprint = :fingerprint AND s.type = 'smb' LIMIT 1
        """,
    )
    suspend fun remoteLocation(fingerprint: String): RemoteLocation?

    @Query(
        """
        SELECT l.path FROM locations l JOIN sources s ON s.id = l.sourceId
        WHERE l.fingerprint = :fingerprint AND s.type = 'local' LIMIT 1
        """,
    )
    suspend fun localPath(fingerprint: String): String?

    @Query(
        """
        SELECT s.config FROM locations l JOIN sources s ON s.id = l.sourceId
        WHERE l.fingerprint = :fingerprint AND s.type = 'local' LIMIT 1
        """,
    )
    suspend fun localTree(fingerprint: String): String?

    @Query("SELECT * FROM downloads WHERE fingerprint = :fingerprint")
    suspend fun download(fingerprint: String): DownloadEntity?

    @Query("SELECT fingerprint FROM downloads WHERE fingerprint NOT IN (SELECT fingerprint FROM locations)")
    suspend fun orphanDownloads(): List<String>

    @Query("SELECT * FROM downloads")
    suspend fun allDownloads(): List<DownloadEntity>

    @Query("SELECT * FROM downloads")
    fun downloadsFlow(): Flow<List<DownloadEntity>>

    @Upsert
    suspend fun upsertDownload(d: DownloadEntity)

    @Query("DELETE FROM downloads WHERE fingerprint = :fingerprint")
    suspend fun deleteDownload(fingerprint: String)
}
