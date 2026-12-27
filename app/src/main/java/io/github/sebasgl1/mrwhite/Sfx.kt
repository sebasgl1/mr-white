package io.github.sebasgl1.mrwhite

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.annotation.RawRes
import androidx.compose.runtime.staticCompositionLocalOf

/** Cada sonido con lo que vibra (ms; 0 = no vibra). */
enum class Sound(@RawRes val res: Int, val ms: Long) {
    SOBRE(R.raw.sobre, 25), GUARDAR(R.raw.guardar, 0), TECLA(R.raw.tecla, 12), SELLO(R.raw.sello, 45), TIC(R.raw.tic, 20), YA(R.raw.ya, 120),
}

/** Sonidos y vibración cortos de la partida. Se apagan con el interruptor de la configuración. */
class Sfx(private val ctx: Context, private val on: () -> Boolean) {
    private val pool: SoundPool? = runCatching {
        SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        ).build()
    }.getOrNull()
    private val ids: Map<Sound, Int> = Sound.entries.associateWith { s -> runCatching { pool?.load(ctx, s.res, 1) }.getOrNull() ?: 0 }

    fun play(s: Sound) {
        if (!on()) return
        runCatching { pool?.play(ids[s] ?: 0, .8f, .8f, 1, 0, 1f) }
        if (s.ms > 0) runCatching {
            ctx.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(s.ms, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun release() {
        runCatching { pool?.release() }
    }
}

val LocalSfx = staticCompositionLocalOf<Sfx> { error("Sfx sin iniciar") }
