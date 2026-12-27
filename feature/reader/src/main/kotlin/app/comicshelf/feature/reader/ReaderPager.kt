package app.comicshelf.feature.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/**
 * Uma virada em curso, sempre representada como a folha do passo [base] a ir para [base] + 1.
 * Andar para trás é a mesma animação ao contrário (o progresso desce de 1 para 0).
 */
private class TurnState {
    var active by mutableStateOf(false)
    var base by mutableIntStateOf(0)
    var progress by mutableFloatStateOf(0f)
    var grabY = 0f
    var tiltY by mutableFloatStateOf(0f)
    var job: Job? = null
    var target = 0f
}

/** Zoom do passo atual: ecrã = conteúdo × [scale] + ([ox], [oy]). */
private class ZoomState {
    var scale by mutableFloatStateOf(1f)
    var ox by mutableFloatStateOf(0f)
    var oy by mutableFloatStateOf(0f)
    var job: Job? = null
    val zoomed get() = scale > 1.01f

    fun reset() {
        job?.cancel()
        scale = 1f; ox = 0f; oy = 0f
    }

    fun clamp(w: Float, h: Float) {
        ox = ox.coerceIn(w - w * scale, 0f)
        oy = oy.coerceIn(h - h * scale, 0f)
    }
}

/** Pedaço da página descodificado com mais detalhe, já posicionado em coordenadas de conteúdo. */
private class HiRes(val step: Int, val dest: RectF, val bitmap: Bitmap)

private enum class Gesture { UNDECIDED, TURN, PAN, PINCH, IGNORE }

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val FLING_VELOCITY = 1200f

/**
 * Leitor: vira páginas (papel, deslizar ou sem animação), zoom com pinça até 5x e duplo toque.
 * Com zoom, arrastar move a imagem e nunca vira a página.
 */
