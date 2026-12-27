package io.github.sebasgl1.mrwhite

import java.text.Normalizer
import java.util.Random

enum class Role(val label: String) {
    CIVIL("Civil"), UNDERCOVER("Undercover"), MR_WHITE("Mr. White"),
    // Modo alcalde
    ALCALDE("Alcalde"), INFILTRADO("Infiltrado"),
}

/** CIVILES, IMPOSTORES y MR_WHITE son del juego clásico; PUEBLO, INFILTRADO y TIEMPO, del modo alcalde. */
enum class Winner { CIVILES, IMPOSTORES, MR_WHITE, PUEBLO, INFILTRADO, TIEMPO }

enum class GameType(val label: String, val desc: String) {
    CLASICO("Clásico", "Cada uno dice una pista de su palabra."),
    PREGUNTAS("Preguntas", "En vez de pistas, se hacen preguntas en cadena: cada uno le pregunta algo a otro sobre su palabra."),
    ALCALDE("Alcalde", "El Alcalde sabe la palabra y solo responde sí o no. Adivínenla en 4 minutos y luego descubran al Infiltrado, que también la sabía."),
}

enum class WhiteHelp(val label: String, val desc: String) {
    NADA("Sin ayuda", "Mr. White no recibe nada."),
    CATEGORIA("Categoría", "Mr. White ve la categoría de la palabra."),
    OPCIONES("Opciones", "Mr. White ve una lista de palabras y una es la de los civiles. Al final adivina eligiendo de la lista."),
}

/** Reglas del juego sin nada de Android, para poder probarlas en cada compilación. */
object Rules {
    fun maxImpostors(n: Int): Int = maxOf(1, (n - 1) / 2)

    /**
     * Cantidad sugerida (Undercover, Mr. White) según el número de jugadores. Máximo un Mr. White: con dos,
     * cada uno tiene su intento de adivinar y en la simulación de balance ganaban demasiado.
     */
    fun recommended(n: Int): Pair<Int, Int> {
        if (n < 3) return 1 to 0
        val total = Math.round(n * 0.4).toInt().coerceIn(1, maxImpostors(n))
        val wanted = if (n >= 5) 1 else 0
        val mw = wanted.coerceAtMost(total - 1).coerceAtLeast(0)
        return (total - mw) to mw
    }

    /** Peso para volver a ser impostor según el historial reciente (C/U/W por ronda). */
    fun impostorWeight(h: String): Double {
        val streak = h.reversed().takeWhile { it != 'C' }.length
        val recent = h.takeLast(3).count { it != 'C' }
        return if (streak >= 2) 0.05 else 1.0 / (1.0 + 1.5 * recent)
    }

    /**
     * Reparto "justo": al azar, pero quien fue impostor hace poco tiene menos probabilidad
     * de volver a serlo, y casi nunca tres veces seguidas.
     */
    fun assignRoles(names: List<String>, undercover: Int, white: Int, hist: Map<String, String>, rng: Random): List<Role> {
        val pool = names.indices.toMutableList()
        val chosen = mutableListOf<Int>()
        repeat(undercover + white) {
            val w = pool.map { impostorWeight(hist[names[it]] ?: "") }
            var r = rng.nextDouble() * w.sum()
            var pick = pool.last()
            for ((j, i) in pool.withIndex()) {
                r -= w[j]
                if (r <= 0) { pick = i; break }
            }
            chosen.add(pick)
            pool.remove(pick)
        }
        // Mr. White: preferir a quien no lo fue en la ronda anterior
        val whites = chosen
            .sortedBy { (if ((hist[names[it]] ?: "").endsWith("W")) 1.0 else 0.0) + rng.nextDouble() * 0.9 }
            .take(white).toSet()
        return names.indices.map { i ->
            if (i in whites) Role.MR_WHITE else if (i in chosen) Role.UNDERCOVER else Role.CIVIL
        }
    }

    fun pushHistory(hist: Map<String, String>, names: List<String>, roles: List<Role>): Map<String, String> {
        val out = hist.toMutableMap()
        names.forEachIndexed { i, n ->
            val c = when (roles[i]) { Role.UNDERCOVER -> 'U'; Role.MR_WHITE -> 'W'; else -> 'C' }
            out[n] = ((out[n] ?: "") + c).takeLast(6)
        }
        return out
    }

    /** Orden de pistas: empieza alguien vivo al azar, pero nunca Mr. White. */
    fun clueOrder(roles: List<Role>, alive: List<Boolean>, rng: Random): List<Int> {
        val live = roles.indices.filter { alive[it] }
        if (live.isEmpty()) return live
        val starters = live.filter { roles[it] != Role.MR_WHITE }.ifEmpty { live }
        val start = live.indexOf(starters[rng.nextInt(starters.size)])
        return live.drop(start) + live.take(start)
    }

    /**
     * Modo preguntas: cadena al azar donde cada uno le pregunta al siguiente y el último al primero.
     * Así todos preguntan y responden una vez, sin que sea siempre al vecino. Mr. White nunca empieza.
     */
    fun questionOrder(roles: List<Role>, alive: List<Boolean>, rng: Random): List<Int> {
        val live = roles.indices.filter { alive[it] }.shuffled(rng)
        val start = live.indexOfFirst { roles[it] != Role.MR_WHITE }
        return if (start <= 0) live else live.drop(start) + live.take(start)
    }

    /** Modo alcalde: un Alcalde y un Infiltrado al azar, evitando repetir los de la ronda anterior. */
    fun mayorRoles(n: Int, rng: Random, lastMayor: Int = -1, lastInsider: Int = -1): List<Role> {
        val all = (0 until n).toList()
        val mayors = all.filter { it != lastMayor }.ifEmpty { all }
        val mayor = mayors[rng.nextInt(mayors.size)]
        val others = all.filter { it != mayor }
        val insiders = others.filter { it != lastInsider }.ifEmpty { others }
        val insider = insiders[rng.nextInt(insiders.size)]
        return all.map { if (it == mayor) Role.ALCALDE else if (it == insider) Role.INFILTRADO else Role.CIVIL }
    }

