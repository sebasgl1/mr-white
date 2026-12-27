package io.github.sebasgl1.mrwhite

import android.content.Context
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Pruebas de pantalla: juegan partidas completas tocando la app como lo haría una persona. */
@RunWith(AndroidJUnit4::class)
class FlowTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val names = listOf("Ana", "Beto", "Caro", "Dani", "Eli")

    @Before fun clean() {
        InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("mrwhite", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun SemanticsNodeInteractionsProvider.has(text: String) =
        onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun launchAndAddPlayers(count: Int): ActivityScenario<MainActivity> {
        val sc = ActivityScenario.launch(MainActivity::class.java)
        shot("inicio")
        rule.onNodeWithText("Jugar").performClick()
        names.take(count).forEach { n ->
            rule.onNode(hasSetTextAction()).performTextInput(n)
            rule.onNodeWithText("Agregar").performClick()
        }
        return sc
    }

    private fun SemanticsNodeInteractionsProvider.hasPart(text: String) =
        onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    /** Lo que solo debe verse mientras se mantiene presionado (puede ir con emoji delante). */
    private val secretTexts = listOf("Tu palabra es", "Eres Mr. White", "Eres el Alcalde", "Eres el Infiltrado", "No sabes la palabra")

    /** Elige un modo de juego (y la ayuda para Mr. White) en la configuración. */
    private fun choose(tag: String) {
        rule.onNodeWithTag("setup-list").performScrollToNode(hasTestTag(tag))
        rule.onNodeWithTag(tag).performClick()
    }

    /** Un toque por cada dedo: [picks] son las filas que recibe cada voto; para cuando ya votaron todos. */
    private fun vote(picks: List<Int>) {
        for (i in picks) {
            rule.waitForIdle()
            if (!rule.hasPart("Falta")) return
            rule.onAllNodesWithTag("voto")[i].performScrollTo().performClick()
        }
        rule.waitForIdle()
    }

    /** Captura para revisar el diseño; el flujo de compilación las recoge. */
    private fun shot(name: String) {
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        rule.waitForIdle()
        runCatching {
            val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
            java.io.File(dir).mkdirs()
            java.io.File(dir, "$style-$name.jpg").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        }
    }
    private var style = "expediente"

    /** Vota a los que vayan quedando hasta que termine la partida. */
    private fun playUntilResult(): Boolean {
        repeat(25) {
            rule.waitForIdle()
            when {
                rule.has("Otra ronda") -> return true
                rule.has("Ir a votar") -> rule.onNodeWithText("Ir a votar").performClick()
                rule.onAllNodesWithTag("voto").fetchSemanticsNodes().isNotEmpty() -> {
                    vote(List(20) { 0 })
                    shot("votado")
                    rule.onNodeWithTag("sacar").performClick()
                }
                rule.has("No era, continuar") -> rule.onNodeWithText("No era, continuar").performClick()
                rule.has("Adivinar") -> {
                    // Con la ayuda "Opciones" se elige de la lista; si no, se escribe
                    val chips = rule.onAllNodesWithTag("opcion")
                    if (chips.fetchSemanticsNodes().isNotEmpty()) chips[0].performScrollTo().performClick()
                    else rule.onNode(hasSetTextAction()).performTextInput("zzzz")
                    rule.onNodeWithText("Adivinar").performClick()
                }
                rule.has("Continuar") -> { shot("veredicto"); rule.onNodeWithText("Continuar").performClick() }
            }
        }
        rule.waitForIdle()
        return rule.has("Otra ronda")
    }

    /** Cada jugador mantiene presionado para ver su palabra y la pasa. */
    private fun revealAll(count: Int) {
        repeat(count) { i ->
            rule.onNodeWithTag("reveal-box").performTouchInput { down(center) }
            rule.waitForIdle()
            if (i == 0) shot("sobre-abierto")
            assertTrue("jugador $i no vio nada", secretTexts.any { rule.hasPart(it) })
            rule.onNodeWithTag("reveal-box").performTouchInput { up() }
            rule.waitForIdle()
            assertTrue("la palabra quedó a la vista", secretTexts.none { rule.hasPart(it) })
            rule.onNodeWithTag("reveal-next").performClick()
        }
    }

    @Test fun partidaCompletaHastaElResultado() {
        launchAndAddPlayers(5).use {
            rule.onNodeWithTag("setup-list").performScrollToNode(hasText("1 Undercover · 1 Mr. White", substring = true))
            rule.onNodeWithText("1 Undercover · 1 Mr. White", substring = true).assertExists()
            shot("roles")
            rule.onNodeWithTag("repartir").performClick()
            shot("sobre-cerrado")
            revealAll(5)
            assertTrue("la partida no terminó", playUntilResult())
            shot("resultado")
            // Al tocar las fotos pasa a la del siguiente impostor
            if (rule.hasPart("1 de 2")) {
                rule.onNodeWithTag("fotos").performClick()
                rule.waitForIdle()
                assertTrue(rule.hasPart("2 de 2"))
                shot("resultado-foto-2")
            }
            rule.onNodeWithText("Puntaje acumulado", substring = true, ignoreCase = true).assertExists()
            // Reiniciar puntajes pide confirmación
            rule.onNodeWithText("Reiniciar").performScrollTo().performClick()
            rule.onNodeWithText("¿Reiniciar puntajes?").assertExists()
            rule.onNodeWithText("Cancelar").performClick()
            rule.onNodeWithText("¿Reiniciar puntajes?").assertDoesNotExist()
            // Otra ronda vuelve a repartir
            rule.onNodeWithText("Otra ronda").performClick()
            rule.onNodeWithTag("reveal-box").assertExists()
        }
    }

    @Test fun partidaConElEstiloClasico() {
        style = "clasico"
        launchAndAddPlayers(5).use {
            choose("look-CLASICO")
            shot("jugadores")
            rule.onNodeWithTag("repartir").performClick()
            revealAll(5)
            assertTrue("la partida no terminó", playUntilResult())
            shot("resultado")
        }
    }

    @Test fun empateSeDesempataEntreLosMasVotados() {
        launchAndAddPlayers(4).use {
            rule.onNodeWithTag("repartir").performClick()
            revealAll(4)
            shot("pistas")
            rule.onNodeWithText("Ir a votar").performClick()
            // Sin todos los votos no se puede sacar a nadie
            vote(listOf(0, 1, 0))
            assertTrue(rule.onAllNodesWithTag("sacar").fetchSemanticsNodes().isEmpty())
            rule.onNodeWithText("Deshacer").performScrollTo().performClick()
            vote(listOf(0, 1))
            shot("empate")
            rule.onNodeWithText("Desempatar entre los dos").performClick()
            rule.waitForIdle()
            // Solo quedan los dos empatados y votan los otros dos; si vuelven a empatar, nadie sale
            assertTrue(rule.onAllNodesWithTag("voto").fetchSemanticsNodes().size == 2)
            shot("desempate")
            vote(listOf(0, 1))
            rule.onNodeWithText("Nadie sale, otra ronda").performClick()
            rule.waitForIdle()
            assertTrue(rule.has("Ir a votar"))
        }
    }

    @Test fun modoPreguntasConOpcionesParaMrWhite() {
        launchAndAddPlayers(5).use {
            choose("tipo-PREGUNTAS")
            choose("ayuda-OPCIONES")
            rule.onNodeWithTag("repartir").performClick()
            revealAll(5)
            // En vez de pistas, preguntas en cadena: "Ana  →  Beto"
            assertTrue("no salió la cadena de preguntas", rule.onAllNodes(hasText("→", substring = true)).fetchSemanticsNodes().size == 5)
            assertTrue("la partida no terminó", playUntilResult())
        }
    }

    @Test fun modoAlcaldeCompleto() {
        launchAndAddPlayers(4).use {
            choose("tipo-ALCALDE")
            rule.onNodeWithTag("repartir").performClick()
            revealAll(4)
            rule.onNodeWithTag("ask-timer").assertExists()
            rule.onNodeWithText("¡La adivinaron!").performClick()
            rule.onNodeWithText("¿Quién es el Infiltrado?", substring = true, ignoreCase = true).assertExists()
            // El Alcalde no se puede acusar: hay 3 candidatos
            val candidates = names.take(4).filter { rule.has(it) }
            assertTrue("candidatos: $candidates", candidates.size == 3)
            shot("infiltrado")
            rule.onNodeWithText(candidates.first()).performScrollTo().performClick()
            rule.onNodeWithText("Acusar").performClick()
            rule.waitForIdle()
            assertTrue(rule.hasPart("Atraparon") || rule.hasPart("escapó"))
            rule.onNodeWithText("Otra ronda").assertExists()
        }
    }

    @Test fun atrasPideConfirmacionDuranteLaPartida() {
        launchAndAddPlayers(4).use { sc ->
            rule.onNodeWithTag("repartir").performClick()
            revealAll(4)
            rule.onNodeWithText("Ir a votar").assertExists()
            sc.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            rule.onNodeWithText("¿Salir de la partida?").assertExists()
            rule.onNodeWithText("Seguir jugando").performClick()
            rule.onNodeWithText("Ir a votar").assertExists()
        }
    }

    @Test fun comoJugarYLetraGrande() {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithText("Cómo jugar").performClick()
            rule.onNodeWithText("Entendido").performClick()
            rule.onNodeWithText("Jugar").performClick()
            rule.onNodeWithTag("setup-list").performScrollToNode(hasTestTag("big-text"))
            rule.onNodeWithTag("big-text").performClick()
            rule.onNodeWithTag("big-text").assertIsOn()
            shot("letra-grande")
            // Con letra grande se puede seguir jugando
            rule.onNodeWithTag("repartir").assertExists()
        }
    }

    /** El botón abre el diálogo y se puede cerrar, haya o no internet y versión nueva. */
    @Test
    fun buscarActualizacion() {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithTag("update-check").performClick()
            rule.waitUntil(60_000) { rule.has("Cerrar") || rule.has("Ahora no") }
            rule.onNodeWithText(if (rule.has("Cerrar")) "Cerrar" else "Ahora no").performClick()
            rule.waitForIdle()
            assertTrue(rule.has("Jugar"))
        }
    }
}
