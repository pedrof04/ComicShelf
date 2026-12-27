package app.comicshelf

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import app.comicshelf.core.archive.ComicArchive
import app.comicshelf.core.archive.ComicArchives
import app.comicshelf.core.data.ComicShelfData
import app.comicshelf.core.model.ErrorLog
import android.net.Uri
import app.comicshelf.feature.library.ComicItem
import app.comicshelf.feature.library.FetchingDialog
import app.comicshelf.feature.library.LibraryScreen
import app.comicshelf.feature.library.LibraryViewModel
import app.comicshelf.feature.library.ShelfScreen
import app.comicshelf.feature.reader.ReaderScreen
import app.comicshelf.feature.reader.ReaderSettingsStore
import kotlinx.coroutines.launch

/** Comic aberto no leitor. [next] é o número seguinte da coleção, se houver. */
class OpenComic(
    val archive: ComicArchive,
    val title: String,
    val openedAtNanos: Long,
    val fingerprint: String,
    val initialPage: Int,
    val next: ComicItem?,
)

private sealed interface Screen {
    data object Library : Screen
    data class Shelf(val key: String) : Screen
    data object Settings : Screen
}

class MainActivity : ComponentActivity() {
    private val data by lazy { ComicShelfData.get(this) }
    private val libraryVm by lazy { ViewModelProvider(this, LibraryViewModel.Factory(data))[LibraryViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A barra de cima é sempre preta: ícones claros na barra de estado, em qualquer tema.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        val settingsStore = ReaderSettingsStore(this)
        val themeStore = ThemeStore(this)
        setContent {
            var themeMode by remember { mutableStateOf(themeStore.mode) }
            AppTheme(themeMode) {
                var screen by remember { mutableStateOf<Screen>(Screen.Library) }
                var open by remember { mutableStateOf<OpenComic?>(null) }
                var opening by remember { mutableStateOf(false) }
                // Guarda o scroll da biblioteca (e de cada linha) enquanto o leitor está aberto.
                val saveable = rememberSaveableStateHolder()

                fun openItem(item: ComicItem) {
                    if (opening) return
                    opening = true
                    // Pasta do tablet ou cópia já transferida; se só estiver na NAS, transfere primeiro (com progresso).
                    libraryVm.resolve(
                        item,
                        onReady = { uri ->
                            lifecycleScope.launch {
                                try {
                                    open = openFromLibrary(item, uri)
                                } catch (e: Exception) {
                                    ErrorLog.record("Abrir ${item.row.fileName}", e)
                                    Toast.makeText(this@MainActivity, getString(R.string.open_failed, item.displayTitle), Toast.LENGTH_LONG).show()
                                } finally {
                                    opening = false
                                }
                            }
                        },
                        onFailed = { e ->
                            opening = false
                            if (e != null) {
                                Toast.makeText(this@MainActivity, getString(R.string.fetch_failed, item.displayTitle), Toast.LENGTH_LONG).show()
                            }
                        },
                    )
                }

                val current = open
                if (current != null) {
                    ReaderScreen(
                        archive = current.archive,
                        title = current.title,
                        openedAtNanos = current.openedAtNanos,
                        initialPage = current.initialPage,
                        settingsStore = settingsStore,
                        onPageChanged = { page, total, finished ->
                            // lifecycleScope: a gravação termina mesmo que o leitor feche logo a seguir.
                            lifecycleScope.launch {
                                runCatching { data.progress.save(current.fingerprint, page, total, finished) }
                                    .onFailure { ErrorLog.record("Guardar progresso", it) }
                            }
                        },
                        onClose = {
                            current.archive.close()
                            open = null
                        },
                        onError = { where, e -> ErrorLog.record(where, e) },
                        nextLabel = current.next?.displayTitle,
                        onOpenNext = {
                            val next = current.next
                            current.archive.close()
                            open = null
                            if (next != null) openItem(next)
                        },
                    )
                } else {
                    FetchingDialog(libraryVm)
                    when (val s = screen) {
                        Screen.Library -> saveable.SaveableStateProvider("library") {
                            LibraryScreen(
                                vm = libraryVm,
                                onOpen = ::openItem,
                                onOpenShelf = { screen = Screen.Shelf(it) },
                                onSettings = { screen = Screen.Settings },
                            )
                        }
                        is Screen.Shelf -> saveable.SaveableStateProvider("shelf:${s.key}") {
                            ShelfScreen(libraryVm, s.key, onOpen = ::openItem, onBack = { screen = Screen.Library })
                        }
                        Screen.Settings -> SettingsScreen(
                            progress = data.progress,
                            downloads = data.library.downloads,
                            backup = data.backup,
                            onOpened = { open = it },
                            onReindex = { libraryVm.reindex(force = true); screen = Screen.Library },
                            onBack = { screen = Screen.Library },
                            themeMode = themeMode,
                            onThemeMode = { themeMode = it; themeStore.mode = it },
                        )
                    }
                }
            }
        }
    }

    private suspend fun openFromLibrary(item: ComicItem, uri: Uri): OpenComic {
        val start = System.nanoTime()
        val archive = ComicArchives.open(this, uri)
        val saved = runCatching { data.progress.get(item.fingerprint) }.getOrNull()
        // Um comic lido até ao fim volta a abrir na capa.
        val page = saved?.takeIf { !it.finished }?.page ?: 0
        val next = libraryVm.model.value?.next(item.fingerprint)
        return OpenComic(archive, item.displayTitle, start, item.fingerprint, page, next)
    }
}
