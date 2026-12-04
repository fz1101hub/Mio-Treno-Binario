package it.miotreno.core

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.orari.OrariSalvati
import it.miotreno.core.orari.TipoOrario
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrariSalvatiTest {
    private val adesso = 1796229000000 // 2 dicembre 2026, 17:30
    private val termini = Stazione("S08409", "ROMA TERMINI")
    private val torino = Stazione("S00219", "TORINO PORTA NUOVA")

    private fun soluzione(partenzaMs: Long) = Soluzione(
        "Roma Termini", "Torino Porta Nuova", partenzaMs, partenzaMs + 4 * 3_600_000L, "17:40", "21:40", "4h",
        listOf(Tappa("Roma Termini", "Torino Porta Nuova", partenzaMs, partenzaMs + 4 * 3_600_000L, "17:40", "21:40", "FR", "Frecciarossa", 9518)),
        8990, "SALEABLE",
    )

    @Test
    fun salvaRiapriERinomina() {
        Testi.lingua = Lingua.IT
        val archivio = ArchivioInMemoria()
        val orari = OrariSalvati(archivio)
        val s = orari.salvaSoluzioni(termini, torino, listOf(soluzione(adesso + 600_000L), soluzione(adesso + 3_600_000L)), adesso)
        assertEquals("Roma Termini → Torino P. Nuova · 2 soluzioni dalle 17:40", s.cosa)
        assertEquals("Oggi, salvato alle 17:30", s.quandoCompleto(adesso + 60_000L))
        assertEquals("Ieri, salvato ieri alle 17:30", s.quandoCompleto(adesso + 86_400_000L))
        assertTrue(s.testo().lines().size == 4)
        assertEquals("Salvato oggi alle 17:30", s.quando(adesso + 60_000L))
        assertEquals("Salvato ieri alle 17:30", s.quando(adesso + 86_400_000L))
        assertEquals("Salvato il 02/12/2026 alle 17:30", s.quando(adesso + 3 * 86_400_000L))

        val riga = RigaTabellone(3214, "REG", "REG 3214", "ORTE", adesso, "17:30", 4, "2", null, false, false, "S08410", 0L)
        orari.salvaTabellone(termini, TipoTabellone.PARTENZE, listOf(riga), adesso + 1_000L)
        val andamento = Andamento(
            9518, "FR", "ROMA TERMINI", "TORINO PORTA NUOVA", 0, false, false, false, true, null, null,
            listOf(Fermata("S08409", "ROMA TERMINI", "P", null, adesso, null, null, 0, "1", null, false)),
        )
        val c = orari.salvaCorsa(andamento, adesso + 2_000L)
        assertEquals("FR 9518", c.nome)
        assertEquals("Frecciarossa 9518 · tutte le fermate", c.cosa)

        // Riaperto dall'archivio, senza rete: tutto com'era, dal più recente.
        val riaperti = OrariSalvati(archivio)
        assertEquals(listOf(TipoOrario.CORSA, TipoOrario.TABELLONE, TipoOrario.SOLUZIONI), riaperti.tutti().map { it.tipo })
        assertEquals(2, riaperti.trova(s.id)?.soluzioni?.size)
        assertEquals("2", riaperti.tutti()[1].righe.single().binario)
        assertEquals("Roma Termini", riaperti.trova(c.id)?.andamento?.fermate?.single()?.nomeBello)

        riaperti.rinomina(s.id, "  Torino da mamma ")
        assertEquals("Torino da mamma", OrariSalvati(archivio).trova(s.id)?.nome)
        riaperti.togli(c.id)
        assertNull(OrariSalvati(archivio).trova(c.id))
    }

    @Test
    fun massimo() {
        val orari = OrariSalvati(ArchivioInMemoria())
        for (i in 0 until OrariSalvati.MASSIMO + 5) {
            orari.salvaTabellone(termini, TipoTabellone.ARRIVI, emptyList(), adesso + i * 1_000L)
        }
        assertEquals(OrariSalvati.MASSIMO, orari.tutti().size)
        assertEquals("t${adesso + (OrariSalvati.MASSIMO + 4) * 1_000L}", orari.tutti().first().id)
    }
}
