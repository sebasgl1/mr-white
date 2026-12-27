package io.github.sebasgl1.mrwhite

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** Grupo de 3 o 4 palabras parecidas; en cada ronda se usan dos al azar. */
data class WordGroup(
    val id: String,
    val modo: String,
    val categoria: String,
    val words: List<String>,
    val picante: Boolean,
)

/** [out] = en qué turno lo eliminaron; 0 si no ha salido. */
data class Player(val name: String, val role: Role, val word: String?, val alive: Boolean = true, val out: Int = 0)

sealed class Screen {
    data object Home : Screen()
    data object HowTo : Screen()
    data object Setup : Screen()
    data class Reveal(val index: Int) : Screen()
    data object Discuss : Screen()
    data object Vote : Screen()
    data class Eliminated(val index: Int) : Screen()
    data class WhiteGuess(val index: Int) : Screen()
    data class GuessFailed(val index: Int, val guess: String) : Screen()
    data class Result(val winner: Winner, val gained: Map<String, Int>) : Screen()
    // Modo alcalde
    data object Ask : Screen()
    data object Hunt : Screen()
}

val MODOS = listOf("Todo", "General", "Colombiano")

class Game(context: Context) {
    private val prefs = context.getSharedPreferences("mrwhite", Context.MODE_PRIVATE)
    private val allWords: List<WordGroup> = loadWords(context)
    private val rng = SecureRandom()

    // Configuración (se guarda entre sesiones)
    val names = mutableStateListOf<String>().apply {
        addAll((prefs.getString("players", "") ?: "").split("\n").filter { it.isNotBlank() })
    }
    var undercover by mutableIntStateOf(prefs.getInt("uc", 1))
    var white by mutableIntStateOf(prefs.getInt("mw", 1))
    var modo by mutableStateOf(prefs.getString("modo", "Todo") ?: "Todo")
    var picante by mutableStateOf(prefs.getBoolean("picante", false))
    var bigText by mutableStateOf(prefs.getBoolean("bigText", false))
    var look by mutableStateOf(enumPref("look", Look.EXPEDIENTE))
    var sonido by mutableStateOf(prefs.getBoolean("sonido", true))
    var tipo by mutableStateOf(enumPref("tipo", GameType.CLASICO))
    var ayuda by mutableStateOf(enumPref("ayuda", WhiteHelp.NADA))

    // Partida en curso
    val players = mutableStateListOf<Player>()
    val scores = mutableStateMapOf<String, Int>()
    var screen by mutableStateOf<Screen>(Screen.Home)
    var order by mutableStateOf(listOf<Int>())
    var round by mutableIntStateOf(1)
    var civilWord by mutableStateOf("")
    var undercoverWord by mutableStateOf("")
    var category by mutableStateOf("")
    /** Hora (ms) en que se acaba el temporizador de discusión; 0 = apagado. Vive aquí para no reiniciarse al ir a votar. */
    var timerEnd by mutableStateOf(0L)
    /** Tiempo (ms) que queda con el temporizador en pausa; con el que arranca al darle play. */
    var timerLeft by mutableStateOf(DISCUSS_MS)
    /** Votos por jugador, y el orden en que se anotaron para poder deshacer (-1 = no votó). */
    val votes = mutableStateListOf<Int>()
    val voteLog = mutableStateListOf<Int>()
    /** Empatados entre los que se desempata; vacío en la votación normal. */
    var tied by mutableStateOf(listOf<Int>())
    /** Grupo de palabras de la ronda mientras se reparte; null cuando la ronda ya quedó contada (ver commitRound). */
    private var pairId: String? = null
    /** Modo y ayuda de la partida en curso (la configuración puede cambiar después). */
    var roundType by mutableStateOf(GameType.CLASICO)
    var roundHelp by mutableStateOf(WhiteHelp.NADA)
    /** Lista de opciones que ve Mr. White con la ayuda "Opciones"; vacía si no aplica. */
    var whiteOptions by mutableStateOf(listOf<String>())

    /** Rondas jugadas en este celular: numera los casos en la carátula. */
    var casesPlayed by mutableIntStateOf(prefs.getInt("cases", 0))
        private set

    init {
        loadScores()
        restoreState()
    }

    val impostors get() = undercover + white
    val civilians get() = names.size - impostors

    fun maxImpostors() = Rules.maxImpostors(names.size)

