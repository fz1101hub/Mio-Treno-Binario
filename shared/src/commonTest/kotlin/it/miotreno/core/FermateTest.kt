package it.miotreno.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import it.miotreno.core.citta.ArchivioCitta
import it.miotreno.core.citta.FlussoVivo
import it.miotreno.core.citta.CercaUrbana
import it.miotreno.core.citta.Diretta
import it.miotreno.core.citta.FermataSalvata
import it.miotreno.core.citta.Fermate
import it.miotreno.core.citta.FonteDiretta
import it.miotreno.core.citta.Luogo
import it.miotreno.core.citta.ModoUrbano
import it.miotreno.core.citta.NomiVivi
import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.citta.Punto
import it.miotreno.core.citta.ReteUrbana
import it.miotreno.core.citta.RetiUrbane
import it.miotreno.core.citta.TrattoUrbano
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.AccessoStazione
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.orario.Sha256
import it.miotreno.core.schermate.SchedaFermate
import it.miotreno.core.schermate.SchedaUrbana
import it.miotreno.core.schermate.TonoPassaggio
import it.miotreno.core.schermate.ViaggioConCambio
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Le fermate e i ritardi veri su una città inventata, fatta da tools/citta/costruisci_citta.py: il bus 23 ogni 12 minuti fra le 8 e le
 * 10 (Pincherle, Ostiense-Piramide dopo 10, Marmorata dopo 12, Clodio dopo 27; il ritorno tre minuti dopo), un 715 da Marmorata alle 8:14
 * e la metro B da Piramide ogni 10 minuti dalle 8:05 all'una di notte.
 */
@OptIn(ExperimentalEncodingApi::class)
class FermateTest {
    private val pacco = Base64.decode(
        "TVRVMokBAAA7u4hRi5+BxTHE0ZnXJbEkUyElU6GgKL8skcnImNGJ2dzQlDMgMy85I7UoJ5XTN7EoN78osSRR0L+4JDM1rzhVNyCzKDE3MyVVFENEQcNDkwPGYQ9JLcrNzMtkc87JT8nM5whKTcpMSspMFArJTEotysxX8MwtSAWanF+UyvgfBJgZGZmYmZgZGBg0GVkYGLY9FNVkYgXx2NkW/PvHvGHODEb2G7I/uDh2s55g47zDqME1nSmAe4VGgxzPDdnr/iwMPCwMLIxcjFxM/IwMXA+YeWCAgY2Fh5OFlZGfiQso8RghwcjLxMHEyMnIkPaUmYsegImPmYmJmZEJaCXjO2YA",
    )
    private val vivo = Base64.decode("TVRWMWMAAABjVMgoKSkottLXTy1OzS3IzNfLzCtLzMlM0U/OLypO1StIYuALys9NVPDNT8rMySw5vICZOcjImIElyNzQlIkpyImRg8nMiIHJ3JCRyRxIWwBpCyNGJksgbQmkzQwZAQ==")
    private val rete = ReteUrbana.leggi(pacco)!!
    private val fermate = Fermate(rete)
    private val piramide = Punto(41.8755, 12.4815)

    /** Lunedì 28 dicembre 2026. */
    private fun ms(ora: Int, minuto: Int, giorno: Int = 28) = OraRoma.aEpoch(2026, 12, giorno, ora, minuto)

    private class Corsa(val linea: String, val inizio: String?, val passaggi: List<Triple<String, Long?, Int?>>, val stato: Int = 0)

