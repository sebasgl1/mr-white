package io.github.sebasgl1.mrwhite

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private lateinit var game: Game
    private lateinit var sfx: Sfx

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        game = Game(applicationContext)
        sfx = Sfx(applicationContext) { game.sonido }
        if (game.look == Look.EXPEDIENTE) Art.preload(applicationContext)
        setContent {
            MrWhiteTheme(game.look) {
                CompositionLocalProvider(LocalSfx provides sfx) { App(game) }
            }
        }
    }

    // Guarda la partida por si Android cierra la app en segundo plano
    override fun onStop() {
        super.onStop()
        game.saveState()
    }

    override fun onDestroy() {
        super.onDestroy()
        sfx.release()
    }
}

/** Durante la partida: oculta los botones de Android y mantiene la pantalla encendida. */
@Composable
fun GameMode(active: Boolean) {
    val view = LocalView.current
    LaunchedEffect(active) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        val bars = WindowCompat.getInsetsController(window, view)
        if (active) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
        view.keepScreenOn = active
    }
}

/** Vibración y sonido cuando se acaba el tiempo. */
fun buzz(ctx: Context) {
    runCatching {
        ctx.getSystemService(Vibrator::class.java)
            ?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300, 150, 500), -1))
    }
    runCatching {
        val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 90)
        tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900)
        Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, 1300)
    }
}

/** Avisa cuando se acaba el tiempo de discusión, esté en la pantalla que esté (por ejemplo votando). */
@Composable
fun TimerAlarm(game: Game) {
    val ctx = LocalContext.current
    val end = game.timerEnd
    LaunchedEffect(end) {
        if (end <= 0) return@LaunchedEffect
        delay((end - System.currentTimeMillis()).coerceAtLeast(0))
        if (game.timerEnd == end) {
            game.timerEnd = 0L
            buzz(ctx)
            game.onTimerEnd()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
val StableInsets: WindowInsets
    @Composable get() = WindowInsets.systemBarsIgnoringVisibility
        .union(WindowInsets.displayCutout)
        .union(WindowInsets.ime)

@Composable
fun App(game: Game) {
    var askQuit by remember { mutableStateOf(false) }
    val s = game.screen
    val inGame = s !is Screen.Home && s !is Screen.HowTo && s !is Screen.Setup && s !is Screen.Result
    GameMode(active = s !is Screen.Home && s !is Screen.HowTo && s !is Screen.Setup)
    TimerAlarm(game)

    BackHandler(enabled = s !is Screen.Home) {
        when {
            inGame -> askQuit = true
            s is Screen.Result -> game.screen = Screen.Home
            else -> game.screen = Screen.Home
        }
    }

    // Letra grande: agranda todos los textos sobre el tamaño que ya tenga el celular
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * if (game.bigText) 1.2f else 1f)) {
    // Márgenes fijos de las barras de Android: así la pantalla no salta cuando se ocultan en el modo juego
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    if (dossier) Image(art(R.drawable.x_desk), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    Box(
        Modifier.fillMaxSize().windowInsetsPadding(StableInsets).wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = if (dossier) MaxContent else Dp.Unspecified).fillMaxWidth(),
    ) {
        AnimatedContent(
            targetState = s,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen",
        ) { screen ->
            when (screen) {
                Screen.Home -> HomeScreen(game)
                Screen.HowTo -> HowToScreen(game)
                Screen.Setup -> SetupScreen(game)
                is Screen.Reveal -> if (dossier) EnvelopeScreen(game, screen) else RevealScreen(game, screen)
                Screen.Discuss -> DiscussScreen(game)
                Screen.Vote -> VoteScreen(game)
                is Screen.Eliminated -> EliminatedScreen(game, screen.index)
                is Screen.WhiteGuess -> WhiteGuessScreen(game, screen.index)
                is Screen.GuessFailed -> GuessFailedScreen(game, screen)
                is Screen.Result -> ResultScreen(game, screen)
                Screen.Ask -> AskScreen(game)
                Screen.Hunt -> HuntScreen(game)
            }
        }
    }
    }
    }

    if (askQuit) {
        AppDialog({ askQuit = false }, "¿Salir de la partida?", "Se pierde la ronda actual. Los puntajes se mantienen.", "Salir", "Seguir jugando") {
            askQuit = false; game.stopTimer(); game.screen = Screen.Setup
        }
    }
}

/** Al salir de una pantalla con campo de texto, cierra el teclado para que no aplaste la siguiente pantalla. */
@Composable
fun HideKeyboardOnExit() {
    val kb = LocalSoftwareKeyboardController.current
    DisposableEffect(Unit) { onDispose { kb?.hide() } }
}

// ---------- Inicio ----------

