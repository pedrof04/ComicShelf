package app.comicshelf.feature.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.atan2

/**
 * Renderizador próprio: deforma a página com [Canvas.drawBitmapMesh] em torno de um cilindro.
 * Funciona para uma página (folha = ecrã inteiro) e para duas (folha = metade direita, presa na lombada,
 * com a página seguinte real no verso).
 */
internal class CurlMeshPainter(private val cols: Int = 36, private val rows: Int = 44) {
    private val count = (cols + 1) * (rows + 1)
    private val verts = FloatArray(count * 2)
    private val colors = IntArray(count)
    private val point = FloatArray(2)
    private val meshPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun drawFront(canvas: Canvas, bitmap: Bitmap, leaf: RectF, fold: Fold, shading: Float) =
        drawMesh(canvas, bitmap, leaf, fold, back = false, shading)

    fun drawBack(canvas: Canvas, bitmap: Bitmap, leaf: RectF, fold: Fold, shading: Float) =
        drawMesh(canvas, bitmap, leaf, fold, back = true, shading)

    private fun drawMesh(canvas: Canvas, bitmap: Bitmap, leaf: RectF, fold: Fold, back: Boolean, shading: Float) {
        var k = 0
        for (j in 0..rows) {
            val y = leaf.top + leaf.height() * j / rows
            for (i in 0..cols) {
                val u = i.toFloat() / cols
                // No verso a textura está espelhada: quando a folha pousa do outro lado, lê-se direita.
                val x = if (back) leaf.right - u * leaf.width() else leaf.left + u * leaf.width()
                val shade = CurlGeometry.project(x, y, fold, back, point)
                verts[k * 2] = point[0]
                verts[k * 2 + 1] = point[1]
                val s = 1f - (1f - shade) * shading
                val g = (s * 255f).toInt().coerceIn(0, 255)
                colors[k] = Color.rgb(g, g, g)
                k++
            }
        }
        canvas.drawBitmapMesh(bitmap, cols, rows, verts, 0, colors, 0, meshPaint)
    }

    /** Sombra sobre a página de baixo, junto à dobra, do lado já descoberto. */
    fun drawUnderShadow(canvas: Canvas, leaf: RectF, fold: Fold, strength: Float) {
        if (strength <= 0f) return
        val ax = fold.mx + fold.nx * fold.radius
        val ay = fold.my + fold.ny * fold.radius
        val width = leaf.width() * (0.04f + 0.14f * strength) + fold.radius * 0.5f
        val alpha = (strength * 0.75f * 255).toInt().coerceIn(0, 255)
        shadowPaint.shader = LinearGradient(0f, 0f, width, 0f, Color.argb(alpha, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.save()
        canvas.clipRect(leaf)
        canvas.translate(ax, ay)
        canvas.rotate(Math.toDegrees(atan2(fold.ny, fold.nx).toDouble()).toFloat())
        val big = leaf.width() + leaf.height()
        canvas.drawRect(0f, -big, width, big, shadowPaint)
        canvas.restore()
    }
}