    /** Mensaje de error de la configuración, o null si se puede jugar. */
    fun setupError(): String? = when {
        names.size < 3 -> "Se necesitan mínimo 3 jugadores"
        tipo == GameType.ALCALDE && names.size < 4 -> "El modo Alcalde necesita mínimo 4 jugadores"
        tipo == GameType.ALCALDE -> if (poolFor().isEmpty()) "No hay palabras para este modo" else null
        impostors < 1 -> "Debe haber al menos un Undercover o un Mr. White"
        civilians < 2 || civilians <= impostors -> "Hay demasiados impostores para ${names.size} jugadores"
        poolFor().isEmpty() -> "No hay palabras para este modo"
        else -> null
    }

    fun addName(raw: String): Boolean {
        val n = raw.trim().replace("\n", " ")
        if (n.isEmpty() || names.any { it.equals(n, ignoreCase = true) }) return false
        names.add(n)
        applyRecommended()
        return true
    }

    fun removeName(n: String) {
        names.remove(n); applyRecommended()
    }

    fun moveName(from: Int, to: Int) {
        if (to !in names.indices) return
        val n = names.removeAt(from); names.add(to, n); saveConfig()
    }

    fun setCounts(uc: Int, mw: Int) {
        undercover = uc.coerceAtLeast(0); white = mw.coerceAtLeast(0); saveConfig()
    }

    fun recommended(): Pair<Int, Int> = Rules.recommended(names.size)

    val isRecommended get() = recommended() == (undercover to white)

    /** Al cambiar los jugadores se ponen las cantidades sugeridas; luego se pueden ajustar a mano. */
    fun applyRecommended() {
        val (uc, mw) = recommended()
        undercover = uc; white = mw
        saveConfig()
    }

    fun saveConfig() {
        prefs.edit()
            .putString("players", names.joinToString("\n"))
            .putInt("uc", undercover).putInt("mw", white)
            .putString("modo", modo).putBoolean("picante", picante).putBoolean("bigText", bigText)
            .putString("tipo", tipo.name).putString("ayuda", ayuda.name)
            .putString("look", look.name).putBoolean("sonido", sonido)
            .apply()
    }

    private fun poolFor(): List<WordGroup> = allWords.filter {
        (modo == "Todo" || it.modo == modo) && (picante || !it.picante)
    }

    // ---------- Partida ----------

    /** "Otra ronda": si la configuración ya no sirve, lleva a la pantalla de jugadores en vez de no hacer nada. */
    fun startOrSetup() {
        if (setupError() != null) screen = Screen.Setup else start()
    }

    fun start() {
        if (setupError() != null) return
        stopTimer()
        saveConfig()
        val pool = poolFor()
        // "used2": ids estables por texto (los de antes eran por posición en la librería)
        val used = prefs.getStringSet("used2", emptySet()) ?: emptySet()
        val last = prefs.getString("lastPair", null)
        // Si ya salieron todas, se vuelve a empezar, pero sin repetir enseguida el último par
        val fresh = pool.filter { it.id !in used }.ifEmpty { pool.filter { it.id != last }.ifEmpty { pool } }
        val pair = fresh[rng.nextInt(fresh.size)]
        pairId = pair.id
        prefs.edit().putString("lastPair", pair.id).apply()

        roundType = tipo
        roundHelp = ayuda
        val mayor = roundType == GameType.ALCALDE

        // Dos palabras al azar del grupo: aunque el grupo se repita, no se sabe cuál es la otra palabra
        val (civil, under) = Rules.pickWords(pair.words, (prefs.getString("w:" + pair.id, "") ?: "").split("|").toSet(), rng)
        civilWord = civil; undercoverWord = under
        if (mayor) undercoverWord = ""
        category = pair.categoria

        val list = names.toList()
        val roles = if (mayor) {
            Rules.mayorRoles(list.size, rng, list.indexOf(prefs.getString("lastMayor", "") ?: ""), list.indexOf(prefs.getString("lastInsider", "") ?: ""))
        } else {
            Rules.assignRoles(list, undercover, white, loadHistory(), rng)
        }

        players.clear()
        list.forEachIndexed { i, n ->
            val word = when (roles[i]) {
                Role.CIVIL -> if (mayor) null else civilWord
                Role.UNDERCOVER -> undercoverWord
                Role.MR_WHITE -> null
                Role.ALCALDE, Role.INFILTRADO -> civilWord
            }
            players.add(Player(n, roles[i], word))
        }
        whiteOptions = if (!mayor && roundHelp == WhiteHelp.OPCIONES && Role.MR_WHITE in roles) {
            val sameCategory = allWords.filter { it.categoria == pair.categoria && it.id != pair.id && (picante || !it.picante) }
            Rules.whiteOptions(civilWord, undercoverWord, sameCategory.flatMap { it.words }, rng)
        } else emptyList()
        list.forEach { if (it !in scores) scores[it] = 0 }
        round = 1
        order = newOrder()
        screen = Screen.Reveal(0)
    }

