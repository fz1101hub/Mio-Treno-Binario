package it.miotreno.core

import it.miotreno.core.tempo.OraRoma
import kotlin.test.Test
import kotlin.test.assertEquals

class OraRomaTest {
    @Test
    fun invernoEdEstate() {
        assertEquals(1, OraRoma.scartoOre(1796229000000)) // 2 dicembre 2026
        assertEquals(2, OraRoma.scartoOre(1784095200000)) // 15 luglio 2026
    }

    @Test
    fun cambioOraLegaleAlleUnoUtc() {
        assertEquals(1, OraRoma.scartoOre(1774745940000)) // 29 marzo 2026, 00:59 UTC
        assertEquals(2, OraRoma.scartoOre(1774746000000)) // 29 marzo 2026, 01:00 UTC
        assertEquals(2, OraRoma.scartoOre(1792889940000)) // 25 ottobre 2026, 00:59 UTC
        assertEquals(1, OraRoma.scartoOre(1792890000000)) // 25 ottobre 2026, 01:00 UTC
    }

    @Test
    fun dataOraLocale() {
        val d = OraRoma.daEpoch(1796229000000)
        assertEquals(2026, d.anno)
        assertEquals(12, d.mese)
        assertEquals(2, d.giorno)
        assertEquals(17, d.ora)
        assertEquals(30, d.minuto)
        assertEquals(3, d.giornoSettimana) // mercoledì
    }

    @Test
    fun formatoViaggiaTreno() {
        assertEquals("Wed Dec 02 2026 17:30:00 GMT+0100", OraRoma.perViaggiaTreno(1796229000000))
        assertEquals("Wed Jul 15 2026 08:00:00 GMT+0200", OraRoma.perViaggiaTreno(1784095200000))
    }

    @Test
    fun mezzanotte() {
        assertEquals(1796166000000, OraRoma.mezzanotte(1796229000000))
        assertEquals(1784066400000, OraRoma.mezzanotte(1784095200000))
        // giorno del cambio: la mezzanotte è ancora in ora solare
        assertEquals(1774738800000, OraRoma.mezzanotte(1774746000000))
        assertEquals(1774821600000, OraRoma.mezzanotte(1774821600000 + 3_600_000))
    }

    @Test
    fun andataERitorno() {
        assertEquals(1796229000000, OraRoma.aEpoch(2026, 12, 2, 17, 30))
        assertEquals(1784095200000, OraRoma.aEpoch(2026, 7, 15, 8, 0))
    }

    @Test
    fun calendario() {
        for (giorni in listOf(-1000L, 0L, 59L, 365L, 11_016L, 20_424L, 40_000L)) {
            val (a, m, g) = OraRoma.daGiorni(giorni)
            assertEquals(giorni, OraRoma.giorniDaData(a, m, g))
        }
        assertEquals(4, OraRoma.giornoSettimana(0)) // 1 gennaio 1970, giovedì
        assertEquals("17:30", OraRoma.oraMinuti(1796229000000))
        assertEquals("8:00", OraRoma.oraMinuti(1784095200000))
    }
}
