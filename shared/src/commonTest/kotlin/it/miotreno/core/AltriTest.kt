package it.miotreno.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.funzioni.GruppoFunzioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.regole.Indennizzo
import it.miotreno.core.regole.Puntualita
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TestiTest {
    @Test
    fun ogniTestoInOgniLingua() {
        for (lingua in Lingua.entries) for (chiave in Chiave.entries) {
            assertTrue(Testi.inLingua(chiave, lingua).isNotBlank(), "$chiave in $lingua")
        }
    }

    @Test
    fun segnaposto() {
        assertEquals("tra 5 min", Testi.riempi("tra {0} min", listOf("5")))
        assertEquals(Lingua.PT, Lingua.daCodice("pt_BR"))
        assertEquals(Lingua.EN, Lingua.daCodice("ja-JP"))
    }
}

class FunzioniTest {
    @Test
    fun diciannoveFunzioniTutteSpente() {
        assertEquals(19, Funzione.entries.size)
        assertEquals(Funzione.entries.size, Funzione.entries.map { it.chiave }.toSet().size)
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        assertEquals(0, dati.numeroFunzioniAttive())
        assertFalse(dati.primoAvvioFatto)
        dati.impostaFunzione(Funzione.SVEGLIA, true)
        assertTrue(dati.attiva(Funzione.SVEGLIA))
        assertEquals(if (Funzione.SVEGLIA.disponibile) 1 else 0, dati.numeroFunzioniAttive())
        assertEquals(8, Funzione.perGruppo(GruppoFunzioni.AVVISI).size)
    }

    @Test
    fun stazioniPreferite() {
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        dati.aggiungiPreferita(Stazione("S08409", "ROMA TERMINI"))
        dati.aggiungiPreferita(Stazione("S08415", "ROMA OSTIENSE"))
        assertEquals(listOf("Roma Ostiense", "Roma Termini"), dati.stazioniPreferite().map { it.nomeBello })
        dati.togliPreferita("S08415")
        assertEquals(1, dati.stazioniPreferite().size)
        assertTrue(dati.preferita("S08409"))
        dati.ultimaStazione = Stazione("S08409", "ROMA TERMINI")
        assertEquals("S08409", dati.ultimaStazione?.codice)
    }

    @Test
    fun tratte() {
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        val ostiense = Stazione("S08415", "ROMA OSTIENSE")
        val tiburtina = Stazione("S08217", "ROMA TIBURTINA")
        val t = dati.aggiungiTratta(ostiense, tiburtina)
        assertEquals("Roma Ostiense → Roma Tiburtina", t.nome)
        assertEquals(t, dati.aggiungiTratta(ostiense, tiburtina)) // niente doppioni
        assertEquals(1, dati.tratte().size)
        assertTrue(dati.haTratta(ostiense, tiburtina))
        assertEquals("Roma Tiburtina → Roma Ostiense", t.ritorno().nome)
        dati.togliTratta(t.id)
        assertTrue(dati.tratte().isEmpty())
    }
}

class RegoleTest {
    @Test
    fun indennizzo() {
        assertEquals(0, Indennizzo.percentuale(59, "REG"))
        assertEquals(25, Indennizzo.percentuale(45, "FR"))
        assertEquals(25, Indennizzo.percentuale(68, "REG"))
        assertEquals(50, Indennizzo.percentuale(120, "IC"))
        assertEquals(0, Indennizzo.importoCentesimi(1200, 25)) // 3 euro: sotto il minimo
        assertEquals(2225, Indennizzo.importoCentesimi(8900, 25))
    }

    @Test
    fun puntualita() {
        assertTrue(Puntualita.inOrario(15, "REG"))
        assertFalse(Puntualita.inOrario(6, "FR"))
        assertEquals(50, Puntualita.percentuale(listOf(0, 20), "REG"))
    }
}

class ViaggiaTrenoTest {
    @Test
    fun codificaComePython() {
        assertEquals("ROMA%20TERMINI", ViaggiaTreno.codificaPercorso("ROMA TERMINI"))
        assertEquals(
            "Wed%20Dec%2002%202026%2017%3A30%3A00%20GMT%2B0100",
            ViaggiaTreno.codificaPercorso("Wed Dec 02 2026 17:30:00 GMT+0100"),
        )
        assertEquals("CANT%C3%99", ViaggiaTreno.codificaPercorso("CANTÙ"))
    }

