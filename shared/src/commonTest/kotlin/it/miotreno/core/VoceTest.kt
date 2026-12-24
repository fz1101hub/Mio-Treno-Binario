package it.miotreno.core

import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.Stazione
import it.miotreno.core.primoultimo.Estremo
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.voce.FrasiVoce
import it.miotreno.core.voce.Verso
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoceTest {
    // Mercoledì 2 dicembre 2026, 7:52.
    private val adesso = OraRoma.aEpoch(2026, 12, 2, 7, 52)
    private val tratta = Tratta("t", Stazione("S08412", "ROMA OSTIENSE"), Stazione("S08217", "ROMA TIBURTINA"))

    @BeforeTest
    fun italiano() {
        Testi.lingua = Lingua.IT
    }

    private fun treno(
        ora: Int, minuto: Int, ritardo: Int?, binario: String? = "7", prima: String? = null, soppresso: Boolean = false, numero: Int = 3214,
    ): ProssimoTreno {
        val ms = OraRoma.aEpoch(2026, 12, 2, ora, minuto)
        val testo = OraRoma.oraMinuti(ms)
        return ProssimoTreno(
            Soluzione("", "", ms, ms + 20 * 60_000L, testo, "", "", listOf(Tappa("", "", ms, ms + 1, testo, "", "REG", "Regionale", numero)), null, ""),
            ritardo, soppresso, binario, prima,
        )
    }

    /** L'esempio della tavola iOS-Siri: 8:12, +3, binario 7 invece del 5, esci alle 8:07 (8 minuti a piedi: 6 + 2). */
    @Test
    fun comeNellaTavola() {
        val r = FrasiVoce.prossimo(tratta, listOf(treno(8, 12, 3, "7", "5")), adesso, 6)
        assertEquals("Regionale 3214 delle 8:12", r.titolo)
        assertEquals("8:15", r.parteAlle)
        assertEquals("Esci alle 8:07, tra 15 minuti.", r.uscita)
        assertEquals("5", r.binarioPrima)
        assertEquals("8:15 · bin. 7 · +3′", r.breve)
        assertEquals(
            "Il prossimo treno per Roma Tiburtina è il Regionale 3214 delle 8:12. Ha 3 minuti di ritardo: parte alle 8:15. " +
                "Binario 7 invece del 5. Esci alle 8:07, tra 15 minuti.",
            r.frase,
        )
    }

    @Test
    fun ritardoDiUnMinutoEInOrario() {
        assertTrue("Ha 1 minuto di ritardo: parte alle 8:13." in FrasiVoce.ritardo(tratta, listOf(treno(8, 12, 1)), adesso, null).frase)
        assertTrue("È in orario." in FrasiVoce.ritardo(tratta, listOf(treno(8, 12, 0)), adesso, null).frase)
        val ignoto = FrasiVoce.ritardo(tratta, listOf(treno(8, 12, null)), adesso, null)
        assertNull(ignoto.ritardo)
        assertTrue("non ci sono ancora notizie" in ignoto.frase)
    }

    @Test
    fun soppressoProponeQuelloDopo() {
        val r = FrasiVoce.prossimo(tratta, listOf(treno(8, 12, 0, soppresso = true), treno(8, 27, 0, numero = 3216)), adesso, 6)
        assertTrue(r.soppresso)
        assertTrue(r.frase.startsWith("Il Regionale 3214 delle 8:12 è soppresso."))
        assertTrue("8:27" in r.frase)
        assertNull(r.uscita)
    }

    @Test
    fun allUna() {
        val r = FrasiVoce.prossimo(tratta, listOf(treno(1, 5, 2)), OraRoma.aEpoch(2026, 12, 2, 0, 30), null)
        assertTrue("dell'1:05" in r.frase && "all'1:07" in r.frase, r.frase)
        // «delle 11» e «alle 21» restano come sono.
        assertTrue("delle 11:05" in FrasiVoce.prossimo(tratta, listOf(treno(11, 5, 0)), adesso, null).frase)
    }

    @Test
    fun quandoUscire() {
        val treni = listOf(treno(7, 55, 0), treno(8, 12, 0, numero = 3216))
        // A 10 minuti a piedi il treno delle 7:55 non si prende: si parla di quello delle 8:12.
        assertTrue("8:12" in FrasiVoce.quandoUscire(tratta, treni, adesso, 10).frase)
        assertTrue("Esci alle 8:00, tra 8 minuti." in FrasiVoce.quandoUscire(tratta, treni, adesso, 10).frase)
        assertTrue("consenti la posizione" in FrasiVoce.quandoUscire(tratta, treni, adesso, null).frase)
        // In un'altra città i minuti a piedi non servono.
        assertNull(FrasiVoce.prossimo(tratta, treni, adesso, 5000).uscita)
    }

    @Test
    fun primoDiDomaniEScioperi() {
        val r = FrasiVoce.primoDomani(tratta, Estremo(treno(5, 12, null).soluzione, treno(5, 42, null).soluzione))
        assertEquals("Domani il primo treno per Roma Tiburtina parte alle 5:12: è il Regionale 3214. Il secondo alle 5:42.", r.frase)
        fun sciopero(giorno: Int) = Sciopero("Sciopero nazionale", "", null, OraRoma.aEpoch(2026, 12, giorno, 21, 0), OraRoma.aEpoch(2026, 12, giorno + 1, 21, 0), null)
        assertEquals("Scioperi dei treni nei prossimi 7 giorni: venerdì 4 dicembre (nazionale).", FrasiVoce.scioperi(listOf(sciopero(4), sciopero(20)), adesso).frase)
        assertTrue("non risultano" in FrasiVoce.scioperi(listOf(sciopero(20)), adesso).frase)
        assertTrue("non risultano" in FrasiVoce.scioperi(emptyList(), adesso).frase)
    }

    @Test
    fun versi() {
        assertEquals("ROMA OSTIENSE", Verso.LAVORO.applica(tratta, adesso, true).da.nome)
        assertEquals("ROMA TIBURTINA", Verso.CASA.applica(tratta, adesso, true).da.nome)
        assertEquals("ROMA TIBURTINA", Verso.ADESSO.applica(tratta, adesso + 6 * 3_600_000L, true).da.nome)
        assertEquals("ROMA OSTIENSE", Verso.ADESSO.applica(tratta, adesso + 6 * 3_600_000L, false).da.nome)
    }

    /** Ogni lingua ha frasi complete, senza segnaposto rimasti. */
    @Test
    fun tutteLeLingue() {
        for (lingua in Lingua.entries) {
            Testi.lingua = lingua
            val treni = listOf(treno(8, 12, 3, "7", "5"))
            val frasi = listOf(
                FrasiVoce.prossimo(tratta, treni, adesso, 6), FrasiVoce.binario(tratta, treni, adesso, 6),
                FrasiVoce.quandoUscire(tratta, treni, adesso, 30), FrasiVoce.prossimo(tratta, emptyList(), adesso, 6),
                FrasiVoce.senzaTratta(), FrasiVoce.seguo(9518, null),
            )
            for (f in frasi) assertTrue(f.frase.isNotBlank() && '{' !in f.frase, "$lingua: ${f.frase}")
        }
        Testi.lingua = Lingua.IT
    }
}
