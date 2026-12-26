package it.miotreno.core

import it.miotreno.core.fonti.InterpreteRfi
import it.miotreno.core.fonti.Lavori
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tratte.Tratta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LavoriTest {
    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:rfi="https://www.rfi.it"><channel><title>Avvisi</title>
        <item><title>LINEA BRESCIA – ISEO – BRENO </title>
          <link>https://www.rfi.it/content/rfi/it/news-e-media/infomobilita/avvisi/2026/11/23/linea-brescia---iseo---breno-.html</link>
          <pubDate>Mon, 23 Nov 2026 00:01:00 +0100</pubDate><guid>x</guid><rfi:region>Lombardia</rfi:region></item>
        <item><title>LINEA  ROMA – AVEZZANO</title>
          <link>https://www.rfi.it/content/rfi/it/news-e-media/infomobilita/avvisi/2026/11/26/linea-roma---avezzano.html</link>
          <pubDate>Thu, 26 Nov 2026 05:00:00 +0100</pubDate><guid>y</guid><rfi:region>Lazio</rfi:region></item>
        <item><title>LINEA ORTE – CHIUSI C.T.</title>
          <link>https://www.rfi.it/content/rfi/it/news-e-media/infomobilita/avvisi/2026/10/19/linea-orte---chiusi.html</link>
          <pubDate>Mon, 19 Oct 2026 05:00:00 +0200</pubDate><guid>z</guid><rfi:region>Umbria</rfi:region></item>
        </channel></rss>
    """.trimIndent()

    @Test
    fun leggeIlFeed() {
        val avvisi = InterpreteRfi.avvisi(xml)
        assertEquals(3, avvisi.size)
        assertEquals("LINEA ROMA – AVEZZANO", avvisi[1].titolo)
        assertEquals("Linea Roma – Avezzano", avvisi[1].titoloBello)
        assertEquals("26/11/2026", avvisi[1].data)
        assertEquals("Lazio", avvisi[1].regione)
        assertEquals(1795665600000, InterpreteRfi.data("Thu, 26 Nov 2026 05:00:00 +0100"))
    }

    @Test
    fun soloQuelliDelleTueTratte() {
        val avvisi = InterpreteRfi.avvisi(xml)
        val tratte = listOf(Tratta("t", Stazione("S08415", "ROMA OSTIENSE"), Stazione("S08400", "ORTE")))
        val adesso = 1796229000000 // 2 dicembre 2026
        // ORTE – CHIUSI è di più di 30 giorni fa; BRESCIA non c'entra
        assertEquals(listOf("LINEA ROMA – AVEZZANO"), Lavori.perTratte(avvisi, tratte, adesso).map { it.titolo })
        assertEquals(listOf(listOf("roma"), listOf("ostiense")), Lavori.nomi("ROMA OSTIENSE"))
        assertEquals(listOf(listOf("lamezia", "terme")), Lavori.nomi("LAMEZIA TERME CENTRALE"))
        assertEquals(listOf(listOf("villa", "san", "giovanni")), Lavori.nomi("VILLA SAN GIOVANNI"))
        assertEquals(listOf(listOf("torino")), Lavori.nomi("TORINO PORTA NUOVA"))
        fun nomina(testo: String, stazione: String) = Lavori.nomina(testo, listOf(Stazione("S1", stazione)))
        assertTrue(nomina("LINEA MILANO – RHO", "RHO"))
        assertTrue(nomina("Lavori fra Rimini e Forlì", "FORLI'"))
        assertTrue(nomina("Stazione Ostiense, lavori notturni", "ROMA OSTIENSE"))
        assertFalse(nomina("LINEA PISTOIA – MONTECATINI TERME", "LAMEZIA TERME CENTRALE"))
        assertFalse(nomina("LINEA MILANO – SESTO SAN GIOVANNI", "VILLA SAN GIOVANNI"))
        assertFalse(nomina("LINEA MILANO – SESTO SAN GIOVANNI", "SAN GIOVANNI VALDARNO"))
        assertFalse(nomina("Verona Porta Nuova: binari chiusi", "CHIUSI"))
    }

    @Test
    fun notifica() {
        it.miotreno.core.testi.Testi.lingua = it.miotreno.core.testi.Lingua.IT
        val avvisi = InterpreteRfi.avvisi(xml)
        val nuovi = Lavori.nuovi(avvisi, setOf(avvisi[0].link, avvisi[2].link))
        assertEquals(1, nuovi.size)
        val n = Lavori.notifica(nuovi)
        assertEquals("Nuovo avviso RFI per le tue tratte", n.titolo)
        assertEquals("Linea Roma – Avezzano · Dal 26/11/2026", n.testo)
    }

    @Test
    fun regioniEAnticipo() {
        val avvisi = InterpreteRfi.avvisi(xml) + it.miotreno.core.fonti.AvvisoRfi(
            "LINEA FIRENZE – ROMA", "https://www.rfi.it/a.html", 1796400000000, "Lazio",
        )
        val tratte = listOf(Tratta("t", Stazione("S08415", "ROMA OSTIENSE"), Stazione("S08400", "ORTE")))
        val adesso = 1796229000000 // 2 dicembre 2026
        val (regioni, voci) = Lavori.regionali(avvisi, tratte, adesso)
        assertEquals(listOf("Lazio"), regioni)
        // Tutti e due nominano Roma: nominano le tue stazioni, in ordine di data.
        assertEquals(listOf(true, true), voci.map { it.tocca })
        assertEquals(listOf("Roma Ostiense"), voci[0].stazioni)
        // Avvisami prima di 1 giorno: quello del 4 dicembre (tra due giorni) non ancora.
        assertEquals(listOf("LINEA ROMA – AVEZZANO"), Lavori.daAvvisare(voci.map { it.avviso }, emptySet(), 1, adesso).map { it.titolo })
        assertEquals(2, Lavori.daAvvisare(voci.map { it.avviso }, emptySet(), 3, adesso).size)
    }

    @Test
    fun iTitoliSiLeggonoComeSonoScritti() {
        fun bello(t: String) = it.miotreno.core.fonti.AvvisoRfi(t, "https://www.rfi.it/a.html", 0, "Lazio").titoloBello
        assertEquals("Linea AV Roma – Napoli: circolazione rallentata per un inconveniente tecnico", bello("Linea AV Roma – Napoli: circolazione rallentata per un inconveniente tecnico"))
        assertEquals("Linea Roma – Avezzano", bello("LINEA ROMA – AVEZZANO"))
        assertEquals("Linea Roma – Napoli: circolazione rallentata in prossimità di Gricignano", bello("LINEA ROMA – NAPOLI: CIRCOLAZIONE RALLENTATA IN PROSSIMITÀ DI GRICIGNANO"))
    }

    @Test
    fun primaGliAvvisiCheNominanoProprioLaStazione() {
        fun avviso(t: String, quando: Long) = it.miotreno.core.fonti.AvvisoRfi(t, "https://www.rfi.it/$quando.html", quando, "Lazio")
        val tratte = listOf(Tratta("t", Stazione("S08415", "ROMA OSTIENSE"), Stazione("S08217", "ROMA TIBURTINA")))
        val ora = 1796229000000
        val avvisi = listOf(avviso("Linee Torino/Milano – Roma/Napoli", ora + 9), avviso("Lavori a Roma Tiburtina", ora + 1), avviso("Linea Roma – Avezzano", ora + 5))
        assertEquals(listOf("Lavori a Roma Tiburtina", "Linee Torino/Milano – Roma/Napoli", "Linea Roma – Avezzano"), Lavori.perTratte(avvisi, tratte, ora).map { it.titolo })
    }
}
