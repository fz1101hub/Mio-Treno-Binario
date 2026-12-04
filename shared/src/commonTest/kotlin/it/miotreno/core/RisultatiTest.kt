package it.miotreno.core

import it.miotreno.core.fonti.Tappa
import it.miotreno.core.puntualita.PuntualitaFermata
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.risultati.TrattoVivo
import it.miotreno.core.tempo.OraRoma
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RisultatiTest {
    private fun ms(h: Int, m: Int) = OraRoma.aEpoch(2026, 12, 4, h, m)

    private fun tratto(
        da: String, a: String, parte: Pair<Int, Int>, arriva: Pair<Int, Int>,
        ritPartenza: Int? = null, ritArrivo: Int? = null, statArrivo: PuntualitaFermata? = null,
    ) = TrattoVivo(
        tappa = Tappa(da, a, ms(parte.first, parte.second), ms(arriva.first, arriva.second),
            OraRoma.oraMinuti(ms(parte.first, parte.second)), OraRoma.oraMinuti(ms(arriva.first, arriva.second)), "FR", "Frecciarossa", 9542),
        ritardoPartenza = ritPartenza, ritardoArrivo = ritArrivo, soppresso = false,
        binarioPartenza = null, binarioPartenzaPrima = null, binarioPartenzaConfermato = false, binarioArrivo = null,
        codicePartenza = null, codiceArrivo = null, statistichePartenza = null, statisticheArrivo = statArrivo,
    )

    private val stat = PuntualitaFermata("S01700", 30, 4.0, listOf(10, 18, 25, 27, 28, 29, 30, 30), 0, "14", 20)

    @Test
    fun coincidenzaARischioComeNellaTavola() {
        // FR 9542 arriva alle 20:45 con 12 minuti, il regionale parte alle 21:05: restano 8 minuti, ne servono 10.
        val c = Risultati.coincidenza(
            tratto("Roma Termini", "Milano Centrale", 17 to 50, 20 to 45, ritPartenza = 12, ritArrivo = 12, statArrivo = stat),
            tratto("Milano Centrale", "Torino Porta Nuova", 21 to 5, 22 to 58),
        )
        assertEquals(StatoCoincidenza.RISCHIO, c.stato)
        assertEquals("20:57", c.arriviAlle)
        assertEquals(8, c.restano)
        assertEquals(10, c.servono)
        assertEquals(27 to 30, c.riesce)
    }

    @Test
    fun coincidenzaPersaERegge() {
        val persa = Risultati.coincidenza(
            tratto("A", "B", 10 to 0, 11 to 0, ritArrivo = 25),
            tratto("B", "C", 11 to 20, 12 to 0),
        )
        assertEquals(StatoCoincidenza.PERSA, persa.stato)
        val regge = Risultati.coincidenza(
            tratto("A", "B", 10 to 0, 11 to 0, ritArrivo = 3),
            tratto("B", "C", 11 to 20, 12 to 0),
        )
        assertEquals(StatoCoincidenza.REGGE, regge.stato)
        assertEquals(17, regge.restano)
    }

    @Test
    fun senzaRitardiResterebbeInOrario() {
        val c = Risultati.coincidenza(tratto("A", "B", 10 to 0, 11 to 0), tratto("B", "C", 11 to 6, 12 to 0))
        assertEquals(StatoCoincidenza.ORARIO, c.stato)
        assertEquals(6, c.servono)
        assertNull(c.arriviAlle)
    }
}
