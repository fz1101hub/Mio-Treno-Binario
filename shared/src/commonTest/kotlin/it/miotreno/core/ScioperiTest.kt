package it.miotreno.core

import it.miotreno.core.citta.VoceCitta
import it.miotreno.core.fonti.InterpreteScioperi
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.modello.Stazione
import it.miotreno.core.schermate.Avvisi
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScioperiTest {
    private fun riga(
        settore: String, categoria: String, modalita: String, dal: String, al: String = dal, rilevanza: String = "Locale", regione: String = "", provincia: String = "",
        sindacato: String = "UILT-UIL", stato: String = "In Programma",
    ) = """<tr style="cursor: pointer;"
                    data-bs-toggle="modal"
                    data-bs-target="#dettaglioScioperoModal"

                    data-inizio="$dal"
                    data-fine="$al"
                    data-sindacato="$sindacato"
                    data-settore="$settore"
                    data-categoria="$categoria"
                    data-modalita="$modalita"
                    data-rilevanza="$rilevanza"
                    data-proclamazione="07/12/2026"
                    data-ricezione="08/12/2026 13:47"
                    data-note=""
                    data-stato="$stato"
                    data-regione="$regione"
                    data-provincia="$provincia"
                >
                    <td>$dal</td></tr>"""

    /** Le righe vere della pagina del 27 dicembre 2026 (alcune). */
    private val pagina = "<table><tbody>" + listOf(
        riga("Trasporto pubblico locale", "PERSONALE SOC. GEST SERVIZIO TRANVIA DI FIRENZE", "24 ORE", "08/01/2027", regione = "Toscana", provincia = "Firenze"),
        riga("Trasporto pubblico locale", "PERSONALE SOC. AMAT DI PALERMO", "8 ORE: DALLE 9.30 ALLE 17.30", "10/01/2027", regione = "Sicilia", provincia = "Palermo"),
        riga("Ferroviario", "PERSONALE SOC. RFI IMPIANTI MANUTENZIONE INFRASTRUTTURE", "24 ORE", "10/01/2027", rilevanza = "Nazionale", regione = "Italia", provincia = "Tutte"),
        riga("Ferroviario", "PERSONALE SOC. RFI IMPIANTI MANUTENZIONE INFRASTRUTTURE", "24 ORE", "10/01/2027", rilevanza = "Nazionale", regione = "Italia", provincia = "Tutte", sindacato = "COBAS"),
        riga("Trasporto pubblico locale", "OPERATORI DI ESERCIZIO SOC. FERROVIE SUD EST DI BARI", "24 ORE", "11/01/2027", regione = "Puglia", provincia = "Bari"),
        riga("Trasporto merci", "PERSONALE SOC. SBB CARGO ITALIA", "24 ORE: DALLE 06.00 DEL 12/01 ALLE 05.59 DEL 13/01", "12/01/2027", "13/01/2027", "Nazionale"),
        riga("Aereo", "PERSONALE SOC. ENAV", "24 ORE", "15/01/2027", rilevanza = "Nazionale"),
        riga("Ferroviario", "PERSONALE OPERATIVO EQUIPAGGI SOC. ITALO NTV", "23 ORE: DALLE 3.00 DEL 16/01 ALLE 2.00 DEL 17/01", "16/01/2027", "17/01/2027", "Nazionale", "Italia", "Tutte"),
        riga(
            "Plurisettoriale", "PERSONALE AZIENDE ATTIVITA&#039; FERROVIARIE, TRASPORTO PUBBLICO LOCALE, MARITTIMO ED AEREO",
            "1/2 FERROVIARIO 8 ORE: DALLE 9.00 ALLE 17.00 - 2/2 TPL E MARITTIMO 4 ORE CON MODALITA&#039; TERRITORIALI - 3/2 AEREO: 4 ORE: DALLE 10.00 ALLE 14.00",
            "01/02/2027", rilevanza = "Nazionale", regione = "Italia", provincia = "Tutte",
        ),
        riga("Trasporto pubblico locale", "PERSONALE SOC. ANM DI NAPOLI", "4 ORE: DALLE 11.00 ALLE 15.00", "15/01/2027", regione = "Campania", provincia = "Napoli", stato = "Revocato"),
    ).joinToString("\n") + "</tbody></table>"

    private val feed = """<?xml version="1.0" encoding="UTF-8"?><rss version="2.0" xmlns:atom="http://w3.org">
    <channel><title> Ministero delle Infrastrutture e dei Trasporti - Elenco scioperi in programma</title>
                    <item>
                <title>Data inizio: 16/12/2026 - Settore: Trasporto pubblico locale - Rilevanza: Territoriale - Regione: Liguria - Provincia: Genova</title>
                <description>
                    Modalità: 4 ORE VARIE MODALITA&#039;
                    Data fine: 16/12/2026
                    Settore: Trasporto pubblico locale
                    Rilevanza: Territoriale
                    Regione: Liguria
                    Provincia: Genova
                    Sindacati: OST UGL AUTOFERRO + RSA
                    Categoria: PERSONALE SOC. AMT DI GENOVA
                    Data proclamazione: 05/11/2026
                    Data e ora ricezione: 05/11/2026 18:28
                </description>
                <pubDate>Thu, 05 Nov 2026 00:00:00 +0000</pubDate>
                <link>https://scioperi.mit.gov.it</link>
            </item></channel></rss>"""

    private val tutti = InterpreteScioperi.pagina(pagina)!!
    private fun ms(giorno: Int, ora: Int, minuto: Int = 0, mese: Int = 1) = OraRoma.aEpoch(2027, mese, giorno, ora, minuto)

    @Test
    fun trenieMezzi() {
        assertEquals(
            listOf(
                "GEST servizio tranvia di Firenze" to false, "AMAT di Palermo" to false, "RFI impianti manutenzione infrastrutture" to true,
                "Operatori di esercizio Ferrovie Sud Est di Bari" to false, "Personale operativo equipaggi Italo NTV" to true,
                "Personale aziende attività ferroviarie, trasporto pubblico locale, marittimo ed aereo" to true,
            ),
            tutti.map { it.titolo to it.treni },
        )
        assertTrue(tutti.last().mezzi)
        assertTrue(tutti[2].nazionale)
        assertFalse(tutti[0].nazionale)
        assertEquals("AMT di Genova", InterpreteScioperi.feed(feed)!!.single().titolo)
        assertEquals("4 ore, varie modalità · OST UGL AUTOFERRO + RSA", InterpreteScioperi.feed(feed)!!.single().testo)
        assertEquals("Personale ferroviario (PDM e PV) FS Sud Est bacino di Lecce", InterpreteScioperi.chi("PERSONALE FERROVIARIO (PDM E PV) DELLA SOC. FS SUD EST BACINO DI LECCE"))
        assertEquals("Autolinee Toscane bacino extraurbano di Firenze", InterpreteScioperi.chi("PERSONALE SOC. AUTOLINEE TOSCANE BACINO EXTRAURBANO DI FIRENZE"))
    }

    @Test
    fun oreEPeriodo() {
        Testi.lingua = Lingua.IT
        val palermo = tutti[1]
        assertEquals(ms(10, 9, 30) to ms(10, 17, 30), palermo.inizioMs to palermo.fineMs)
        assertEquals("9:30 · 10 gennaio – 17:30 · 10 gennaio", Scioperi.periodo(palermo))
        assertEquals("8 ore · UILT-UIL", palermo.testo)
        assertEquals("8 gennaio", Scioperi.periodo(tutti[0]))
        assertTrue(tutti[0].tocca(ms(8, 18), ms(8, 19)))
        val italo = tutti[4]
        assertEquals(ms(16, 3) to ms(17, 2), italo.inizioMs to italo.fineMs)
        // Di uno sciopero di più settori valgono le ore dei treni.
        assertEquals(ms(1, 9, mese = 2) to ms(1, 17, mese = 2), tutti.last().inizioMs to tutti.last().fineMs)
    }

    @Test
    fun prossimiEDomani() {
        assertEquals(6, Scioperi.prossimi(tutti, ms(7, 18)).size)
        assertEquals(1, Scioperi.domani(tutti, ms(7, 18)).size)
        assertEquals(2, Scioperi.domani(tutti, ms(9, 18)).size)
        assertEquals(0, Scioperi.domani(tutti, ms(5, 18)).size)
    }

    @Test
    fun soloLeCittaCheUsi() {
        val firenze = VoceCitta("firenze", "Firenze", regione = "Toscana", province = listOf("Firenze"), aziende = listOf("Autolinee Toscane"))
        val milano = VoceCitta("milano", "Milano", regione = "Lombardia", province = listOf("Milano"))
        assertTrue(tutti[0].nellaCitta(firenze))
        assertFalse(tutti[0].nellaCitta(milano))
        assertTrue(tutti.last().nellaCitta(milano))
        // «Provincia: Tutte» vale per la regione; senza la regione nell'elenco delle città vale l'azienda.
        val regionale = tutti[0].copy(provincia = "")
        assertTrue(regionale.nellaCitta(firenze))
        assertFalse(regionale.nellaCitta(milano))
        assertTrue(InterpreteScioperi.feed(feed)!!.single().nellaCitta(VoceCitta("genova", "Genova", aziende = listOf("AMT"))))
    }

    @Test
    fun laNotificaDelGiornoPrima() {
        Testi.lingua = Lingua.IT
        val tratte = listOf(Tratta("a", Stazione("S08409", "ROMA TERMINI"), Stazione("S01700", "MILANO CENTRALE")))
        val p = Avvisi.promemoria(tutti, tratte, ms(6, 12))
        assertEquals(listOf(ms(7, 18), ms(9, 18), ms(10, 18), ms(15, 18), ms(31, 18)), p.map { it.quandoMs })
        assertEquals("Domani sciopero di bus e metro", p[0].titolo)
        assertEquals("8 gennaio · GEST servizio tranvia di Firenze", p[0].testo)
        assertEquals("Domani sciopero di treni, bus e metro", p[1].titolo)
        assertEquals("10 gennaio · Treni · RFI impianti manutenzione infrastrutture\n9:30 · 10 gennaio – 17:30 · 10 gennaio · Bus e metro · AMAT di Palermo", p[1].testo)
        assertEquals("Domani sciopero dei treni", p[3].titolo)
    }

    @Test
    fun unAltraPaginaNonVale() {
        assertNull(InterpreteScioperi.pagina("<html>Accedi al Wi-Fi</html>"))
        assertNull(InterpreteScioperi.feed("<html>Accedi al Wi-Fi</html>"))
        assertEquals(emptyList(), InterpreteScioperi.pagina("<tbody>Nessuno sciopero trovato.</tbody>"))
    }

    @Test
    fun senzaOreValeTuttoIlGiorno() {
        Testi.lingua = Lingua.IT
        val due = Sciopero("Cotral", "", null, ms(14, 0), OraRoma.fineGiorno(ms(15, 0)), null)
        assertEquals("14 gennaio – 15 gennaio", Scioperi.periodo(due))
        // L'ultimo giorno è compreso, quello dopo no.
        assertTrue(due.tocca(ms(15, 18), ms(15, 19)))
        assertEquals(1, Scioperi.prossimi(listOf(due), ms(15, 12)).size)
        assertEquals(0, Scioperi.prossimi(listOf(due), ms(16, 1)).size)
        // Senza la fine, uno che comincia la sera dura fino alla sera dopo.
        assertTrue(due.copy(inizioMs = ms(14, 21), fineMs = null).tocca(ms(15, 8), ms(15, 9)))
    }
}