@Composable
fun ReaderPager(
    spreads: List<Spread>,
    current: Int,
    twoUp: Boolean,
    onCurrentChange: (Int) -> Unit,
    textures: PageTextures,
    source: PageSource,
    settings: ReaderSettings,
    mode: AnimationMode,
    onCenterTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val turn = remember { TurnState() }
    val zoom = remember { ZoomState() }
    val painter = remember { CurlMeshPainter() }
    val scope = rememberCoroutineScope()
    var hiRes by remember { mutableStateOf<List<HiRes>>(emptyList()) }
    var hiResRequest by remember { mutableIntStateOf(0) }
    val latestSpreads by rememberUpdatedState(spreads)
    val latestCurrent by rememberUpdatedState(current)
    val latestSettings by rememberUpdatedState(settings)
    val latestMode by rememberUpdatedState(mode)
    val latestOnChange by rememberUpdatedState(onCurrentChange)
    val latestCenterTap by rememberUpdatedState(onCenterTap)
    val latestTwoUp by rememberUpdatedState(twoUp)

    // Uma página nova (ou rodar o tablet) começa sempre ajustada ao ecrã.
    LaunchedEffect(current, twoUp) {
        zoom.reset()
        hiRes = emptyList()
    }

    // Detalhe extra só com zoom: descodifica apenas a parte visível, ao tamanho do ecrã.
    LaunchedEffect(hiResRequest) {
        if (!zoom.zoomed) { hiRes = emptyList(); return@LaunchedEffect }
        delay(120)
        val step = latestCurrent
        val spread = latestSpreads.getOrNull(step) ?: return@LaunchedEffect
        val s = zoom.scale
        val w = textures.screenW.toFloat()
        val h = textures.screenH.toFloat()
        val viewport = RectF(-zoom.ox / s, -zoom.oy / s, (w - zoom.ox) / s, (h - zoom.oy) / s)
        val result = mutableListOf<HiRes>()
        for ((page, box) in pageBoxes(spread, w, h)) {
            val size = textures.sizes[page] ?: continue
            val fit = fitRect(size.width, size.height, box)
            val visible = RectF(fit)
            if (!visible.intersect(viewport)) continue
            val region = RectF(
                (visible.left - fit.left) / fit.width() * size.width,
                (visible.top - fit.top) / fit.height() * size.height,
                (visible.right - fit.left) / fit.width() * size.width,
                (visible.bottom - fit.top) / fit.height() * size.height,
            )
            val outW = (visible.width() * s).toInt().coerceAtLeast(1)
            val outH = (visible.height() * s).toInt().coerceAtLeast(1)
            source.decodeRegion(page, region, outW, outH)?.let { result += HiRes(step, visible, it) }
        }
        if (latestCurrent == step && zoom.zoomed) hiRes = result
    }

    fun finish() {
        val landed = if (turn.progress >= 0.5f) turn.base + 1 else turn.base
        turn.active = false
        turn.job = null
        latestOnChange(landed)
    }

    /** Termina já a virada anterior, para que a nova não tenha de esperar. */
    fun settleRunning() {
        val job = turn.job ?: return
        job.cancel()
        turn.progress = turn.target
        finish()
    }

    fun animateTurnTo(target: Float) {
        turn.target = target
        val from = turn.progress
        val ms = max(60, (latestSettings.durationMs * abs(target - from)).toInt())
        turn.job = scope.launch {
            animate(from, target, animationSpec = tween(ms, easing = FastOutSlowInEasing)) { v, _ -> turn.progress = v }
            finish()
        }
    }

    fun canTurn(forward: Boolean) = if (forward) latestCurrent < latestSpreads.lastIndex else latestCurrent > 0

    fun tapTurn(forward: Boolean, height: Float) {
        if (!canTurn(forward)) return
        val c = latestCurrent
        if (latestMode == AnimationMode.NONE) {
            latestOnChange(if (forward) c + 1 else c - 1)
            return
        }
        turn.base = if (forward) c else c - 1
        turn.progress = if (forward) 0f else 1f
        // Toque: pega-se perto do canto inferior, que levanta primeiro.
        turn.grabY = height * 0.92f
        turn.tiltY = -height * 0.18f
        turn.active = true
        animateTurnTo(if (forward) 1f else 0f)
    }

    fun applyZoom(factor: Float, pan: Offset, centroid: Offset, w: Float, h: Float) {
        val old = zoom.scale
        val new = (old * factor).coerceIn(1f, MAX_ZOOM)
        val k = new / old
        zoom.ox = (zoom.ox - centroid.x) * k + centroid.x + pan.x
        zoom.oy = (zoom.oy - centroid.y) * k + centroid.y + pan.y
        zoom.scale = new
        zoom.clamp(w, h)
    }

    fun toggleZoom(at: Offset, w: Float, h: Float) {
        val fromS = zoom.scale
        val fromX = zoom.ox
        val fromY = zoom.oy
        val toS = if (zoom.zoomed) 1f else DOUBLE_TAP_ZOOM
        val toX = if (toS == 1f) 0f else (at.x - at.x * toS).coerceIn(w - w * toS, 0f)
        val toY = if (toS == 1f) 0f else (at.y - at.y * toS).coerceIn(h - h * toS, 0f)
        zoom.job?.cancel()
        zoom.job = scope.launch {
            animate(0f, 1f, animationSpec = tween(220, easing = FastOutSlowInEasing)) { t, _ ->
                zoom.scale = fromS + (toS - fromS) * t
                zoom.ox = fromX + (toX - fromX) * t
                zoom.oy = fromY + (toY - fromY) * t
            }
            hiResRequest++
        }
    }

    Canvas(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    settleRunning()
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val start = down.position
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var kind = Gesture.UNDECIDED
                    var forward = true
                    var dragDistance = w
                    var lastDx = 0f
                    var allUp = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) { allUp = true; break }
                        if (pressed.size >= 2) {
                            if (kind == Gesture.TURN) turn.active = false
                            kind = Gesture.PINCH
                            applyZoom(event.calculateZoom(), event.calculatePan(), event.calculateCentroid(useCurrent = true), w, h)
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        val change = pressed.first()
                        if (kind == Gesture.PINCH || kind == Gesture.PAN) {
                            if (zoom.zoomed) {
                                val d = change.positionChange()
                                zoom.ox += d.x
                                zoom.oy += d.y
                                zoom.clamp(w, h)
                                change.consume()
                            }
                            continue
                        }
                        if (change.id == down.id) tracker.addPosition(change.uptimeMillis, change.position)
                        val total = change.position - start
                        if (kind == Gesture.UNDECIDED && total.getDistance() > viewConfiguration.touchSlop) {
                            kind = when {
                                zoom.zoomed -> Gesture.PAN
                                abs(total.x) >= abs(total.y) -> {
                                    forward = total.x < 0
                                    if (canTurn(forward)) Gesture.TURN else Gesture.IGNORE
                                }
                                else -> Gesture.IGNORE
                            }
                            if (kind == Gesture.TURN && latestMode != AnimationMode.NONE) {
                                val c = latestCurrent
                                turn.base = if (forward) c else c - 1
                                turn.grabY = start.y
                                turn.progress = if (forward) 0f else 1f
                                turn.active = true
                                dragDistance = if (latestMode == AnimationMode.PAPER) {
                                    val leaf = leafRect(latestSpreads, turn.base, latestTwoUp, w, h).width()
                                    2f * leaf / latestSettings.sensitivity.coerceAtLeast(0.1f)
                                } else {
                                    w
                                }
                            }
                        }
                        when (kind) {
                            Gesture.PAN -> {
                                val d = change.positionChange()
                                zoom.ox += d.x
                                zoom.oy += d.y
                                zoom.clamp(w, h)
                                change.consume()
                            }
                            Gesture.TURN -> {
                                change.consume()
                                lastDx = total.x
                                if (turn.active) {
                                    turn.progress = if (forward) (-total.x / dragDistance).coerceIn(0f, 1f)
                                    else (1f - total.x / dragDistance).coerceIn(0f, 1f)
                                    turn.tiltY = total.y
                                }
                            }
                            else -> Unit
                        }
                    }

                    when (kind) {
                        Gesture.TURN -> {
                            val vx = tracker.calculateVelocity().x
                            if (latestMode == AnimationMode.NONE) {
                                val c = latestCurrent
                                if (forward && (lastDx < -0.12f * w || vx < -FLING_VELOCITY)) latestOnChange(c + 1)
                                if (!forward && (lastDx > 0.12f * w || vx > FLING_VELOCITY)) latestOnChange(c - 1)
                            } else if (turn.active) {
                                val target = when {
                                    vx < -FLING_VELOCITY -> 1f
                                    vx > FLING_VELOCITY -> 0f
                                    turn.progress >= 0.5f -> 1f
                                    else -> 0f
                                }
                                animateTurnTo(target)
                            }
                        }
                        Gesture.PINCH, Gesture.PAN -> {
                            if (zoom.scale < 1.03f) zoom.reset()
                            hiResRequest++
                        }
                        Gesture.UNDECIDED -> if (allUp) {
                            val x = start.x / w
                            val margin = x < 0.3f || x > 0.7f
                            if (!zoom.zoomed && margin) {
                                // Sem zoom, as margens viram logo (sem esperar por um duplo toque).
                                tapTurn(forward = x > 0.7f, height = h)
                            } else {
                                val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                                    awaitFirstDown(requireUnconsumed = false)
                                }
                                if (second != null) {
                                    second.consume()
                                    waitForUpOrCancellation()
                                    toggleZoom(second.position, w, h)
                                } else if (margin) {
                                    tapTurn(forward = x > 0.7f, height = h)
                                } else {
                                    latestCenterTap()
                                }
                            }
                        }
                        Gesture.IGNORE -> Unit
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height
        textures.screenW = w.toInt()
        textures.screenH = h.toInt()
        drawIntoCanvas { composeCanvas ->
            val canvas = composeCanvas.nativeCanvas
            canvas.drawColor(READER_BACKGROUND)
            val list = spreads
            if (list.isEmpty()) return@drawIntoCanvas
            val p = turn.progress
            val turning = turn.active && turn.base in 0 until list.lastIndex && p > 0.001f && p < 0.999f
            when {
                turning && mode == AnimationMode.PAPER ->
                    drawTurn(canvas, painter, list[turn.base], list[turn.base + 1], twoUp, w, h, p, turn, settings, textures)
                turning && mode == AnimationMode.SLIDE ->
                    drawSlide(canvas, list[turn.base], list[turn.base + 1], w, h, p, textures)
                turn.active && turn.base in 0 until list.lastIndex ->
                    drawSpread(canvas, list[if (p >= 0.5f) turn.base + 1 else turn.base], w, h, textures)
                else -> {
                    val step = current.coerceIn(0, list.lastIndex)
                    canvas.save()
                    canvas.translate(zoom.ox, zoom.oy)
                    canvas.scale(zoom.scale, zoom.scale)
                    drawSpread(canvas, list[step], w, h, textures)
                    if (zoom.zoomed) hiRes.forEach { if (it.step == step) canvas.drawBitmap(it.bitmap, null, it.dest, bitmapPaint) }
                    canvas.restore()
                }
            }
        }
    }
}

