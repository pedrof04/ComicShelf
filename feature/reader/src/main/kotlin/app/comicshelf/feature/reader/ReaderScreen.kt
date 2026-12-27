package app.comicshelf.feature.reader

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.comicshelf.core.archive.ComicArchive
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/**
 * Leitor (Fase 1): uma página na vertical, duas na horizontal, zoom, miniaturas e progresso.
 * [onPageChanged] é chamado a cada página, para guardar o progresso.
 */
@Composable
fun ReaderScreen(
    archive: ComicArchive,
    title: String,
    openedAtNanos: Long,
    initialPage: Int,
    settingsStore: ReaderSettingsStore,
    onPageChanged: (page: Int, total: Int, finished: Boolean) -> Unit,
    onClose: () -> Unit,
    /** Número seguinte da coleção, sugerido no fim (null se não houver). */
    nextLabel: String? = null,
    onOpenNext: () -> Unit = {},
    onError: (String, Throwable) -> Unit,
) {
    BackHandler(onBack = onClose)
    ImmersiveMode()
    KeepScreenOn()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pageCount = archive.pages.size
    val baseSource = remember(archive) { pageSourceFor(archive) }
    DisposableEffect(baseSource) { onDispose { baseSource.close() } }
    var settings by remember { mutableStateOf(settingsStore.load()) }
    // Ao ligar/desligar o contraste automático, as texturas voltam a ser feitas.
    val source = remember(baseSource, settings.autoContrast) {
        if (settings.autoContrast) AutoContrastSource(baseSource) else baseSource
    }
    val textures = remember(source) { PageTextures(source, scope, onError) }
    val reduceMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val mode = if (reduceMotion) AnimationMode.NONE else settings.animation
    var showControls by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var currentPage by rememberSaveable { mutableIntStateOf(initialPage.coerceIn(0, pageCount - 1)) }
    var firstPageMs by remember { mutableStateOf<Long?>(null) }
    val readyCount by archive.readyCount.collectAsState()

    // Tamanhos das páginas, para detetar páginas duplas já digitalizadas. Começa pela atual.
    LaunchedEffect(textures) {
        val order = (currentPage until pageCount) + (0 until currentPage)
        for (i in order) textures.loadSize(i)
    }
    LaunchedEffect(textures) {
        snapshotFlow { textures.ready.isNotEmpty() }.first { it }
        firstPageMs = (System.nanoTime() - openedAtNanos) / 1_000_000
    }

    fun update(s: ReaderSettings) {
        settings = s
        settingsStore.save(s)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(READER_BACKGROUND))) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.toPx() }.roundToInt()
        val h = with(density) { maxHeight.toPx() }.roundToInt()
        val twoUp = w > h
        val spreads by remember(twoUp) {
            derivedStateOf {
                Spreads.build(List(pageCount) { i -> textures.sizes[i]?.let { it.width.toFloat() / it.height } }, twoUp)
            }
        }
        val step = Spreads.indexOfPage(spreads, currentPage)
        val finished = step == spreads.lastIndex

        // Guarda o progresso a cada página.
        LaunchedEffect(currentPage, finished) { onPageChanged(currentPage, pageCount, finished) }

        LaunchedEffect(step, spreads, w, h, mode, settings.backAlpha) {
            val keep = neededTextures(spreads, step, twoUp, w, h, settings, mode)
            textures.retainOnly(keep)
            keep.forEach(textures::request)
        }

        val onStep: (Int) -> Unit = { i -> spreads.getOrNull(i)?.let { currentPage = it.pages.min() } }
        ReaderPager(
            spreads = spreads,
            current = step,
            twoUp = twoUp,
            onCurrentChange = onStep,
            textures = textures,
            source = source,
            settings = settings,
            mode = mode,
            onCenterTap = {
                showControls = !showControls
                if (!showControls) showSettings = false
            },
        )

        if (spreads.getOrNull(step)?.pages?.any { textures.failedPages[it] == true } == true) {
            Text(
                stringResource(R.string.reader_page_failed),
                color = Color.White,
                modifier = Modifier.align(Alignment.Center).clip(PanelShape).background(Color(0xCC000000)).padding(16.dp),
            )
        }

        if (finished && nextLabel != null && spreads.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.BottomEnd).padding(16.dp).padding(bottom = if (showControls) 130.dp else 0.dp)
                    .clip(PanelShape).background(Color(0xF0111111)).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column {
                    Text(stringResource(R.string.reader_next), color = Color(0xFFBBBBBB), fontSize = 13.sp)
                    Text(nextLabel, color = Color.White, maxLines = 1)
                }
                Button(onClick = onOpenNext) { Text(stringResource(R.string.reader_read_next)) }
            }
        }

        if (showControls) {
            val shown = spreads.getOrNull(step)?.pages.orEmpty().map { it + 1 }
            Column(
                Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0xE6111111)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(title, color = Color.White, maxLines = 1)
                        Text(
                            pageLabel(shown, pageCount) +
                                "  ·  " + archive.format.name +
                                (if (readyCount < pageCount) "  ·  " + stringResource(R.string.reader_ready, readyCount, pageCount) else "") +
                                (firstPageMs?.let { "  ·  " + stringResource(R.string.reader_first_page, it) } ?: ""),
                            color = Color(0xFFBBBBBB),
                            fontSize = 13.sp,
                        )
                    }
                    // Contraste automático: à mão nos controlos.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.reader_auto_contrast), color = Color.White, fontSize = 14.sp)
                        Switch(
                            checked = settings.autoContrast,
                            onCheckedChange = { update(settings.copy(autoContrast = it)) },
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                    OutlinedButton(onClick = { showSettings = !showSettings }) { Text(stringResource(R.string.reader_settings)) }
                    Button(onClick = onClose) { Text(stringResource(R.string.reader_close)) }
                }
            }
            ThumbnailBar(
                pageCount = pageCount,
                currentPages = spreads.getOrNull(step)?.pages.orEmpty(),
                textures = textures,
                onPick = { currentPage = it },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        if (showSettings) {
            val copiedText = stringResource(R.string.tune_copied)
            SettingsPanel(
                settings = settings,
                reduceMotion = reduceMotion,
                onChange = ::update,
                onCopy = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("ComicShelf", settings.toCopyText()))
                    Toast.makeText(context, copiedText, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.align(Alignment.CenterEnd).padding(12.dp),
            )
        }
    }
}