    private fun newOrder(): List<Int> {
        val roles = players.map { it.role }
        val alive = players.map { it.alive }
        return when (roundType) {
            GameType.PREGUNTAS -> Rules.questionOrder(roles, alive, rng)
            GameType.CLASICO -> Rules.clueOrder(roles, alive, rng)
            GameType.ALCALDE -> emptyList()
        }
    }

    fun nextReveal(index: Int) {
        if (index + 1 < players.size) {
            screen = Screen.Reveal(index + 1)
        } else {
            commitRound()
            if (roundType == GameType.ALCALDE) {
                timerEnd = System.currentTimeMillis() + MAYOR_MS
                screen = Screen.Ask
            } else {
                screen = Screen.Discuss
            }
        }
    }

    // ---------- Modo alcalde ----------

    val mayorIndex get() = players.indexOfFirst { it.role == Role.ALCALDE }

    /** Alguien dijo la palabra: ahora hay que descubrir al Infiltrado. */
    fun wordGuessed() {
        timerEnd = 0L
        screen = Screen.Hunt
    }

    /** El grupo acusa a alguien de ser el Infiltrado. */
    fun accuse(index: Int) = finish(if (players[index].role == Role.INFILTRADO) Winner.PUEBLO else Winner.INFILTRADO)

    /** Se acabó el temporizador (ya sonó). En el modo alcalde, si nadie adivinó, pierden todos. */
    fun onTimerEnd() {
        timerLeft = DISCUSS_MS
        if (screen == Screen.Ask) finish(Winner.TIEMPO)
    }

    /**
     * Cuando todos ya vieron su palabra, la ronda cuenta: el par queda usado y los roles pasan al historial
     * del reparto justo. Si se sale antes de terminar de repartir, la ronda no cuenta.
     */
    private fun commitRound() {
        val id = pairId ?: return
        pairId = null
        val used = prefs.getStringSet("used2", emptySet()) ?: emptySet()
        val pool = poolFor().map { it.id }.toSet()
        // Si este par salió porque ya se habían usado todas, se empieza la cuenta de nuevo
        val base = if (id in used && pool.isNotEmpty() && used.containsAll(pool)) used - pool else used
        prefs.edit().putStringSet("used2", base + id).remove("used")
            .apply { if (undercoverWord.isNotEmpty()) putString("w:$id", "$civilWord|$undercoverWord") }
            .apply()
        if (roundType == GameType.ALCALDE) {
            prefs.edit()
                .putString("lastMayor", players.firstOrNull { it.role == Role.ALCALDE }?.name)
                .putString("lastInsider", players.firstOrNull { it.role == Role.INFILTRADO }?.name)
                .apply()
        } else {
            saveHistory(Rules.pushHistory(loadHistory(), players.map { it.name }, players.map { it.role }))
        }
    }

    // ---------- Temporizador de discusión ----------

    fun stopTimer() {
        timerEnd = 0L; timerLeft = DISCUSS_MS
    }

    fun toggleTimer() {
        val now = System.currentTimeMillis()
        if (timerEnd > 0) { timerLeft = (timerEnd - now).coerceAtLeast(1000L); timerEnd = 0L } else timerEnd = now + timerLeft
    }

    fun addTime(ms: Long) {
        val now = System.currentTimeMillis()
        if (timerEnd > 0) timerEnd = (timerEnd + ms).coerceIn(now + 5_000L, now + MAX_MS)
        else timerLeft = (timerLeft + ms).coerceIn(30_000L, MAX_MS)
    }

    // ---------- Votación ----------

    private fun clearVotes() {
        votes.clear(); players.forEach { _ -> votes.add(0) }
        voteLog.clear()
    }

    fun startVote() {
        tied = emptyList(); clearVotes(); screen = Screen.Vote
    }

    val candidates get() = tied.ifEmpty { players.indices.filter { players[it].alive } }
    val voters get() = Rules.voters(players.count { it.alive }, tied.size)
    val votesMissing get() = (voters - voteLog.size).coerceAtLeast(0)
    val leaders get() = Rules.leaders(votes.toList())

