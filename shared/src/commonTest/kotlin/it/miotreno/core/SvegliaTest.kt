package it.miotreno.core

import it.miotreno.core.dati.DatiUtente
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.schermate.SchedaSveglia
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.sveglia.FasciaGarantita
import it.miotreno.core.sveglia.ImpostazioniSveglia
import it.miotreno.core.sveglia.Sveglia
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.test.runTest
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
        assertTrue(Sveglia.sciopero(listOf(sciopero), sveglia, null))
        assertFalse(Sveglia.sciopero(listOf(altro), sveglia, null))
        assertFalse(Sveglia.sciopero(listOf(sciopero), OraRoma.aEpoch(2026, 12, 5, 6, 30), null))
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
        assertEquals("6–9", FasciaGarantita.di("REG 3214", 8 * 60 + 12, mercoledi))
        assertEquals("18–21", FasciaGarantita.di("RV 2160", 18 * 60, mercoledi))
        assertEquals(null, FasciaGarantita.di("REG 3214", 9 * 60, mercoledi))
        // Di domenica e nelle feste non c'è: l'Immacolata 2026 è un martedì, Pasquetta 2027 il 29 marzo.
        assertEquals(null, FasciaGarantita.di("REG 3214", 8 * 60 + 12, OraRoma.aEpoch(2026, 12, 6, 7, 0)))
        assertEquals(null, FasciaGarantita.di("REG 3214", 8 * 60 + 12, OraRoma.aEpoch(2026, 12, 8, 7, 0)))
        assertEquals(null, FasciaGarantita.di("REG 3214", 8 * 60 + 12, OraRoma.aEpoch(2027, 3, 29, 7, 0)))
        assertEquals("6–9", FasciaGarantita.di("REG 3214", 8 * 60 + 12, OraRoma.aEpoch(2027, 3, 30, 7, 0)))
        // Le Frecce non hanno fascia: i garantiti sono un elenco.
        assertEquals(null, FasciaGarantita.di("FR 9524", 7 * 60, mercoledi))
        // Il controllo della sera prima è alle 21 del giorno prima.
        val sveglia = OraRoma.aEpoch(2026, 12, 7, 6, 45)
        assertEquals(OraRoma.aEpoch(2026, 12, 6, 21, 0), Sveglia.controlloSera(sveglia))
    }

    private val tratta = Tratta("t", Stazione("S08415", "ROMA OSTIENSE"), Stazione("S08217", "ROMA TIBURTINA"))
    private val imp = ImpostazioniSveglia(6, 45, "12345", 9524, "FR 9524", 8 * 60 + 12, 30)

    /** Nazionale, dalle 21 di giovedì 3 alle 21 di venerdì 4 dicembre 2026. */
    private val sciopero = Sciopero(
        "Sciopero nazionale", "", null, OraRoma.aEpoch(2026, 12, 3, 21, 0), OraRoma.aEpoch(2026, 12, 4, 21, 0), null,
    )

    @Test
    fun loScioperoToccaSoloIlMattinoGiusto() {
        fun mattina(giorno: Int) = Sveglia.scioperoDellaMattina(listOf(sciopero), imp, tratta, OraRoma.aEpoch(2026, 12, giorno, 6, 45))
        assertNull(mattina(3)) // comincia la sera
        assertEquals(sciopero, mattina(4))
        assertNull(mattina(5)) // è finito alle 21 del giorno prima
        val altrove = sciopero.copy(titolo = "Sciopero regionale Piemonte", testo = "Torino Porta Nuova")
        assertNull(Sveglia.scioperoDellaMattina(listOf(altrove), imp, tratta, OraRoma.aEpoch(2026, 12, 4, 6, 45)))
        Testi.lingua = Lingua.IT
        val note = SchedaSveglia.pagina(imp, tratta, listOf(sciopero), OraRoma.aEpoch(2026, 12, 2, 20, 0)).prossimi.map { it.nota }
        assertTrue(note[0].contains("21"), note[0])
        assertTrue(note[1].contains("6:15"), note[1])
        assertEquals(note[2], note[3])
    }

    private val giu = HttpClient(MockEngine { respondError(HttpStatusCode.InternalServerError) })

    @Test
    fun loScioperoAnticipaAncheSenzaRispostaDeiTreni() = runTest {
        Testi.lingua = Lingua.IT
        val sveglia = OraRoma.aEpoch(2026, 12, 4, 6, 45)
        val esito = Sveglia.valuta(ViaggiaTreno(giu), LeFrecce(giu), emptyList(), listOf(sciopero), tratta, imp, sveglia, sveglia - 75 * 60_000L)
        assertEquals(30, esito.anticipo)
        val senza = Sveglia.valuta(ViaggiaTreno(giu), LeFrecce(giu), emptyList(), emptyList(), tratta, imp, sveglia, sveglia - 75 * 60_000L)
        assertEquals(0, senza.anticipo)
        assertNull(senza.motivo)
    }
}
