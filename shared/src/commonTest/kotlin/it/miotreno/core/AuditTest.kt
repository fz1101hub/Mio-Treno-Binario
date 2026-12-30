package it.miotreno.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.citta.TrattoUrbano
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.gita.Gite
import it.miotreno.core.gita.Insieme
import it.miotreno.core.gita.SceltaGita
import it.miotreno.core.linee.FermataLinea
import it.miotreno.core.linee.Finestrino
import it.miotreno.core.linee.GenereLuogo
import it.miotreno.core.linee.Linee
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orari.OrariSalvati
import it.miotreno.core.schermate.SchedaFinestrino
import it.miotreno.core.schermate.SchedaItalia
import it.miotreno.core.schermate.SchedaPianoB
import it.miotreno.core.schermate.ViaggioConCambio
import it.miotreno.core.schermate.datiDettaglio
import it.miotreno.core.seguito.ControlloAvvisi
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.SeguitoScaduto
import it.miotreno.core.seguito.TipoAvvisoSeguito
import it.miotreno.core.seguito.TrattoSeguente
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Biglietto
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.viaggi.DiarioViaggi
import it.miotreno.core.viaggi.Viaggio
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** I casi trovati dall'audit indipendente del 29 dicembre 2026. */
class AuditTest {
    @BeforeTest
    fun italiano() { Testi.lingua = Lingua.IT }

    private fun ms(ora: Int, minuto: Int = 0, giorno: Int = 29) = OraRoma.aEpoch(2026, 12, giorno, ora, minuto)

    // --- Un treno che non ferma dove sali o dove scendi ---------------------------------------------------------

    private fun fermata(nome: String, ora: Long, ritardo: Int? = null, soppressa: Boolean = false, binario: String? = null, vero: String? = null) =
        Fermata("S-$nome", nome, "F", ora, ora, ritardo?.let { ora + it * 60_000L }, ritardo?.let { ora + it * 60_000L }, ritardo ?: 0, binario, vero, soppressa)

    private fun treno(ritardo: Int, vararg f: Fermata, soppresso: Boolean = false) = Andamento(
        3214, "REG", f.first().nome, f.last().nome, ritardo, soppresso, variato = f.any { it.soppressa }, arrivato = f.last().passata, nonPartito = f.none { it.passata },
        ultimoRilevamentoLuogo = null, ultimoRilevamentoMs = null, fermate = f.toList(), codiceOrigine = "S-X", dataPartenzaMs = ms(0),
    )

    private fun tappa(da: String, a: String, parte: Long, arriva: Long, numero: Int = 3214, sigla: String = "REG") =
        Tappa(da, a, parte, arriva, OraRoma.oraMinuti(parte), OraRoma.oraMinuti(arriva), sigla, "Regionale", numero)

    @Test
    fun ilTrenoLimitatoPrimaDellArrivoNonServe() {
        val a = treno(0, fermata("ROMA TERMINI", ms(8)), fermata("LATINA", ms(8, 40)), fermata("FORMIA", ms(9, 10), soppressa = true))
        assertTrue(ViaggiaTreno.salta(a, tappa("Roma Termini", "Formia", ms(8), ms(9, 10))))
        assertFalse(ViaggiaTreno.salta(a, tappa("Roma Termini", "Latina", ms(8), ms(8, 40))))
        fun dettaglio(t: Tappa) = datiDettaglio(t, a, ms(7, 50), null, null, false, null)
        assertTrue(dettaglio(tappa("Roma Termini", "Formia", ms(8), ms(9, 10))).soppresso)
        // Quello di oggi non dice niente del viaggio di domani.
        assertFalse(dettaglio(tappa("Roma Termini", "Formia", ms(8, giorno = 30), ms(9, 10, 30))).soppresso)
    }

