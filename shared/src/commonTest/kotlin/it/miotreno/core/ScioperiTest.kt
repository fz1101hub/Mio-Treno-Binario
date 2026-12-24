package it.miotreno.core

import it.miotreno.core.fonti.InterpreteScioperi
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScioperiTest {
    private val xml = """<?xml version="1.0" encoding="UTF-8"?><rss version="2.0"><channel>
        <item><title>Ferroviario - Sciopero nazionale del personale del Gruppo FS Italiane</title>
        <link>https://scioperi.mit.gov.it/mit2/public/scioperi/dettaglio?id=1</link>
        <description><![CDATA[<p>Settore: <b>Ferroviario</b></p><p>Data inizio: 03/12/2026 ore 21:00<br/>Data fine: 04/12/2026 ore 21:00</p><p>Rilevanza: Nazionale</p>]]></description>
        <pubDate>Mon, 23 Nov 2026 10:15:00 +0100</pubDate></item>
        <item><title>Trasporto aereo - Fiumicino</title><description>Data inizio: 03/12/2026</description></item>
        <item><title>Sciopero Cotral: lunedì 14 dicembre 2026</title><description>Ferrovie Roma–Lido e Roma–Viterbo</description></item>
        </channel></rss>"""

    @Test
    fun soloTreni() {
        val s = InterpreteScioperi.ferroviari(xml)
        assertEquals(2, s.size)
        assertTrue(s.first().nazionale)
        assertEquals("Settore: Ferroviario Data inizio: 03/12/2026 ore 21:00 Data fine: 04/12/2026 ore 21:00 Rilevanza: Nazionale", s.first().testo)
    }

    @Test
    fun dateEOre() {
        val s = InterpreteScioperi.ferroviari(xml).first()
        assertEquals(OraRoma.aEpoch(2026, 12, 3, 21, 0), s.inizioMs)
        assertEquals(OraRoma.aEpoch(2026, 12, 4, 21, 0), s.fineMs)
        val cotral = InterpreteScioperi.ferroviari(xml)[1]
        assertEquals(OraRoma.aEpoch(2026, 12, 14, 0, 0), cotral.inizioMs)
        assertNull(cotral.fineMs)
    }

    @Test
    fun prossimiEDomani() {
        val tutti = InterpreteScioperi.ferroviari(xml)
        val adesso = OraRoma.aEpoch(2026, 12, 2, 18, 0)
        assertEquals(2, Scioperi.prossimi(tutti, adesso).size)
        assertEquals(1, Scioperi.domani(tutti, adesso).size)
        assertEquals(0, Scioperi.domani(tutti, OraRoma.aEpoch(2026, 12, 6, 18, 0)).size)
    }

    @Test
    fun senzaOreValeTuttoIlGiorno() {
        Testi.lingua = Lingua.IT
        val cotral = InterpreteScioperi.ferroviari(xml)[1]
        assertEquals("14 dicembre", Scioperi.periodo(cotral))
        assertTrue(cotral.tocca(OraRoma.aEpoch(2026, 12, 14, 18, 0), OraRoma.aEpoch(2026, 12, 14, 19, 0)))
        val (inizio, fine) = InterpreteScioperi.date("Data inizio: 14/12/2026 Data fine: 15/12/2026")
        val due = cotral.copy(inizioMs = inizio, fineMs = fine)
        assertEquals("14 dicembre – 15 dicembre", Scioperi.periodo(due))
        // L'ultimo giorno è compreso, quello dopo no.
        assertTrue(due.tocca(OraRoma.aEpoch(2026, 12, 15, 18, 0), OraRoma.aEpoch(2026, 12, 15, 19, 0)))
        assertEquals(1, Scioperi.prossimi(listOf(due), OraRoma.aEpoch(2026, 12, 15, 12, 0)).size)
        assertEquals(0, Scioperi.prossimi(listOf(due), OraRoma.aEpoch(2026, 12, 16, 1, 0)).size)
        val conOre = InterpreteScioperi.ferroviari(xml).first()
        assertEquals("21 · 3 dicembre – 21 · 4 dicembre", Scioperi.periodo(conOre))
        // Senza la fine, uno che comincia la sera dura fino alla sera dopo.
        assertTrue(conOre.copy(fineMs = null).tocca(OraRoma.aEpoch(2026, 12, 4, 8, 0), OraRoma.aEpoch(2026, 12, 4, 9, 0)))
    }
}