    /**
     * Ayuda "Opciones" para Mr. White: la palabra de los civiles, la del Undercover (como trampa) y otras de la
     * misma categoría, revueltas y sin repetidas. Son 16: con 10, Mr. White ganaba demasiado en la simulación.
     */
    fun whiteOptions(civil: String, under: String, others: List<String>, rng: Random, size: Int = 16): List<String> {
        val seen = mutableSetOf(normalize(civil), normalize(under))
        val fill = others.shuffled(rng).filter { seen.add(normalize(it)) }.take(size - 2)
        return (fill + civil + under).shuffled(rng)
    }

    /** Cuántos votan: todos los vivos. En el desempate votan solo los que no están empatados (si queda alguno). */
    fun voters(alive: Int, tied: Int): Int = if (tied in 1 until alive) alive - tied else alive

    /** Los más votados: uno solo sale; varios son empate; vacío si todos votaron en blanco. */
    fun leaders(votes: List<Int>): List<Int> {
        val max = votes.maxOrNull() ?: 0
        return if (max <= 0) emptyList() else votes.indices.filter { votes[it] == max }
    }

    /**
     * Elige dos palabras distintas de un grupo: la de los civiles y la del Undercover. Si el grupo tiene tres o
     * más, nunca repite las mismas dos de la última vez ([last], sin importar el orden).
     */
    fun pickWords(words: List<String>, last: Set<String>, rng: Random): Pair<String, String> {
        val pairs = words.indices.flatMap { i -> words.indices.filter { it != i }.map { words[i] to words[it] } }
        val fresh = pairs.filter { setOf(it.first, it.second) != last }.ifEmpty { pairs }
        return fresh[rng.nextInt(fresh.size)]
    }

    /**
     * Orden de las fotos en el resultado: el último al que pillaron va adelante y al final los que nadie descubrió.
     * [out] = turno en que salió cada uno (0 = no salió). Devuelve posiciones de la lista.
     */
    fun photoOrder(out: List<Int>): List<Int> = out.indices.sortedByDescending { out[it] }

    /** Quién gana tras una eliminación, o null si el juego sigue. */
    fun winner(roles: List<Role>, alive: List<Boolean>): Winner? {
        val impostors = roles.indices.count { alive[it] && roles[it] != Role.CIVIL }
        val civilians = roles.indices.count { alive[it] && roles[it] == Role.CIVIL }
        return if (impostors == 0) Winner.CIVILES else if (civilians <= 1) Winner.IMPOSTORES else null
    }

    /**
     * Puntos de la ronda. Civiles que ganan: +2. Impostores vivos al ganar: Undercover +10, Mr. White +6.
     * Si Mr. White adivina: +6 para él y +2 para los demás impostores que sigan vivos.
     * Modo alcalde: si atrapan al Infiltrado, +2 para todos los demás (Alcalde incluido); si se escapa, +6 para él;
     * si nadie adivina la palabra a tiempo, nadie suma.
     */
    fun points(w: Winner, roles: List<Role>, alive: List<Boolean>, whiteIndex: Int = -1): List<Int> =
        roles.indices.map { i ->
            when (w) {
                Winner.CIVILES -> if (roles[i] == Role.CIVIL) 2 else 0
                Winner.IMPOSTORES ->
                    if (!alive[i]) 0 else if (roles[i] == Role.UNDERCOVER) 10 else if (roles[i] == Role.MR_WHITE) 6 else 0
                Winner.MR_WHITE ->
                    if (i == whiteIndex) 6 else if (roles[i] != Role.CIVIL && alive[i]) 2 else 0
                Winner.PUEBLO -> if (roles[i] == Role.INFILTRADO) 0 else 2
                Winner.INFILTRADO -> if (roles[i] == Role.INFILTRADO) 6 else 0
                Winner.TIEMPO -> 0
            }
        }

    fun normalize(s: String): String =
        Normalizer.normalize(s.replace(Regex("\\(.*?\\)"), " ").trim().lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9 ]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    private val ARTICLES = setOf("el", "la", "los", "las", "un", "una", "unos", "unas")

    /** Formas posibles de una palabra sin plural: mesas→mesa, trenes→tren, cafés→café, luces→luz. */
    private fun forms(t: String): Set<String> {
        val out = mutableSetOf(t)
        if (t.length > 3 && t.endsWith("s")) out.add(t.dropLast(1))
        if (t.length > 4 && t.endsWith("es")) out.add(t.dropLast(2))
        if (t.length > 4 && t.endsWith("ces")) out.add(t.dropLast(3) + "z")
        return out
    }

    private fun tokens(s: String): List<String> =
        normalize(s).split(" ").filter { it.isNotEmpty() && it !in ARTICLES }

    /** Compara la adivinanza con la palabra sin importar tildes, mayúsculas, artículos ni plurales. */
    fun sameWord(guess: String, word: String): Boolean {
        val g = tokens(guess)
        val w = tokens(word)
        if (g.isEmpty() || g.size != w.size) return false
        return g.indices.all { (forms(g[it]) intersect forms(w[it])).isNotEmpty() }
    }

    /** Identificador estable de un par: no cambia si se agregan o quitan otros pares de la librería. */
    fun pairId(a: String, b: String): String {
        val crc = java.util.zip.CRC32()
        crc.update("$a|$b".toByteArray(Charsets.UTF_8))
        return "p" + java.lang.Long.toHexString(crc.value)
    }
}