    /** Un flusso GTFS-Realtime con [corse]: di ogni passaggio la fermata, l'istante previsto e il ritardo in secondi. */
    private fun flusso(vararg corse: Corsa): ByteArray = Messaggio().byte(1, Messaggio().testo(1, "2.0").tutto()).also { f ->
        corse.forEachIndexed { i, c ->
            val viaggio = Messaggio().testo(1, "x$i").also { v -> c.inizio?.let { v.testo(2, it).testo(3, "20261228") } }.intero(4, c.stato.toLong()).testo(5, c.linea).tutto()
            val corsa = Messaggio().byte(1, viaggio)
            for ((fermata, quando, ritardo) in c.passaggi) {
                val evento = Messaggio().also { e -> ritardo?.let { e.intero(1, it.toLong()) } }.also { e -> quando?.let { e.intero(2, it / 1000) } }.tutto()
                corsa.byte(2, Messaggio().byte(2, evento).testo(4, fermata).tutto())
            }
            f.byte(2, Messaggio().testo(1, "e$i").byte(3, corsa.tutto()).tutto())
        }
    }.tutto()

    private suspend fun diretta(adesso: Long, vararg corse: Corsa): Diretta? {
        val cerca = CercaUrbana(rete, NomiVivi.leggi(vivo, rete))
        return FonteDiretta({ HttpClient(MockEngine { respond(flusso(*corse)) }) }) { adesso }.per(cerca)
    }

    @BeforeTest
    fun prepara() {
        Testi.lingua = Lingua.IT
    }

    @AfterTest
    fun pulisci() {
        PortaAPorta.reti = null
        ProssimiTreni.calcolo = null
    }

    /** Come scrive Torino: della corsa il codice, l'ora di partenza e «la terza fermata»; la linea è nel flusso delle posizioni. */
    @Test
    fun senzaLineaESenzaNomeDellaFermata() = runTest {
        val linea = rete.linee.indexOfFirst { it.nome == "23" }
        val viaggio = Messaggio().testo(1, "28A").testo(2, "08:12:00").testo(3, "20261228").tutto()
        fun passaggio(posto: Long, ritardo: Long) = Messaggio().intero(1, posto).byte(2, Messaggio().intero(1, ritardo).tutto()).tutto()
        val corse = Messaggio().byte(2, Messaggio().testo(1, "a").byte(3, Messaggio().byte(1, viaggio).byte(2, passaggio(3, 240)).byte(2, passaggio(4, 300)).tutto()).tutto()).tutto()
        val posizioni = Messaggio().byte(2, Messaggio().testo(1, "b").byte(4, Messaggio().byte(1, Messaggio().testo(1, "28A").testo(5, "23U").tutto()).tutto()).tutto()).tutto()
        val fonte = FonteDiretta({ HttpClient(MockEngine { r -> respond(if (r.url.toString().endsWith("posizioni")) posizioni else corse) }) }) { ms(8, 20) }
        fun nomi(dove: String) = NomiVivi(listOf(FlussoVivo("https://gtt.invalid/corse", dove, "GTT", mapOf("23U" to linea), emptyMap())))
        val d = fonte.per(CercaUrbana(rete, nomi("https://gtt.invalid/posizioni")))!!
        assertEquals(listOf(1, listOf("GTT")), listOf(d.quante, d.fonti))
        // La corsa delle 8:12 è già passata dalle prime due fermate e ha quattro minuti alla terza, cinque alla quarta.
        val percorso = (0 until rete.percorsi).first { p -> rete.percorsoLinea[p] == linea && (rete.percorsoProfili[p] until rete.percorsoProfili[p + 1]).any { d.corsa(it, 8 * 60 + 12) != null } }
        val corsa = (rete.percorsoProfili[percorso] until rete.percorsoProfili[percorso + 1]).firstNotNullOf { d.corsa(it, 8 * 60 + 12) }
        assertEquals(listOf(Diretta.PASSATA, Diretta.PASSATA, 4, 5), corsa.ritardi.toList())
        // Senza le posizioni non si sa di chi è il ritardo: resta l'orario.
        assertNull(FonteDiretta({ HttpClient(MockEngine { respond(corse) }) }) { ms(8, 20) }.per(CercaUrbana(rete, nomi(""))))
    }

