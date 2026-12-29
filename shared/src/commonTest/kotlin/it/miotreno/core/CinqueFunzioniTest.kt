package it.miotreno.core

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.gita.Gite
import it.miotreno.core.gita.SceltaGita
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.orario.UnisciSoluzioni
import it.miotreno.core.puntualita.PuntualitaFermata
import it.miotreno.core.risultati.Coincidenza
import it.miotreno.core.risultati.SoluzioneViva
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.risultati.TrattoVivo
import it.miotreno.core.schermate.ArrivoEntro
import it.miotreno.core.schermate.Comodita
import it.miotreno.core.schermate.LeTuePartenze
import it.miotreno.core.schermate.LineaAdesso
import it.miotreno.core.schermate.LivelloLinea
import it.miotreno.core.schermate.RicercaSoluzioni
import it.miotreno.core.schermate.SchedaPianifica
import it.miotreno.core.schermate.chiaveSoluzione
import it.miotreno.core.schermate.rigaStazione
import it.miotreno.core.stima.Posizione
import it.miotreno.core.stima.Rilevamento
import it.miotreno.core.stima.SuCheTreno
import it.miotreno.core.stima.Tracciati
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Arrivo entro, Su che treno sono, Binario di solito, Com'è la linea adesso, A metà strada. */
class CinqueFunzioniTest {
    private val base = OraRoma.aEpoch(2026, 12, 30, 0, 0)
    private fun ms(h: Int, m: Int) = base + (h * 60 + m) * 60_000L

    private fun viaggio(parte: Long, minuti: Int, numero: Int, sigla: String = "REG", suLefrecce: Boolean = false): Soluzione {
        val arriva = parte + minuti * 60_000L
        val t = Tappa("Pavia", "Milano Centrale", parte, arriva, OraRoma.oraMinuti(parte), OraRoma.oraMinuti(arriva), sigla, "Regionale", numero, suLefrecce = suLefrecce)
        return Soluzione("Pavia", "Milano Centrale", parte, arriva, t.partenza, t.arrivo, "", listOf(t), null, "")
    }

    private fun viva(s: Soluzione, ritardo: Int? = null, solito: Double? = null, stato: StatoCoincidenza? = null): SoluzioneViva {
        val stat = solito?.let { PuntualitaFermata("S01700", 30, it, List(8) { 20 }, 0, null, 0) }
        val t = TrattoVivo(s.tratte.first(), ritardo, ritardo, false, null, null, false, null, null, null, null, stat)
        return SoluzioneViva(s, listOf(t), listOfNotNull(stato?.let { Coincidenza(it, "x", null, 0, 0, null, "") }))
    }

    @BeforeTest
    fun prima() {
        Testi.lingua = Lingua.IT
    }

    @AfterTest
    fun dopo() {
        ProssimiTreni.calcolo = null
    }

    // --- Arrivo entro

    /** Un treno ogni [ogni] minuti che ci mette [dura]; la fonte ne dà [pagina] per volta da quando si chiede. */
    private fun fonte(ogni: Int, dura: Int, pagina: Int, chieste: MutableList<Long>): suspend (Long) -> List<Soluzione> = { da ->
        chieste += da
        val primo = (da - base + ogni * 60_000L - 1) / (ogni * 60_000L)
        (primo until primo + pagina).map { i -> viaggio(base + i * ogni * 60_000L, dura, i.toInt()) }
    }

    @Test
    fun gliUltimiCheArrivanoInTempo() = runTest {
        val chieste = mutableListOf<Long>()
        val s = ArrivoEntro.ultime(ms(5, 0), ms(9, 30), 30 * 60_000L, 3, fonte(20, 30, 10, chieste))
        assertEquals(listOf("8:20", "8:40", "9:00"), s.takeLast(3).map { it.partenza })
        assertTrue(s.all { it.arrivoMs <= ms(9, 30) })
        assertEquals(1, chieste.size)
        // Una linea con un treno ogni tre ore: si torna indietro finché non bastano, mai prima di adesso.
        chieste.clear()
        val rada = ArrivoEntro.ultime(ms(5, 0), ms(12, 30), 30 * 60_000L, 3, fonte(180, 30, 3, chieste))
        assertEquals(listOf("6:00", "9:00", "12:00"), rada.map { it.partenza })
        assertTrue(chieste.all { it >= ms(5, 0) })
        // Chi è già in ritardo: niente, e nessuna richiesta a vuoto dopo l'ora.
        chieste.clear()
        assertEquals(emptyList(), ArrivoEntro.ultime(ms(9, 40), ms(9, 30), null, 3, fonte(20, 30, 10, chieste)))
        assertEquals(0, chieste.size)
    }

