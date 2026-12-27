package app.comicshelf.feature.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.comicshelf.core.data.LibraryRepository
import app.comicshelf.core.data.SourceEntity
import app.comicshelf.core.data.SourceStatus

internal val BarBlack = Color(0xFF111111)
internal val Accent = Color(0xFFD9452B)
internal val MenuShape = RoundedCornerShape(14.dp)
internal val Condensed = FontFamily(Font(R.font.barlow_condensed_semibold))

private enum class Mode { SERIES, AZ }

/**
 * Biblioteca: uma linha por coleção, cada uma com scroll horizontal próprio, e "Continuar a ler" no topo.
 * O scroll de cada linha fica guardado (quem chama envolve isto num SaveableStateProvider).
 */
@Composable
fun LibraryScreen(
    vm: LibraryViewModel,
    onOpen: (ComicItem) -> Unit,
    onOpenShelf: (String) -> Unit,
    onSettings: () -> Unit,
) {
    val model by vm.model.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val indexState by vm.indexState.collectAsStateWithLifecycle()
    val downloadState by vm.downloadState.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    var addingNas by remember { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(Mode.SERIES) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSources by remember { mutableStateOf(false) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addFolder(uri)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Barra preta.
        Row(
            Modifier.fillMaxWidth().background(BarBlack).safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModeToggle(mode) { mode = it }
            SearchField(query, { query = it }, Modifier.weight(1f))
            val last = model?.continueReading?.firstOrNull()
            IconButton(onClick = { last?.let(onOpen) }, enabled = last != null) {
                Icon(painterResource(R.drawable.ic_book), stringResource(R.string.lib_continue_last), tint = if (last != null) Color.White else Color.Gray)
            }
            Box {
                IconButton(onClick = { showSources = true; vm.refreshStatus(sources.orEmpty()) }) {
                    Icon(painterResource(R.drawable.ic_cloud), stringResource(R.string.lib_sources), tint = Color.White)
                }
                DropdownMenu(expanded = showSources, onDismissRequest = { showSources = false }, shape = MenuShape) {
                    SourcesPanel(
                        sources = sources.orEmpty(),
                        status = status,
                        onRemove = vm::removeSource,
                        onAddFolder = { showSources = false; pickFolder.launch(null) },
                        onAddNas = { showSources = false; addingNas = true },
                    )
                }
            }
            IconButton(onClick = onSettings) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.lib_settings), tint = Color.White)
            }
        }

        indexState?.let { s ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(
                    if (s.total > 0) stringResource(R.string.lib_indexing, s.done, s.total) else stringResource(R.string.lib_indexing_start),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (s.total > 0) LinearProgressIndicator(progress = { s.done.toFloat() / s.total }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }

        downloadState?.let { s ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (s.total > 0) stringResource(R.string.lib_downloading, s.done + 1, s.total) else stringResource(R.string.lib_downloading_start),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (s.total > 0) LinearProgressIndicator(progress = { s.done.toFloat() / s.total }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
                TextButton(onClick = vm::cancelDownloads) { Text(stringResource(R.string.cancel)) }
            }
        }

        val m = model
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Na horizontal cabem ~4,4 capas por linha (a última cortada, para se ver que há mais).
            val perRow = if (maxWidth > maxHeight) 4.4f else 3.3f
            val coverWidth = (maxWidth - 32.dp - 12.dp * perRow.toInt()) / perRow
            when {
                m == null || sources == null -> Centered(stringResource(R.string.lib_loading))
                sources!!.isEmpty() -> EmptyLibrary(onChoose = { pickFolder.launch(null) }, onAddNas = { addingNas = true })
                query.isNotBlank() -> {
                    val results = remember(m, query) { m.search(query) }
                    if (results.isEmpty()) Centered(stringResource(R.string.lib_no_results))
                    else ComicGrid(results, coverWidth, vm, onOpen, withSeries = true)
                }
                mode == Mode.AZ -> ComicGrid(m.all, coverWidth, vm, onOpen, withSeries = true)
                else -> Shelves(m, coverWidth, vm, onOpen, onOpenShelf)
            }
        }
    }
    if (addingNas) SmbDialog(vm) { addingNas = false }
}