    @Test
    fun iNomiScrittiInDueModi() {
        assertEquals(Fermate.chiave("Ple Ostiense-Piramide"), Fermate.chiave("P.le Ostiense-Piramide"))
        assertEquals("p s paolo", Fermate.chiave("P. S. Paolo"))
        assertEquals("s paolo", Fermate.chiave("S.Paolo"))
        assertEquals("Ple Ostiense-Piramide", Fermate.pulito("Ple Ostiense-Piramide (Mb - Rl)"))
    }

    @Test
    fun allAlbaNonSiDiceLaNotteDopo() {
        // Alle 21:30 la metro della sera c'è; alle 6 del mattino quella dopo le 18 no.
        val metro = fermate.vicine(piramide).first { it.modi == listOf(ModoUrbano.METRO) }
        assertTrue(fermate.passaggi(metro, ms(6, 0)).last().ms <= ms(18, 0))
        assertTrue(fermate.passaggi(metro, ms(21, 30)).last().ms > ms(0, 0, 29))
    }

    @Test
    fun ilFlussoNonSiRiscaricaSeNonECambiato() = runTest {
        var ora = ms(8, 15)
        val chieste = ArrayList<String?>()
        val fonte = FonteDiretta({
            HttpClient(MockEngine { r ->
                chieste += r.headers[HttpHeaders.IfModifiedSince]
                if (r.headers[HttpHeaders.IfModifiedSince] != null) respond("", HttpStatusCode.NotModified)
                else respond(flusso(Corsa("R23", "08:12:00", listOf(Triple("81", ms(8, 29), 7 * 60)))), headers = headersOf(HttpHeaders.LastModified, "Mon, 28 Dec 2026 07:00:00 GMT"))
            })
        }) { ora }
        val cerca = CercaUrbana(rete, NomiVivi.leggi(vivo, rete))
        assertTrue(fonte.per(cerca) != null)
        ora += 10_000L
        assertTrue(fonte.per(cerca) != null)
        assertEquals(1, chieste.size)
        ora += 30_000L
        // Il server dice «non è cambiato»: valgono le corse di prima, e l'ora è quella di adesso.
        assertEquals(ora, fonte.per(cerca)?.quandoMs)
        assertEquals(listOf(null, "Mon, 28 Dec 2026 07:00:00 GMT"), chieste.toList())
    }

    @Test
    fun lePalineConLoStessoNomeSonoUnaFermata() {
        val vicine = fermate.vicine(piramide)
        // «Ostiense-Piramide (H)», dall'altra parte della strada, è la stessa fermata; «Piramide (Mb)» è la metro.
        assertEquals(listOf("Ostiense-Piramide", "Piramide"), vicine.map { it.nome })
        assertEquals(listOf(listOf(ModoUrbano.BUS), listOf(ModoUrbano.METRO)), vicine.map { it.modi })
        assertEquals(2, vicine.first().paline.size)
        // A Termini si può solo scendere: lì non si aspetta niente.
        assertTrue(fermate.vicine(Punto(41.9010, 12.5010)).isEmpty())
    }

    @Test
    fun chiPassaEQuando() {
        val f = fermate.vicine(piramide).first()
        val p = fermate.prossimi(f, ms(8, 12), null)
        assertEquals(
            listOf("715 Tiberio Imperatore 8:16", "23 Pincherle 8:20", "23 Clodio 8:22", "23 Pincherle 8:32", "23 Clodio 8:34"),
            p.take(5).map { "${it.linea.nome} ${it.verso} ${OraRoma.oraMinuti(it.ms)}" },
        )
        // La metro dopo mezzanotte: quella della sera prima.
        val metro = fermate.vicine(piramide).last()
        assertEquals("0:55", OraRoma.oraMinuti(fermate.prossimi(metro, ms(0, 50, 29), null).first().ms))
        assertEquals("8:05", OraRoma.oraMinuti(fermate.prossimi(metro, ms(6, 0, 29), null).first().ms))
    }

