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
}
