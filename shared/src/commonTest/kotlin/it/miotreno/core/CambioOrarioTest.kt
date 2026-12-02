package it.miotreno.core

import it.miotreno.core.cambio.CambioOrario
import it.miotreno.core.cambio.Partenza
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CambioOrarioTest {
    @Test
    fun date() {
        // seconda domenica di dicembre 2026: 13 dicembre; di giugno 2027: 13 giugno
        assertEquals("13/12/2026", CambioOrario.dataScritta(CambioOrario.data(2026, 12)))
        assertEquals("13/06/2027", CambioOrario.dataScritta(CambioOrario.data(2027, 6)))
        assertEquals("14/06/2026", CambioOrario.dataScritta(CambioOrario.data(2026, 6)))
        val adesso = 1796229000000 // 2 dicembre 2026
        assertEquals(CambioOrario.data(2026, 12), CambioOrario.inEvidenza(adesso))
        assertNull(CambioOrario.inEvidenza(adesso - 60L * 86_400_000L)) // inizio ottobre
        // una settimana dopo il cambio di dicembre c'è ancora; a gennaio no
        assertEquals(CambioOrario.data(2026, 12), CambioOrario.inEvidenza(CambioOrario.data(2026, 12) + 6L * 86_400_000L))
        assertNull(CambioOrario.inEvidenza(CambioOrario.data(2026, 12) + 8L * 86_400_000L))
        val (prima, dopo) = CambioOrario.giorniConfronto(CambioOrario.data(2026, 12))
        assertEquals("08/12/2026", CambioOrario.dataScritta(prima))
        assertEquals("15/12/2026", CambioOrario.dataScritta(dopo))
    }

    private fun p(ora: String, treno: String, numero: Int?): Partenza {
        val (h, m) = ora.split(":").map { it.toInt() }
        return Partenza(h * 60 + m, ora, treno, numero, treno.substringBefore(' '))
    }

    @Test
    fun differenze() {
        Testi.lingua = Lingua.IT
        val prima = listOf(p("7:12", "REG 3212", 3212), p("7:42", "REG 3216", 3216), p("8:12", "REG 3218", 3218), p("9:40", "REG 3230", 3230))
        val dopo = listOf(p("7:12", "REG 3212", 3212), p("7:45", "REG 4016", 4016), p("8:20", "REG 4020", 4020), p("9:00", "REG 4022", 4022))
        val c = CambioOrario.differenze(prima, dopo)
        // il 9:40 è oltre l'ultima partenza vista dopo (9:00): non si conta
        assertEquals(listOf("7:42 → 7:45 (REG 4016)", "8:12 → 8:20 (REG 4020)", "Nuovo: 9:00 REG 4022"), c.righe)
        assertTrue(CambioOrario.differenze(prima, prima).uguale)
        assertTrue(CambioOrario.differenze(emptyList(), dopo).uguale)
    }
}
