package it.miotreno.core

import it.miotreno.core.calendario.Appuntamento
import it.miotreno.core.calendario.Calendario
import it.miotreno.core.fonti.LocalitaLeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.Stazione
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalendarioTest {
    @Test
    fun cittaDalLuogo() {
        assertEquals(listOf("Milano"), Calendario.candidati("Via Roma 1, 20121 Milano MI, Italia"))
        assertEquals(listOf("Bologna"), Calendario.candidati("Bologna"))
        assertEquals(listOf("Venezia"), Calendario.candidati("Piazza San Marco, Venezia"))
        assertEquals(listOf("Firenze", "Hotel Excelsior"), Calendario.candidati("Hotel Excelsior, 50123 Firenze FI"))
    }

    @Test
    fun stessaCitta() {
        val casa = Stazione("S08409", "ROMA TERMINI")
        assertTrue(Calendario.stessaCitta(casa, LocalitaLeFrecce(830008349, "Roma ( Tutte Le Stazioni )", true)))
        assertFalse(Calendario.stessaCitta(casa, LocalitaLeFrecce(830001700, "Milano ( Tutte Le Stazioni )", true)))
        assertFalse(Calendario.stessaCitta(Stazione("S05254", "REGGIO EMILIA AV"), LocalitaLeFrecce(830011781, "Reggio Calabria Centrale", false)))
        assertTrue(Calendario.stessaCitta(Stazione("S04301", "LA SPEZIA CENTRALE"), LocalitaLeFrecce(830004301, "La Spezia", true)))
    }

    private fun s(partenzaMs: Long, arrivoMs: Long) = Soluzione("Roma", "Milano", partenzaMs, arrivoMs, "", "", "", emptyList(), null, "SALEABLE")

    @Test
    fun treno() {
        val inizio = 1796374800000 // 4 dicembre 2026, 10:00
        val ora = 3_600_000L
        val soluzioni = listOf(s(inizio - 5 * ora, inizio - 2 * ora), s(inizio - 4 * ora, inizio - ora), s(inizio - 3 * ora, inizio - 20 * 60_000L))
        // la più tarda che arriva almeno 30 minuti prima: quella delle 6
        assertEquals(inizio - 4 * ora, Calendario.scegli(soluzioni, inizio)?.partenzaMs)
        val adesso = 1796229000000
        val appuntamenti = listOf(
            Appuntamento("a", "Milano", inizio),
            Appuntamento("b", "", inizio),
            Appuntamento("c", "Torino", adesso + 3_600_000L), // troppo vicino
            Appuntamento("d", "Napoli", adesso + 20 * 86_400_000L), // troppo lontano
        )
        assertEquals(listOf("a"), Calendario.daGuardare(appuntamenti, adesso).map { it.titolo })
    }
}