    @Test
    fun loStessoBinarioScrittoInDueModiNonEUnCambio() {
        fun con(previsto: String?, vero: String?) = treno(0, fermata("ROMA TERMINI", ms(8), binario = previsto, vero = vero), fermata("LATINA", ms(8, 40)))
        val t = Seguito.daAndamento(con("IV", null)).copy(sali = "S-ROMA TERMINI", scendi = "S-LATINA")
        val c = ControlloAvvisi(t)
        fun binario(a: Andamento, quando: Long) = c.controlla(a, t, quando).filter { it.tipo == TipoAvvisoSeguito.BINARIO }.size
        binario(con("IV", null), ms(7, 40))
        assertEquals(0, binario(con("IV", "4"), ms(7, 42)))
        assertEquals(0, binario(con("X", "X"), ms(7, 44)))
        assertEquals(1, binario(con("IV", "7"), ms(7, 46)))
    }

    @Test
    fun ilPianoBDaDoveIlTrenoSiFerma() {
        val partito = treno(75, fermata("ROMA TERMINI", ms(8), 75), fermata("LATINA", ms(8, 40)), fermata("FORMIA", ms(9, 10)))
        val t = Seguito.daAndamento(partito).copy(sali = "S-ROMA TERMINI", scendi = "S-FORMIA")
        // A bordo di un treno in ritardo ma che arriva: non c'è niente da cambiare.
        assertNull(SchedaPianoB.indirizzo(t, partito))
        // Il treno si ferma a Latina: si riparte da lì, e il viaggio è cominciato.
        val monco = treno(5, fermata("ROMA TERMINI", ms(8), 5), fermata("LATINA", ms(8, 40)), fermata("FORMIA", ms(9, 10), soppressa = true))
        val dove = assertNotNull(SchedaPianoB.indirizzo(t, monco))
        assertEquals("S-LATINA|LATINA|S-FORMIA|FORMIA|3214|b", dove)
        assertEquals("S-LATINA", SchedaPianoB.daIndirizzo(dove)?.tratta?.da?.codice)
        assertEquals("S-ROMA TERMINI", SchedaPianoB.daIndirizzo("S-ROMA TERMINI|ROMA TERMINI|S-FORMIA|FORMIA|3214")?.tratta?.da?.codice)
        assertNull(SchedaPianoB.daIndirizzo("S-A|A|S-B"))
        val fr = listOf(tappa("Roma Termini", "Formia", ms(8), ms(9), 9500, "FR"))
        assertEquals(Testi.t(Chiave.DIRITTO_PROSEGUIRE), Biglietto.diritti(fr, true, 0, inViaggio = true).first())
        assertTrue(Biglietto.diritti(fr, true, 0, inViaggio = false).none { it == Testi.t(Chiave.DIRITTO_PROSEGUIRE) })
    }

    @Test
    fun ilViaggioFinitoRestaUnOraESoloQui() {
        val registro = Registro(ArchivioInMemoria(), "a")
        val dati = DatiUtente(registro)
        val a = treno(0, fermata("ROMA TERMINI", ms(8), 0), fermata("LATINA", ms(8, 40), 0))
        dati.viaggioFinito(Seguito.daAndamento(a), ms(8, 40))
        dati.dimenticaFinito(ms(9, 30))
        assertEquals(3214, dati.appenaFinito(ms(9, 30))?.numero)
        assertFalse("3214" in registro.esporta())
        dati.dimenticaFinito(ms(9, 41))
        assertNull(registro.valore(DatiUtente.FINITO))
    }

    // --- Con le fonti ---------------------------------------------------------------------------------------------

    private fun json(numero: Int, origine: String, giorno: Long, ritardo: Int, vararg f: Triple<String, Long, Boolean?>) =
        """{"numeroTreno":$numero,"categoria":"REG","ritardo":$ritardo,"arrivato":${f.last().third == true},"nonPartito":${f.none { it.third == true }},"idOrigine":"$origine","dataPartenzaTreno":$giorno,"tipoTreno":"PG","fermate":[${
            f.joinToString(",") { (id, ora, vero) ->
                val reale = if (vero == true) ora + ritardo * 60_000L else null
                """{"id":"$id","stazione":"STAZIONE $id","arrivo_teorico":$ora,"partenza_teorica":$ora,"arrivoReale":$reale,"partenzaReale":$reale,"actualFermataType":${if (vero == null) 3 else if (vero) 1 else 0}}"""
            }
        }]}"""