    @Test
    fun maiInChiaro() = runTest {
        val chiamate = mutableListOf<String>()
        val motore = MockEngine { richiesta ->
            chiamate += richiesta.url.toString()
            respond("", HttpStatusCode.InternalServerError)
        }
        val vt = ViaggiaTreno(HttpClient(motore))
        assertTrue(runCatching { vt.cercaStazioni("roma t") }.isFailure)
        assertEquals(1, chiamate.size)
        assertTrue(chiamate[0].startsWith("https://"))
        assertTrue(chiamate[0].endsWith("/autocompletaStazione/roma%20t"), chiamate[0])
    }

    @Test
    fun inChiaroSoloSeLoDiceViaggiaTreno() = runTest {
        val chiamate = mutableListOf<String>()
        var verso = "http://www.viaggiatreno.it/"
        var chiaroVa = true
        val vt = ViaggiaTreno(HttpClient(MockEngine { r ->
            chiamate += r.url.protocol.name
            if (r.url.protocol.name == "https") respond("", HttpStatusCode.Found, headersOf("Location", verso + r.url.encodedPath.drop(1)))
            else if (chiaroVa) respond("ROMA TERMINI|S08409", HttpStatusCode.OK)
            else respond("", HttpStatusCode.InternalServerError)
        }))
        assertEquals(1, vt.cercaStazioni("roma t").size)
        // La seconda volta si va subito dove risponde; se lì non va più, si ricomincia dall'HTTPS.
        assertEquals(1, vt.cercaStazioni("roma te").size)
        chiaroVa = false
        assertTrue(runCatching { vt.cercaStazioni("roma ter") }.isFailure)
        chiaroVa = true
        assertEquals(1, vt.cercaStazioni("roma term").size)
        assertEquals(listOf("https", "http", "http", "http", "https", "http"), chiamate)
        // Un rinvio verso un altro sito (la pagina di un Wi-Fi d'albergo) non si segue.
        verso = "http://albergo.example/"
        chiamate.clear()
        assertTrue(runCatching { ViaggiaTreno(HttpClient(MockEngine { r ->
            chiamate += r.url.toString()
            respond("", HttpStatusCode.Found, headersOf("Location", verso))
        })).cercaStazioni("roma t") }.isFailure)
        assertEquals(1, chiamate.count { "viaggiatreno.it" in it })
        assertTrue(chiamate.none { it.startsWith("http://") })
    }
}

class PianoBTest {
    private fun treno(partenza: Long, arrivo: Long, ritardo: Int?, soppresso: Boolean = false) =
        it.miotreno.core.tratte.ProssimoTreno(
            soluzione = it.miotreno.core.fonti.Soluzione(
                origine = "A", destinazione = "B", partenzaMs = partenza, arrivoMs = arrivo,
                partenza = "", arrivo = "", durata = "", tratte = emptyList(), prezzoCentesimi = null, stato = "",
            ),
            ritardo = ritardo,
            soppresso = soppresso,
            binario = null,
        )

    @Test
    fun soloSeServe() {
        val m = 60_000L
        val regolari = listOf(treno(0, 30 * m, 2), treno(15 * m, 45 * m, 0))
        assertEquals(null, it.miotreno.core.tratte.PianoB.cerca(regolari))
        val soppresso = listOf(treno(0, 30 * m, null, soppresso = true), treno(15 * m, 45 * m, null, soppresso = true), treno(30 * m, 60 * m, 0))
        assertEquals(30 * m, it.miotreno.core.tratte.PianoB.cerca(soppresso)?.alternativa?.soluzione?.partenzaMs)
        // 40 minuti di ritardo: il successivo arriva alle 45 contro le 70 → conviene
        val ritardo = listOf(treno(0, 30 * m, 40), treno(15 * m, 45 * m, 0))
        assertEquals(15 * m, it.miotreno.core.tratte.PianoB.cerca(ritardo)?.alternativa?.soluzione?.partenzaMs)
        // il successivo arriverebbe dopo: niente piano B
        val inutile = listOf(treno(0, 30 * m, 31), treno(50 * m, 90 * m, 0))
        assertEquals(null, it.miotreno.core.tratte.PianoB.cerca(inutile))
    }
}