    /** Un voto para [index], o -1 si alguien no votó. */
    fun vote(index: Int) {
        if (votesMissing == 0 || (index >= 0 && index !in candidates)) return
        if (index >= 0) votes[index] = votes[index] + 1
        voteLog.add(index)
    }

    fun undoVote() {
        if (voteLog.isEmpty()) return
        val i = voteLog.removeAt(voteLog.size - 1)
        if (i >= 0) votes[i] = votes[i] - 1
    }

    /** Los empatados dan otra pista y los demás vuelven a votar, solo entre ellos. */
    fun breakTie() {
        tied = leaders; clearVotes()
    }

    /** Nadie sale: sigue otra ronda de pistas con los mismos jugadores. */
    fun nobodyOut() = nextClues()

    private fun nextClues() {
        round++; order = newOrder(); stopTimer(); screen = Screen.Discuss
    }

    fun eliminate(index: Int) {
        players[index] = players[index].copy(alive = false, out = players.maxOf { it.out } + 1)
        screen = if (players[index].role == Role.MR_WHITE) Screen.WhiteGuess(index) else Screen.Eliminated(index)
    }

    fun whiteGuess(index: Int, guess: String) {
        if (Rules.sameWord(guess, civilWord)) finish(Winner.MR_WHITE, index)
        else screen = Screen.GuessFailed(index, guess.trim())
    }

    /** El grupo decide que la adivinanza de Mr. White sí era correcta. */
    fun acceptGuess(index: Int) = finish(Winner.MR_WHITE, index)

    fun continueAfterElimination() {
        val w = Rules.winner(players.map { it.role }, players.map { it.alive })
        if (w != null) finish(w)
        else nextClues()
    }

    private fun finish(w: Winner, whiteIndex: Int = -1) {
        timerEnd = 0L
        val pts = Rules.points(w, players.map { it.role }, players.map { it.alive }, whiteIndex)
        val gained = mutableMapOf<String, Int>()
        players.forEachIndexed { i, p ->
            gained[p.name] = pts[i]
            scores[p.name] = (scores[p.name] ?: 0) + pts[i]
        }
        casesPlayed++
        prefs.edit().putInt("cases", casesPlayed).apply()
        saveScores()
        screen = Screen.Result(w, gained)
    }

    fun resetScores() {
        scores.keys.toList().forEach { scores[it] = 0 }
        saveScores()
    }

    // ---------- Guardado ----------

    private fun saveScores() {
        val o = JSONObject()
        scores.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("scores", o.toString()).apply()
    }

    private fun loadScores() {
        runCatching {
            val o = JSONObject(prefs.getString("scores", "{}") ?: "{}")
            for (k in o.keys()) scores[k] = o.getInt(k)
        }
    }

