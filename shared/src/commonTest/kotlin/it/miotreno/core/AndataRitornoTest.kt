package it.miotreno.core

import it.miotreno.core.modello.Stazione
import it.miotreno.core.schermate.QuandoTorno
import it.miotreno.core.schermate.SchedaPianifica
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlin.test.Test
import kotlin.test.assertEquals

class AndataRitornoTest {
    private fun ms(ora: Int, minuto: Int) = OraRoma.aEpoch(2026, 12, 9, ora, minuto)

    @Test
    fun ilRitornoPropostoESceltoNonEMaiPrimaDellAndata() {
        // La mattina si torna alle 18, dal pomeriggio il giorno dopo.
        assertEquals(QuandoTorno(0, 18, 0), SchedaPianifica.ritorno(null, 0, null, null, ms(8, 30)))
        assertEquals(QuandoTorno(1, 18, 0), SchedaPianifica.ritorno(null, 0, null, null, ms(17, 28)))
        assertEquals(QuandoTorno(3, 18, 0), SchedaPianifica.ritorno(null, 3, 9, 0, ms(17, 28)))
        // Quello scelto resta, se è dopo l'andata.
        assertEquals(QuandoTorno(5, 7, 15), SchedaPianifica.ritorno(QuandoTorno(5, 7, 15), 3, 9, 0, ms(17, 28)))
        assertEquals(QuandoTorno(3, 18, 0), SchedaPianifica.ritorno(QuandoTorno(3, 8, 0), 3, 9, 0, ms(17, 28)))
        assertEquals(QuandoTorno(3, 18, 0), SchedaPianifica.ritorno(QuandoTorno(1, 20, 0), 3, 9, 0, ms(17, 28)))
        // Con «Adesso» il tempo passa mentre si guardano i treni.
        assertEquals(QuandoTorno(0, 18, 0), SchedaPianifica.ritorno(QuandoTorno(0, 18, 0), 0, null, null, ms(18, 5)))
    }

    @Test
    fun ilSottotitoloDeiRisultati() {
        Testi.lingua = Lingua.IT
        assertEquals("Oggi · Solo andata", SchedaPianifica.sottoRisultati(0, null, null, false, false, ms(17, 28)))
        assertEquals("Domani 18:00 · Andata e ritorno", SchedaPianifica.sottoRisultati(1, 18, 0, false, true, ms(17, 28)))
    }

    @Test
    fun leStazioniDellOrarioSulTelefonoNellaRicerca() {
        val nizza = Stazione("NC000556", "Nice Ville")
        val mentone = Stazione("S75648", "Menton")
        val monferrato = Stazione("S00700", "NIZZA MONFERRATO")
        assertEquals(listOf(monferrato, nizza), SchedaPianifica.stazioniTrovate(listOf(monferrato), listOf(monferrato, nizza, mentone)))
        assertEquals(listOf(mentone), SchedaPianifica.stazioniTrovate(emptyList(), listOf(mentone)))
    }
}
