package io.github.sebasgl1.mrwhite

import android.content.Context
import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role as UiRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

// ---------- Imágenes ----------

/** Guarda las imágenes ya leídas para que las pantallas no se traben al cambiar. */
object Art {
    private val cache = ConcurrentHashMap<Int, ImageBitmap>()

    fun get(res: Resources, id: Int): ImageBitmap = cache.getOrPut(id) {
        BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap()
    }

    /** Lee en segundo plano las imágenes grandes del estilo Expediente. */
    fun preload(ctx: Context) {
        val res = ctx.resources
        Thread {
            runCatching {
                listOf(
                    R.drawable.x_desk, R.drawable.x_cover, R.drawable.x_folder, R.drawable.x_sheet, R.drawable.x_env_closed,
                    R.drawable.x_env_back, R.drawable.x_env_front, R.drawable.x_env_seen, R.drawable.x_letter,
                    R.drawable.x_btn_red, R.drawable.x_btn_kraft, R.drawable.x_tag, R.drawable.x_pr_w, R.drawable.x_pr_u, R.drawable.x_pr_c,
                ).forEach { get(res, it) }
            }
        }.start()
    }
}

@Composable
fun art(@DrawableRes id: Int): ImageBitmap {
    val res = LocalContext.current.resources
    return remember(id) { Art.get(res, id) }
}

@Composable
fun Pic(@DrawableRes id: Int, modifier: Modifier = Modifier, desc: String? = null, alpha: Float = 1f) {
    Image(art(id), desc, modifier, contentScale = ContentScale.FillBounds, alpha = alpha)
}

/**
 * Dibuja [img] estirando solo el centro: los bordes [l], [t], [r], [b] (px de la imagen) conservan su forma.
 * [k] = px de pantalla por px de imagen en esos bordes. [at]/[area] permiten salirse del componente (sombras).
 */
fun DrawScope.slices(img: ImageBitmap, k: Float, l: Int, t: Int, r: Int, b: Int, at: Offset, w: Float, h: Float, alpha: Float = 1f) {
    fun cuts(n: Int, a: Int, z: Int, from: Float, len: Float): Pair<List<Int>, List<Int>> {
        // Si no hay espacio para los dos bordes, se encogen por igual
        val f = if ((a + z) * k > len && a + z > 0) len / ((a + z) * k) else 1f
        return listOf(0, a, n - z, n) to listOf(from, from + a * k * f, from + len - z * k * f, from + len).map { it.roundToInt() }
    }
    val (sx, dx) = cuts(img.width, l, r, at.x, w)
    val (sy, dy) = cuts(img.height, t, b, at.y, h)
    for (j in 0..2) for (i in 0..2) {
        val sw = sx[i + 1] - sx[i]; val sh = sy[j + 1] - sy[j]
        val dw = dx[i + 1] - dx[i]; val dh = dy[j + 1] - dy[j]
        if (sw > 0 && sh > 0 && dw > 0 && dh > 0) {
            drawImage(img, IntOffset(sx[i], sy[j]), IntSize(sw, sh), IntOffset(dx[i], dy[j]), IntSize(dw, dh), alpha = alpha)
        }
    }
}

/** Sello de tinta: se mezcla con el papel en vez de taparlo. */
@Composable
fun Stamp(@DrawableRes id: Int, width: Dp, modifier: Modifier = Modifier, angle: Float = -5f, desc: String? = null) {
    val img = art(id)
    Box(
        modifier.semantics { if (desc != null) contentDescription = desc }
            .size(width, width * (img.height.toFloat() / img.width))
            .graphicsLayer { rotationZ = angle }
            .drawBehind {
                drawImage(img, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), blendMode = BlendMode.SrcOver)
            },
    )
}

@DrawableRes
fun portrait(r: Role): Int = when (r) {
    Role.CIVIL -> R.drawable.x_pr_c
    Role.UNDERCOVER, Role.INFILTRADO -> R.drawable.x_pr_u
    Role.MR_WHITE -> R.drawable.x_pr_w
    Role.ALCALDE -> R.drawable.x_pr_a
}