@Composable
private fun ModeToggle(mode: Mode, onMode: (Mode) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF2A2A2A)),
    ) {
        listOf(Mode.AZ to R.string.lib_mode_az, Mode.SERIES to R.string.lib_mode_series).forEach { (m, label) ->
            val selected = m == mode
            Text(
                stringResource(label).uppercase(),
                color = if (selected) Color.Black else Color.White,
                fontFamily = Condensed,
                fontSize = 18.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (selected) Color.White else Color.Transparent)
                    .clickable { onMode(m) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.widthIn(max = 480.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF2A2A2A)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_search), null, tint = Color(0xFFAAAAAA), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(stringResource(R.string.lib_search), color = Color(0xFF888888), fontSize = 16.sp)
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Shelves(
    model: LibraryModel,
    coverWidth: Dp,
    vm: LibraryViewModel,
    onOpen: (ComicItem) -> Unit,
    onOpenShelf: (String) -> Unit,
) {
    val pins by vm.pins.collectAsStateWithLifecycle()
    val pinned = remember(model, pins) { model.pinned(pins) }
    val rest = remember(model, pinned) { model.shelves - pinned.toSet() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 12.dp)) {
        if (model.continueReading.isNotEmpty()) {
            item(key = "continue") {
                ShelfRow(stringResource(R.string.lib_continue_reading), model.continueReading, coverWidth, vm, onOpen, onTitle = null, useFullTitle = true)
            }
        }
        // Afixadas primeiro, logo abaixo de "Continuar a ler"; as outras seguem por ordem alfabética.
        items(pinned + rest, key = { it.key }) { shelf ->
            val title = if (shelf.ranges.isEmpty()) shelf.name else "${shelf.name} ${shelf.ranges}"
            ShelfRow(
                title, shelf.items, coverWidth, vm, onOpen,
                onTitle = { onOpenShelf(shelf.key) },
                useFullTitle = false,
                pinned = shelf in pinned,
                onTogglePin = { vm.togglePin(shelf) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfRow(
    title: String,
    items: List<ComicItem>,
    coverWidth: Dp,
    vm: LibraryViewModel,
    onOpen: (ComicItem) -> Unit,
    onTitle: (() -> Unit)?,
    useFullTitle: Boolean,
    pinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.padding(bottom = 18.dp)) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = if (onTitle != null) {
                    Modifier.combinedClickable(onClick = onTitle, onLongClick = onTogglePin?.let { { menu = true } })
                } else {
                    Modifier
                },
            ) {
                if (pinned) {
                    Icon(
                        painterResource(R.drawable.ic_pin),
                        stringResource(R.string.shelf_pinned),
                        tint = Accent,
                        modifier = Modifier.padding(end = 6.dp).size(20.dp),
                    )
                }
                Text(
                    title.uppercase(),
                    fontFamily = Condensed,
                    fontSize = 24.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onTogglePin != null) {
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = MenuShape) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (pinned) R.string.shelf_unpin else R.string.shelf_pin)) },
                        onClick = { menu = false; onTogglePin() },
                    )
                }
            }
        }
        // rememberLazyListState é guardável: cada linha lembra a sua posição ao voltar do leitor.
        val state = rememberLazyListState()
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { it.fingerprint }) { item ->
                CoverCard(item, coverWidth, vm, onOpen, if (useFullTitle) item.displayTitle else item.shortLabel)
            }
        }
    }
}

@Composable
internal fun ComicGrid(
    items: List<ComicItem>,
    coverWidth: Dp,
    vm: LibraryViewModel,
    onOpen: (ComicItem) -> Unit,
    withSeries: Boolean,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(coverWidth),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(items, key = { it.fingerprint }) { item ->
            CoverCard(item, null, vm, onOpen, if (withSeries) item.displayTitle else item.shortLabel)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CoverCard(item: ComicItem, width: Dp?, vm: LibraryViewModel, onOpen: (ComicItem) -> Unit, label: String) {
    var menu by remember { mutableStateOf(false) }
    var correcting by remember { mutableStateOf(false) }
    Column(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(3.dp))
                .combinedClickable(onClick = { onOpen(item) }, onLongClick = { menu = true }),
        ) {
            CoverImage(vm.coverFile(item), Modifier.fillMaxSize().alpha(if (item.state == ReadState.READ) 0.55f else 1f))
            when (item.state) {
                ReadState.READING -> Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66000000))) {
                    Box(Modifier.fillMaxWidth(item.progress.coerceIn(0.02f, 1f)).height(4.dp).background(Accent))
                }
                ReadState.READ -> Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).clip(CircleShape).background(BarBlack),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ic_check), stringResource(R.string.lib_read), tint = Color.White, modifier = Modifier.size(18.dp)) }
                ReadState.UNREAD -> Unit
            }
            if (item.remoteOnly) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(6.dp).size(26.dp).clip(CircleShape).background(Color(0xCC111111)),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.ic_cloud), stringResource(R.string.lib_only_nas), tint = Color.White, modifier = Modifier.size(16.dp)) }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = MenuShape) {
                if (item.state == ReadState.READ) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.menu_mark_unread)) }, onClick = { menu = false; vm.markUnread(item) })
                } else {
                    DropdownMenuItem(text = { Text(stringResource(R.string.menu_mark_read)) }, onClick = { menu = false; vm.markRead(item) })
                }
                if (item.remoteOnly) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.menu_download)) }, onClick = { menu = false; vm.download(listOf(item)) })
                }
                if (item.downloaded && item.row.downloadPinned != true) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.menu_keep)) }, onClick = { menu = false; vm.download(listOf(item)) })
                }
                if (item.downloaded) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.menu_remove_copy)) }, onClick = { menu = false; vm.removeCopy(item) })
                }
                DropdownMenuItem(text = { Text(stringResource(R.string.menu_correct)) }, onClick = { menu = false; correcting = true })
            }
        }
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
    if (correcting) CorrectionDialog(item, vm) { correcting = false }
}

