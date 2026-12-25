package it.miotreno.core

import it.miotreno.core.ricerca.Dettato
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DettatoTest {
    @Test
    fun fraseCompletaInItaliano() {
        val r = Dettato.interpreta("da Roma Termini a Torino Porta Nuova domani alle 8 e 30")
        assertEquals("Roma Termini", r.da)
        assertEquals("Torino Porta Nuova", r.a)
        assertEquals(1, r.giorno)
        assertEquals(8 to 30, r.ora)
    }

    @Test
    fun soloArrivo() {
        val r = Dettato.interpreta("per Milano Centrale alle 17:45")
        assertNull(r.da)
        assertEquals("Milano Centrale", r.a)
        assertNull(r.giorno)
        assertEquals(17 to 45, r.ora)
    }

    @Test
    fun ordineInverso() {
        val r = Dettato.interpreta("a Bologna da Firenze oggi")
        assertEquals("Firenze", r.da)
        assertEquals("Bologna", r.a)
        assertEquals(0, r.giorno)
        assertNull(r.ora)
    }

    @Test
    fun inglese() {
        val r = Dettato.interpreta("from Milano to Venezia tomorrow at 7")
        assertEquals("Milano", r.da)
        assertEquals("Venezia", r.a)
        assertEquals(1, r.giorno)
        assertEquals(7 to 0, r.ora)
    }

    @Test
    fun tedesco() {
        val r = Dettato.interpreta("von München nach Verona morgen um 9:15")
        assertEquals("München", r.da)
        assertEquals("Verona", r.a)
        assertEquals(1, r.giorno)
        assertEquals(9 to 15, r.ora)
    }

    @Test
    fun dopodomaniSenzaOra() {
        val r = Dettato.interpreta("dalla stazione di Napoli Centrale a Salerno dopodomani")
        assertEquals("Napoli Centrale", r.da)
        assertEquals("Salerno", r.a)
        assertEquals(2, r.giorno)
    }

    @Test
    fun alDentroIlNomeDellaStazione() {
        val r = Dettato.interpreta("da Francavilla al Mare a Pescara domani alle 8")
        assertEquals("Francavilla al Mare" to "Pescara", r.da to r.a)
        val v = Dettato.interpreta("da Empoli a Ponte a Elsa")
        assertEquals("Empoli" to "Ponte a Elsa", v.da to v.a)
        assertEquals("San Vito al Tagliamento", Dettato.interpreta("a San Vito al Tagliamento").a)
        val t = Dettato.interpreta("da Napoli a Torre Annunziata")
        assertEquals("Napoli" to "Torre Annunziata", t.da to t.a)
        val b = Dettato.interpreta("da Borgo a Trento")
        assertEquals("Borgo" to "Trento", b.da to b.a)
    }

    @Test
    fun laNotteIlMezzogiornoEIMinuti() {
        fun d(frase: String, ora: Int = 21) = Dettato.interpreta(frase, 5, ora).let { it.giorno to it.ora }
        assertEquals(1 to (2 to 0), d("stanotte alle 2 da Roma a Napoli"))
        assertEquals(0 to (2 to 0), d("stanotte alle 2 da Roma a Napoli", ora = 1))
        assertEquals(0 to (23 to 0), d("stanotte alle 11 da Roma a Napoli"))
        assertEquals(1 to (2 to 0), d("da Roma a Napoli alle 2 di notte"))
        assertEquals(1 to (12 to 0), d("domani mattina alle 12 da Roma a Napoli"))
        assertEquals(1 to (0 to 0), d("da Napoli a Bari alle 12 di sera"))
        assertEquals(0 to (20 to 0), d("tonight at 8 from Rome to Naples"))
        assertEquals(1 to (0 to 0), d("from Milan to Rome tomorrow at 12 am"))
        assertEquals(null to (12 to 0), d("from Milan to Rome at 12 pm"))
        val r = Dettato.interpreta("da Orte a Roma alle 7 e 5", 5)
        assertEquals(7 to 5, r.ora)
        assertEquals("Roma", r.a)
        assertEquals(7 to 50, Dettato.interpreta("da Roma a Milano alle 8 meno dieci", 5).ora)
    }
}