    @Test
    fun lUltimoComodoEQuelloPrima() {
        val tardi = viaggio(ms(8, 55), 30, 1) // 9:25, ma di solito arriva 8 minuti dopo
        val comodo = viaggio(ms(8, 40), 30, 2) // 9:10
        val rischio = viaggio(ms(8, 30), 30, 3)
        val prima = viaggio(ms(8, 10), 30, 4) // 8:40
        val altra = viaggio(ms(7, 40), 30, 5)
        val e = ArrivoEntro.etichette(
            listOf(viva(altra), viva(prima, solito = 2.0), viva(rischio, stato = StatoCoincidenza.RISCHIO), viva(comodo, solito = 3.0), viva(tardi, solito = 8.0)), ms(9, 30),
        )
        fun di(s: Soluzione): Pair<Comodita, String>? = e[chiaveSoluzione(s)]?.let { it.comodita to it.testo }
        assertEquals(Comodita.AL_LIMITE to "di solito arriva alle 9:33", di(tardi))
        assertEquals(Comodita.ULTIMO to "arrivi 20 min prima", di(comodo))
        assertNull(di(rischio))
        assertEquals(Comodita.PRIMA to "arrivi 50 min prima", di(prima))
        assertNull(di(altra))
        // Quattro minuti non sono comodi, e chi parte prima ma arriva dopo non dà nessuna sicurezza.
        val giusto = viaggio(ms(8, 56), 30, 6)
        val lento = viaggio(ms(8, 20), 60, 7)
        val g = ArrivoEntro.etichette(listOf(giusto, comodo, lento, prima).map { viva(it) }, ms(9, 30))
        assertEquals(listOf(Comodita.AL_LIMITE to "arrivi 4 min prima", Comodita.ULTIMO to "arrivi 20 min prima", null, Comodita.PRIMA to "arrivi 50 min prima"), listOf(giusto, comodo, lento, prima).map { s -> g[chiaveSoluzione(s)]?.let { it.comodita to it.testo } })
        // Con il ritardo di adesso conta quello.
        val adesso = ArrivoEntro.etichette(listOf(viva(comodo, ritardo = 25, solito = 0.0), viva(prima, ritardo = 5)), ms(9, 30))
        assertEquals("con il ritardo di adesso arriva alle 9:35", adesso[chiaveSoluzione(comodo)]?.testo)
        assertEquals(Comodita.ULTIMO to "arrivi 45 min prima", adesso[chiaveSoluzione(prima)]?.let { it.comodita to it.testo })
    }

    @Test
    fun iViaggiConCambiCheNonServonoSiTolgono() {
        val diretto = viaggio(ms(9, 0), 60, 1)
        val lento = viaggio(ms(8, 50), 120, 2) // regionale diretto, più lento: resta
        val conCambio = viaggio(ms(8, 40), 100, 3).let { it.copy(tratte = it.tratte + it.tratte) }
        val prima = viaggio(ms(8, 0), 90, 4).let { it.copy(tratte = it.tratte + it.tratte) } // arriva prima di tutti: serve
        assertEquals(listOf(diretto, lento, prima), ArrivoEntro.utili(listOf(diretto, lento, conCambio, prima)))
    }

    @Test
    fun unOraGiaPassataEDiDomani() {
        assertEquals(1, SchedaPianifica.giornoEntro(0, 9, 30, ms(22, 0)))
        assertEquals(0, SchedaPianifica.giornoEntro(0, 9, 30, ms(8, 0)))
        assertEquals(3, SchedaPianifica.giornoEntro(3, 9, 30, ms(22, 0)))
        assertEquals("Domani entro le 9:30 · Solo andata", SchedaPianifica.sottoRisultati(1, 9, 30, true, false, ms(22, 0)))
        assertEquals("Entro le 9:30", SchedaPianifica.campoOra(9, 30, true))
        assertEquals("Adesso", SchedaPianifica.campoOra(null, null, true))
    }