    /** Un viaggio con cambio di ieri sera, mai chiuso. [durante] succede mentre si aspetta il secondo treno. */
    private suspend fun riapro(giu: Boolean = false, durante: (DatiUtente) -> Unit = {}): Triple<Boolean, List<String>, DatiUtente> {
        val adesso = adessoMs()
        val d = OraRoma.daEpoch(adesso - 86_400_000L)
        fun ieri(h: Int, m: Int = 0) = OraRoma.aEpoch(d.anno, d.mese, d.giorno, h, m)
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        val diario = DiarioViaggi(ArchivioInMemoria())
        val vt = ViaggiaTreno(HttpClient(MockEngine { r ->
            val u = r.url.toString()
            when {
                "Autocomplete/200" in u -> { durante(dati); if (giu) respondError(HttpStatusCode.InternalServerError) else respond("200 - X|200-SB-${ieri(0)}\n") }
                "andamentoTreno/SA/100/" in u -> respond(json(100, "SA", ieri(0), 0, Triple("SA", ieri(10), true), Triple("SB", ieri(11), true)))
                "andamentoTreno/SB/200/" in u -> respond(json(200, "SB", ieri(0), 0, Triple("SB", ieri(11, 30), true), Triple("SC", ieri(12, 30), true)))
                else -> respondError(HttpStatusCode.NotFound)
            }
        }))
        dati.segui(
            TrenoSeguito("SA", 100, ieri(0), "REG 100", "B", ieri(12), "SA", "SB", partenzaMs = ieri(10), seguenti = listOf(TrattoSeguente(200, "REG 200", ieri(11, 30), "SB", "SC"))),
        )
        return Triple(SeguitoScaduto.registra(vt, dati, diario, adesso), diario.tutti().map { it.sigla }.sorted(), dati)
    }

    @Test
    fun ilSecondoTrenoDiIeriVaNelDiario() = runTest {
        riapro().let { (fatto, diario, dati) ->
            assertTrue(fatto)
            assertEquals(listOf("REG 100", "REG 200"), diario)
            assertNull(dati.registro.valore(DatiUtente.SEGUITO))
        }
        // Caduta la rete fra il primo e il secondo si riprova: il viaggio non si butta.
        riapro(giu = true).let { (fatto, diario, dati) ->
            assertFalse(fatto)
            assertEquals(listOf("REG 100"), diario)
            assertNotNull(dati.registro.valore(DatiUtente.SEGUITO))
        }
        // Intanto se ne segue un altro: resta quello.
        val altro = TrenoSeguito("SZ", 999, adessoMs(), "FR 999", "Z", adessoMs() + 3_600_000L)
        riapro(durante = { it.segui(altro) }).let { (_, _, dati) -> assertEquals(999, dati.trenoSeguito(adessoMs())?.numero) }
    }

    @Test
    fun ilTrenoDopoIlCambioSaQuandoParte() {
        val a = treno(0, fermata("LATINA", ms(12)), fermata("FORMIA", ms(12, 30)))
        val primo = TrenoSeguito("S-X", 1, ms(0), "REG 1", "LATINA", ms(9), seguenti = listOf(TrattoSeguente(3214, "REG 3214", ms(12), "S-LATINA", "S-FORMIA")))
        assertEquals(ms(12), Seguito.seguente(primo, primo.seguenti.single(), a).partenzaMs)
    }