/** Duas páginas lado a lado viram só a metade direita; tudo o resto vira o ecrã inteiro. */
private fun isHalfLeaf(a: Spread, b: Spread, twoUp: Boolean) = twoUp && a.isPair && b.isPair

private fun leafRect(spreads: List<Spread>, base: Int, twoUp: Boolean, w: Float, h: Float): RectF {
    val a = spreads.getOrNull(base)
    val b = spreads.getOrNull(base + 1)
    return if (a != null && b != null && isHalfLeaf(a, b, twoUp)) RectF(w / 2f, 0f, w, h) else RectF(0f, 0f, w, h)
}

/** Caixa de cada página no ecrã (em coordenadas de conteúdo, sem zoom). */
private fun pageBoxes(spread: Spread, w: Float, h: Float): List<Pair<Int, RectF>> =
    if (spread.full != null) {
        listOf(spread.full to RectF(0f, 0f, w, h))
    } else {
        listOfNotNull(
            spread.left?.let { it to RectF(0f, 0f, w / 2f, h) },
            spread.right?.let { it to RectF(w / 2f, 0f, w, h) },
        )
    }

private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

private fun drawSpread(canvas: Canvas, spread: Spread, w: Float, h: Float, textures: PageTextures) {
    val iw = w.toInt()
    val ih = h.toInt()
    if (spread.full != null) {
        textures.get(TexKey.Page(spread.full, iw, ih))?.let { canvas.drawBitmap(it, 0f, 0f, bitmapPaint) }
    } else {
        val half = iw / 2
        spread.left?.let { p -> textures.get(TexKey.Page(p, half, ih))?.let { canvas.drawBitmap(it, 0f, 0f, bitmapPaint) } }
        spread.right?.let { p -> textures.get(TexKey.Page(p, half, ih))?.let { canvas.drawBitmap(it, half.toFloat(), 0f, bitmapPaint) } }
    }
}