@Composable
private fun CorrectionDialog(item: ComicItem, vm: LibraryViewModel, onDismiss: () -> Unit) {
    var series by remember { mutableStateOf(item.row.overrideSeries ?: item.shelfName) }
    var number by remember { mutableStateOf(item.number.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.correct_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.correct_file, item.row.fileName), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(series, { series = it }, label = { Text(stringResource(R.string.correct_series)) }, singleLine = true)
                OutlinedTextField(number, { number = it }, label = { Text(stringResource(R.string.correct_number)) }, singleLine = true)
            }
        },
        confirmButton = {
            Button(enabled = series.isNotBlank(), onClick = { vm.correct(item, series, number); onDismiss() }) { Text(stringResource(R.string.correct_save)) }
        },
        dismissButton = {
            Row {
                if (item.row.overrideSeries != null) {
                    TextButton(onClick = { vm.resetCorrection(item); onDismiss() }) { Text(stringResource(R.string.correct_reset)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@Composable
private fun SourcesPanel(
    sources: List<SourceEntity>,
    status: Map<Long, SourceStatus?>,
    onRemove: (SourceEntity) -> Unit,
    onAddFolder: () -> Unit,
    onAddNas: () -> Unit,
) {
    var confirm by remember { mutableStateOf<SourceEntity?>(null) }
    Column(Modifier.width(360.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.sources_connected).uppercase(), fontFamily = Condensed, fontSize = 18.sp)
        if (sources.isEmpty()) Text(stringResource(R.string.sources_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        sources.forEach { s ->
            val st = status[s.id]
            val isNas = s.type == LibraryRepository.TYPE_SMB
            val (label, color) = when (st) {
                null -> stringResource(R.string.sources_checking) to MaterialTheme.colorScheme.onSurfaceVariant
                SourceStatus.Connected -> stringResource(R.string.sources_ok) to Color(0xFF2E7D32)
                SourceStatus.Offline -> stringResource(R.string.sources_offline) to Color(0xFF8A6D00)
                SourceStatus.PasswordLost -> stringResource(R.string.sources_password_lost) to Accent
                is SourceStatus.Error ->
                    (if (isNas) stringResource(st.kind.messageRes()) else stringResource(R.string.sources_folder_no_access)) to Accent
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(if (isNas) R.drawable.ic_cloud else R.drawable.ic_book),
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 10.dp).size(20.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(label, fontSize = 13.sp, color = color)
                }
                TextButton(onClick = { confirm = s }) { Text(stringResource(R.string.sources_remove)) }
            }
        }
        HorizontalDivider()
        Text(stringResource(R.string.sources_add).uppercase(), fontFamily = Condensed, fontSize = 18.sp)
        TextButton(onClick = onAddFolder) { Text(stringResource(R.string.sources_add_folder)) }
        TextButton(onClick = onAddNas) { Text(stringResource(R.string.sources_add_nas)) }
    }
    confirm?.let { s ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.sources_remove_title, s.name)) },
            text = {
                Text(stringResource(if (s.type == LibraryRepository.TYPE_SMB) R.string.sources_remove_nas_text else R.string.sources_remove_text))
            },
            confirmButton = { Button(onClick = { onRemove(s); confirm = null }) { Text(stringResource(R.string.sources_remove)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun EmptyLibrary(onChoose: () -> Unit, onAddNas: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.lib_empty_title).uppercase(), fontFamily = Condensed, fontSize = 32.sp)
        Text(stringResource(R.string.lib_empty_text), modifier = Modifier.widthIn(max = 520.dp).padding(vertical = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onChoose) { Text(stringResource(R.string.lib_choose_folder)) }
            OutlinedButton(onClick = onAddNas) { Text(stringResource(R.string.sources_add_nas)) }
        }
    }
}

@Composable
internal fun Centered(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}