/** Foto instantánea de un personaje; [caption] va escrito en el borde blanco. */
@Composable
fun Photo(role: Role, width: Dp, modifier: Modifier = Modifier, angle: Float = -3f, tape: Boolean = false, caption: String? = null) {
    // La imagen mide 520x600 con margen para la sombra; el borde blanco de abajo va de y 492 a 565.
    // Con nombre, ese borde se alarga (52 más) para que el nombre quepa completo debajo de la foto.
    val tall = if (caption != null) 652f else 600f
    val img = art(portrait(role))
    Box(modifier.size(width, width * (tall / 520f)).graphicsLayer { rotationZ = angle }) {
        Box(
            Modifier.fillMaxSize().semantics { contentDescription = role.label }
                .drawBehind { slices(img, size.width / 520f, 0, 500, 0, 60, Offset.Zero, size.width, size.height) },
        )
        if (!caption.isNullOrEmpty()) {
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = width * .068f).size(width * .78f, width * .235f),
                contentAlignment = Alignment.Center,
            ) {
                FitLine {
                    Text(
                        caption, fontFamily = Elite, fontSize = (width.value * .155f / LocalFontScale()).sp, color = Color(0xFF2A241C), maxLines = 1,
                        modifier = Modifier.padding(top = width * .025f),
                    )
                }
            }
        }
        if (tape) {
            Pic(R.drawable.x_tape, Modifier.align(Alignment.TopCenter).offset(y = -width * .02f).size(width * .4f, width * .126f).graphicsLayer { rotationZ = -3f })
        }
    }
}

/**
 * Fotos apiladas de los impostores, con el nombre en la de adelante. Al tocarlas, la primera sale hacia un lado,
 * pasa al fondo y queda la siguiente.
 */