    @Test
    fun aBordoSiPropongonoSoloITreniCheSiPrendono() = runTest {
        // Partito venti minuti fa con venti minuti di ritardo, si ferma a Latina: ci si arriva fra venti minuti.
        val ora = adessoMs() / 60_000L * 60_000L
        fun fra(minuti: Int) = ora + minuti * 60_000L
        val giorno = OraRoma.daEpoch(ora).let { OraRoma.aEpoch(it.anno, it.mese, it.giorno, 0, 0) }
        val testo = json(3214, "SR", giorno, 20, Triple("SR", fra(-40), true), Triple("SL", fra(0), false), Triple("SF", fra(30), null))
        val vt = ViaggiaTreno(HttpClient(MockEngine { r ->
            val u = r.url.toString()
            if ("Autocomplete/3214" in u) respond("3214 - X|3214-SR-$giorno\n") else if ("andamentoTreno/SR/3214" in u) respond(testo) else respondError(HttpStatusCode.NotFound)
        }))
        fun alle(numero: Int, minuti: Int) = tappa("STAZIONE SL", "STAZIONE SF", fra(minuti), fra(minuti + 28), numero).let { Soluzione(it.origine, it.destinazione, it.partenzaMs, it.arrivoMs, it.partenza, it.arrivo, "", listOf(it), null, "") }
        val chieste = ArrayList<Long>()
        ProssimiTreni.calcolo = object : CalcoloSulTelefono {
            override fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione> { chieste += partenzaMs; return listOf(alle(2401, 5), alle(2403, 22), alle(2405, 50)) }
        }
        try {
            val dove = assertNotNull(SchedaPianoB.daIndirizzo("SL|LATINA|SF|FORMIA|3214|b"))
            val treni = SchedaPianoB.carica(LeFrecce(HttpClient(MockEngine { respondError(HttpStatusCode.InternalServerError) })), vt, dove.tratta, dove.numero)
            // Con due minuti non si cambia: si comincia da quello fra cinquanta minuti.
            assertEquals(listOf(3214, 2405), treni.map { it.soluzione.tratte.single().numero })
            assertEquals(listOf(fra(25)), chieste)
        } finally {
            ProssimiTreni.calcolo = null
        }
    }

    @Test
    fun lIndirizzoSiSalvaComEScritto() {
        val t = tappa("Milano Centrale", "Roma Termini", ms(9), ms(12), 9500, "FR")
        val piedi = TrattoUrbano(TipoTratto.PIEDI, da = "Piazza XX Settembre 5", a = "Milano Centrale", partenzaMs = ms(8, 40), arrivoMs = ms(8, 55), latitudineDa = 45.48, longitudineDa = 9.2)
        val s = Soluzione("Piazza XX Settembre 5", "Roma Termini", ms(8, 40), ms(12), "8:40", "12:00", "", listOf(t), null, "", prima = listOf(piedi))
        val salvato = OrariSalvati(ArchivioInMemoria()).salvaViaggio(ViaggioConCambio.soloOrario(s), ms(8))
        assertTrue("Piazza XX Settembre 5" in salvato.cosa, salvato.cosa)
    }

    // --- Dal finestrino -----------------------------------------------------------------------------------------

    private fun linea(vararg t: ScriviLinee.Tratto, stazioni: Map<String, List<Int>>): Linee =
        assertNotNull(Linee.leggi(ScriviLinee().file(listOf(Triple(GenereLuogo.MARE, 200, "")), stazioni, t.toList())))

    private fun f(c: String, arriva: Long, sosta: Int = 0) = FermataLinea(c, c.lowercase().replaceFirstChar { it.uppercase() }, arriva, arriva + sosta * 60_000L)