    /** Italo parte dopo l'ultimo treno di lefrecce.it che arriva in tempo: ci deve essere. I suoi treni li decide lefrecce. */
    @Test
    fun italoNonSparisceDopoLUltimoDiLefrecce() {
        val sito = listOf(viaggio(ms(7, 0), 60, 1, suLefrecce = true), viaggio(ms(7, 30), 60, 2, suLefrecce = true))
        val telefono = listOf(viaggio(ms(7, 30), 60, 2, suLefrecce = true), viaggio(ms(7, 45), 60, 3, suLefrecce = true), viaggio(ms(8, 0), 55, 9904, "ITA"))
        assertEquals(listOf(1, 2, 9904), UnisciSoluzioni.unisci(sito, telefono, Long.MAX_VALUE).map { it.tratte.first().numero })
        assertEquals(listOf(1, 2), UnisciSoluzioni.unisci(sito, telefono).map { it.tratte.first().numero })
    }

    @Test
    fun senzaReteBastaLOrarioSulTelefono() = runTest {
        withContext(Dispatchers.Default) {
            val giu = MockEngine { respondError(HttpStatusCode.InternalServerError) }
            val adesso = adessoMs() / 60_000L * 60_000L
            val entro = adesso + 4 * 3_600_000L
            ProssimiTreni.calcolo = object : CalcoloSulTelefono {
                override fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione> =
                    (0 until 40).map { i -> viaggio(adesso + i * 30 * 60_000L, 45, 100 + i) }.filter { it.partenzaMs >= partenzaMs }.take(8)
            }
            val r = RicercaSoluzioni(LeFrecce(HttpClient(giu)), ViaggiaTreno(HttpClient(giu)))
            val pavia = Stazione("S01860", "PAVIA")
            val milano = Stazione("S01700", "MILANO CENTRALE")
            assertTrue(r.cercaEntro(pavia, milano, entro, null))
            assertEquals(entro, r.entroMs)
            assertTrue(r.fine)
            // Il primo è l'ultimo che arriva in tempo: 3 ore e mezza dopo adesso arriverebbe un quarto d'ora tardi.
            assertEquals(listOf(180L, 150L, 120L), r.soluzioni.take(3).map { (it.soluzione.partenzaMs - adesso) / 60_000L })
            // Tornando a cercare per ora di partenza l'ora di arrivo non conta più.
            r.cerca(pavia, milano, adesso, listOf(viaggio(adesso, 45, 1)), null)
            assertNull(r.entroMs)
        }
    }

    // --- Binario di solito

    @Test
    fun ilBinarioDiSolitoSoloFinchéNonSiSaQuelloVero() {
        fun stat(binario: String?, volte: Int, su: Int) = PuntualitaFermata("S08409", su, 2.0, List(8) { su }, 0, binario, volte)
        assertEquals("di solito bin. 8" to "28 volte su 30", stat("8", 28, 30).diSolitoAlBinario?.let { it.breve to it.conteggio })
        // Tre volte su dieci non è «di solito»; e quattro giorni sono pochi.
        assertNull(stat("8", 9, 30).diSolitoAlBinario)
        assertNull(stat("8", 4, 4).diSolitoAlBinario)
        assertNull(stat(null, 0, 30).diSolitoAlBinario)

        val s = viaggio(ms(8, 0), 40, 3214)
        fun corsa(binario: String?, soppresso: Boolean = false) =
            LeTuePartenze.corsa(ProssimoTreno(s, null, soppresso, binario), null, mapOf(3214 to stat("8", 28, 30)), emptySet())
        assertEquals("8", corsa(null).binarioSolito?.binario)
        assertNull(corsa("5").binarioSolito)
        assertNull(corsa(null, soppresso = true).binarioSolito)
        assertEquals(2, corsa(null).ritardo)

        val r = RigaTabellone(3214, "REG", "REG 3214", "ORTE", ms(8, 0), "8:00", 0, null, null, false, false, "S08409", base)
        assertEquals("REG 3214 · di solito bin. 8", rigaStazione(r, stat("8", 28, 30)).treno)
        assertEquals("REG 3214", rigaStazione(r.copy(binarioProgrammato = "5"), stat("8", 28, 30)).treno)
        assertEquals("REG 3214", rigaStazione(r, null).treno)
    }