@Composable
private fun pageLabel(shown: List<Int>, total: Int): String =
    if (shown.size > 1) stringResource(R.string.reader_pages_of, shown.first(), shown.last(), total)
    else stringResource(R.string.reader_page_of, shown.firstOrNull() ?: 1, total)

@Composable
private fun ThumbnailBar(
    pageCount: Int,
    currentPages: List<Int>,
    textures: PageTextures,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        listState.scrollToItem(((currentPages.minOrNull() ?: 0) - 3).coerceAtLeast(0))
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth().background(Color(0xE6111111)).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
    ) {
        items(pageCount) { page ->
            LaunchedEffect(page) { textures.requestThumb(page) }
            val selected = page in currentPages
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(width = 64.dp, height = 96.dp)
                        .background(Color(0xFF2A2928))
                        .then(if (selected) Modifier.border(2.dp, Color(0xFFD9452B)) else Modifier)
                        .clickable { onPick(page) },
                ) {
                    textures.thumbs[page]?.let {
                        Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                }
                Text("${page + 1}", color = if (selected) Color.White else Color(0xFF999999), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SettingsPanel(
    settings: ReaderSettings,
    reduceMotion: Boolean,
    onChange: (ReaderSettings) -> Unit,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.width(380.dp).clip(PanelShape).background(Color(0xF0202020)).padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.settings_animation), color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                AnimationMode.PAPER to R.string.animation_paper,
                AnimationMode.SLIDE to R.string.animation_slide,
                AnimationMode.NONE to R.string.animation_none,
            ).forEach { (m, label) ->
                FilterChip(
                    selected = settings.animation == m,
                    onClick = { onChange(settings.copy(animation = m)) },
                    label = { Text(stringResource(label)) },
                )
            }
        }
        if (reduceMotion) Text(stringResource(R.string.settings_reduce_motion), color = Color(0xFFFFCC80), fontSize = 13.sp)

        Text(stringResource(R.string.tune_title), color = Color.White, modifier = Modifier.padding(top = 8.dp))
        LabeledSlider(stringResource(R.string.tune_curvature), settings.curvature, 0f..1f, "%.2f") {
            onChange(settings.copy(curvature = it))
        }
        LabeledSlider(stringResource(R.string.tune_shadow), settings.shadow, 0f..1f, "%.2f") {
            onChange(settings.copy(shadow = it))
        }
        LabeledSlider(stringResource(R.string.tune_duration), settings.durationMs.toFloat(), 150f..900f, "%.0f") {
            onChange(settings.copy(durationMs = it.roundToInt()))
        }
        LabeledSlider(stringResource(R.string.tune_sensitivity), settings.sensitivity, 0.5f..3f, "%.2f") {
            onChange(settings.copy(sensitivity = it))
        }
        LabeledSlider(stringResource(R.string.tune_back), settings.backAlpha, 0f..0.4f, "%.2f") {
            onChange(settings.copy(backAlpha = it))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onCopy) { Text(stringResource(R.string.tune_copy)) }
            OutlinedButton(onClick = { onChange(ReaderSettings(animation = settings.animation, autoContrast = settings.autoContrast)) }) { Text(stringResource(R.string.tune_reset)) }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: String,
    onChange: (Float) -> Unit,
) {
    Column {
        Text("$label: ${String.format(java.util.Locale.ROOT, format, value)}", color = Color(0xFFDDDDDD), fontSize = 14.sp)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

/** Cantos arredondados de todos os painéis sobre a página. */
private val PanelShape = RoundedCornerShape(14.dp)

/** O ecrã não se apaga durante a leitura. */
@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** Esconde as barras do sistema enquanto se lê. */
@Composable
private fun ImmersiveMode() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