class VersoTrattaTest {
    @Test
    fun andataLaMattinaRitornoDalle13() {
        val tratta = it.miotreno.core.tratte.Tratta("x", Stazione("A", "CASA"), Stazione("B", "LAVORO"))
        val mattina = 1796202000000 // 2 dicembre 2026, 10:00
        val pomeriggio = 1796212800000 // 2 dicembre 2026, 13:00
        assertEquals("Casa → Lavoro", tratta.versoDelMomento(mattina).nome)
        assertEquals("Lavoro → Casa", tratta.versoDelMomento(pomeriggio).nome)
        assertEquals("Casa → Lavoro", tratta.versoDelMomento(pomeriggio - 60_000L).nome)
    }
}

class IndennizzoTrenoTest {
    private fun andamento(categoria: String, ritardo: Int, arrivato: Boolean = true) = it.miotreno.core.modello.Andamento(
        9518, categoria, "ROMA TERMINI", "TORINO PORTA NUOVA", ritardo, false, false, arrivato, false, null, null, emptyList(),
    )

    @Test
    fun quantoSpetta() {
        Testi.lingua = Lingua.IT
        val e = it.miotreno.core.regole.IndennizzoTreno.esito(andamento("FR", 68))!!
        assertEquals("Ti spetta il 25% del biglietto", e.titolo)
        assertEquals("se il tuo viaggio finiva a Torino Porta Nuova.", e.condizione)
        assertEquals(1, e.fascia)
        assertFalse(e.bonusFrecce)
        val bonus = it.miotreno.core.regole.IndennizzoTreno.esito(andamento("FR", 35))!!
        assertTrue(bonus.bonusFrecce)
        assertEquals(0, bonus.fascia)
        assertEquals(null, it.miotreno.core.regole.IndennizzoTreno.esito(andamento("REG", 35)))
        assertEquals(null, it.miotreno.core.regole.IndennizzoTreno.esito(andamento("FR", 90, arrivato = false)))
        val italo = it.miotreno.core.regole.IndennizzoTreno.esito(andamento("ITALO", 130))!!
        assertTrue(italo.italo)
        assertEquals(2, italo.fascia)
        assertEquals(it.miotreno.core.regole.IndennizzoTreno.ITALO, italo.link)
    }

    @Test
    fun migliaia() {
        it.miotreno.core.testi.Testi.lingua = it.miotreno.core.testi.Lingua.IT
        kotlin.test.assertEquals("7.400", it.miotreno.core.testi.Formati.migliaia(7400))
        kotlin.test.assertEquals("409", it.miotreno.core.testi.Formati.migliaia(409))
        kotlin.test.assertEquals("1.284.000", it.miotreno.core.testi.Formati.migliaia(1284000))
    }

    @Test
    fun lApostrofoDavantiAOttoEUndici() {
        val testi = it.miotreno.core.testi.Testi
        testi.lingua = it.miotreno.core.testi.Lingua.IT
        fun riempi(modello: String, a: String) = testi.riempi(modello, listOf(a))
        kotlin.test.assertEquals("Ricordamelo l'8 dicembre", riempi("Ricordamelo il {0}", "8 dicembre"))
        kotlin.test.assertEquals("Valido fino all'11/01/2027", riempi("Valido fino al {0}", "11/01/2027"))
        kotlin.test.assertEquals("dall'8 dicembre", riempi("dal {0}", "8 dicembre"))
        kotlin.test.assertEquals("Il 18 dicembre", riempi("Il {0}", "18 dicembre"))
        kotlin.test.assertEquals("il 8524 per Roma", riempi("il {0} per Roma", "8524"))
        testi.lingua = it.miotreno.core.testi.Lingua.ES
        kotlin.test.assertEquals("del 8 de diciembre", riempi("del {0}", "8 de diciembre"))
        testi.lingua = it.miotreno.core.testi.Lingua.IT
    }

    @Test
    fun cancellaTutto() {
        val registro = it.miotreno.core.sincro.Registro(it.miotreno.core.sincro.ArchivioInMemoria(), "a")
        val dati = it.miotreno.core.dati.DatiUtente(registro)
        dati.ritornoDalle13 = false
        dati.segnaPrimoAvvioFatto()
        kotlin.test.assertTrue(registro.stato.chiavi("").isNotEmpty())
        registro.cancellaTutto()
        kotlin.test.assertTrue(registro.stato.chiavi("").isEmpty())
        kotlin.test.assertTrue(dati.ritornoDalle13)
    }

