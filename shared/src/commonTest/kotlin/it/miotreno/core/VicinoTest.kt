package it.miotreno.core

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.Stazione
import it.miotreno.core.stima.Posizione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.vicino.ArrivoInStazione
import it.miotreno.core.vicino.UltimoTreno
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VicinoTest {
    private val ostiense = Stazione("S08415", "ROMA OSTIENSE")
    private val tiburtina = Stazione("S08217", "ROMA TIBURTINA")

    @Test
    fun stazioneVicina() {
        val coordinate = mapOf(ostiense to Posizione(41.8722, 12.4844), tiburtina to Posizione(41.9105, 12.5308))
        assertEquals(tiburtina, ArrivoInStazione.vicina(coordinate, Posizione(41.9110, 12.5300)))
        assertNull(ArrivoInStazione.vicina(coordinate, Posizione(41.8900, 12.5000)))
        val tratte = listOf(Tratta("t", ostiense, tiburtina))
        assertEquals(listOf("S08415", "S08217"), ArrivoInStazione.stazioni(listOf(ostiense), tratte).map { it.codice })
        Testi.lingua = Lingua.IT
        assertEquals("Sei a Roma Tiburtina: ecco le partenze", ArrivoInStazione.messaggio(tiburtina))
    }

    private fun s(ora: Int, minuto: Int, giorno: Int = 2): Soluzione {
        val p = OraRoma.aEpoch(2026, 12, giorno, ora, minuto)
        val testo = "$ora:${if (minuto < 10) "0$minuto" else minuto}"
        return Soluzione(
            "Roma Tiburtina", "Roma Ostiense", p, p + 21 * 60_000L, testo, OraRoma.oraMinuti(p + 21 * 60_000L), "21min",
            listOf(Tappa("Roma Tiburtina", "Roma Ostiense", p, p + 21 * 60_000L, testo, "", "REG", "Regionale", 3290)), null, "SALEABLE",
        )
    }

    @Test
    fun ultimoTreno() {
        val sera = OraRoma.aEpoch(2026, 12, 2, 21, 0)
        assertTrue(UltimoTreno.daMostrare(sera))
        assertFalse(UltimoTreno.daMostrare(OraRoma.aEpoch(2026, 12, 2, 10, 0)))
        assertTrue(UltimoTreno.daMostrare(OraRoma.aEpoch(2026, 12, 3, 1, 0)))
        assertEquals(OraRoma.aEpoch(2026, 12, 3, 3, 0), UltimoTreno.fineServizio(sera))
        val soluzioni = listOf(s(20, 50), s(22, 12), s(23, 42), s(0, 15, giorno = 3), s(5, 30, giorno = 3))
        // il primo della mattina dopo non conta; quello dopo mezzanotte sì
        assertEquals(listOf("23:42", "0:15"), UltimoTreno.ultimi(soluzioni, sera, 2).map { it.partenza })
        Testi.lingua = Lingua.IT
        val ritorno = Tratta("t", ostiense, tiburtina).ritorno()
        assertEquals("Per Roma Ostiense: 0:15 da Roma Tiburtina, arrivo 0:36 (Regionale 3290)", UltimoTreno.descrizione(s(0, 15, 3), ritorno))
    }
}