    @Test
    fun siCercanoPerNome() {
        assertEquals(listOf("Piramide", "Ostiense-Piramide"), fermate.cerca("piram").map { it.nome })
        assertEquals(listOf("Ostiense-Piramide"), fermate.cerca("piramide ost").map { it.nome })
        assertTrue(fermate.cerca("p").isEmpty())
        val salvata = fermate.cerca("ostiense").single().salvata
        assertEquals("Ostiense-Piramide", fermate.trova(salvata)?.nome)
        assertNull(fermate.trova(FermataSalvata("Colosseo", 41.89, 12.49)))
    }

    @Test
    fun iRitardiVeri() = runTest {
        val adesso = ms(8, 24)
        val d = assertNotNull(
            diretta(
                adesso,
                // Il 23 per Clodio delle 8:12 da Pincherle: a Ostiense-Piramide alle 8:22, ci arriva alle 8:31.
                Corsa("R23", "08:12:00", listOf(Triple("81", ms(8, 31) + 20_000, 9 * 60 + 20), Triple("71", ms(8, 33), 9 * 60))),
                // Quello per Pincherle delle 8:27 senza l'ora di partenza e con un giorno di troppo nel ritardo: vale l'orario.
                Corsa("R23", null, listOf(Triple("72", ms(8, 41), -86_400 - 60), Triple("82", ms(8, 43), -86_400 - 60))),
                // Una linea che non c'è, e una corsa di cui non si capisce niente.
                Corsa("R99", "08:00:00", listOf(Triple("81", ms(8, 30), 0))),
                Corsa("R23", null, listOf(Triple("81", ms(3, 0), 0))),
            ),
        )
        assertEquals(2, d.quante)
        assertEquals(listOf("Roma Mobilità"), d.fonti)
        val f = fermate.vicine(piramide).first()
        val p = fermate.prossimi(f, adesso, d)
        assertEquals(
            listOf("Clodio 8:31 9", "Pincherle 8:32 null", "Clodio 8:34 null", "Pincherle 8:43 -1", "Clodio 8:46 null"),
            p.take(5).map { "${it.verso} ${OraRoma.oraMinuti(it.ms)} ${it.ritardo}" },
        )
        // Passata la fermata, quel bus non c'è più.
        val dopo = diretta(adesso, Corsa("R23", "08:12:00", listOf(Triple("71", ms(8, 26), 120))))!!
        assertEquals("Pincherle 8:32", fermate.prossimi(f, adesso, dopo).first().let { "${it.verso} ${OraRoma.oraMinuti(it.ms)}" })
    }

    @Test
    fun leCorseSoppresse() = runTest {
        val d = diretta(ms(8, 12), Corsa("R715", "08:14:00", emptyList(), stato = 3))!!
        val p = fermate.prossimi(fermate.vicine(piramide).first(), ms(8, 12), d).first()
        assertTrue(p.soppresso)
        assertEquals("8:16", OraRoma.oraMinuti(p.ms))
    }

    @Test
    fun laRicercaContaIRitardi() = runTest {
        val casa = Punto(41.8755, 12.4811)
        val clodio = Punto(41.9200, 12.4501)
        val giorno = OraRoma.giorniDaData(2026, 12, 28).toInt()
        val c = CercaUrbana(rete, NomiVivi.leggi(vivo, rete))
        val prima = c.parti(casa, clodio, giorno, 8 * 60 + 15)!!.pezzi.single { it.linea != null }
        assertEquals(8 * 60 + 22 to null, prima.parte to prima.ritardo)
        c.diretta = diretta(ms(8, 15), Corsa("R23", "08:12:00", listOf(Triple("81", ms(8, 29), 7 * 60))))
        val dopo = c.parti(casa, clodio, giorno, 8 * 60 + 15)!!.pezzi.single { it.linea != null }
        assertEquals(listOf(8 * 60 + 29, 7, 8 * 60 + 12), listOf(dopo.parte, dopo.ritardo, dopo.partenza))
        // Alle 8:25, senza saperlo, si aspetterebbe quello delle 8:34.
        assertEquals(8 * 60 + 29, c.parti(casa, clodio, giorno, 8 * 60 + 25)!!.pezzi.single { it.linea != null }.parte)
        c.diretta = null
        assertEquals(8 * 60 + 34, c.parti(casa, clodio, giorno, 8 * 60 + 25)!!.pezzi.single { it.linea != null }.parte)
    }