    private fun loadHistory(): Map<String, String> = runCatching {
        val o = JSONObject(prefs.getString("history", "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrElse { emptyMap() }

    private fun saveHistory(h: Map<String, String>) {
        prefs.edit().putString("history", JSONObject(h).toString()).apply()
    }

    /** Guarda la partida en curso para retomarla si Android cierra la app. */
    fun saveState() {
        val s = screen
        if (s is Screen.Home || s is Screen.HowTo || s is Screen.Setup || players.isEmpty()) {
            prefs.edit().remove("state").apply()
            return
        }
        val o = JSONObject()
        o.put("t", System.currentTimeMillis())
        val ps = JSONArray()
        players.forEach { p ->
            ps.put(JSONObject().put("n", p.name).put("r", p.role.name).put("w", p.word ?: "").put("a", p.alive).put("o", p.out))
        }
        val ord = JSONArray()
        order.forEach { ord.put(it) }
        o.put("players", ps).put("order", ord)
        o.put("round", round).put("civil", civilWord).put("under", undercoverWord).put("cat", category)
        pairId?.let { o.put("pair", it) }
        o.put("type", roundType.name).put("help", roundHelp.name).put("timer", timerEnd)
        o.put("options", JSONArray().apply { whiteOptions.forEach { put(it) } })
        when (s) {
            is Screen.Reveal -> o.put("screen", "reveal").put("index", s.index)
            is Screen.Discuss -> o.put("screen", "discuss")
            is Screen.Vote -> o.put("screen", "vote")
            is Screen.Eliminated -> o.put("screen", "eliminated").put("index", s.index)
            is Screen.WhiteGuess -> o.put("screen", "whiteguess").put("index", s.index)
            is Screen.GuessFailed -> o.put("screen", "guessfailed").put("index", s.index).put("guess", s.guess)
            is Screen.Ask -> o.put("screen", "ask")
            is Screen.Hunt -> o.put("screen", "hunt")
            is Screen.Result -> {
                val g = JSONObject()
                s.gained.forEach { (k, v) -> g.put(k, v) }
                o.put("screen", "result").put("winner", s.winner.name).put("gained", g)
            }
            else -> {}
        }
        prefs.edit().putString("state", o.toString()).apply()
    }

    private fun restoreState() {
        val raw = prefs.getString("state", null) ?: return
        try {
            val o = JSONObject(raw)
            // Una partida abandonada hace más de 6 horas no se retoma
            if (System.currentTimeMillis() - o.optLong("t", 0L) > RESUME_MS) {
                prefs.edit().remove("state").apply()
                return
            }
            val ps = o.getJSONArray("players")
            val list = (0 until ps.length()).map { i ->
                val p = ps.getJSONObject(i)
                val role = Role.valueOf(p.getString("r"))
                Player(p.getString("n"), role, p.getString("w").ifEmpty { null }, p.getBoolean("a"), p.optInt("o", 0))
            }
            if (list.isEmpty()) return
            val ord = o.getJSONArray("order")
            val index = o.optInt("index", 0).coerceIn(0, list.size - 1)
            val scr: Screen? = when (o.getString("screen")) {
                "reveal" -> Screen.Reveal(index)
                "discuss" -> Screen.Discuss
                "vote" -> Screen.Vote
                "eliminated" -> Screen.Eliminated(index)
                "whiteguess" -> Screen.WhiteGuess(index)
                "guessfailed" -> Screen.GuessFailed(index, o.optString("guess"))
                "ask" -> Screen.Ask
                "hunt" -> Screen.Hunt
                "result" -> {
                    val g = o.getJSONObject("gained")
                    Screen.Result(Winner.valueOf(o.getString("winner")), g.keys().asSequence().associateWith { g.getInt(it) })
                }
                else -> null
            }
            if (scr == null) return
            players.clear()
            players.addAll(list)
            order = (0 until ord.length()).map { ord.getInt(it) }.filter { it in list.indices }
            round = o.getInt("round")
            civilWord = o.getString("civil")
            undercoverWord = o.getString("under")
            category = o.getString("cat")
            pairId = if (scr is Screen.Reveal) o.optString("pair").ifEmpty { null } else null
            roundType = runCatching { GameType.valueOf(o.getString("type")) }.getOrDefault(GameType.CLASICO)
            roundHelp = runCatching { WhiteHelp.valueOf(o.getString("help")) }.getOrDefault(WhiteHelp.NADA)
            whiteOptions = o.optJSONArray("options")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            // El temporizador sigue donde iba; si en el modo alcalde ya se acabó, suena y termina la ronda
            val now = System.currentTimeMillis()
            val timer = o.optLong("timer", 0L)
            timerEnd = if (timer > now) timer else if (scr == Screen.Ask) now else 0L
            clearVotes()
            screen = scr
        } catch (e: Exception) {
            prefs.edit().remove("state").apply()
        }
    }

    private inline fun <reified T : Enum<T>> enumPref(key: String, default: T): T =
        runCatching { enumValueOf<T>(prefs.getString(key, null) ?: default.name) }.getOrDefault(default)

    companion object {
        const val RESUME_MS = 6 * 60 * 60 * 1000L
        const val DISCUSS_MS = 2 * 60 * 1000L
        const val MAX_MS = 15 * 60 * 1000L
        /** Tiempo para adivinar la palabra en el modo alcalde. */
        const val MAYOR_MS = 4 * 60 * 1000L

        private fun loadWords(context: Context): List<WordGroup> {
            val text = context.assets.open("palabras.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONArray(text)
            return (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val w = o.getJSONArray("palabras").let { a -> (0 until a.length()).map { a.getString(it) } }
                WordGroup(
                    // Con las dos primeras palabras, igual que en las versiones con parejas fijas: se conserva lo ya jugado
                    id = Rules.pairId(w[0], w[1]),
                    modo = o.getString("modo"),
                    categoria = o.getString("categoria"),
                    words = w,
                    picante = o.optBoolean("picante", false),
                )
            }
        }
    }
}
