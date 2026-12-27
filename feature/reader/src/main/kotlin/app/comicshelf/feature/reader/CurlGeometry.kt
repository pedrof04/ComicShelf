package app.comicshelf.feature.reader

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Linha de dobra de uma folha que vira da direita para a esquerda, presa pela margem esquerda (a lombada).
 * [mx],[my]: ponto na linha de dobra; [nx],[ny]: normal unitária, aponta para o lado livre (a parte que levanta);
 * [radius]: raio do cilindro onde a folha enrola (0 = dobra plana).
 */
data class Fold(val mx: Float, val my: Float, val nx: Float, val ny: Float, val radius: Float)

/** Matemática pura do page curl (sem Android), para se poder testar. */
object CurlGeometry {

    /**
     * Dobra para um avanço [progress] (0 = folha pousada, 1 = folha já do outro lado da lombada).
     * [grabY] é a altura onde se pegou na folha e [tiltY] o desvio vertical do dedo (levanta o canto).
     */
    fun fold(
        leafLeft: Float,
        leafRight: Float,
        grabY: Float,
        tiltY: Float,
        progress: Float,
        maxRadius: Float,
    ): Fold? {
        if (progress <= 0f) return null
        val w = leafRight - leafLeft
        val gx = leafRight
        val travel = 2f * progress * w
        val px = gx - travel
        // O canto levanta-se menos à medida que a folha chega ao fim, para pousar direita.
        val dy = (tiltY * (1f - progress)).coerceIn(-0.6f * travel, 0.6f * travel)
        val py = grabY + dy
        val vx = gx - px
        val vy = grabY - py
        val len = hypot(vx, vy)
        if (len < 1e-3f) return null
        val radius = maxRadius * min(1f, 3f * (1f - progress))
        return Fold((gx + px) / 2f, (grabY + py) / 2f, vx / len, vy / len, radius)
    }

    /**
     * Projeta o ponto (x, y) da folha depois de enrolada.
     * @param back `true` para a face de trás (só visível depois de meia volta no cilindro).
     * @return sombreamento 0..1 (1 = sem escurecer); a posição fica em out[0], out[1].
     */
    fun project(x: Float, y: Float, f: Fold, back: Boolean, out: FloatArray): Float {
        val d = (x - f.mx) * f.nx + (y - f.my) * f.ny
        val r = f.radius
        val halfArc = (PI * r / 2).toFloat()
        val arc = (PI * r).toFloat()
        val dp: Float
        val shade: Float
        if (!back) {
            if (d <= 0f) {
                dp = d; shade = 1f
            } else if (r <= 0f) {
                dp = 0f; shade = 1f
            } else {
                val dd = min(d, halfArc)
                dp = r * sin(dd / r)
                val t = dd / halfArc
                shade = 1f - 0.45f * t * t
            }
        } else {
            if (r <= 0f) {
                dp = if (d > 0f) -d else 0f
                shade = 1f
            } else if (d < halfArc) {
                dp = r; shade = 0.8f
            } else if (d < arc) {
                dp = r * sin(d / r)
                shade = 0.8f + 0.2f * (d - halfArc) / halfArc
            } else {
                dp = -(d - arc); shade = 1f
            }
        }
        // Tira-se a componente normal original (d) e põe-se a projetada (dp).
        out[0] = x + f.nx * (dp - d)
        out[1] = y + f.ny * (dp - d)
        return shade
    }
}