    // --- Com'è la linea adesso

    @Test
    fun comeVaLaLinea() {
        val adesso = ms(8, 0)
        val diretti = (1..7).map { viaggio(ms(6, 30) + it * 10 * 60_000L, 60, it) }
        fun riga(n: Int, ritardo: Int, soppresso: Boolean = false, nonPartito: Boolean = false) = RigaTabellone(
            n, "REG", "REG $n", "PAVIA", diretti[n - 1].arrivoMs, "", ritardo, null, null, soppresso, false, "S01860", base, nonPartito = nonPartito,
        )
        fun stato(vararg r: RigaTabellone) = LineaAdesso.conta(diretti, r.toList(), adesso)
        assertEquals(
            "Sulla linea 4 treni su 7 con oltre 10 minuti di ritardo" to LivelloLinea.IN_RITARDO,
            stato(riga(1, 12), riga(2, 25), riga(3, 11), riga(4, 40), riga(5, 10), riga(6, 0), riga(7, -1))?.let { it.testo to it.livello },
        )
        assertEquals(
            "Linea regolare: 3 treni, nessuno oltre 10 minuti di ritardo" to LivelloLinea.REGOLARE, stato(riga(1, 2), riga(2, 0), riga(3, 10))?.let { it.testo to it.livello },
        )
        assertEquals(
            "Sulla linea 1 treno su 4 con oltre 10 minuti di ritardo · 1 soppresso",
            stato(riga(1, 15), riga(2, 0), riga(3, 0), riga(4, 0), riga(5, 0, soppresso = true))?.testo,
        )
        // Doveva partire un'ora e venti fa e nessuno l'ha visto: è in ritardo anche se ViaggiaTreno scrive zero.
        assertEquals("Sulla linea 1 treno su 2 con oltre 10 minuti di ritardo", stato(riga(1, 0, nonPartito = true), riga(2, 0))?.testo)
        // Quello che doveva partire da poco non si sa: non conta.
        assertEquals("Linea regolare: 2 treni, nessuno oltre 10 minuti di ritardo", LineaAdesso.conta(diretti, listOf(riga(1, 0), riga(2, 0), riga(7, 0, nonPartito = true)), ms(7, 45))?.testo)
        // Un treno solo non dice com'è la linea, e un altro treno con lo stesso numero a un'altra ora non è lui.
        assertNull(stato(riga(1, 20)))
        assertNull(stato(riga(1, 20), riga(2, 20).copy(orarioMs = ms(12, 0))))
    }

    // --- Su che treno sono?

    /** Termini 8:00 – Orte 8:40 – Orvieto 9:10, e il contrario alla stessa ora; un Frecciarossa Termini–Firenze passa dritto. */
    private val giorno = OraRoma.giorniDaData(2026, 12, 30).toInt()
    private fun linea(): Orario = treniDiProva(
        giorno, listOf(StazioneDiProva("S08300", "Orte", 42.4440, 12.4050, 5), StazioneDiProva("S06900", "Orvieto", 42.7245, 12.1270, 5), StazioneDiProva("S06421", "Firenze S. M. Novella", 43.7764, 11.2480, 10)),
        listOf(
            CorsaDiProva("REG", 2310, listOf(0 to 480, 5 to 520, 6 to 550)), CorsaDiProva("REG", 2311, listOf(6 to 490, 5 to 520, 0 to 560)),
            CorsaDiProva("REG", 2312, listOf(0 to 540, 5 to 580, 6 to 610)), CorsaDiProva("FR", 9510, listOf(0 to 495, 7 to 590)),
        ),
    )