@Composable
fun PhotoStack(people: List<Player>, modifier: Modifier = Modifier) {
    if (people.isEmpty()) return
    val n = people.size
    val shown = minOf(n, 3)
    var first by remember { mutableIntStateOf(0) }
    val move = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val sfx = LocalSfx.current
    val w = 118.dp
    Column(
        modifier.width(144.dp).testTag("fotos").clickable(
            remember { MutableInteractionSource() }, indication = null, enabled = n > 1, onClickLabel = "Ver la siguiente foto",
        ) {
            if (!move.isRunning) scope.launch {
                sfx.play(Sound.GUARDAR)
                move.animateTo(1f, tween(260))
                first = (first + 1) % n
                move.snapTo(0f)
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(144.dp, 178.dp)) {
            // De atrás hacia adelante; la del fondo extra aparece mientras sale la primera
            for (d in (if (n > 1) shown else 0) downTo 0) {
                val p = people[(first + d) % n]
                Photo(
                    p.role, w,
                    Modifier.graphicsLayer {
                        val t = move.value
                        val z = (d - t).coerceAtLeast(0f)
                        translationX = if (d == 0) -size.width * .9f * t else (14.dp * z).toPx()
                        translationY = (26.dp - 13.dp * z).toPx()
                        rotationZ = 5f * z
                        alpha = if (d == 0) 1f - t else if (d == shown) t else 1f
                    },
                    angle = -4f, tape = true, caption = if (d <= 1) p.name else "",
                )
            }
        }
        if (n > 1) Text("${first + 1} de $n · toca", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------- Color de cada jugador ----------

private val TagColors = listOf(
    0xFF2F5F8A, 0xFFAB5468, 0xFF2F7A4B, 0xFF6D4190, 0xFFA05F1C, 0xFF1F7C86, 0xFFA8322A, 0xFF3F4F9A,
    0xFF6C7224, 0xFF73503A, 0xFF9A3A7E, 0xFF536370,
).map { Color(it) }

fun playerColor(i: Int): Color = TagColors[Math.floorMod(i, TagColors.size)]

/** Ficha con la inicial y el color del jugador: papel recortado en Expediente, círculo en Clásico. */
@Composable
fun Tag(index: Int, name: String, size: Dp, modifier: Modifier = Modifier, dim: Boolean = false) {
    val letter = name.trim().take(1).uppercase()
    val c = playerColor(index)
    if (dossier) {
        val img = art(R.drawable.x_tag)
        val filter = remember(c) { ColorFilter.tint(c, BlendMode.Modulate) }
        // La transparencia va en cada parte: aplicada a la caja, Android recorta la sombra que se sale
        val a = if (dim) .55f else 1f
        Box(modifier.size(size).graphicsLayer { rotationZ = listOf(-3f, 2f, -1f, 3f, -2f)[Math.floorMod(index, 5)] }, contentAlignment = Alignment.Center) {
            // La ficha ocupa 92 de los 132 px de la imagen; el resto es sombra
            Image(img, null, Modifier.requiredSize(size * (132f / 92f)), contentScale = ContentScale.FillBounds, alpha = a, colorFilter = filter)
            Text(letter, fontFamily = Elite, fontSize = (size.value * .56f).sp, color = Color(0xFFFFF6E2).copy(alpha = if (dim) .85f else 1f), modifier = Modifier.padding(top = size * .08f))
        }
    } else {
        Box(modifier.size(size).alpha(if (dim) .5f else 1f).background(c, CircleShape), contentAlignment = Alignment.Center) {
            Text(letter, fontSize = (size.value * .45f).sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

// ---------- Ajuste de tamaño ----------

/** Una línea que se encoge si no cabe a lo ancho (nombres largos, letra grande). */
@Composable
fun FitLine(modifier: Modifier = Modifier, center: Boolean = true, content: @Composable () -> Unit) {
    Layout(content, modifier) { ms, c ->
        val p = ms.first().measure(Constraints())
        val k = if (c.hasBoundedWidth && p.width > c.maxWidth) c.maxWidth.toFloat() / p.width else 1f
        val w = if (center && c.hasBoundedWidth) c.maxWidth else (p.width * k).roundToInt().coerceIn(c.minWidth, c.maxWidth)
        val h = (p.height * k).roundToInt().coerceIn(c.minHeight, c.maxHeight)
        layout(w, h) {
            val x = if (center) (w - p.width) / 2 else ((p.width * k - p.width) / 2).roundToInt()
            p.placeWithLayer(x, (h - p.height) / 2) { scaleX = k; scaleY = k }
        }
    }
}

/** Contenido que se encoge si no cabe a lo alto, centrado. */
@Composable
fun FitBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = { Box(contentAlignment = Alignment.Center) { content() } }, modifier = modifier) { ms, c ->
        val p = ms.first().measure(c.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity))
        val k = if (c.hasBoundedHeight && p.height > c.maxHeight) c.maxHeight.toFloat() / p.height else 1f
        val w = if (c.hasBoundedWidth) c.maxWidth else p.width
        val h = if (c.hasBoundedHeight) c.maxHeight else p.height
        layout(w, h) { p.placeWithLayer((w - p.width) / 2, (h - p.height) / 2) { scaleX = k; scaleY = k } }
    }
}

/** Tamaño de letra para que ninguna palabra se parta por la mitad en [width]. */
fun wordSize(text: String, max: Float, width: Dp, fontScale: Float): TextUnit {
    val longest = text.split(" ").maxOf { it.length }.coerceAtLeast(1)
    return minOf(max, width.value / (.64f * longest) / fontScale).sp
}

// ---------- Estructura de las pantallas ----------

/** Ancho máximo del contenido y tamaño de la unidad de diseño (la pantalla se diseñó a 390 de ancho). */
val MaxContent = 520.dp

/**
 * Marco de una pantalla: en Expediente, una carpeta con una hoja y los botones sobre el escritorio;
 * en Clásico, el fondo liso de siempre. [content] recibe el espacio útil (ya recortado a la hoja).
 */
@Composable
fun Frame(modifier: Modifier = Modifier, tab: String = "", bottom: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    if (!dossier) {
        Column(modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth(), content = content)
            if (bottom != null) Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 14.dp), content = bottom)
        }
        return
    }
    Column(modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val u = maxWidth / 390
            val folder = art(R.drawable.x_folder)
            val sheet = art(R.drawable.x_sheet)
            Box(
                Modifier.fillMaxSize().drawBehind {
                    val px = size.width / 390f
                    slices(folder, px / 2, 0, 170, 0, 90, Offset(-15 * px, -26 * px), 420 * px, size.height + 50 * px)
                    slices(sheet, px / 2, 0, 90, 0, 90, Offset(-5 * px, 24 * px), 400 * px, size.height - 20 * px)
                },
            )
            Text(
                tab.uppercase(), fontFamily = Staat, fontSize = (19 * u.value).sp / LocalFontScale(), letterSpacing = 1.5.sp, color = Color(0xFF3A2A17),
                maxLines = 1, modifier = Modifier.padding(start = u * 34, top = u * 11),
            )
            Box(Modifier.fillMaxSize().padding(start = u * 24, end = u * 24, top = u * 60, bottom = u * 28).clipToBounds()) {
                OnPaper { content() }
            }
        }
        if (bottom != null) {
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 12.dp), content = bottom)
        } else {
            Box(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun LocalFontScale(): Float = androidx.compose.ui.platform.LocalDensity.current.fontScale

/** Márgenes del contenido dentro de [Frame]. */
val padX: Dp @Composable get() = if (dossier) 20.dp else 22.dp
val padY: Dp @Composable get() = if (dossier) 12.dp else 18.dp

@Composable
fun Page(
    modifier: Modifier = Modifier,
    scroll: Boolean = true,
    tab: String = "",
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Frame(modifier, tab, bottom) {
        Column(
            Modifier.fillMaxSize()
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = padX, vertical = padY),
            content = content,
        )
    }
}

// ---------- Botones ----------

@Composable
private fun PaperButton(text: String, @DrawableRes id: Int, color: Color, size: TextUnit, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val img = art(id)
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sfx = LocalSfx.current
    Box(
        modifier.fillMaxWidth().height(62.dp).scale(if (pressed) .975f else 1f)
            .drawBehind {
                val px = 1.dp.toPx()
                slices(img, px / 2, 90, 0, 90, 0, Offset(-19 * px, -19 * px), this.size.width + 38 * px, 100 * px, if (enabled) 1f else .45f)
            }
            .clickable(src, indication = null, enabled = enabled, role = UiRole.Button) { sfx.play(Sound.TECLA); onClick() }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        FitLine { Text(text, fontFamily = Elite, fontSize = size, color = color.copy(alpha = if (enabled) 1f else .6f), maxLines = 1, modifier = Modifier.padding(top = 4.dp)) }
    }
}

@Composable
fun BigButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    if (dossier) {
        PaperButton(text, R.drawable.x_btn_red, Color(0xFFFBF1DA), 22.sp, enabled, modifier, onClick)
        return
    }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(58.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Ink),
    ) { Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (dossier) {
        PaperButton(text, R.drawable.x_btn_kraft, Color(0xFF2A241C), 20.sp, true, modifier, onClick)
        return
    }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) { Text(text, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground) }
}