private fun drawSlide(canvas: Canvas, from: Spread, to: Spread, w: Float, h: Float, progress: Float, textures: PageTextures) {
    canvas.save()
    canvas.translate(-progress * w, 0f)
    drawSpread(canvas, from, w, h, textures)
    canvas.restore()
    canvas.save()
    canvas.translate((1f - progress) * w, 0f)
    drawSpread(canvas, to, w, h, textures)
    canvas.restore()
}

/** Textura de uma metade da página dupla; uma página em falta é papel em branco. */
private fun halfTexture(page: Int?, w: Int, h: Int, textures: PageTextures): Bitmap? =
    if (page == null) blankPaper else textures.get(TexKey.Page(page, w, h))

private val blankPaper: Bitmap by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(PAPER) } }

private fun drawTurn(
    canvas: Canvas,
    painter: CurlMeshPainter,
    from: Spread,
    to: Spread,
    twoUp: Boolean,
    w: Float,
    h: Float,
    progress: Float,
    turn: TurnState,
    settings: ReaderSettings,
    textures: PageTextures,
) {
    val iw = w.toInt()
    val ih = h.toInt()
    val half = iw / 2
    val leaf: RectF
    val front: Bitmap?
    val back: Bitmap?
    if (isHalfLeaf(from, to, twoUp)) {
        // Livro aberto: a folha da direita roda na lombada e o verso é a página seguinte real.
        leaf = RectF(w / 2f, 0f, w, h)
        front = halfTexture(from.right, half, ih, textures)
        back = halfTexture(to.left, half, ih, textures)
        from.left?.let { p -> textures.get(TexKey.Page(p, half, ih))?.let { canvas.drawBitmap(it, 0f, 0f, bitmapPaint) } }
        to.right?.let { p -> textures.get(TexKey.Page(p, half, ih))?.let { canvas.drawBitmap(it, w / 2f, 0f, bitmapPaint) } }
    } else {
        leaf = RectF(0f, 0f, w, h)
        front = fullTexture(from, iw, ih, textures)
        val backPage = from.full ?: from.right ?: from.left
        back = backPage?.let { textures.get(TexKey.Back(it, iw, ih, (settings.backAlpha * 100).toInt())) } ?: blankPaper
        drawSpread(canvas, to, w, h, textures)
    }
    if (front == null || back == null) {
        // Texturas ainda a carregar: mostra a página de partida sem animação.
        drawSpread(canvas, from, w, h, textures)
        return
    }
    val maxRadius = settings.curvature * leaf.width() * 0.35f
    val fold = CurlGeometry.fold(leaf.left, leaf.right, turn.grabY, turn.tiltY, progress, maxRadius) ?: return
    painter.drawUnderShadow(canvas, leaf, fold, settings.shadow)
    painter.drawFront(canvas, front, leaf, fold, settings.shadow)
    painter.drawBack(canvas, back, leaf, fold, settings.shadow)
}

