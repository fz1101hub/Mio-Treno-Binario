package it.miotreno.core

import it.miotreno.core.modello.Stazione
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.schermate.OpzioniWidget
import it.miotreno.core.schermate.SchedaWidget
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tratte.Tratta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WidgetTest {
    private fun ms(giorno: Int, ora: Int, minuto: Int) = OraRoma.aEpoch(2026, 12, giorno, ora, minuto)

    @Test
    fun siAggiornaNelleOreDeiPendolari() {
        // Lunedì 7 dicembre 2026.
        assertEquals(ms(7, 6, 30), SchedaWidget.prossimoAggiornamentoMs(ms(7, 3, 12)))
        assertEquals(ms(7, 7, 15), SchedaWidget.prossimoAggiornamentoMs(ms(7, 7, 0)))
        assertEquals(ms(7, 9, 30), SchedaWidget.prossimoAggiornamentoMs(ms(7, 9, 16)))
        assertEquals(ms(7, 17, 0), SchedaWidget.prossimoAggiornamentoMs(ms(7, 9, 30)))
        // Venerdì sera: si riprende lunedì mattina.
        assertEquals(ms(14, 6, 30), SchedaWidget.prossimoAggiornamentoMs(ms(11, 20, 0)))
    }

    @Test
    fun leScelteRestano() {
        val o = OpzioniWidget("Torino", "2", false, true, setOf(TipoPreferenza.BUS, TipoPreferenza.REGIONALI))
        assertEquals(o, OpzioniWidget.decodifica(o.codifica()))
        assertNull(OpzioniWidget.decodifica("non è json"))
        assertNull(OpzioniWidget.decodifica(null))
    }

    @Test
    fun trattaVersoETitolo() {
        val tratte = listOf(
            Tratta("1", Stazione("S08408", "ROMA OSTIENSE"), Stazione("S08217", "ROMA TIBURTINA")),
            Tratta("2", Stazione("S08409", "ROMA TERMINI"), Stazione("S00219", "TORINO PORTA NUOVA")),
        )
        assertEquals("1", SchedaWidget.tratta(OpzioniWidget(), tratte)?.id)
        assertEquals("1", SchedaWidget.tratta(OpzioniWidget(trattaId = "cancellata"), tratte)?.id)
        val o = OpzioniWidget("Torino", "2")
        assertEquals("S08409", SchedaWidget.verso(o, tratte, true, ms(7, 9, 0))?.da?.codice)
        assertEquals("S00219", SchedaWidget.verso(o, tratte, true, ms(7, 15, 0))?.da?.codice)
        // La scelta del widget vince su quella generale.
        assertEquals("S08409", SchedaWidget.verso(o.copy(ritorno = false), tratte, true, ms(7, 15, 0))?.da?.codice)
        assertEquals("Torino · " + tratte[1].nomeBreve, SchedaWidget.intestazione(o, tratte[1]))
        assertEquals(tratte[1].nomeBreve, SchedaWidget.intestazione(o.copy(titolo = " "), tratte[1]))
        assertNull(SchedaWidget.intestazione(o, null))
    }
}
