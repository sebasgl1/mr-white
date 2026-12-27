package io.github.sebasgl1.mrwhite

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Revisa la librería de palabras: sin vacíos y sin que una palabra aparezca en dos grupos. */
class WordsTest {
    private val words = JSONArray(File("src/main/assets/palabras.json").readText(Charsets.UTF_8))

    /** Igual que compara el juego (sin tildes, mayúsculas ni signos), pero lo de los paréntesis sí cuenta: "Vaca" ≠ "Vaca (recolecta)". */
    private fun key(s: String) = Rules.normalize(s.replace("(", " ").replace(")", " "))

    @Test fun hayPalabrasEnAmbosModos() {
        val modos = (0 until words.length()).map { words.getJSONObject(it).getString("modo") }
        assertTrue(modos.count { it == "General" } > 100)
        assertTrue(modos.count { it == "Colombiano" } > 50)
    }

    private fun group(i: Int) = words.getJSONObject(i).getJSONArray("palabras").let { a -> (0 until a.length()).map { a.getString(it).trim() } }

    @Test fun cadaGrupoTieneTresOCuatroPalabrasDistintas() {
        for (i in 0 until words.length()) {
            val g = group(i)
            assertTrue("grupo $i: $g", g.size in 3..4 && g.none { it.isEmpty() })
            for (a in g.indices) for (b in 0 until a) assertTrue("grupo $i con palabras iguales: $g", !Rules.sameWord(g[a], g[b]))
        }
    }

    @Test fun ningunaPalabraSeRepiteEntreGrupos() {
        val all = (0 until words.length()).flatMap { group(it) }.map { key(it) }
        val dup = all.groupingBy { it }.eachCount().filter { it.value > 1 }.keys
        assertEquals("palabras repetidas: $dup", 0, dup.size)
        val ids = (0 until words.length()).map { group(it).let { g -> Rules.pairId(g[0], g[1]) } }
        assertEquals("ids repetidos", ids.size, ids.toSet().size)
    }

    @Test fun hayGroserias() {
        assertTrue((0 until words.length()).count { words.getJSONObject(it).getBoolean("picante") } >= 40)
    }
}