@Composable
fun HomeScreen(game: Game) {
    val buttons: @Composable ColumnScope.() -> Unit = {
        BigButton("Jugar") { game.screen = Screen.Setup }
        Spacer(Modifier.height(10.dp))
        GhostButton("Cómo jugar") { game.screen = Screen.HowTo }
        UpdateButton(Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp))
    }
    if (dossier) {
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // Carátula de la carpeta: 390x596 a escala, para que quepa entera en cualquier pantalla
                val u = minOf(maxWidth / 390, maxHeight / 596)
                Box(Modifier.size(u * 390, u * 596)) {
                    fun at(x: Int, y: Int, w: Int, h: Int) = Modifier.offset(u * x, u * y).requiredSize(u * w, u * h)
                    val fs = LocalDensity.current.fontScale
                    fun sz(v: Int) = (v * u.value / fs).sp
                    Pic(R.drawable.x_cover, at(0, 2, 410, 620)) // más grande que el marco: Compose la centra
                    Text("CASO N.º ${game.casesPlayed + 1}", fontFamily = Staat, fontSize = sz(19), letterSpacing = sz(2), color = Color(0xFF3A2A17), modifier = Modifier.offset(u * 38, u * 27))
                    Box(at(14, 74, 362, 74), contentAlignment = Alignment.Center) { FitLine { Text("Mr. White", fontFamily = Elite, fontSize = sz(62), color = Color(0xFF2A241C)) } }
                    Box(at(14, 142, 362, 28), contentAlignment = Alignment.Center) { FitLine { Text("¿Quién no tiene la palabra?", fontSize = sz(18), fontWeight = FontWeight.Bold, color = Color(0xFF2A241C)) } }
                    Photo(Role.MR_WHITE, u * 262, Modifier.offset(u * 64, u * 176), angle = -3.5f, tape = true)
                    Stamp(R.drawable.x_s_conf, u * 226, Modifier.offset(u * 130, u * 484), angle = -8f, desc = "Confidencial")
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 6.dp), content = buttons)
        }
        return
    }
    Page(scroll = false, bottom = buttons) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🎩", fontSize = 84.sp)
            Spacer(Modifier.height(10.dp))
            Text("Mr. White", fontSize = 44.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
            Spacer(Modifier.height(6.dp))
            Muted("¿Quién no tiene la palabra?", align = TextAlign.Center)
        }
    }
}

@Composable
fun HowToScreen(game: Game) {
    Page(tab = "Manual", bottom = { BigButton("Entendido") { game.screen = Screen.Home } }) {
        Title("Cómo jugar")
        Spacer(Modifier.height(14.dp))
        val rules = listOf(
            "👥 Civiles" to "Todos reciben la misma palabra secreta.",
            "🕵️ Undercover" to "Recibe una palabra parecida, pero no sabe que es diferente. Si sospecha, le toca disimular.",
            "🎩 Mr. White" to "No recibe palabra. Escucha las pistas e improvisa sin que lo descubran.",
            "1. Repartir" to "Pasen el celular: cada quien mantiene presionado para ver su palabra en secreto. Al soltar, se esconde.",
            "2. Pistas" to "En el orden que muestra la app, cada uno dice UNA palabra relacionada con la suya. Ni muy obvia ni muy rara.",
            "3. Votar" to "Primero se discute. Luego, a la cuenta de tres, todos señalan a la vez y alguien toca en la app un nombre por cada dedo. Sale el más votado cuando están todos los votos.",
            "⚖️ Empates" to "Los empatados dan otra pista y vuelven a votar solo los demás, entre ellos. Si empatan otra vez, nadie sale y sigue otra ronda.",
            "4. Última chance" to "Si eliminan a Mr. White, puede ganar adivinando la palabra de los civiles.",
            "🏆 Ganan" to "Los civiles, si eliminan a todos los impostores. Los impostores, si llegan a quedar con solo un civil vivo.",
            "⭐ Puntos" to "Civiles que ganan: +2. Undercover vivo al ganar: +10. Mr. White vivo al ganar o si adivina: +6 (y +2 para los demás impostores que sigan vivos).",
            "💡 Ayuda para Mr. White" to "Opcional. Con \"Categoría\" ve de qué tema es la palabra. Con \"Opciones\" ve una lista donde está la palabra de los civiles (y también la del Undercover, como trampa) y al final adivina eligiendo de esa lista.",
            "❓ Modo preguntas" to "Igual que el clásico, pero en vez de pistas se pregunta en cadena: cada uno le hace una pregunta sobre su palabra al siguiente (\"¿dónde lo encuentras?\"). Respuestas cortas y sin decir la palabra.",
            "🏛️ Modo alcalde" to "Otro juego con las mismas palabras. El Alcalde (público) sabe la palabra y solo responde Sí, No o No sé. Tienen 4 minutos para adivinarla con preguntas. En secreto, el Infiltrado también la sabe y los guía sin que se note.",
            "🎯 Alcalde: final" to "Si la adivinan, discuten y acusan a alguien: si es el Infiltrado, +2 para todos los demás; si no, el Infiltrado gana +6. Si se acaba el tiempo, nadie suma.",
        )
        rules.forEach { (t, d) ->
            Column(Modifier.fillMaxWidth().padding(vertical = if (dossier) 0.dp else 5.dp).slab(12.dp)) {
                Text(plain(t), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(4.dp))
                Muted(d)
            }
        }
    }
}

