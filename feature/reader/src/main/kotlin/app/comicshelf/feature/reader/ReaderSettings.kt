package app.comicshelf.feature.reader

import android.content.Context
import java.util.Locale

/** Como se vira a página. Com "reduzir animações" ligado no sistema, usa-se sempre [NONE]. */
enum class AnimationMode { PAPER, SLIDE, NONE }

data class ReaderSettings(
    val animation: AnimationMode = AnimationMode.PAPER,
    /** 0 = dobra plana; 1 = enrolamento largo. */
    val curvature: Float = 0.45f,
    /** Intensidade da sombra e do sombreamento da curva. */
    val shadow: Float = 0.5f,
    /** Duração de uma virada completa disparada por toque. */
    val durationMs: Int = 350,
    /** Mais alto = basta arrastar menos para virar a página. */
    val sensitivity: Float = 1.6f,
    /** Uma página: quanto da imagem se vê no verso (papel claro). */
    val backAlpha: Float = 0.12f,
    /** Estica os níveis de digitalizações desbotadas. */
    val autoContrast: Boolean = false,
) {
    fun toCopyText(): String = String.format(
        Locale.ROOT,
        "animation=%s curvature=%.2f shadow=%.2f durationMs=%d sensitivity=%.2f backAlpha=%.2f",
        animation, curvature, shadow, durationMs, sensitivity, backAlpha,
    )
}

class ReaderSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("curl_settings", Context.MODE_PRIVATE)

    fun load(): ReaderSettings {
        val d = ReaderSettings()
        return ReaderSettings(
            animation = runCatching { AnimationMode.valueOf(prefs.getString("animation", d.animation.name)!!) }.getOrDefault(d.animation),
            curvature = prefs.getFloat("curvature", d.curvature),
            shadow = prefs.getFloat("shadow", d.shadow),
            durationMs = prefs.getInt("durationMs", d.durationMs),
            sensitivity = prefs.getFloat("sensitivity", d.sensitivity),
            backAlpha = prefs.getFloat("backAlpha", d.backAlpha),
            autoContrast = prefs.getBoolean("autoContrast", d.autoContrast),
        )
    }

    fun save(s: ReaderSettings) {
        prefs.edit()
            .remove("engine")
            .putString("animation", s.animation.name)
            .putFloat("curvature", s.curvature)
            .putFloat("shadow", s.shadow)
            .putInt("durationMs", s.durationMs)
            .putFloat("sensitivity", s.sensitivity)
            .putFloat("backAlpha", s.backAlpha)
            .putBoolean("autoContrast", s.autoContrast)
            .apply()
    }
}
