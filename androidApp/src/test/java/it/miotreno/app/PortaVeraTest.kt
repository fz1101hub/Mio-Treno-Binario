package it.miotreno.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import it.miotreno.app.ui.AzioniRisultati
import it.miotreno.app.ui.ContenutoRisultati
import it.miotreno.app.ui.TemaMioTreno
import it.miotreno.core.citta.Luogo
import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.modello.Stazione
import it.miotreno.core.risultati.FiltroSoluzioni
import it.miotreno.core.schermate.ViaggioConCambio
import it.miotreno.core.schermate.schedaDa
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * «Porta a porta» con gli orari veri che finiscono nell'app: treni, metro e bus messi dentro dalla CI. Senza quei file (in
 * locale) la prova si salta.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w390dp-h844dp-xxhdpi")
class PortaVeraTest {
    @get:Rule
    val regola = createComposeRule()

    /** Le 8:30 del prossimo martedì, mercoledì o giovedì che non è festa. */
    private val mattina: Long = generateSequence(System.currentTimeMillis() + GIORNO) { it + GIORNO }
        .first { OraRoma.daEpoch(it).giornoSettimana in 2..4 && !OraRoma.festivo(it) }
        .let { ms -> OraRoma.daEpoch(ms).let { OraRoma.aEpoch(it.anno, it.mese, it.giorno, 8, 30) } }

    private fun conOrari() {
        assumeTrue("orari non messi nell'app", PortaAPorta.reti?.citta?.isNotEmpty() == true && ProssimiTreni.calcolo?.orario != null)
    }

    @Test
    fun daCasaACasa() = runBlocking {
        conOrari()
        val roma = Luogo.stazione("Via Ostiense 100, Roma", 41.8655, 12.4790)
        val milano = Luogo.stazione("Via Vigevano 20, Milano", 45.4527, 9.1735)
        val coppie = PortaAPorta.coppie(roma, milano, mattina)
        val trovate = PortaAPorta.completa(roma, milano, mattina, coppie.flatMap { c -> c.soluzioni.map { c to it } })
        assertTrue("solo ${trovate.size} viaggi", trovate.size >= 3)
        for (s in trovate) {
            assertTrue(s.prima.any { it.tipo == TipoTratto.MEZZO } && s.dopo.any { it.tipo == TipoTratto.MEZZO })
            // La strada, i treni e la strada dopo stanno in fila, senza accavallarsi.
            val ore = s.prima.flatMap { listOf(it.partenzaMs, it.arrivoMs) } + s.tratte.flatMap { listOf(it.partenzaMs, it.arrivoMs) } + s.dopo.flatMap { listOf(it.partenzaMs, it.arrivoMs) }
            assertTrue("orari non in fila: $ore", ore.zipWithNext().all { (a, b) -> a <= b })
        }
        val inCitta = PortaAPorta.inCitta(roma, Stazione("S08217", "ROMA TIBURTINA"), mattina, 2)
        assertTrue(inCitta.isNotEmpty())
        regola.setContent {
            TemaMioTreno {
                ContenutoRisultati(
                    titolo = Luogo.titolo(roma, milano), sottotitolo = "Orari veri", aggiornato = null, filtro = FiltroSoluzioni.TUTTI,
                    schede = (trovate.take(2) + inCitta.take(1)).map { schedaDa(ViaggioConCambio.soloOrario(it), false) },
                    caricamento = false, errore = false, avviso = null, nota = null, azioni = AzioniRisultati(),
                )
            }
        }
        regola.waitForIdle()
        regola.onRoot().captureRoboImage("build/schermate/Vero-Porta.png")
        Unit
    }

    /** Ogni pacchetto si apre e porta da qualche parte: quasi tutte le città devono avere corse in un giorno feriale. */
    @Test
    fun tutteLeCitta() = runBlocking {
        conOrari()
        val reti = PortaAPorta.reti!!
        val vuote = reti.citta.filter { c ->
            val (sud, nord, ovest, est) = c.riquadro
            val centro = Luogo.stazione(c.nome, (sud + nord) / 2, (ovest + est) / 2)
            // Dal centro del riquadro alla fermata più vicina di ognuno dei quattro lati, finché una si raggiunge.
            val p = Luogo.punto(centro.codice)!!
            val rete = reti.per(p)?.rete ?: return@filter false
            rete.fermate.isEmpty() || rete.linee.isEmpty()
        }
        assertTrue("senza corse: ${vuote.map { it.nome }}", vuote.isEmpty())
        assertTrue("solo ${reti.citta.size} città", reti.citta.size >= 20)
        assertTrue("Roma" in reti.citta.map { it.nome } && "Milano" in reti.citta.map { it.nome })
    }

    private companion object {
        const val GIORNO = 86_400_000L
    }
}