// ---------- Configuración ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(game: Game) {
    HideKeyboardOnExit()
    var input by remember { mutableStateOf("") }
    val error = game.setupError()
    val add = { if (game.addName(input)) input = "" }

    Frame(tab = "Nueva partida", bottom = {
        if (error != null) {
            Muted(error, Modifier.fillMaxWidth().padding(bottom = 8.dp), align = TextAlign.Center)
        }
        BigButton(if (dossier) "Repartir los sobres" else "Repartir palabras", enabled = error == null, modifier = Modifier.testTag("repartir")) { game.start() }
    }) {
        LazyColumn(Modifier.fillMaxSize().testTag("setup-list"), contentPadding = PaddingValues(horizontal = padX, vertical = padY)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title(if (dossier) "Los sospechosos" else "Nueva partida", if (dossier) 26 else 30, Modifier.weight(1f))
                    TextButton(onClick = { game.screen = Screen.Home }) { Text("Inicio") }
                }
                SectionTitle("Jugadores · ${game.names.size}")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(20) },
                        placeholder = { Text("Nombre") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                    )
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = add,
                        enabled = input.isNotBlank(),
                        modifier = Modifier.height(56.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = if (dossier) ButtonDefaults.buttonColors(containerColor = Color(0xFF2A241C), contentColor = Cream) else ButtonDefaults.buttonColors(contentColor = Ink),
                    ) { Text("Agregar") }
                }
                Spacer(Modifier.height(8.dp))
            }
            itemsIndexed(game.names, key = { _, n -> n }) { i, n ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = if (dossier) 0.dp else 3.dp).slab(3.dp, 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Tag(i, n, if (dossier) 34.dp else 28.dp)
                    Spacer(Modifier.width(12.dp))
                    NameText(n, 19, Modifier.weight(1f))
                    IconButton(onClick = { game.moveName(i, i - 1) }, enabled = i > 0) { Text("▲", modifier = Modifier.semantics { contentDescription = "Subir a $n" }) }
                    IconButton(onClick = { game.removeName(n) }) {
                        if (dossier) Pic(R.drawable.x_cross, Modifier.size(20.dp), "Borrar a $n")
                        else Text("✕", color = pal.under, modifier = Modifier.semantics { contentDescription = "Borrar a $n" })
                    }
                }
            }
            item {
                SectionTitle("Modo de juego")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GameType.entries.forEach { t ->
                        Choice(t.label, game.tipo == t, Modifier.testTag("tipo-${t.name}")) { game.tipo = t; game.saveConfig() }
                    }
                }
                Muted(game.tipo.desc, Modifier.padding(top = 2.dp, start = 4.dp))

                if (game.tipo == GameType.ALCALDE) {
                    SectionTitle("Roles")
                    Muted(plain("🏛️ Un Alcalde (todos saben quién es) y un Infiltrado secreto. El resto son civiles."), Modifier.padding(start = 4.dp))
                } else {
                    SectionTitle("Roles")
                    Stepper("🕵️ Undercover", Role.UNDERCOVER, game.undercover,
                        canDec = game.undercover > 0 && game.impostors > 1,
                        canInc = game.impostors < game.maxImpostors(),
                    ) { game.setCounts(game.undercover + it, game.white) }
                    Spacer(Modifier.height(8.dp))
                    Stepper("🎩 Mr. White", Role.MR_WHITE, game.white,
                        canDec = game.white > 0 && game.impostors > 1,
                        canInc = game.impostors < game.maxImpostors(),
                    ) { game.setCounts(game.undercover, game.white + it) }
                    Spacer(Modifier.height(8.dp))
                    Muted(plain("👥 Civiles: ${maxOf(0, game.civilians)}"), Modifier.padding(start = 4.dp))
                    if (game.names.size >= 3) {
                        val (rUc, rMw) = game.recommended()
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp)
                                .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(14.dp))
                                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                Text("Recomendado para ${game.names.size} jugadores", fontSize = 13.sp, color = pal.accent)
                                Text(
                                    "$rUc Undercover · $rMw Mr. White" + if (game.isRecommended) "  ✓" else "",
                                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            if (!game.isRecommended) {
                                TextButton(onClick = { game.applyRecommended() }) { Text("Usar", color = pal.accent) }
                            }
                        }
                    }
                    if (game.white > 0) {
                        SectionTitle("Ayuda para Mr. White")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WhiteHelp.entries.forEach { h ->
                                Choice(h.label, game.ayuda == h, Modifier.testTag("ayuda-${h.name}")) { game.ayuda = h; game.saveConfig() }
                            }
                        }
                        Muted(game.ayuda.desc, Modifier.padding(top = 2.dp, start = 4.dp))
                    }
                }

                SectionTitle("Palabras")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MODOS.forEach { m ->
                        Choice(if (m == "Colombiano") plain("🇨🇴 Colombiano") else m, game.modo == m) { game.modo = m; game.saveConfig() }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Toggle("Incluir groserías", "Vulgaridades y temas de adultos", game.picante, "picante") { game.picante = it; game.saveConfig() }

                SectionTitle("Estilo")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Look.entries.forEach { l ->
                        Choice(l.label, game.look == l, Modifier.testTag("look-${l.name}")) { game.look = l; game.saveConfig() }
                    }
                }

                SectionTitle("Sonido y pantalla")
                Toggle("Sonidos y vibración", "Al abrir el sobre, votar y contar", game.sonido, "sonido") { game.sonido = it; game.saveConfig() }
                Spacer(Modifier.height(8.dp))
                Toggle("Letra grande", "Textos más grandes en toda la app", game.bigText, "big-text") { game.bigText = it; game.saveConfig() }
            }
        }
    }
}