    @Test
    fun cambioPerTreno() {
        val tratta = it.miotreno.core.tratte.Tratta("t", it.miotreno.core.modello.Stazione("S1", "ROMA OSTIENSE"), it.miotreno.core.modello.Stazione("S2", "ROMA TIBURTINA"))
        fun tuo(numero: Int, minuti: Int) = it.miotreno.core.cambio.TuoTreno("Casa → Lavoro", numero, "REG $numero", minuti, tratta, false)
        fun partenza(numero: Int, minuti: Int) = it.miotreno.core.cambio.Partenza(minuti, "${minuti / 60}:${(minuti % 60).toString().padStart(2, '0')}", "REG $numero", numero, "REG")
        val dopo = listOf(partenza(3210, 474), partenza(3214, 492), partenza(3274, 1059))
        val c = it.miotreno.core.cambio.CambioOrario
        assertEquals(it.miotreno.core.cambio.EsitoCambio.UGUALE, c.perTreno(tuo(3214, 492), dopo).esito)
        // Stesso numero, un altro orario.
        assertEquals(it.miotreno.core.cambio.EsitoCambio.CAMBIA, c.perTreno(tuo(3274, 1062), dopo).esito)
        // Numero nuovo, stessa categoria entro 10 minuti: «diventa 3210».
        assertEquals(3210, c.perTreno(tuo(3218, 477), dopo).nuovo?.numero)
        // Nessuno vicino, dentro le partenze viste: non c'è più. Fuori: non si sa.
        assertEquals(it.miotreno.core.cambio.EsitoCambio.SPARITO, c.perTreno(tuo(3250, 800), dopo).esito)
        assertEquals(it.miotreno.core.cambio.EsitoCambio.NON_SI_SA, c.perTreno(tuo(3290, 1300), dopo).esito)
    }

    @Test
    fun puntualitaDellaTratta() {
        val testo = "# binario-punctuality-v1\t2026-11-01\t2026-11-30\tBinario\n" +
            "3214\tS08409\tREG\t30\t0\tS08415|30|1.0|9,20,26,28,28,29,30,30|0|2|20;S08217|30|4.2|5,12,20,24,25,27,30,30|0|1|25\n" +
            "3218\tS08409\tREG\t30\t0\tS08415|30|2.0|9,20,26,28,28,29,30,30|0|2|20;S08217|30|11.4|2,6,10,14,21,24,28,30|0|1|25\n"
        val stat = it.miotreno.core.puntualita.StatistichePuntualita(testo)
        val treni = listOf(
            it.miotreno.core.puntualita.TrenoTratta("7:57", 477, "REG 3218", 3218, "REG"),
            it.miotreno.core.puntualita.TrenoTratta("8:12", 492, "REG 3214", 3214, "REG"),
            it.miotreno.core.puntualita.TrenoTratta("8:27", 507, "REG 3216", 3216, "REG"),
        )
        val r = it.miotreno.core.puntualita.PuntualitaTratta.calcola(stat, treni, "S08217")!!
        // Il 3216 non è nelle statistiche: restano due treni, 25 + 21 volte entro 15 minuti su 60.
        assertEquals(listOf(3218, 3214), r.righe.map { it.treno.numero })
        assertEquals(77, r.percentuale)
        assertEquals(8, r.media)
        assertEquals(listOf(7, 23, 16, 12, 2), r.distribuzione)
        assertEquals("8:10", r.migliore?.da)
        assertEquals("8:30", r.migliore?.a)
        assertEquals("7:50", r.peggiore?.da)
        assertEquals(null, it.miotreno.core.puntualita.PuntualitaTratta.calcola(stat, treni.takeLast(1), "S08217"))
    }