    private class Archivio(val app: Map<String, ByteArray>) : ArchivioCitta {
        val scaricati = HashMap<String, ByteArray>()
        override fun dallApp(nome: String): ByteArray? = app[nome]
        override fun scaricato(nome: String): ByteArray? = scaricati[nome]
        override fun salva(nome: String, dati: ByteArray): Boolean { scaricati[nome] = dati; return true }
    }

    private fun indice(conVivo: Boolean) =
        """{"formato":"MTU2","data":"2026-12-26","citta":[{"id":"prova","nome":"Prova","byte":${pacco.size},"sha256":"${Sha256.esadecimale(pacco)}","primo":"2026-12-26",
            "riquadro":[41.86,41.92,12.45,12.501],"celle":[2093,2,623,2,1,3,2,1,625,1,1,1,622,1]${if (conVivo) ""","vivo":{"byte":${vivo.size},"sha256":"${Sha256.esadecimale(vivo)}"}""" else ""}}]}""".encodeToByteArray()

    /** Come sul telefono: l'elenco nell'app, il resto da GitHub, i ritardi da chi li dà. */
    private fun reti(adesso: Long, vararg corse: Corsa) = RetiUrbane(Archivio(mapOf("indice.json" to indice(true))), "https://dati.invalid/") {
        HttpClient(MockEngine { r ->
            val x = r.url.toString()
            respond(if (x.endsWith("indice.json")) indice(true) else if (x.endsWith("prova.bin")) pacco else if (x.endsWith("prova.vivo")) vivo else flusso(*corse))
        })
    }.also { it.diretta.adesso = { adesso } }

    @Test
    fun riprovaChiedeSubito() = runTest {
        var rete = false
        var conVivo = false
        fun client() = HttpClient(MockEngine { q ->
            val x = q.url.toString()
            if (!rete || x.endsWith(".vivo") && !conVivo) throw IllegalStateException("senza rete")
            respond(if (x.endsWith("indice.json")) indice(true) else if (x.endsWith("prova.bin")) pacco else vivo)
        })
        val r = RetiUrbane(Archivio(mapOf("indice.json" to indice(true))), "https://dati.invalid/", ::client)
        assertNull(r.per(piramide))
        // La rete è tornata: da sola l'app aspetta un minuto, con «Riprova» no.
        rete = true
        assertNull(r.per(piramide))
        r.riprova()
        assertNull(r.per(piramide)!!.vivi)
        // I nomi per la diretta erano mancati: arrivano con l'aggiornamento, anche se l'orario è lo stesso.
        conVivo = true
        assertTrue(r.aggiorna(client(), "https://dati.invalid/"))
        assertTrue(r.per(piramide)!!.vivi != null)
    }