@Composable
fun NameText(n: String, size: Int, modifier: Modifier = Modifier) {
    Text(n, fontSize = size.sp, fontFamily = if (dossier) Elite else null, modifier = modifier, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Toggle(title: String, desc: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().slab(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = if (dossier) FontWeight.Bold else null)
            Muted(desc, Modifier.padding(top = 2.dp))
        }
        Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
fun Stepper(label: String, role: Role, value: Int, canDec: Boolean, canInc: Boolean, onChange: (Int) -> Unit) {
    if (dossier) {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Photo(role, 56.dp, angle = if (role == Role.UNDERCOVER) -2f else 2f)
            Spacer(Modifier.width(8.dp))
            Text(plain(label), fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Key(R.drawable.x_key_menos, "Quitar ${role.label}", 42.dp, canDec) { onChange(-1) }
            Text("$value", fontSize = 28.sp, fontFamily = Elite, textAlign = TextAlign.Center, modifier = Modifier.width(44.dp).padding(top = 4.dp))
            Key(R.drawable.x_key_mas, "Agregar ${role.label}", 42.dp, canInc) { onChange(1) }
        }
        return
    }
    Row(Modifier.fillMaxWidth().slab(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 16.sp, modifier = Modifier.weight(1f))
        RoundBtn("−", canDec) { onChange(-1) }
        Text("$value", fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(40.dp))
        RoundBtn("+", canInc) { onChange(1) }
    }
}

@Composable
fun RoundBtn(t: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp)
            .background(if (enabled) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(t, fontSize = 22.sp, color = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline)
    }
}

// ---------- Repartir ----------

@Composable
fun RevealScreen(game: Game, s: Screen.Reveal) {
    val p = game.players[s.index]
    val sfx = LocalSfx.current
    var pressed by remember(s.index) { mutableStateOf(false) }
    var seen by remember(s.index) { mutableStateOf(false) }
    Page(scroll = false, bottom = {
        BigButton(if (s.index + 1 < game.players.size) "Listo, pasar al siguiente" else "Listo, empezar", enabled = seen && !pressed, modifier = Modifier.testTag("reveal-next")) { game.nextReveal(s.index) }
    }) {
        Muted("${s.index + 1} de ${game.players.size}")
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Muted("Pásale el celular a", align = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(p.name, fontSize = 38.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(22.dp))
        // La palabra solo se ve mientras se mantiene presionado
        Box(
            Modifier.fillMaxWidth().weight(1f).testTag("reveal-box")
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(28.dp))
                .pointerInput(s.index) {
                    detectTapGestures(onPress = {
                        pressed = true
                        seen = true
                        sfx.play(Sound.SOBRE)
                        tryAwaitRelease()
                        pressed = false
                    })
                }
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (!pressed) {
                    Text("👆", fontSize = 56.sp)
                    Spacer(Modifier.height(12.dp))
                    Text(if (seen) "Mantén presionado para verla otra vez" else "Mantén presionado para ver tu palabra", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Muted("Se oculta al soltar. Que nadie más mire 👀", align = TextAlign.Center)
                } else {
                    RevealContent(game, p, 270.dp)
                }
            }
        }
    }
}

/** Lo que ve cada jugador mientras mantiene presionado, según su rol y el modo de juego. [width] = ancho disponible. */
@Composable
fun RevealContent(game: Game, p: Player, width: Dp) {
    val fs = LocalDensity.current.fontScale
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            p.role == Role.MR_WHITE -> {
                val options = game.whiteOptions
                // Con la lista de opciones se ahorra espacio para que quepan las 16 palabras
                if (options.isEmpty()) {
                    Emoji("🎩", 64)
                    Spacer(Modifier.height(8.dp))
                }
                Title(if (options.isEmpty()) "Eres Mr. White" else plain("🎩 Eres Mr. White"), if (options.isEmpty()) 34 else 26, color = pal.white, align = TextAlign.Center, heavy = true)
                Spacer(Modifier.height(8.dp))
                when {
                    options.isNotEmpty() -> {
                        Muted("No tienes palabra, pero es una de estas:", align = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        WordChips(options, fontSize = 15)
                    }
                    game.roundHelp == WhiteHelp.CATEGORIA -> {
                        Muted("No tienes palabra. Su categoría es", align = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        Title(game.category, 28, color = pal.accent, align = TextAlign.Center)
                    }
                    else -> Muted("No tienes palabra. Escucha las pistas y disimula.", align = TextAlign.Center)
                }
            }
            p.role == Role.ALCALDE || p.role == Role.INFILTRADO -> {
                val mayor = p.role == Role.ALCALDE
                Emoji(if (mayor) "🏛️" else "🕵️", 56)
                Title(if (mayor) "Eres el Alcalde" else "Eres el Infiltrado", 28, color = roleColor(p.role), align = TextAlign.Center, heavy = true)
                Spacer(Modifier.height(10.dp))
                Muted("La palabra es", align = TextAlign.Center)
                SecretWord(p.word ?: "", 38f, width, fs)
                Spacer(Modifier.height(10.dp))
                Muted(
                    if (mayor) "Todos sabrán que eres el Alcalde. Solo puedes responder Sí, No o No sé."
                    else "Es secreto. Ayuda a que la adivinen a tiempo, pero sin que se note que ya la sabes.",
                    align = TextAlign.Center,
                )
            }
            p.word == null -> {
                Emoji("🙋", 56)
                Title("No sabes la palabra", 30, color = pal.civil, align = TextAlign.Center, heavy = true)
                Spacer(Modifier.height(10.dp))
                Muted("Eres civil. Hazle preguntas de sí o no al Alcalde para adivinarla, y ojo con el Infiltrado.", align = TextAlign.Center)
            }
            else -> {
                Muted("Tu palabra es", align = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                SecretWord(p.word, if (dossier) 52f else 40f, width, fs)
                if (dossier) {
                    Spacer(Modifier.height(16.dp))
                    Muted("Memorízala y suelta.", align = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun SecretWord(word: String, max: Float, width: Dp, fontScale: Float) {
    val size = wordSize(word, max, width, fontScale)
    Text(word, fontSize = size, lineHeight = size * 1.1f, fontFamily = if (dossier) Elite else null, fontWeight = if (dossier) null else FontWeight.Black, textAlign = TextAlign.Center, color = pal.word)
}

/** Palabras en fichas, centradas y acomodándose al ancho. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WordChips(words: List<String>, selected: String? = null, fontSize: Int = 17, onPick: ((String) -> Unit)? = null) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        words.forEach { w ->
            val on = w == selected
            Text(
                w, fontSize = fontSize.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                color = if (on) pal.onPick else MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .background(if (on) pal.pick else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .then(if (onPick != null) Modifier.testTag("opcion").clickable { onPick(w) } else Modifier)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

// ---------- Pistas ----------

@Composable
fun DiscussScreen(game: Game) {
    Page(tab = "Ronda ${game.round}", bottom = { BigButton("Ir a votar") { game.startVote() } }) {
        val questions = game.roundType == GameType.PREGUNTAS
        FitLine(center = false) { Title(if (!dossier) "Ronda ${game.round}" else if (questions) "Careo" else "Interrogatorio") }
        Spacer(Modifier.height(4.dp))
        Muted(
            if (questions) "Cada uno le hace una pregunta sobre su palabra al que le sigue. Respuestas cortas y sin decir la palabra:"
            else "Cada jugador dice una pista de su palabra, en este orden:"
        )
        if (questions) Muted("Ej.: ¿Dónde lo encuentras? ¿Lo regalarías? ¿Cuánto cuesta?", Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(14.dp))
        game.order.forEachIndexed { pos, idx ->
            val next = if (questions) game.players[game.order[(pos + 1) % game.order.size]].name else null
            Row(
                Modifier.fillMaxWidth().padding(vertical = if (dossier) 0.dp else 4.dp).slab(if (dossier) 9.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${pos + 1}.", fontFamily = if (dossier) Elite else null, fontSize = 19.sp, fontWeight = if (dossier) null else FontWeight.Bold, color = if (pos == 0 && !dossier) Gold else MaterialTheme.colorScheme.onBackground, modifier = Modifier.width(34.dp))
                Tag(idx, game.players[idx].name, if (dossier) 38.dp else 30.dp)
                Spacer(Modifier.width(14.dp))
                NameText(game.players[idx].name + if (next != null) "  →  $next" else "", if (dossier) 21 else 18, Modifier.weight(1f))
                if (pos == 0 && dossier) Stamp(R.drawable.x_s_emz, 86.dp, angle = -4f, desc = "Empieza")
            }
        }
        val out = game.players.filter { !it.alive }
        if (out.isNotEmpty()) {
            SectionTitle("Eliminados")
            out.forEach { Muted("${it.name} · ${it.role.label}", Modifier.padding(vertical = 2.dp)) }
        }
        SectionTitle(if (dossier) "Para discutir" else "Temporizador de discusión")
        DiscussionTimer(game)
    }
}

/** Segundos que faltan para [end], refrescándose; el aviso al terminar lo da TimerAlarm. */
@Composable
fun secondsLeft(end: Long): Int {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(end) {
        while (end > 0) {
            now = System.currentTimeMillis()
            if (now >= end) break
            delay(250)
        }
    }
    return if (end > 0) ((end - now + 999) / 1000).toInt().coerceAtLeast(0) else 0
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscussionTimer(game: Game) {
    val end = game.timerEnd
    val left = secondsLeft(end)
    val running = end > 0
    if (dossier) {
        val show = if (running) left else ((game.timerLeft + 999) / 1000).toInt()
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            FitLine {
                Text("%d:%02d".format(show / 60, show % 60), fontFamily = Elite, fontSize = 76.sp, color = if (running && left <= 10) pal.under else MaterialTheme.colorScheme.onBackground, modifier = Modifier.testTag("reloj"))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                Key(R.drawable.x_key_menos, "Quitar un minuto", 44.dp) { game.addTime(-60_000L) }
                Key(if (running) R.drawable.x_key_pausa else R.drawable.x_key_play, if (running) "Pausar" else "Empezar", 60.dp) { game.toggleTimer() }
                Key(R.drawable.x_key_mas, "Agregar un minuto", 44.dp) { game.addTime(60_000L) }
            }
            Spacer(Modifier.height(14.dp))
        }
        return
    }
    // En columna y con fila que se acomoda: no se desborda en pantallas pequeñas ni con letra grande
    Column {
        Text(
            "%d:%02d".format(left / 60, left % 60), fontSize = 28.sp, fontWeight = FontWeight.Bold,
            color = if (running && left <= 10) pal.under else MaterialTheme.colorScheme.onBackground,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
            listOf(60, 120, 180).forEach { secs ->
                Choice("${secs / 60} min", false) { game.timerEnd = System.currentTimeMillis() + secs * 1000L }
            }
            if (running) TextButton(onClick = { game.stopTimer() }) { Text("Parar") }
        }
    }
}

// ---------- Votación ----------

/** Parte un título en renglones de máximo [max] letras, sin cortar palabras. */
fun lines(t: String, max: Int): String = t.split(" ").fold("") { acc, w ->
    if (acc.isEmpty()) w else if (acc.substringAfterLast("\n").length + 1 + w.length <= max) "$acc $w" else "$acc\n$w"
}

/** "Beto y Caro", "Ana, Beto y Caro". */
fun joinNames(n: List<String>): String = if (n.size < 2) n.joinToString() else n.dropLast(1).joinToString(", ") + " y " + n.last()

/**
 * Votación con los dedos: todos señalan a la vez y alguien toca un nombre por cada dedo. No se puede sacar a nadie
 * hasta anotar los votos de todos, y los empates se desempatan entre los más votados.
 */
@Composable
fun VoteScreen(game: Game) {
    val sfx = LocalSfx.current
    val missing = game.votesMissing
    val leaders = game.leaders
    val done = missing == 0
    val again = game.tied.isNotEmpty()
    val tie = done && leaders.size != 1
    LaunchedEffect(tie) { if (tie) sfx.play(Sound.SELLO) }

    Page(tab = if (again) "Desempate" else "Votación", bottom = {
        when {
            !done -> {
                BigButton(if (missing == 1) "Falta 1 voto" else "Faltan $missing votos", enabled = false) {}
                Spacer(Modifier.height(8.dp))
                GhostButton("Volver a las pistas") { game.screen = Screen.Discuss }
            }
            leaders.size == 1 -> BigButton("Sacar a ${game.players[leaders[0]].name}", modifier = Modifier.testTag("sacar")) { game.eliminate(leaders[0]) }
            again || leaders.isEmpty() -> BigButton("Nadie sale, otra ronda") { game.nobodyOut() }
            else -> {
                BigButton(if (leaders.size == 2) "Desempatar entre los dos" else "Desempatar entre los ${leaders.size}") { game.breakTie() }
                Spacer(Modifier.height(8.dp))
                GhostButton("Nadie sale esta ronda") { game.nobodyOut() }
            }
        }
    }) {
        Title(if (again) "Desempate" else "¿Quién miente?")
        Spacer(Modifier.height(4.dp))
        Muted(
            if (again) {
                val who = if (game.voters < game.players.count { it.alive }) "Luego votan solo los demás." else "Luego votan todos."
                "${joinNames(game.tied.map { game.players[it].name })} dan otra pista. $who"
            } else "Terminen la discusión. A la de tres, todos señalan a la vez y alguien toca un nombre por cada dedo.",
        )
        CountDown()
        game.candidates.forEach { i ->
            val name = game.players[i].name
            val n = game.votes.getOrElse(i) { 0 }
            val top = done && i in leaders
            val circle = art(if (i % 2 == 0) R.drawable.x_circ0 else R.drawable.x_circ1)
            Row(
                Modifier.fillMaxWidth().padding(vertical = if (dossier) 0.dp else 4.dp)
                    .then(if (top && !dossier) Modifier.border(2.dp, pal.under, RoundedCornerShape(14.dp)) else Modifier)
                    .testTag("voto").semantics { contentDescription = "$name, $n votos" }
                    .clickable(enabled = !done) { sfx.play(Sound.TECLA); game.vote(i) }
                    .slab(if (dossier) 9.dp else 14.dp)
                    // Los más votados quedan encerrados a lápiz
                    .then(
                        if (top && dossier) Modifier.drawBehind {
                            val dy = 7.dp.toPx(); val x = 40.dp.toPx()
                            drawImage(circle, dstOffset = IntOffset(x.roundToInt(), -dy.roundToInt()), dstSize = IntSize((size.width - x + 6.dp.toPx()).roundToInt(), (size.height + 2 * dy).roundToInt()))
                        } else Modifier,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tag(i, name, if (dossier) 38.dp else 32.dp)
                Spacer(Modifier.width(22.dp))
                NameText(name, if (dossier) 21 else 19, Modifier.weight(1f))
                if (dossier && n in 1..5) Row { repeat(n) { Pic(if (it % 2 == 0) R.drawable.x_k0 else R.drawable.x_k1, Modifier.size(12.dp, 25.dp)) } }
                Text(if (n == 0) "–" else "$n", fontFamily = if (dossier) Elite else null, fontSize = 24.sp, fontWeight = if (dossier) null else FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(44.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${game.voteLog.size} de ${game.voters}", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (!done) TextButton(onClick = { game.vote(-1) }) { Text("Uno no votó") }
            if (game.voteLog.isNotEmpty()) TextButton(onClick = { game.undoVote() }) { Text("Deshacer") }
        }
        if (tie) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (dossier) Stamp(R.drawable.x_s_emp, 160.dp, Modifier.padding(vertical = 8.dp), desc = "Empate") else Title("¡Empate!", 26, color = pal.accent)
                Muted(if (leaders.isEmpty()) "Nadie recibió votos." else joinNames(leaders.map { game.players[it].name }), align = TextAlign.Center)
            }
        }
    }
}

/** Cuenta 3, 2, 1 para que todos señalen al mismo tiempo. */
@Composable
fun CountDown() {
    val sfx = LocalSfx.current
    var n by remember { mutableIntStateOf(-1) }
    LaunchedEffect(n) {
        if (n < 0) return@LaunchedEffect
        sfx.play(if (n == 0) Sound.YA else Sound.TIC)
        delay(if (n == 0) 1800 else 850)
        n--
    }
    TextButton(onClick = { if (n < 0) n = 3 }, modifier = Modifier.fillMaxWidth()) {
        Text(
            when { n > 0 -> "$n"; n == 0 -> "¡Señalen!"; else -> "Contar 3, 2, 1" },
            fontSize = if (n >= 0) 34.sp else 16.sp, fontFamily = if (dossier && n >= 0) Elite else null, color = pal.accent,
        )
    }
}

@Composable
fun EliminatedScreen(game: Game, index: Int) {
    val p = game.players[index]
    val sfx = LocalSfx.current
    LaunchedEffect(Unit) { sfx.play(Sound.SELLO) }
    Page(tab = "Veredicto", scroll = dossier, bottom = { BigButton("Continuar") { game.continueAfterElimination() } }) {
        val inner: @Composable ColumnScope.() -> Unit = {
            Emoji(if (p.role == Role.CIVIL) "😬" else "🎯", 72)
            if (dossier) {
                Spacer(Modifier.height(12.dp))
                Photo(p.role, 210.dp, tape = true)
            }
            Spacer(Modifier.height(14.dp))
            Title(p.name, 32, align = TextAlign.Center)
            Muted("era", align = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Title(p.role.label, if (dossier) 38 else 44, color = roleColor(p.role), align = TextAlign.Center, heavy = true)
            Spacer(Modifier.height(14.dp))
            if (dossier) Stamp(if (p.role == Role.CIVIL) R.drawable.x_s_ino else R.drawable.x_s_culp, 190.dp, Modifier.padding(bottom = 14.dp))
            Muted(if (p.role == Role.CIVIL) "Eliminaron a un inocente." else "¡Bien! Cayó un impostor.", align = TextAlign.Center)
        }
        Column(
            if (dossier) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally, content = inner,
        )
    }
}

@Composable
fun WhiteGuessScreen(game: Game, index: Int) {
    val p = game.players[index]
    var guess by remember { mutableStateOf("") }
    val options = game.whiteOptions
    Page(tab = "Última chance", bottom = { BigButton("Adivinar", enabled = guess.isNotBlank(), color = pal.white) { game.whiteGuess(index, guess) } }) {
        if (!dossier) Spacer(Modifier.height(30.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Emoji("🎩", 72)
            if (dossier) Photo(Role.MR_WHITE, 140.dp, tape = true)
            Spacer(Modifier.height(10.dp))
            Title("¡${p.name} era Mr. White!", 28, align = TextAlign.Center, heavy = true)
            Spacer(Modifier.height(10.dp))
            Muted("Tiene una última oportunidad: si adivina la palabra de los civiles, gana.", align = TextAlign.Center)
            if (game.roundHelp != WhiteHelp.NADA) {
                Spacer(Modifier.height(8.dp))
                Muted("Categoría: ${game.category}", align = TextAlign.Center)
            }
            Spacer(Modifier.height(22.dp))
            if (options.isNotEmpty()) {
                WordChips(options, selected = guess) { guess = it }
            } else {
                OutlinedTextField(
                    value = guess,
                    onValueChange = { guess = it.take(40) },
                    placeholder = { Text("La palabra es…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (guess.isNotBlank()) game.whiteGuess(index, guess) }),
                )
                Spacer(Modifier.height(8.dp))
                Muted("No importan tildes, mayúsculas ni plurales.", align = TextAlign.Center)
            }
        }
    }
}

@Composable
fun GuessFailedScreen(game: Game, s: Screen.GuessFailed) {
    Page(tab = "Última chance", scroll = false, bottom = {
        BigButton("No era, continuar") { game.continueAfterElimination() }
        if (game.whiteOptions.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            GhostButton("El grupo la da por buena") { game.acceptGuess(s.index) }
        }
    }) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Emoji("❌", 64)
            if (dossier) Pic(R.drawable.x_cross, Modifier.size(70.dp))
            Spacer(Modifier.height(12.dp))
            Title("No era \"${s.guess}\"", 28, align = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Muted(
                "${game.players[s.index].name} queda eliminado y el juego sigue." +
                    if (game.whiteOptions.isEmpty()) " Si era la misma palabra dicha de otra forma, el grupo puede darla por buena." else "",
                align = TextAlign.Center,
            )
        }
    }
}

// ---------- Modo alcalde ----------

@Composable
fun AskScreen(game: Game) {
    val left = secondsLeft(game.timerEnd)
    val mayor = game.players.getOrNull(game.mayorIndex)?.name ?: ""
    Page(tab = "Alcalde", bottom = { BigButton("¡La adivinaron!", color = pal.civil) { game.wordGuessed() } }) {
        Title("¡A preguntar!")
        Spacer(Modifier.height(4.dp))
        Muted("Háganle al Alcalde preguntas de sí o no hasta adivinar la palabra. Solo puede responder Sí, No o No sé.")
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().slab(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Emoji("🏛️", 34)
            if (dossier) Photo(Role.ALCALDE, 84.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Muted("Alcalde")
                NameText(mayor, 24)
            }
        }
        Spacer(Modifier.height(10.dp))
        Muted("Categoría: ${game.category}", Modifier.fillMaxWidth(), align = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Text(
            "%d:%02d".format(left / 60, left % 60), fontSize = 72.sp, fontFamily = if (dossier) Elite else null, fontWeight = if (dossier) null else FontWeight.Black,
            color = if (left <= 30) pal.under else MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().testTag("ask-timer"),
        )
        Spacer(Modifier.height(12.dp))
        Muted("Cuando alguien diga la palabra, toquen \"¡La adivinaron!\". Si se acaba el tiempo, pierden todos.", Modifier.fillMaxWidth(), align = TextAlign.Center)
    }
}

@Composable
fun HuntScreen(game: Game) {
    var pick by remember { mutableIntStateOf(-1) }
    Page(tab = "Alcalde") {
        Title(if (dossier) "¡La adivinaron!" else "¡La adivinaron! 🎉")
        Spacer(Modifier.height(4.dp))
        Muted("Pero alguien ya la sabía y los fue guiando. Discutan quién es el Infiltrado y tóquenlo.")
        Spacer(Modifier.height(12.dp))
        WordBox("La palabra", game.civilWord, pal.accent, Modifier.fillMaxWidth())
        SectionTitle("¿Quién es el Infiltrado?")
        game.players.forEachIndexed { i, p ->
            if (p.role != Role.ALCALDE) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = if (dossier) 0.dp else 4.dp).clickable { pick = i }.slab(if (dossier) 9.dp else 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Tag(i, p.name, if (dossier) 38.dp else 32.dp)
                    Spacer(Modifier.width(14.dp))
                    NameText(p.name, 20)
                }
            }
        }
        SectionTitle(if (dossier) "Para discutir" else "Temporizador de discusión")
        DiscussionTimer(game)
    }
    if (pick >= 0) {
        AppDialog({ pick = -1 }, "¿Acusar a ${game.players[pick].name}?", yes = "Acusar", no = "Cancelar") { val i = pick; pick = -1; game.accuse(i) }
    }
}

// ---------- Resultado ----------

private class RoundSummary(game: Game) {
    val roundType = game.roundType
    val civilWord = game.civilWord
    val undercoverWord = game.undercoverWord
    val category = game.category
    val players = game.players.toList()
}

@Composable
fun ResultScreen(game: Game, s: Screen.Result) {
    // Copia fija de la ronda que terminó: al tocar "Otra ronda" la siguiente se carga mientras esta pantalla
    // aún se desvanece, y sin la copia alcanzarían a verse las palabras y los roles nuevos
    val done = remember { RoundSummary(game) }
    val (emoji, title, color) = when (s.winner) {
        Winner.CIVILES -> Triple("🎉", "¡Ganan los civiles!", pal.civil)
        Winner.IMPOSTORES -> Triple("🕵️", "¡Ganan los impostores!", pal.under)
        Winner.MR_WHITE -> Triple("🎩", "¡Mr. White adivinó!", pal.white)
        Winner.PUEBLO -> Triple("🎯", "¡Atraparon al Infiltrado!", pal.civil)
        Winner.INFILTRADO -> Triple("🕵️", "¡El Infiltrado se escapó!", pal.under)
        Winner.TIEMPO -> Triple("⏰", "Se acabó el tiempo", pal.white)
    }
    var askReset by remember { mutableStateOf(false) }
    if (askReset) {
        AppDialog({ askReset = false }, "¿Reiniciar puntajes?", "Todos los jugadores vuelven a 0. No se puede deshacer.", "Poner en 0", "Cancelar") { askReset = false; game.resetScores() }
    }
    val sfx = LocalSfx.current
    LaunchedEffect(Unit) { sfx.play(Sound.SELLO) }
    Page(tab = "Resultado", bottom = {
        BigButton("Otra ronda") { game.startOrSetup() }
        Spacer(Modifier.height(10.dp))
        GhostButton("Cambiar jugadores") { game.screen = Screen.Setup }
    }) {
        if (dossier) {
            // Fotos de los impostores con cinta, título y sello
            val bad = remember {
                done.players.filter { it.role != Role.CIVIL && it.role != Role.ALCALDE }.let { l -> Rules.photoOrder(l.map { it.out }).map { l[it] } }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PhotoStack(bad)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    FitLine(center = false) { Title(lines(title, 14), 22) }
                    val solved = s.winner == Winner.CIVILES || s.winner == Winner.PUEBLO
                    Stamp(if (solved) R.drawable.x_s_cerr else R.drawable.x_s_sin, 138.dp, Modifier.padding(top = 10.dp), desc = if (solved) "Caso cerrado" else "Sin resolver")
                }
            }
        } else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(emoji, fontSize = 64.sp)
            Text(title, fontSize = 30.sp, fontWeight = FontWeight.Black, color = color, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        if (done.roundType == GameType.ALCALDE) {
            WordBox("La palabra", done.civilWord, pal.accent, Modifier.fillMaxWidth())
            if (s.winner == Winner.TIEMPO) {
                Muted("Nadie la adivinó a tiempo: esta ronda nadie suma.", Modifier.fillMaxWidth().padding(top = 8.dp), align = TextAlign.Center)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WordBox("Civiles", done.civilWord, pal.civil, Modifier.weight(1f))
                WordBox("Undercover", done.undercoverWord, pal.under, Modifier.weight(1f))
            }
        }
        Muted("Categoría: ${done.category}", Modifier.fillMaxWidth().padding(top = 8.dp), align = TextAlign.Center)

        SectionTitle("Esta ronda")
        done.players.forEachIndexed { i, p ->
            val pts = s.gained[p.name] ?: 0
            Row(Modifier.fillMaxWidth().then(if (dossier) Modifier.slab(6.dp) else Modifier.padding(vertical = 5.dp)), verticalAlignment = Alignment.CenterVertically) {
                Tag(i, p.name, if (dossier) 32.dp else 24.dp, dim = !p.alive)
                Spacer(Modifier.width(12.dp))
                NameText(p.name + if (!p.alive) " ✝" else "", 18, Modifier.weight(1f))
                Text(p.role.label, color = roleColor(p.role), fontSize = 15.sp, fontWeight = if (dossier) FontWeight.Bold else null)
                Text(if (pts > 0) "  +$pts" else "", fontWeight = FontWeight.Bold, color = pal.accent, modifier = Modifier.width(52.dp), textAlign = TextAlign.End)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Puntaje acumulado")
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { askReset = true }, modifier = Modifier.padding(top = 10.dp)) { Text("Reiniciar") }
        }
        game.scores.entries.filter { it.key in game.names }.sortedByDescending { it.value }.forEachIndexed { i, (n, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(if (i == 0 && v > 0) (if (dossier) "★ $n" else "👑 $n") else n, fontSize = 17.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$v", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun WordBox(label: String, word: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.then(if (dossier) Modifier.padding(vertical = 4.dp) else Modifier.background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(14.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (dossier) label.uppercase() else label, fontSize = if (dossier) 17.sp else 13.sp, fontFamily = if (dossier) Staat else null, color = color)
        Spacer(Modifier.height(4.dp))
        Text(word, fontSize = if (dossier) 24.sp else 20.sp, fontFamily = if (dossier) Elite else null, fontWeight = if (dossier) null else FontWeight.Bold, textAlign = TextAlign.Center)
    }
}