    @Test
    fun iTreniCheAdessoPassanoDaQui() {
        val o = linea()
        // A metà fra Orte e Orvieto alle 8:55: è il 2310. Quello dopo non è ancora arrivato fin qui.
        val meta = Posizione((42.4440 + 42.7245) / 2, (12.4050 + 12.1270) / 2)
        fun numeri(r: Rilevamento, ora: Long) = SuCheTreno.candidati(o, r.copy(quandoMs = ora)).map { o.numero(it.corsa) }
        assertEquals(2310, numeri(Rilevamento(meta, 0L, 50.0, null, null), ms(8, 55)).first())
        assertTrue(2312 !in numeri(Rilevamento(meta, 0L, 50.0, null, null), ms(8, 55)))
        // Verso sud il 2310 non può essere: con la direzione resta il 2311, in ritardo di venti minuti.
        assertEquals(2311, numeri(Rilevamento(meta, 0L, 50.0, 160.0, 30.0), ms(8, 55)).first())
        // A 240 all'ora un regionale non ci va.
        assertEquals(listOf<Int?>(9510), numeri(Rilevamento(meta, 0L, 50.0, null, 66.0), ms(8, 55)))
        // Lontano dai binari, o di notte, niente.
        assertEquals(emptyList(), numeri(Rilevamento(Posizione(42.0, 14.0), 0L, 50.0, null, null), ms(8, 55)))
        assertEquals(emptyList(), numeri(Rilevamento(meta, 0L, 50.0, null, null), ms(3, 0)))
    }

    /** Un Frecciarossa Termini–Napoli non ferma mai: si riconosce lungo la linea vera, che passa da Cassino a trenta chilometri dalla retta. */
    @Test
    fun laLineaVeraFraDueFermateLontane() {
        val o = treniDiProva(
            giorno, listOf(
                StazioneDiProva("S09218", "Napoli Centrale", 40.8530, 14.2724, 10), StazioneDiProva("S08810", "Valmontone", 41.7770, 12.9180, 5), StazioneDiProva("S08816", "Frosinone", 41.6290, 13.3300, 5),
                StazioneDiProva("S08822", "Ceprano", 41.5400, 13.5400, 5), StazioneDiProva("S08828", "Cassino", 41.4840, 13.8330, 5), StazioneDiProva("S08834", "Vairano", 41.3300, 14.1300, 5), StazioneDiProva("S09100", "Caserta", 41.0690, 14.3270, 5),
            ),
            listOf(CorsaDiProva("FR", 9405, listOf(0 to 480, 5 to 550)), CorsaDiProva("REG", 12, listOf(0 to 900, 6 to 940, 7 to 960, 8 to 975, 9 to 995, 10 to 1015, 11 to 1040, 5 to 1070))),
        )
        fun numeri(lat: Double, lon: Double, h: Int, m: Int) = SuCheTreno.candidati(o, Rilevamento(Posizione(lat, lon), ms(h, m), 50.0, null, null)).map { o.numero(it.corsa) }
        assertEquals(listOf<Int?>(9405), numeri(41.4840, 13.8330, 8, 43))
        // A Ostiense, tre chilometri e mezzo da Termini, non si è sul treno che parte da Termini.
        assertEquals(emptyList(), numeri(41.8722, 12.4840, 8, 1))
        assertEquals(listOf<Int?>(9405), numeri(41.9010, 12.5018, 8, 1))
        // La linea, stazione per stazione.
        val linea = Tracciati(o).percorsi(o.nodo("S08409")!!, o.nodo("S09218")!!).single().map { o.nodi[it].nome }
        assertEquals(listOf("Roma Termini", "Valmontone", "Frosinone", "Ceprano", "Cassino", "Vairano", "Caserta", "Napoli Centrale"), linea)
    }

