package it.miotreno.core

import it.miotreno.core.cambio.CambioOrario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CambioOrarioTest {
    @Test
    fun date() {
        // dopo il secondo sabato: 13 dicembre 2026, 13 giugno 2027
        assertEquals("13/12/2026", CambioOrario.dataScritta(CambioOrario.data(2026, 12)))
        assertEquals("13/06/2027", CambioOrario.dataScritta(CambioOrario.data(2027, 6)))
        assertEquals("14/06/2026", CambioOrario.dataScritta(CambioOrario.data(2026, 6)))
        val adesso = 1796229000000 // 2 dicembre 2026
        assertEquals(CambioOrario.data(2026, 12), CambioOrario.inEvidenza(adesso))
        assertNull(CambioOrario.inEvidenza(adesso - 60L * 86_400_000L)) // inizio ottobre
        // una settimana dopo il cambio di dicembre c'è ancora; a gennaio no
        assertEquals(CambioOrario.data(2026, 12), CambioOrario.inEvidenza(CambioOrario.data(2026, 12) + 6L * 86_400_000L))
        assertNull(CambioOrario.inEvidenza(CambioOrario.data(2026, 12) + 8L * 86_400_000L))
        // Il 1° dicembre 2024 era domenica: la seconda domenica è l'8, ma il cambio è stato dopo il secondo sabato.
        assertEquals("15/12/2024", CambioOrario.dataScritta(CambioOrario.data(2024, 12)))
        assertEquals("15/12/2026", CambioOrario.dataScritta(CambioOrario.giornoConfronto(CambioOrario.data(2026, 12))))
    }
}
