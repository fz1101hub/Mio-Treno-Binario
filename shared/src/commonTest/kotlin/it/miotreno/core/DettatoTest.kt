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
    fun arrivareEntro() {
        fun d(frase: String) = Dettato.interpreta(frase, 5)
        fun prova(frase: String, da: String?, a: String?, ora: Pair<Int, Int>?, entro: Boolean) {
            val r = d(frase)
            assertEquals(listOf<Any?>(da, a, ora, entro), listOf(r.da, r.a, r.ora, r.entro), frase)
        }
        prova("devo essere a Milano entro le 9:30", null, "Milano", 9 to 30, true)
        prova("devo essere a Milano Centrale domani entro le 9 e mezza", null, "Milano Centrale", 9 to 30, true)
        prova("da Pavia a Milano per le 8 e 15", "Pavia", "Milano", 8 to 15, true)
        prova("da Roma devo arrivare a Firenze entro mezzogiorno", "Roma", "Firenze", 12 to 0, true)
        prova("arrivare a Torino da Asti alle 18", "Asti", "Torino", 18 to 0, true)
        prova("da Orte a Roma entro l'una", "Orte", "Roma", 13 to 0, true)
        prova("I need to be in Milan by 9:30", null, "Milan", 9 to 30, true)
        prova("from Pavia to Milan before 9 am", "Pavia", "Milan", 9 to 0, true)
        prova("de Turin à Milan avant 9h", "Turin", "Milan", 9 to 0, true)
        prova("de Roma a Milán antes de las 9", "Roma", "Milán", 9 to 0, true)
        prova("von Verona nach Trient bis 9 Uhr", "Verona", "Trient", 9 to 0, true)
        prova("de Roma para Milão até às 9", "Roma", "Milão", 9 to 0, true)
        // Senza un'ora non c'è niente entro cui arrivare; «alle» da solo resta l'ora di partenza.
        prova("voglio arrivare a Bologna", null, "Bologna", null, false)
        prova("da Roma a Milano alle 9", "Roma", "Milano", 9 to 0, false)
        prova("per Milano Centrale alle 17:45", null, "Milano Centrale", 17 to 45, false)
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