/** Tecla redonda de máquina de escribir. */
@Composable
fun Key(@DrawableRes id: Int, desc: String, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sfx = LocalSfx.current
    Box(
        Modifier.size(size).scale(if (pressed) .93f else 1f)
            .semantics { contentDescription = desc }
            .clickable(src, indication = null, enabled = enabled, role = UiRole.Button) { sfx.play(Sound.TECLA); onClick() },
        contentAlignment = Alignment.Center,
    ) { Pic(id, Modifier.requiredSize(size * (62f / 45f)), alpha = if (enabled) 1f else .35f) }
}

/** Opción para elegir una entre varias. */
@Composable
fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (!dossier) {
        FilterChip(selected = selected, onClick = onClick, label = { Text(text) }, modifier = modifier)
        return
    }
    val img = art(if (selected) R.drawable.x_tab_on else R.drawable.x_tab_off)
    val sfx = LocalSfx.current
    Box(
        modifier.heightIn(min = 46.dp).widthIn(min = 72.dp)
            .drawBehind {
                val px = 1.dp.toPx()
                slices(img, px / 2, 50, 50, 50, 50, Offset(-11 * px, -12 * px), size.width + 22 * px, size.height + 24 * px)
            }
            .selectable(selected, role = UiRole.RadioButton) { sfx.play(Sound.TECLA); onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (selected) Color(0xFFFBF1DA) else Color(0xFF2A241C), maxLines = 1)
    }
}

/** Diálogo del estilo actual. */
@Composable
fun AppDialog(onDismiss: () -> Unit, title: String, text: String? = null, yes: String, no: String, onYes: () -> Unit) {
    OnPaper {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = if (text != null) { { Text(text) } } else null,
            confirmButton = { TextButton(onClick = onYes) { Text(yes) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(no) } },
        )
    }
}

// ---------- Textos y filas ----------

@Composable
fun Title(text: String, size: Int = 30, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onBackground, align: TextAlign = TextAlign.Start, heavy: Boolean = false) {
    if (dossier) Text(text, fontFamily = Elite, fontSize = (size + 2).sp, lineHeight = (size * 1.2f).sp, color = color, textAlign = align, modifier = modifier)
    else Text(text, fontSize = size.sp, lineHeight = (size * 1.2f).sp, fontWeight = if (heavy) FontWeight.Black else FontWeight.Bold, color = color, textAlign = align, modifier = modifier)
}

@Composable
fun SectionTitle(text: String) {
    if (dossier) {
        Text(text.uppercase(), fontFamily = Staat, fontSize = 18.sp, letterSpacing = 1.5.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
        return
    }
    Text(
        text.uppercase(), fontSize = 12.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 22.dp, bottom = 10.dp),
    )
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, lineHeight = 20.sp, textAlign = align, modifier = modifier)
}

/** Emoji solo en el estilo clásico; en Expediente van fotos y sellos. */
@Composable
fun Emoji(e: String, size: Int) {
    if (!dossier) Text(e, fontSize = size.sp)
}

/** Quita el emoji del comienzo en el estilo Expediente. */
@Composable
fun plain(t: String): String = if (dossier) t.dropWhile { !it.isLetterOrDigit() && it != '¡' && it != '¿' } else t

/** Fila de una lista: renglón punteado sobre el papel o tarjeta redondeada. */
@Composable
fun Modifier.slab(vertical: Dp = 8.dp, horizontal: Dp = 16.dp): Modifier =
    if (dossier) {
        drawBehind {
            val d = 3.dp.toPx()
            drawLine(Color(0xFF6B5A40), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(d, d)))
        }.padding(vertical = vertical, horizontal = 2.dp)
    } else {
        background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp)).padding(horizontal = horizontal, vertical = vertical)
    }

@Composable
fun roleColor(r: Role): Color = when (r) {
    Role.CIVIL -> pal.civil
    Role.UNDERCOVER, Role.INFILTRADO -> pal.under
    Role.MR_WHITE -> pal.white
    Role.ALCALDE -> pal.mayor
}