    @Test
    fun laPaginaDellaFermata() = runTest {
        val adesso = ms(8, 12)
        PortaAPorta.reti = reti(adesso, Corsa("R23", "08:00:00", listOf(Triple("81", ms(8, 15), 5 * 60))), Corsa("R715", "08:14:00", emptyList(), stato = 3))
        val pagina = SchedaFermate.vicine(piramide, null, emptyList(), adesso)
        assertEquals("Fermate vicino a te · aggiornato alle 8:12", pagina.titolo)
        assertEquals(listOf("Ostiense-Piramide" to "Bus · 1 min a piedi", "Piramide" to "Metro · 1 min a piedi"), pagina.sezioni.map { it.nome to it.sotto })
        val primo = pagina.sezioni.first().righe.first()
        assertEquals(listOf("23", "Clodio", "3 min", "poi 8:22 · 8:34", "+5′"), listOf(primo.targa, primo.verso, primo.fra, primo.poi, primo.stato))
        assertEquals(TonoPassaggio.RITARDO, primo.tono)
        assertEquals("Il puntino vuol dire in diretta, da Roma Mobilità. «Orario»: quel mezzo non dice dove si trova.", pagina.nota)
        val metro = pagina.sezioni.last().righe.first()
        assertEquals(listOf("B", 0x0570B5, "Rebibbia", "3 min", "orario"), listOf(metro.targa, metro.colore, metro.verso, metro.fra, metro.stato))
        val una = SchedaFermate.fermata(pagina.sezioni.first().fermata, piramide, adesso)
        assertEquals(listOf("23", "715"), una.linee)
        assertEquals(listOf("8:15", "8:16", "8:20"), una.righe.take(3).map { it.ora })
        assertEquals("Soppressa", una.righe[1].stato)
        // La preferita sta per prima, anche se è la più lontana, e una volta sola.
        val preferita = pagina.sezioni.last().fermata
        assertEquals(listOf("Piramide" to true, "Ostiense-Piramide" to false), SchedaFermate.vicine(piramide, null, listOf(preferita), adesso).sezioni.map { it.nome to it.preferita })
        assertEquals(listOf("Marmorata"), SchedaFermate.cerca("marm", piramide).map { it.nome })
    }

    /** Da via Marmorata a Milano: il 715 delle 8:14, la metro delle 8:25 e il treno delle 8:45. */
    private suspend fun viaggio(adesso: Long, vararg corse: Corsa): Soluzione {
        val o = treniDiProva(OraRoma.giorniDaData(2026, 12, 28).toInt())
        val p = Pianificatore(o)
        ProssimiTreni.calcolo = object : CalcoloSulTelefono {
            override val orario: Orario get() = o
            override fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione> = p.soluzioni(da, a, partenzaMs)
            override fun soluzioniPorta(da: List<AccessoStazione>, a: List<AccessoStazione>, partenzaMs: Long, quante: Int) = p.soluzioniPorta(da, a, partenzaMs, quante)
        }
        PortaAPorta.reti = reti(adesso, *corse)
        val casa = Luogo.stazione("Via Marmorata 60, Roma", 41.8794, 12.4771)
        val milano = Stazione("S01700", "MILANO CENTRALE")
        val coppie = PortaAPorta.coppie(casa, milano, adesso)
        return PortaAPorta.completa(casa, milano, adesso, coppie.flatMap { c -> c.soluzioni.map { c to it } }).single()
    }

    private fun strada(l: List<TrattoUrbano>) = l.joinToString(" + ") { SchedaUrbana.nome(it) + " " + OraRoma.oraMinuti(it.partenzaMs) + "–" + OraRoma.oraMinuti(it.arrivoMs) }