    @Test
    fun senzaReteDiceQualiPossonoEssere() = runTest {
        withContext(Dispatchers.Default) {
            val o = linea()
            val p = Pianificatore(o)
            ProssimiTreni.calcolo = object : CalcoloSulTelefono {
                override val orario: Orario get() = o
                override fun soluzioni(da: String, a: String, partenzaMs: Long) = p.soluzioni(da, a, partenzaMs)
            }
            val giu = ViaggiaTreno(HttpClient(MockEngine { respondError(HttpStatusCode.InternalServerError) }))
            val e = SuCheTreno.riconosci(giu, Rilevamento(Posizione((42.4440 + 42.7245) / 2, (12.4050 + 12.1270) / 2), ms(8, 55), 50.0, 330.0, 30.0))
            assertEquals("Regionale 2310", e.treni.first().nome)
            assertEquals("per Orvieto", e.treni.first().verso)
            assertEquals("fra Orte e Orvieto · prossima fermata 9:10", e.treni.first().dove)
            assertNull(e.treni.first().ritardo)
            val mare = SuCheTreno.riconosci(giu, Rilevamento(Posizione(42.0, 14.0), ms(8, 55), 50.0, null, null))
            assertEquals(0, mare.treni.size)
            assertNotNull(mare.messaggio)
            // L'orario non è ancora aperto.
            ProssimiTreni.calcolo = null
            assertEquals("L'orario sul telefono non è ancora pronto.", SuCheTreno.riconosci(giu, Rilevamento(Posizione(42.0, 14.0), ms(8, 55), 50.0, null, null)).messaggio)
        }
    }

    // --- A metà strada

    @Test
    fun unPostoAMetaStrada() {
        // Termini–Firenze 1h30, Milano–Firenze 1h50 e Milano–Bologna 1h05, Termini–Bologna 2h05; Civitavecchia è comoda solo per uno.
        val o = treniDiProva(
            giorno, listOf(
                StazioneDiProva("S06421", "Firenze S. M. Novella", 43.7764, 11.2480, 10), StazioneDiProva("S05043", "Bologna Centrale", 44.5058, 11.3430, 10),
                StazioneDiProva("S06900", "Firenze Rifredi", 43.7990, 11.2360, 5),
            ),
            listOf(
                CorsaDiProva("FR", 1, listOf(0 to 420, 5 to 510, 6 to 545)), CorsaDiProva("FR", 3, listOf(0 to 480, 5 to 570, 6 to 605)),
                CorsaDiProva("FR", 2, listOf(3 to 480, 6 to 545, 5 to 590)), CorsaDiProva("FR", 4, listOf(6 to 1080, 5 to 1115, 0 to 1205)),
                CorsaDiProva("FR", 5, listOf(5 to 1110, 6 to 1145, 3 to 1210)),
                CorsaDiProva("REG", 7, listOf(0 to 425, 7 to 525)), CorsaDiProva("REG", 8, listOf(3 to 470, 7 to 585)), CorsaDiProva("REG", 9, listOf(7 to 1100, 0 to 1200)), CorsaDiProva("REG", 10, listOf(7 to 1100, 3 to 1210)),
            ),
        )
        val scelta = SceltaGita(Stazione("S08409", "ROMA TERMINI"), giorno, 7 * 60, 22 * 60, 180)
        val i = Gite.aMetaStrada(o, scelta, Stazione("S01700", "MILANO CENTRALE"))
        // Una stazione sola per Firenze, e prima dove il più lontano ci mette meno.
        assertEquals(listOf("Firenze S. M. Novella", "Bologna Centrale"), i.map { it.mia.stazione.nomeBello })
        val firenze = i.first()
        assertEquals(90 to 110, firenze.mia.minuti to firenze.altra.minuti)
        // Chi parte da Roma non arriva alle 8:30 ad aspettare: prende il treno che arriva alle 9:30.
        assertEquals(listOf("8:00", "9:30", "8:00", "9:50"), listOf(firenze.mia.andata.parteMs, firenze.mia.andata.arrivaMs, firenze.altra.andata.parteMs, firenze.altra.andata.arrivaMs).map(OraRoma::oraMinuti))
        assertEquals(18 * 60 + 30 - (9 * 60 + 50), firenze.insieme)
        // Con un'ora e mezza di treno al massimo non c'è un posto per tutti e due.
        assertTrue(Gite.aMetaStrada(o, scelta.copy(massimoMinuti = 90), Stazione("S01700", "MILANO CENTRALE")).isEmpty())
    }
}
