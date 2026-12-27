package app.comicshelf.feature.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.comicshelf.core.data.ComicShelfData
import app.comicshelf.core.data.IndexState
import app.comicshelf.core.data.PinnedShelf
import app.comicshelf.core.data.SourceEntity
import app.comicshelf.core.data.SourceStatus
import app.comicshelf.core.source.ConnectionResult
import app.comicshelf.core.source.SmbParams
import app.comicshelf.core.source.SmbTester
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import app.comicshelf.core.model.ErrorLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Transferência de um comic para o abrir. [total] em bytes (0 = desconhecido). */
data class Fetching(val title: String, val done: Long, val total: Long)

class LibraryViewModel(private val data: ComicShelfData) : ViewModel() {
    private val library = data.library

    /** null enquanto se carrega o índice pela primeira vez. */
    val model: StateFlow<LibraryModel?> = library.rows()
        .map { LibraryModel.build(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val pins: StateFlow<List<PinnedShelf>> = data.pinnedShelves.pins

    fun togglePin(shelf: Shelf) {
        val m = model.value ?: return
        data.pinnedShelves.set(m.togglePin(pins.value, shelf))
    }

    val sources: StateFlow<List<SourceEntity>?> = library.sources().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val indexState: StateFlow<IndexState?> = library.indexState().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val downloadState: StateFlow<IndexState?> = library.downloadState().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Estado de cada fonte (por id), atualizado ao abrir o menu de ligações. null = a verificar. */
    private val _status = MutableStateFlow<Map<Long, SourceStatus?>>(emptyMap())
    val status: StateFlow<Map<Long, SourceStatus?>> = _status

    /** Transferência em curso para abrir um comic que só está na NAS. */
    private val _fetching = MutableStateFlow<Fetching?>(null)
    val fetching: StateFlow<Fetching?> = _fetching
    private var fetchJob: Job? = null

    init {
        // Ao abrir: procura comics novos ou alterados (só esses são lidos).
        library.startIndexing()
    }

    fun coverFile(item: ComicItem) = library.coverFile(item.fingerprint)

    fun hasAccess(source: SourceEntity) = library.hasAccess(source)

    fun addFolder(uri: Uri) = launchLogged("Adicionar pasta") { library.addLocalFolder(uri) }

    fun removeSource(source: SourceEntity) = launchLogged("Remover fonte") { library.removeSource(source) }

    fun markRead(item: ComicItem) = launchLogged("Marcar como lido") { library.markRead(item.fingerprint, item.row.pageCount) }

    fun markUnread(item: ComicItem) = launchLogged("Marcar como não lido") { library.markUnread(item.fingerprint) }

    fun correct(item: ComicItem, series: String, number: String?) =
        launchLogged("Corrigir série") { library.setOverride(item.fingerprint, series, number) }

    fun resetCorrection(item: ComicItem) = launchLogged("Repor série") { library.clearOverride(item.fingerprint) }

    fun reindex(force: Boolean) = library.startIndexing(force)

    fun refreshStatus(sources: List<SourceEntity>) {
        _status.value = sources.associate { it.id to null }
        sources.forEach { source ->
            viewModelScope.launch {
                val st = runCatching { library.status(source) }.getOrElse { SourceStatus.Error(ConnectionResult.Kind.OTHER) }
                _status.value = _status.value + (source.id to st)
            }
        }
    }

    suspend fun testSmb(params: SmbParams): ConnectionResult = SmbTester.test(params)

    fun addSmb(name: String, params: SmbParams) = launchLogged("Adicionar NAS") { library.addSmbSource(name, params) }

    /** Transfere e fixa (não é apagado para libertar espaço). */
    fun download(items: List<ComicItem>) = library.startDownloads(items.filter { it.remoteOnly || it.downloaded }.map { it.fingerprint })

    fun cancelDownloads() = library.cancelDownloads()

    /** Remove só a cópia transferida da NAS; o original fica intacto. */
    fun removeCopy(item: ComicItem) = launchLogged("Remover cópia") { library.downloads.remove(item.fingerprint) }

    /**
     * Arranja um Uri legível para o comic: pasta do tablet, cópia já transferida, ou transfere da NAS
     * (com progresso em [fetching]). [onReady] corre no fim; [onFailed] se falhar (null = cancelado).
     */
    fun resolve(item: ComicItem, onReady: (Uri) -> Unit, onFailed: (Throwable?) -> Unit) {
        if (fetchJob?.isActive == true) return
        fetchJob = viewModelScope.launch {
            try {
                val uri = library.readableUri(item.row) ?: run {
                    _fetching.value = Fetching(item.displayTitle, 0, 0)
                    val file = library.downloads.download(item.fingerprint) { done, total ->
                        _fetching.value = Fetching(item.displayTitle, done, total)
                    }
                    Uri.fromFile(file)
                }
                _fetching.value = null
                onReady(uri)
            } catch (e: CancellationException) {
                _fetching.value = null
                onFailed(null)
                throw e
            } catch (e: Exception) {
                _fetching.value = null
                ErrorLog.record("Transferir ${item.row.fileName}", e)
                onFailed(e)
            }
        }
    }

    fun cancelFetch() {
        fetchJob?.cancel()
        _fetching.value = null
    }

    private fun launchLogged(what: String, block: suspend () -> Unit) {
        viewModelScope.launch { runCatching { block() }.onFailure { ErrorLog.record(what, it) } }
    }

    class Factory(private val data: ComicShelfData) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = LibraryViewModel(data) as T
    }
}