    @Test
    fun ilBusInRitardoFaRischiareIlTreno() = runTest {
        val s = viaggio(ms(8, 0))
        assertEquals("A piedi 1 min 8:12–8:13 + Bus 715 8:14–8:16 + A piedi 2 min 8:23–8:25 + Metro B 8:25–8:34 + A piedi 2 min 8:34–8:36", strada(s.prima))
        assertNull(PortaAPorta.viva(s, ms(8, 0)))
        // Con nove minuti di ritardo si perde la metro delle 8:25 e si arriva quando il treno è partito.
        val nove = arrayOf(Corsa("R715", "08:14:00", listOf(Triple("71", ms(8, 23), 9 * 60), Triple("81", ms(8, 25), 9 * 60))))
        PortaAPorta.reti = reti(ms(8, 8), *nove)
        val v = assertNotNull(PortaAPorta.viva(s, ms(8, 8)))
        assertEquals("A piedi 1 min 8:12–8:13 + Bus 715 8:23–8:25 + A piedi 2 min 8:25–8:27 + Metro B 8:35–8:44 + A piedi 2 min 8:44–8:46", strada(v.soluzione.prima))
        val r = SchedaUrbana.rischio(assertNotNull(v.rischio))
        assertEquals("Bus 715: 9 minuti di ritardo", r.titolo)
        assertEquals("Passa alle 8:23 invece delle 8:14. Se lo aspetti, perdi il treno delle 8:45.", r.testo)
        assertEquals("Per prendere il treno delle 8:45", r.sezione)
        assertEquals(listOf("Metro B", "Aspetta Bus 715"), r.scelte.map { it.titolo.substringAfter("min + ") })
        assertEquals(listOf("A Roma Termini alle 8:36" to "9 min di margine", "A Roma Termini alle 8:46" to "Treno perso"), r.scelte.map { it.arrivo to it.margine })
        assertEquals("Passa alle 8:23 · poi Metro B delle 8:35", r.scelte.last().sotto)
        // La riga del bus: l'ora vera, quella dell'orario barrata e fra quanto passa; della metro si dice che è l'orario.
        val righe = SchedaUrbana.strada(v.soluzione, ms(8, 8))!!
        assertEquals(listOf("8:23", "8:14", "+9′", "In diretta · passa fra 15 min"), righe.prima[1].let { listOf(it.parte, it.barrata, it.ritardo, it.stato) })
        assertEquals("Orario previsto", righe.prima[3].stato)
        assertEquals("In diretta da Roma Mobilità. Degli altri mezzi si sa solo l'orario previsto", righe.nota)
        // Presa l'altra strada, il viaggio comincia da lì.
        val altro = ViaggioConCambio.conStrada(s, v.rischio!!.altra!!)
        assertEquals(altro.prima.first().partenzaMs, altro.partenzaMs)
        assertEquals(s.tratte, altro.tratte)
    }

    @Test
    fun unMinutoDiRitardoNonSpaventa() = runTest {
        val s = viaggio(ms(8, 0))
        PortaAPorta.reti = reti(ms(8, 8), Corsa("R715", "08:14:00", listOf(Triple("71", ms(8, 15), 60), Triple("81", ms(8, 17), 60))))
        val v = assertNotNull(PortaAPorta.viva(s, ms(8, 8)))
        assertNull(v.rischio)
        assertEquals("8:15", OraRoma.oraMinuti(v.soluzione.prima[1].partenzaMs))
        // Soppresso: resta solo l'altra strada.
        PortaAPorta.reti = reti(ms(8, 8), Corsa("R715", "08:14:00", listOf(Triple("71", ms(8, 14), 0), Triple("81", ms(8, 16), 0)), stato = 3))
        val r = SchedaUrbana.rischio(assertNotNull(assertNotNull(PortaAPorta.viva(s, ms(8, 8))).rischio))
        assertEquals("Bus 715 delle 8:14: soppresso", r.titolo)
        assertEquals(1, r.scelte.size)
    }

    @Test
    fun doveNonCiSonoFermate() = runTest {
        PortaAPorta.reti = reti(ms(8, 12))
        assertEquals("Qui vicino non ci sono fermate di cui abbiamo gli orari.", SchedaFermate.vicine(Punto(45.0, 9.0), null, emptyList(), ms(8, 12)).messaggio)
        PortaAPorta.reti = RetiUrbane(Archivio(mapOf("indice.json" to indice(false))), "https://dati.invalid/") { HttpClient(MockEngine { throw IllegalStateException("senza rete") }) }
        val p = SchedaFermate.vicine(piramide, null, emptyList(), ms(8, 12))
        assertTrue(p.riprova && p.sezioni.isEmpty())
    }
}