    @Test
    fun registroPreferiti() {
        val r = it.miotreno.core.puntualita.RegistroPreferiti
        fun g(giorno: String, numero: Int, ritardo: Int, soppresso: Boolean = false) =
            it.miotreno.core.puntualita.GiornoTreno(giorno, numero, "REG", "S08415", "S08217", ritardo, soppresso, null, 0)
        val adesso = it.miotreno.core.tempo.OraRoma.aEpoch(2026, 12, 6, 23, 40)
        assertEquals("2026-12-06", r.giorno(adesso))
        var registro = r.aggiungi(emptyList(), listOf(g("2025-11-30", 3214, 2), g("2026-12-05", 3214, 4)), adesso)
        // Più di un anno fa: via.
        assertEquals(listOf("2026-12-05"), registro.map { it.giorno })
        // Stesso giorno e treno: si sostituisce.
        registro = r.aggiungi(registro, listOf(g("2026-12-05", 3214, 7), g("2026-12-05", 3218, 20), g("2026-12-06", 3214, 0, soppresso = true)), adesso)
        assertEquals(3, registro.size)
        assertEquals(registro, r.leggi(r.scrivi(registro)))
        // Per tratta: un giorno per data, il treno andato peggio.
        val giorni = r.perTratta(registro, "S08415", "S08217", adesso)
        assertEquals(listOf(20, 0), giorni.map { it.ritardo })
        assertEquals(listOf(false, true), giorni.map { it.soppresso })
        assertEquals(listOf(0, 0, 0, 1, 1), r.distribuzione(giorni))
    }

    @Test
    fun accessibilitaRfi() {
        val a = it.miotreno.core.fonti.InterpreteAccessibilita
        val json = """{"inaccessibilita":[{"inrete-code":"LO2377","tipo-inaccessibile":"ascensore","data-ripristino":"22/12/2026","binario":"8, 7","pic-code":"Roma S.Filippo Neri"},{"pic-code":"Alba","binario":"1","data-ripristino":"18/12/2026","tipo-inaccessibile":"ascensore"}]}"""
        val guasti = a.guasti(json)
        assertEquals(2, guasti.size)
        assertEquals(listOf("7", "8"), guasti[0].binari)
        assertEquals(1, a.di(guasti, "ROMA S. FILIPPO NERI").size)
        assertEquals(0, a.di(guasti, "ROMA OSTIENSE").size)
        // Una risposta che non si legge è un errore, non «tutto funziona».
        kotlin.test.assertFails { a.guasti("<html>non json</html>") }
        kotlin.test.assertFails { a.guasti("{}") }
        assertEquals("https://www.rfi.it/it/stazioni/roma-ostiense.html", a.indirizzo("ROMA OSTIENSE"))
        val titolo = { t: String -> "<div class=\"accessibility-features-available--body--binary-accessibility--title\"> $t </div>" }
        val binario = { n: String -> "<li class=\"accessibility-features-available--body--binary-accessibility--track-no directionTip\"> <a href=\"#\" title aria-label>$n</a> </li>" }
        val html = "<p> Sala Blu RFI di riferimento: <b> Roma </b> <br>" +
            titolo("Percorso senza barriere (in piano e/o con rampa) fino al binario:") + binario("1") +
            titolo("Percorso senza barriere, con ascensore, fino al binario:") + binario("1") + binario("4") + binario("7") +
            titolo("Percorso tattile dall'ingresso della stazione fino al binario:") + binario("1") +
            titolo("Marciapiede rialzato per salire/scendere dai treni in arrivo/partenza al binario:")
        val scheda = a.scheda(html)!!
        assertEquals(listOf("1"), scheda.senzaBarriere)
        assertEquals(listOf("1", "4", "7"), scheda.ascensore)
        assertEquals(listOf("1"), scheda.tattile)
        assertEquals(emptyList(), scheda.marciapiede)
        assertEquals("Roma", scheda.salaBlu)
        assertEquals(null, a.scheda("<html>pagina cambiata</html>"))
    }

