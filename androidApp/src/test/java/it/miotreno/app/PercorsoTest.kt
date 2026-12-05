package it.miotreno.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L'app vera, dall'inizio: primo avvio, le tre sezioni, Per te, Impostazioni, Funzioni, Avvisi e il ritorno indietro.
 * Se una schermata si blocca o la navigazione si rompe, la prova fallisce; le foto (Vero-*.png) mostrano l'app come la
 * vede chi la installa, senza dati.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w390dp-h844dp-xxhdpi")
class PercorsoTest {
    @get:Rule
    val regola = createAndroidComposeRule<MainActivity>()

    private var passo = 0

    private fun foto(nome: String) {
        regola.waitForIdle()
        passo++
        regola.onRoot().captureRoboImage("build/schermate/Vero-${passo.toString().padStart(2, '0')}-$nome.png")
    }

    private val scheda = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    /** Tocca il primo elemento con quel testo, dopo averlo portato sullo schermo se la pagina scorre. */
    private fun tocca(testo: String) {
        val nodo = regola.onAllNodes(hasText(testo) and hasClickAction()).onFirst()
        runCatching { nodo.performScrollTo() }
        nodo.performClick()
        regola.waitForIdle()
    }

    private fun toccaScheda(testo: String) {
        regola.onAllNodes(hasText(testo) and scheda).onFirst().performClick()
        regola.waitForIdle()
    }

    private fun indietro() {
        regola.onAllNodes(hasContentDescription("Indietro") and hasClickAction()).onFirst().performClick()
        regola.waitForIdle()
    }

    @Test
    fun percorso() {
        foto("PrimoAvvio")
        tocca("Iniziamo")
        foto("CasaLavoro")
        tocca("Salta")
        foto("Funzioni")
        tocca("Salta")
        foto("Dati")
        tocca("Fatto")
        foto("Pianifica")

        toccaScheda("Partenze")
        foto("Partenze")
        toccaScheda("Per te")
        foto("PerTe")

        tocca("Impostazioni")
        foto("Impostazioni")
        tocca("Funzioni")
        foto("Funzioni")
        indietro()
        tocca("Solo su questo telefono")
        foto("Allinea")
        indietro()
        tocca("Informazioni e contribuisci")
        foto("Informazioni")
        tocca("Fonti dei dati")
        foto("Fonti")
        indietro()
        tocca("Privacy e dati")
        foto("Privacy")
        indietro()
        indietro()
        tocca("Abbonamento")
        foto("Abbonamento")
        tocca("Aggiungi abbonamento")
        foto("NuovoAbbonamento")
        indietro()
        indietro()
        indietro()

        regola.onAllNodes(hasContentDescription("Avvisi e scioperi", substring = true) and hasClickAction()).onFirst().performClick()
        foto("Avvisi")
        indietro()

        toccaScheda("Pianifica")
        foto("PianificaDiNuovo")
        tocca("Treno")
        foto("TrenoPerNumero")
        indietro()
        tocca("Stazione")
        foto("SceltaStazione")
    }
}