private fun fullTexture(spread: Spread, w: Int, h: Int, textures: PageTextures): Bitmap? =
    if (spread.full != null) textures.get(TexKey.Page(spread.full, w, h))
    else textures.get(TexKey.Pair(spread.left, spread.right, w, h))

/** Texturas a preparar para o passo [index] e vizinhos, para a virada não esperar pela descodificação. */
internal fun neededTextures(
    spreads: List<Spread>,
    index: Int,
    twoUp: Boolean,
    w: Int,
    h: Int,
    settings: ReaderSettings,
    mode: AnimationMode,
): Set<TexKey> {
    val keys = LinkedHashSet<TexKey>()
    fun static(s: Spread) {
        if (s.full != null) keys += TexKey.Page(s.full, w, h)
        else listOfNotNull(s.left, s.right).forEach { keys += TexKey.Page(it, w / 2, h) }
    }
    fun turn(a: Spread, b: Spread) {
        if (mode != AnimationMode.PAPER || isHalfLeaf(a, b, twoUp)) return
        keys += if (a.full != null) TexKey.Page(a.full, w, h) else TexKey.Pair(a.left, a.right, w, h)
        (a.full ?: a.right ?: a.left)?.let { keys += TexKey.Back(it, w, h, (settings.backAlpha * 100).toInt()) }
    }
    // A página atual primeiro, depois as seguintes (a direção mais comum) e só então a anterior.
    for (i in listOf(index, index + 1, index - 1, index + 2)) spreads.getOrNull(i)?.let(::static)
    for (i in listOf(index, index - 1)) {
        val a = spreads.getOrNull(i)
        val b = spreads.getOrNull(i + 1)
        if (a != null && b != null) turn(a, b)
    }
    return keys
}