    @Test
    fun monitorRfi() {
        val m = it.miotreno.core.fonti.InterpreteMonitor
        val home = """<select id="ElencoLocalita" name="PlaceId"><option value="1196">COSTIGLIOLE SALUZZO</option>""" +
            """<option value="2626">SALUZZO</option><option selected="selected" value="1728">MILANO CENTRALE</option></select>"""
        assertEquals(2626, m.luoghi(home)["SALUZZO"])
        assertEquals(1196, m.luoghi(home)[it.miotreno.core.fonti.InterpreteAccessibilita.chiave("Costigliole Saluzzo")])
        fun riga(impresa: String, cat: String, numero: Int, luogo: String, ora: String, ritardo: String, binario: String, fermate: String) =
            """<tr id="$numero" name="treno" class="row yellowRow">
            <td id="RVettore" headers="HVettore" scope="row" class="Vettore_classtd"> <img alt="$impresa" class="logoCliente" src="data:image/gif;base64,AAA" /> </td>
            <td id="RCategoria" headers="HCategoria" scope="row" class="Categoria_classtd"> <img alt="Categoria $cat" class="logoCategoria" src="data:x" /> </td>
            <td id="RTreno" headers="HTreno" scope="row" class="Categoria_classtd">$numero </td>
            <td id="RStazione" class="Stazione_classtd marquee" headers="HStazione" scope="row" name="Destinazione"> <div> $luogo </div> </td>
            <td id="ROrario" class="Orario_classtd" headers="HOrario" scope="row">$ora</td>
            <td id="RRitardo" class="Ritardo_classtd" aria-label=&quot;Nessuno&quot; headers="HRitardo" scope="row">$ritardo</td>
            <td id="RBinario" class="marquee Binario_classtd" headers="HBinario" scope="row"> <div> $binario </div> </td>
            <td id="RExLampeggio" class="ExLampeggio_classtd" aria-label=&quot;No&quot; headers="HInArrivo" scope="row"> </td>
            <td id="RDettagli" headers="HDettagli" scope="row" class="Dettagli_classtd marquee"> <div class="titoloInfoAggiuntive">Fermate successive</div>
            <div class="testoinfoaggiuntive"> $fermate </div> </td> </tr>"""
        val html = "<tbody id=\"bodyTabId\">" +
            riga("ARENAWAYS", "REG", 11917, "CUNEO", "09:33", " 5 ", "3", "FERMA A: MANTA (09:38) - VERZUOLO (09:42) - CUNEO (10:17)") +
            riga("TRENITALIA", "RV", 3118, "SAVONA", "08:51", " ", "2", "FERMA A: FOSSANO (09:05)") + "</tbody>"
        val righe = m.righe(html)
        assertEquals(listOf(11917, 3118), righe.map { it.numero })
        val a = righe[0]
        assertEquals("ARENAWAYS", a.impresa)
        assertEquals("REG", a.categoria)
        assertEquals("CUNEO", a.luogo)
        assertEquals(5, a.ritardo)
        assertEquals("3", a.binario)
        assertEquals("FERMA A: MANTA (09:38) - VERZUOLO (09:42) - CUNEO (10:17)", a.fermate)
        assertEquals(null, righe[1].ritardo)
        // Solo le imprese che ViaggiaTreno non ha.
        assertEquals(listOf(11917), righe.filter { m.daAggiungere(it) }.map { it.numero })
        // I marchi di Trenitalia nel monitor (Frecciarossa, Intercity Notte, Leonardo Express) non si aggiungono.
        for (marchio in listOf("FRECCIAROSSA", "INTERCITY NOTTE", "LEONARDO EXPRESS", "TRENITALIA TPER")) {
            assertEquals(false, m.daAggiungere(a.copy(impresa = marchio)))
        }
        for (impresa in listOf("SAD", "FUC", "SNCF", "OBB NIGHTJET", "BLS", "FG")) {
            assertEquals(true, m.daAggiungere(a.copy(impresa = impresa)))
        }
        val adesso = it.miotreno.core.tempo.OraRoma.aEpoch(2026, 12, 7, 8, 46)
        val r = m.riga(a, adesso)
        assertEquals(it.miotreno.core.tempo.OraRoma.aEpoch(2026, 12, 7, 9, 33), r.orarioMs)
        assertEquals("9:33", r.orario)
        assertEquals("REG 11917", r.sigla)
        assertEquals(it.miotreno.core.fonti.MonitorRfi.ORIGINE, r.codiceOrigine)
        // Dopo mezzanotte un treno in ritardo delle 23:50 è di ieri.
        val notte = it.miotreno.core.tempo.OraRoma.aEpoch(2026, 12, 8, 0, 10)
        assertEquals(it.miotreno.core.tempo.OraRoma.aEpoch(2026, 12, 7, 23, 50), m.riga(a.copy(orario = "23:50"), notte).orarioMs)
        // La sera un orario del mattino è di domani.
        val tardi = it.miotreno.core.tempo.OraRoma.aEpoch(2026, 12, 7, 23, 50)
        assertEquals(it.miotreno.core.tempo.OraRoma.aEpoch(2026, 12, 8, 9, 33), m.riga(a, tardi).orarioMs)
        assertEquals(emptyList(), m.righe("<html>pagina cambiata</html>"))
    }
}