    @Test
    fun aPisaSiPassaDalRaccordo() {
        val nord = 43.0 to 11.2
        val pisa = 43.0 to 11.49
        val sud = 42.9 to 11.3
        // Da nord si arriva verso est; per il sud la strada corta torna a ovest, quella del raccordo esce a est e fa il giro.
        val l = linea(
            ScriviLinee.Tratto(0, 1, listOf(nord, pisa), 0, viste = listOf(listOf(20, 100, 0, 1))),
            ScriviLinee.Tratto(1, 2, listOf(pisa, sud), 145),
            ScriviLinee.Tratto(1, 2, listOf(pisa, 42.97 to 11.53, sud), 0, direzioneArrivo = 150, viste = listOf(listOf(60, 80, 0, 1))),
            stazioni = mapOf("NORD" to listOf(0), "PISA" to listOf(1), "SUD" to listOf(2)),
        )
        val breve = assertNotNull(Finestrino.calcola(l, "IC", listOf(f("NORD", ms(11)), f("PISA", ms(11, 25), 3), f("SUD", ms(11, 50)))))
        assertTrue(breve.inversioni.isEmpty() && breve.girato == false)
        assertEquals(listOf(0, 2), breve.passi.map { it.tratto })
        assertEquals(true, breve.latoVista)
        val ritorno = assertNotNull(Finestrino.calcola(l, "IC", listOf(f("SUD", ms(11)), f("PISA", ms(11, 25), 3), f("NORD", ms(11, 50)))))
        assertTrue(ritorno.inversioni.isEmpty())
        assertEquals(listOf(2 to true, 0 to true), ritorno.passi.map { it.tratto to it.alContrario })
        // Fermo venti minuti può invertire: vale la strada corta.
        val lunga = assertNotNull(Finestrino.calcola(l, "IC", listOf(f("NORD", ms(11)), f("PISA", ms(11, 25), 20), f("SUD", ms(12, 10)))))
        assertEquals(listOf("Pisa"), lunga.inversioni.map { it.stazione })
        // Italo che scrive la stessa ora all'arrivo e alla partenza non dice quanto sta fermo.
        assertEquals(1, assertNotNull(Finestrino.calcola(l, "ITA", listOf(f("NORD", ms(11)), f("PISA", ms(11, 25)), f("SUD", ms(11, 50))))).inversioni.size)
    }

    @Test
    fun dueStazioniScambiateNonFannoInvertireIlTreno() {
        val p = listOf(43.0 to 11.0, 43.0 to 11.1, 43.0 to 11.12, 43.0 to 11.3)
        val l = linea(
            ScriviLinee.Tratto(0, 1, listOf(p[0], p[1]), 0), ScriviLinee.Tratto(1, 2, listOf(p[1], p[2]), 0), ScriviLinee.Tratto(2, 3, listOf(p[2], p[3]), 0),
            stazioni = mapOf("ALFA" to listOf(0), "BETA" to listOf(1), "GAMMA" to listOf(2), "DELTA" to listOf(3)),
        )
        val v = assertNotNull(Finestrino.calcola(l, "REG", listOf(f("ALFA", ms(11)), f("GAMMA", ms(11, 8), 1), f("BETA", ms(11, 10), 1), f("DELTA", ms(11, 25)))))
        assertTrue(v.inversioni.isEmpty() && v.girato == false && v.completo)
        assertEquals(listOf(0, 1, 2), v.passi.map { it.tratto })
    }

    @Test
    fun dopoUnPezzoSconosciutoNonSiConsiglia() {
        val l = linea(
            ScriviLinee.Tratto(0, 1, listOf(43.0 to 11.0, 43.0 to 11.3), 0, viste = listOf(listOf(20, 100, 0, 1))),
            ScriviLinee.Tratto(2, 3, listOf(42.0 to 11.0, 42.0 to 11.6), 0, viste = listOf(listOf(20, 400, 0, 0))),
            stazioni = mapOf("ALFA" to listOf(0), "VILLA" to listOf(1), "MESSINA" to listOf(2), "FINE" to listOf(3)),
        )
        val fermate = listOf(f("ALFA", ms(11)), f("VILLA", ms(11, 20), 20), f("MESSINA", ms(13), 30), f("FINE", ms(14, 10)))
        val v = assertNotNull(Finestrino.calcola(l, "ICN", fermate))
        // Di là dello Stretto il mare è a sinistra per molto di più, ma non si sa com'è girato il treno.
        assertEquals(true, v.latoVista)
        assertEquals("Villa", v.finoA)
        assertNull(v.girato)
        assertEquals(2, v.cose.size)
        assertNull(assertNotNull(Finestrino.calcola(l, "ICN", fermate.take(3))).rottaArrivo)
    }

