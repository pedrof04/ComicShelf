package app.comicshelf.core.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProgressEntity::class,
        SourceEntity::class,
        ComicEntity::class,
        LocationEntity::class,
        ManualOverrideEntity::class,
        DownloadEntity::class,
    ],
    version = 4,
    exportSchema = true,
    // Só acrescentam tabelas e colunas: o progresso fica sempre intacto.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
internal abstract class ComicShelfDatabase : RoomDatabase() {
    abstract fun progressDao(): ProgressDao
    abstract fun libraryDao(): LibraryDao

    companion object {
        // Nunca usar fallbackToDestructiveMigration: apagaria o progresso de leitura.
        fun create(context: Context): ComicShelfDatabase =
            Room.databaseBuilder(context, ComicShelfDatabase::class.java, "comicshelf.db").build()
    }
}
