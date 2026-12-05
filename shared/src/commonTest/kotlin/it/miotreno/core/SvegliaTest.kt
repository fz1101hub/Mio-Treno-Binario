package it.miotreno.core

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.sveglia.FasciaGarantita
import it.miotreno.core.sveglia.ImpostazioniSveglia
import it.miotreno.core.sveglia.Sveglia
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SvegliaTest {
    private val mercoledi = OraRoma.aEpoch(2026, 12, 2, 17, 30)

    @Test
    fun prossimaSveglia() {
        val imp = ImpostazioniSveglia(6, 30, "12345")
        assertEquals(OraRoma.aEpoch(2026, 12, 3, 6, 30), Sveglia.prossima(imp, mercoledi))
        // venerdì sera: la prossima è lunedì
        assertEquals(OraRoma.aEpoch(2026, 12, 7, 6, 30), Sveglia.prossima(imp, OraRoma.aEpoch(2026, 12, 4, 20, 0)))
        // sabato e domenica
        assertEquals(OraRoma.aEpoch(2026, 12, 5, 6, 30), Sveglia.prossima(imp.copy(giorni = "67"), mercoledi))
        assertNull(Sveglia.prossima(imp.copy(giorni = ""), mercoledi))
        assertEquals(OraRoma.aEpoch(2026, 12, 3, 5, 15), Sveglia.controllo(OraRoma.aEpoch(2026, 12, 3, 6, 30)))
    }

    @Test
    fun anticipoESciopero() {
        assertEquals(0, Sveglia.anticipo(null, false, 30))
        assertEquals(30, Sveglia.anticipo(null, true, 30))
        // Mai oltre il massimo scelto.
        assertEquals(30, Sveglia.anticipo(45, true, 30))
        assertEquals(20, Sveglia.anticipo(20, false, 30))
        assertEquals(45, Sveglia.anticipo(45, false, 45))
        assertEquals(30, Sveglia.anticipo(15, true, 30))
        val sveglia = OraRoma.aEpoch(2026, 12, 3, 6, 30)
        val sciopero = AvvisoRfi("SCIOPERO NAZIONALE DEL TRASPORTO FERROVIARIO", "https://x", OraRoma.aEpoch(2026, 12, 2, 21, 0), "")
        val altro = AvvisoRfi("LINEA ROMA – AVEZZANO", "https://y", OraRoma.aEpoch(2026, 12, 3, 0, 0), "")
        assertTrue(Sveglia.sciopero(listOf(sciopero), sveglia))
        assertFalse(Sveglia.sciopero(listOf(altro), sveglia))
        assertFalse(Sveglia.sciopero(listOf(sciopero), OraRoma.aEpoch(2026, 12, 5, 6, 30)))
    }

    @Test
    fun impostazioni() {
        Testi.lingua = Lingua.IT
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        assertEquals("6:30", dati.sveglia.orario)
        dati.sveglia = ImpostazioniSveglia(6, 5, "12345", 3216, "REG 3216", 7 * 60 + 42, 30)
        assertEquals("6:05", dati.sveglia.orario)
        assertEquals("REG 3216 delle 7:42", dati.sveglia.treno)
        assertTrue(dati.sveglia.giorno(3))
        assertFalse(dati.sveglia.giorno(6))
    }

    @Test
    fun fasciaGarantita() {
        assertEquals("6–9", FasciaGarantita.di("REG 3214", 8 * 60 + 12))
        assertEquals("18–21", FasciaGarantita.di("RV 2160", 18 * 60))
        assertEquals(null, FasciaGarantita.di("REG 3214", 9 * 60))
        // Le Frecce non hanno fascia: i garantiti sono un elenco.
        assertEquals(null, FasciaGarantita.di("FR 9524", 7 * 60))
        // Il controllo della sera prima è alle 21 del giorno prima.
        val sveglia = OraRoma.aEpoch(2026, 12, 7, 6, 45)
        assertEquals(OraRoma.aEpoch(2026, 12, 6, 21, 0), Sveglia.controlloSera(sveglia))
    }
}