    @Test
    fun unaFermataNonRilevataNonFaTornareIndietroIlTempo() {
        val a = treno(25, fermata("A", ms(8), 2), fermata("B", ms(8, 10)), fermata("C", ms(8, 20), 20), fermata("D", ms(8, 50)))
        val s = SchedaFinestrino.fermate(a, "S-A", "S-D")
        assertEquals(listOf("8:02", "8:12", "8:40", "9:15"), s.map { OraRoma.oraMinuti(it.arrivoMs) })
        assertTrue(s.zipWithNext().all { (x, y) -> y.arrivoMs > x.partenzaMs })
    }

    private val giorno = OraRoma.giorniDaData(2026, 12, 29).toInt()
    private val altri = listOf(StazioneDiProva("S09218", "Napoli Centrale", 40.853, 14.272, 8), StazioneDiProva("S09100", "Formia", 41.258, 13.607, 5), StazioneDiProva("S08500", "Latina", 41.534, 12.947, 5), StazioneDiProva("S00097", "Corso Grosseto", 0.0, 0.0, 5))

    @Test
    fun loStessoNumeroDiDueImprese() {
        // Alle 9:00 parte anche il 2100 per Milano, che nell'orario viene prima.
        val o = treniDiProva(giorno, altri, listOf(CorsaDiProva("EAV", 2100, listOf(5 to 540, 6 to 600, 7 to 640))))
        assertEquals(listOf("S09218", "S09100", "S08500"), SchedaFinestrino.fermate(o, tappa("Napoli Centrale", "Latina", ms(9), ms(10, 40), 2100)).map { it.codice })
        assertEquals(listOf("S02000", "S01700"), SchedaFinestrino.fermate(o, tappa("Cuneo", "Milano Centrale", ms(9), ms(12, 30), 2100)).map { it.codice })
        assertTrue(SchedaFinestrino.fermate(o, tappa("Napoli Centrale", "Latina", ms(9), ms(11, 40), 2100)).isEmpty())
    }

    @Test
    fun perViaggiareInsiemeNonSiPassaOltre() {
        // Il regionale da Roma passa da Latina prima di raggiungere, a Formia, l'Intercity che da Napoli torna a Latina.
        val o = treniDiProva(giorno, altri, listOf(CorsaDiProva("REG", 1, listOf(0 to 636, 7 to 680, 6 to 720)), CorsaDiProva("IC", 2, listOf(5 to 700, 6 to 742, 7 to 778))))
        assertTrue(Insieme.cerca(o, giorno, 0, Stazione("S08409", "ROMA TERMINI"), Stazione("S09218", "NAPOLI CENTRALE"), Stazione("S08500", "LATINA")).isEmpty())
    }

    @Test
    fun unaStazioneSenzaPostoNonELontana() {
        val o = treniDiProva(giorno, altri, listOf(CorsaDiProva("REG", 1, listOf(0 to 480, 8 to 500, 7 to 520)), CorsaDiProva("REG", 2, listOf(7 to 1080, 8 to 1100, 0 to 1120))))
        assertEquals(listOf("S08500"), Gite.cerca(o, SceltaGita(Stazione("S08409", "ROMA TERMINI"), giorno, 420, 1320, 120)).map { it.stazione.codice })
    }

    @Test
    fun lItaliaInTrenoDivideIlTempoComeLeStrade() {
        // Alfa–Beta è più lunga di Beta–Gamma: con metà del tempo a testa sembrava fatta sull'alta velocità.
        val v = Viaggio("1", "REG 1", "REG", "Alfa", "Gamma", ms(8), 0, false, arrivoMs = ms(8, 40), fermate = listOf("ALFA", "BETA", "GAMMA"))
        assertEquals(listOf(0, 1), SchedaItalia.strada(lineeDiProva(), emptyMap(), v)?.map { it.tratto })
    }
}
