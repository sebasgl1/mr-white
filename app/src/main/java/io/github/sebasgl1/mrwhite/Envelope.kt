package io.github.sebasgl1.mrwhite

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Alto del diseño de esta pantalla (el ancho es 390). */
private const val H = 780

/**
 * Cada jugador abre su sobre manteniéndolo presionado: el lacre se rompe y el sobre baja, dejando la hoja a la vista
 * encima del dedo. Sirve igual si se arrastra hacia abajo. Al soltar, la palabra se borra de una vez y la hoja se guarda.
 */
@Composable
fun EnvelopeScreen(game: Game, s: Screen.Reveal) {
    val p = game.players[s.index]
    val sfx = LocalSfx.current
    var pressed by remember(s.index) { mutableStateOf(false) }
    var seen by remember(s.index) { mutableStateOf(false) }
    val open by animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 300 else 220, easing = FastOutSlowInEasing), label = "sobre")
    // Con más texto (lista de opciones, roles del modo Alcalde) el sobre baja más y deja más hoja a la vista
    val tall = p.role == Role.MR_WHITE && game.whiteOptions.isNotEmpty() || game.roundType == GameType.ALCALDE
    val drop = if (tall) 235 else 165

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val u: Dp = minOf(maxWidth / 390, maxHeight / H)
        Box(Modifier.size(u * 390, u * H)) {
            fun at(x: Int, y: Int, w: Int, h: Int) = Modifier.offset(u * x, u * y).requiredSize(u * w, u * h)

            // Lo de arriba se desvanece mientras sale la hoja
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - open }) {
                Progress(game.players.map { it.name }, s.index, seen, u, Modifier.offset(y = u * 10).width(u * 390))
                if (!seen) {
                    Line("Pásale el celular a", 18, Courier, Color(0xFFE4D9BC), u, at(20, 54, 350, 24))
                    Line(p.name, 50, Elite, Cream, u, at(20, 80, 350, 66))
                } else {
                    Line("${p.name} ya la vio", 34, Elite, Cream, u, at(20, 66, 350, 46))
                    Line("Ábrelo otra vez si la olvidaste", 16, Courier, Color(0xFFE4D9BC), u, at(20, 116, 350, 24))
                }
            }

            val top = 150 // borde superior de la imagen del sobre cerrado (390x490; el papel va de 30 a 460)
            val shift = Modifier.graphicsLayer { translationY = (u * drop).toPx() * open }
            if (open > 0f) {
                Pic(R.drawable.x_env_back, at(0, top - 230, 390, 720).then(shift).graphicsLayer { alpha = (open * 3f).coerceAtMost(1f) })
                // La hoja sube un poco mientras el sobre baja; nunca asoma por debajo del sobre
                Box(
                    Modifier.requiredSize(u * 390, u * H).drawWithContent {
                        clipRect(top = -size.height, bottom = (u * (top + 445)).toPx() + (u * drop).toPx() * open) { this@drawWithContent.drawContent() }
                    },
                ) {
                    Box(at(25, 14, 340, 560).graphicsLayer { translationY = (u * 178).toPx() * (1f - open) }) {
                        Pic(R.drawable.x_letter, Modifier.fillMaxSize())
                        if (pressed) {
                            // Zona de la hoja entre el membrete y la boca del sobre
                            FitBox(Modifier.offset(u * 30, u * 98).requiredSize(u * 280, u * (if (tall) 285 else 215))) {
                                OnPaper { RevealContent(game, p, u * 280) }
                            }
                        }
                    }
                }
                Box(at(0, top, 390, 490).then(shift)) {
                    Pic(R.drawable.x_env_front, Modifier.fillMaxSize()); Label(p.name, u)
                }
            }
            if (open < .5f) {
                Box(at(0, top, 390, 490).then(shift).graphicsLayer { alpha = (1f - open * 2.5f).coerceIn(0f, 1f) }) {
                    Pic(if (seen) R.drawable.x_env_seen else R.drawable.x_env_closed, Modifier.fillMaxSize(), if (seen) "Sobre con el lacre roto" else "Sobre sellado")
                    Label(p.name, u)
                }
            }

            // Se puede tocar en todo el sobre y mover el dedo sin que se cierre
            Box(
                at(0, 60, 390, 590).testTag("reveal-box").pointerInput(s.index) {
                    detectTapGestures(onPress = {
                        pressed = true
                        sfx.play(Sound.SOBRE)
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            seen = true
                            sfx.play(Sound.GUARDAR)
                        }
                    })
                },
            )

            if (!pressed) {
                if (seen) {
                    val next = game.players.getOrNull(s.index + 1)?.name
                    Box(at(24, 668, 342, 62), contentAlignment = Alignment.Center) {
                        BigButton(if (next != null) "Pasar a $next" else "Listo, empezar", modifier = Modifier.testTag("reveal-next")) { game.nextReveal(s.index) }
                    }
                    val left = game.players.size - s.index - 1
                    Line(if (left > 1) "Faltan $left por ver" else if (left == 1) "Falta 1 por ver" else "Ya todos tienen su palabra", 15, Courier, Color(0xFFCFC4A6), u, at(20, 740, 350, 24))
                } else {
                    Line("Mantén presionado el sobre", 21, Elite, Cream, u, at(20, 668, 350, 32))
                    Line("o arrástralo hacia abajo. Que nadie más mire", 15, Courier, Color(0xFFCFC4A6), u, at(20, 702, 350, 24))
                }
            }
        }
    }
}

@Composable
private fun Line(t: String, size: Int, font: FontFamily, color: Color, u: Dp, modifier: Modifier) {
    val fs = LocalDensity.current.fontScale
    Box(modifier, contentAlignment = Alignment.Center) {
        FitLine { Text(t, fontFamily = font, fontSize = (size * u.value * fs.coerceAtMost(1.3f) / fs).sp, color = color, maxLines = 1) }
    }
}

/** Nombre escrito en la etiqueta del sobre. */
@Composable
private fun BoxScope.Label(name: String, u: Dp) {
    Box(Modifier.offset(u * 92, u * 358).requiredSize(u * 206, u * 62).graphicsLayer { rotationZ = -.7f }, contentAlignment = Alignment.Center) {
        Line(name, 40, Elite, Color(0xFF2A241C), u, Modifier.fillMaxSize())
    }
}

/** Quién ya vio su palabra, quién la está viendo y cuántos faltan. */
@Composable
private fun Progress(names: List<String>, now: Int, seen: Boolean, u: Dp, modifier: Modifier) {
    // Con muchos jugadores las fichas se encogen para caber en una fila
    val cell = minOf(42f, 350f / names.size)
    Row(modifier, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        names.forEachIndexed { i, n ->
            Box(Modifier.size(u * cell, u * 40), contentAlignment = Alignment.Center) {
                val z = u * (cell * .68f)
                when {
                    i < now || (i == now && seen) -> Tag(i, n, z, dim = true)
                    i == now -> {
                        Box(Modifier.size(z * 1.25f).drawBehind { drawRect(Cream, style = Stroke(2.dp.toPx())) })
                        Tag(i, n, z * 1.1f)
                    }
                    else -> Box(
                        Modifier.size(z * .92f).drawBehind {
                            val d = 3.dp.toPx()
                            drawRoundRect(Color(0x99C9BD9C), Offset.Zero, Size(size.width, size.height), CornerRadius(d), Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(d, d))))
                        },
                    )
                }
            }
        }
    }
}
