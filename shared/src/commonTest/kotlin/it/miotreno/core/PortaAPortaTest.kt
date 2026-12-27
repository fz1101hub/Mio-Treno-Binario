package it.miotreno.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import it.miotreno.core.citta.ArchivioCitta
import it.miotreno.core.citta.CercaUrbana
import it.miotreno.core.citta.Luogo
import it.miotreno.core.citta.ModoUrbano
import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.citta.Punto
import it.miotreno.core.citta.ReteUrbana
import it.miotreno.core.citta.RetiUrbane
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.citta.VoceCitta
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.AccessoStazione
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.orario.Sha256
import it.miotreno.core.orario.SoluzionePorta
import it.miotreno.core.schermate.SchedaPianoB
import it.miotreno.core.schermate.SchedaUrbana
import it.miotreno.core.schermate.ViaggioConCambio
import it.miotreno.core.schermate.rigaDa
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Registro
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class StazioneDiProva(val codice: String, val nome: String, val lat: Double, val lon: Double, val cambio: Int)

/** Una corsa di prova: ogni fermata è l'indice della stazione e il minuto. */
internal class CorsaDiProva(val sigla: String, val numero: Int, val fermate: List<Pair<Int, Int>>)

/** Quattro stazioni e due treni al giorno: Termini–Milano alle 8:45 e Cuneo–Milano alle 9:00, da un giorno prima di [giorno] a sei dopo. */
internal fun treniDiProva(giorno: Int, altri: List<StazioneDiProva> = emptyList(), altre: List<CorsaDiProva> = emptyList()): Orario {
    val nodi = listOf(
        StazioneDiProva("S08409", "Roma Termini", 41.9010, 12.5018, 10), StazioneDiProva("S08217", "Roma Tiburtina", 41.9104, 12.5305, 5), StazioneDiProva("S08406", "Roma Ostiense", 41.8722, 12.4840, 5),
        StazioneDiProva("S01700", "Milano Centrale", 45.4862, 9.2043, 10), StazioneDiProva("S02000", "Cuneo", 44.3890, 7.5360, 5),
    ) + altri
    val corse = listOf(CorsaDiProva("FR", 9600, listOf(0 to 8 * 60 + 45, 3 to 12 * 60)), CorsaDiProva("REG", 2100, listOf(4 to 9 * 60, 3 to 12 * 60 + 30))) + altre
    val stringhe = (nodi.flatMap { listOf(it.codice, it.nome) } + corse.map { it.sigla } + listOf("prova", "")).distinct()
    val b = ArrayList<Byte>()
    fun u8(x: Int) { b.add(x.toByte()) }
    fun u16(x: Int) { u8(x and 0xFF); u8(x shr 8 and 0xFF) }
    fun i32(x: Int) { u16(x and 0xFFFF); u16(x ushr 16 and 0xFFFF) }
    fun s(x: String) = i32(stringhe.indexOf(x))
    "MTO2".forEach { u8(it.code) }
    i32(giorno - 1); u16(8)
    i32(stringhe.size)
    stringhe.forEach { x -> val e = x.encodeToByteArray(); u16(e.size); e.forEach { b.add(it) } }
    u16(1); s("prova"); s("prova"); s(""); i32(giorno + 6); u8(0)
    i32(nodi.size)
    for (n in nodi) { s(n.codice); s(n.nome); i32(kotlin.math.round(n.lat * 1e6).toInt()); i32(kotlin.math.round(n.lon * 1e6).toInt()); u8(n.cambio) }
    i32(1); u16(1); u8(0xFF)
    i32(corse.size)
    var prima = 0
    for (c in corse) { i32(0); u8(0); u8(0); i32(c.numero); s(c.sigla); s(""); i32(prima); u16(c.fermate.size); prima += c.fermate.size }
    val fermate = corse.flatMap { it.fermate }
    i32(fermate.size)
    fermate.forEach { u16(it.first) }
    fermate.forEach { u16(it.second) }
    fermate.forEach { u16(it.second) }
    fermate.forEach { _ -> u8(0) }
    i32(0)
    return Orario.leggi(b.toByteArray())!!
}

/**
 * «Porta a porta» su una città inventata, fatta da tools/citta/costruisci_citta.py: la metro B ogni 10 minuti (Garbatella,
 * Piramide dopo 3, Termini dopo 12, Tiburtina dopo 20) e il bus 64 ogni quarto d'ora nei feriali, con l'orario pubblicato
 * solo fino al 10 dicembre 2026.
 */
@OptIn(ExperimentalEncodingApi::class)
class PortaAPortaTest {
    private val pacco = Base64.decode(
        "TVRVMv4BAADbvYhRi5eBxTHE0ZnXJbEkUyElU6GgKL8skdGJycyEyz2xKCmxJDUnJ5EjILMoMTczJZXfJ7EoPV/BsSg9Na8kMy+R0y+xKjM/LzEnlT0ktSg3My+TJyQzqb" +
        "QIJKfgFszlk1haBFHJEZSalJmUlJnI9B8EmM89/3ijhomRkYmJkZmBYdtDUU0mFgYGBiY21ob2/8wnNs1gZGsRbGdh3yN3n4NjAVuDJOcJxg4+rht8K3SZGbhZuBhZGRk5" +
        "OJkZGXJPMXHRETDwsAAdCXQ0Jwfd7WZkZ+ZgZGRkYWdkdHzBxE8hAAA=",
    )
    private val giorno = OraRoma.giorniDaData(2026, 12, 9).toInt()

    private fun ms(ora: Int, minuto: Int, giornoMese: Int = 9) = OraRoma.aEpoch(2026, 12, giornoMese, ora, minuto)

    private val casa = Luogo.stazione("Via Ostiense 100, Roma", 41.8640, 12.4830)
    private val termini = Stazione("S08409", "ROMA TERMINI")
    private val tiburtina = Stazione("S08217", "ROMA TIBURTINA")
    private val ostiense = Stazione("S08406", "ROMA OSTIENSE")
    private val milano = Stazione("S01700", "MILANO CENTRALE")

    /** Quattro stazioni e due treni: Termini–Milano alle 8:45, Cuneo–Milano alle 9:00. */
    private val orario: Orario by lazy { faiOrario() }

    private fun faiOrario(altri: List<StazioneDiProva> = emptyList()): Orario = treniDiProva(giorno, altri)

    private class Archivio(val app: Map<String, ByteArray>) : ArchivioCitta {
        val scaricati = HashMap<String, ByteArray>()
        override fun dallApp(nome: String): ByteArray? = app[nome]
        override fun scaricato(nome: String): ByteArray? = scaricati[nome]
        override fun salva(nome: String, dati: ByteArray): Boolean { scaricati[nome] = dati; return true }
    }

    private fun indice(primo: String = "2026-12-08", impronta: String = Sha256.esadecimale(pacco), formato: String = ReteUrbana.FORMATO) =
        """{"formato":"$formato","data":"$primo","citta":[{"id":"prova","nome":"Prova","byte":${pacco.size},"sha256":"$impronta","primo":"$primo","ultimo":"2027-01-18",
            "riquadro":[41.8656,41.9104,12.476,12.53],"aziende":["ATAC"],"attribuzioni":["Dati di prova"]}]}""".encodeToByteArray()

    /** Le reti in [a], con GitHub che non risponde: una prova non deve dipendere dagli orari veri. */
    private fun senzaRete(a: ArchivioCitta) = RetiUrbane(a, "https://esempio.invalid/") { HttpClient(MockEngine { throw IllegalStateException("senza rete") }) }

    private fun archivio() = Archivio(mapOf("indice.json" to indice(), "prova.bin" to pacco))

    @BeforeTest
    fun prepara() {
        Testi.lingua = Lingua.IT
        usa(orario)
        PortaAPorta.reti = senzaRete(archivio())
    }

    private fun usa(o: Orario) {
        val p = Pianificatore(o)
        ProssimiTreni.calcolo = object : CalcoloSulTelefono {
            override val orario: Orario get() = o
            override fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione> = p.soluzioni(da, a, partenzaMs)
            override fun soluzioniPorta(da: List<AccessoStazione>, a: List<AccessoStazione>, partenzaMs: Long, quante: Int): List<SoluzionePorta> =
                p.soluzioniPorta(da, a, partenzaMs, quante)
        }
    }

    @AfterTest
    fun pulisci() {
        ProssimiTreni.calcolo = null
        PortaAPorta.reti = null
    }

    @Test
    fun ilPacchettoSiLeggeEUnoRovinatoNo() {
        val r = assertNotNull(ReteUrbana.leggi(pacco))
        assertEquals(listOf(ModoUrbano.METRO to "B", ModoUrbano.BUS to "64"), r.linee.map { it.modo to it.nome })
        assertEquals("ATAC", r.linee.first().azienda.nome)
        assertEquals(0x0570B5, r.linee.first().colore)
        assertTrue("Tiburtina FS" in r.fermate.map { it.nome } && "Garbatella" in r.fermate.map { it.nome })
        assertNull(ReteUrbana.leggi(pacco.copyOf(pacco.size - 20)))
        // Un byte cambiato può passare inosservato (per questo si controlla l'impronta), ma non deve mai fermare l'app.
        for (i in 8 until pacco.size) for (piu in listOf(1, 64)) {
            ReteUrbana.leggi(pacco.copyOf().also { it[i] = (it[i] + piu).toByte() })?.let { CercaUrbana(it).parti(Punto(41.8640, 12.4830), Punto(41.9104, 12.5305), giorno, 480) }
        }
        assertNull(ReteUrbana.leggi("MTU9".encodeToByteArray() + pacco.drop(4)))
    }

    @Test
    fun laStradaInAvantiEAllIndietro() {
        val c = CercaUrbana(ReteUrbana.leggi(pacco)!!)
        val da = Punto(41.8640, 12.4830)
        val a = Punto(41.9104, 12.5305)
        // Cinque minuti a piedi, uno prima della metro delle 8:10, e uno per la stazione.
        val v = assertNotNull(c.parti(da, a, giorno, 8 * 60))
        assertEquals(listOf(484 to 489, 490 to 510, 510 to 511), v.pezzi.map { it.parte to it.arriva })
        assertEquals(listOf(null, "B", null), v.pezzi.map { it.linea?.nome })
        assertEquals("Garbatella" to "Tiburtina FS", v.pezzi[1].da to v.pezzi[1].a)
        // Per essere lì alle 9 serve la metro delle 8:30: si esce alle 8:24.
        assertEquals(504 to 531, assertNotNull(c.arriva(da, a, giorno, 540)).let { it.parte to it.arriva })
        assertEquals(listOf(27), c.minutiPer(da, listOf(a), giorno, 8 * 60 + 4, avanti = true).toList())
        // A notte fonda non c'è niente, e un posto lontano non si raggiunge.
        assertNull(c.parti(da, a, giorno, 60))
        assertNull(c.parti(Punto(44.39, 7.54), a, giorno, 480))
    }

    @Test
    fun iGiorniNonPubblicati() {
        val c = CercaUrbana(ReteUrbana.leggi(pacco)!!)
        val da = Punto(41.9013, 12.5005)
        val a = Punto(41.8960, 12.4760)
        fun bus(giornoMese: Int) = c.parti(da, a, OraRoma.giorniDaData(2026, 12, giornoMese).toInt(), 600)?.pezzi?.firstOrNull { it.linea?.nome == "64" }
        assertEquals(false, bus(9)?.indicativo)
        // Mercoledì 16 il 64 non ha ancora un orario: vale quello di un feriale, detto chiaramente. Domenica non gira.
        assertEquals(true, bus(16)?.indicativo)
        assertNull(bus(13))
        // Oltre la fine del pacchetto vale lo stesso giorno della settimana.
        assertEquals(true, c.parti(da, a, OraRoma.giorniDaData(2027, 3, 10).toInt(), 600)?.pezzi?.any { it.indicativo })
    }

    @Test
    fun daCasaAlTreno() = runTest {
        val coppie = PortaAPorta.coppie(casa, milano, ms(8, 0))
        assertEquals(listOf("S08409" to "S01700"), coppie.map { it.da.codice to it.a.codice })
        val s = PortaAPorta.completa(casa, milano, ms(8, 0), coppie.flatMap { c -> c.soluzioni.map { c to it } }).single()
        // Il Frecciarossa è alle 8:45: con cinque minuti per il binario basta uscire alle 8:14.
        assertEquals("8:14" to "12:00", s.partenza to s.arrivo)
        assertTrue(s.aTratti && s.dopo.isEmpty())
        assertEquals("Via Ostiense 100, Roma", s.origine)
        val strada = assertNotNull(SchedaUrbana.strada(s))
        assertEquals("Esci alle 8:14 · Metro B", strada.brevePrima)
        assertEquals(listOf("A piedi 5 min", "Metro B verso Rebibbia", "A piedi 2 min"), strada.prima.map { it.titolo })
        assertEquals(listOf("fino a Garbatella · 260 m", "da Garbatella a Termini · 2 fermate", "fino a Roma Termini · 80 m"), strada.prima.map { it.sotto })
        val riga = rigaDa(ViaggioConCambio.soloOrario(s), preferita = false)
        assertEquals("Esci alle 8:14 · Metro B", riga.prima)
        assertEquals("Frecciarossa 9600", riga.treni)
        // Chi esce alle 8:20 il treno delle 8:45 non lo prende.
        assertEquals(emptyList(), PortaAPorta.completa(casa, milano, ms(8, 20), coppie.flatMap { c -> c.soluzioni.map { c to it } }))
    }

    @Test
    fun senzaTreniCiSonoIMezziDellaCitta() = runTest {
        val trovati = PortaAPorta.inCitta(casa, tiburtina, ms(8, 0), 3)
        assertEquals(listOf("8:04" to "8:31", "8:14" to "8:41", "8:24" to "8:51"), trovati.map { it.partenza to it.arrivo })
        val riga = rigaDa(ViaggioConCambio.soloOrario(trovati.first()), preferita = false)
        assertEquals("Metro B", riga.treni)
        assertNull(riga.prima)
        assertEquals("Via Ostiense 100, Roma → Roma Tiburtina", ViaggioConCambio.scheda(ViaggioConCambio.soloOrario(trovati.first()), emptyMap(), null, false, ms(8, 0)).titolo)
        assertFalse("Ostiense" in ViaggioConCambio.testoCondivisione(trovati.first()))
        assertEquals(emptyList(), PortaAPorta.inCitta(casa, milano, ms(8, 0), 3))
    }

    @Test
    fun doveNonCiSonoOrariSiApronoLeMappe() = runTest {
        val cascina = Luogo.stazione("Cascina, Cuneo", 44.4300, 7.5360)
        val coppie = PortaAPorta.coppie(cascina, milano, ms(8, 0))
        val s = PortaAPorta.completa(cascina, milano, ms(8, 0), coppie.flatMap { c -> c.soluzioni.map { c to it } }).single()
        // Quanto ci vuole non si sa: resta l'ora del treno.
        assertEquals("9:00", s.partenza)
        assertEquals(TipoTratto.MAPPE, s.prima.single().tipo)
        assertEquals("Fino a Cuneo con le mappe", SchedaUrbana.strada(s)?.brevePrima)
        assertNull(SchedaUrbana.strada(s)?.prima?.single()?.parte)
    }

    @Test
    fun doveMancanoITreniSiChiedeAncheFraLeStazioniPiuComode() = runTest {
        // Trastevere è di un'impresa che non pubblica l'orario: sul telefono non ha treni, ma da lì se ne chiedono a lefrecce.it.
        val conTrastevere = faiOrario(listOf(StazioneDiProva("S08405", "Roma Trastevere", 41.8650, 12.4800, 0)))
        usa(conTrastevere)
        val coppie = PortaAPorta.coppie(casa, milano, ms(8, 0))
        assertEquals(listOf("S08409" to "S01700", "S08405" to "S01700"), coppie.map { it.da.codice to it.a.codice })
        assertEquals(emptyList(), coppie.last().soluzioni)
        assertTrue(conTrastevere.incompleto && conTrastevere.incompletoVicino(Punto(41.9, 12.5)))
        assertFalse(orario.incompleto || conTrastevere.incompletoVicino(Punto(45.4862, 9.2043)))
    }

    @Test
    fun pianoBConLaMetro() = runTest {
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        val tratta = Tratta("1", ostiense, tiburtina)
        fun treno(numero: Int, parte: Long, arriva: Long, soppresso: Boolean) = ProssimoTreno(
            Soluzione(
                "Roma Ostiense", "Roma Tiburtina", parte, arriva, OraRoma.oraMinuti(parte), OraRoma.oraMinuti(arriva), "",
                listOf(Tappa("Roma Ostiense", "Roma Tiburtina", parte, arriva, OraRoma.oraMinuti(parte), OraRoma.oraMinuti(arriva), "REG", "Regionale", numero)), null, "",
            ),
            ritardo = 0, soppresso = soppresso, binario = null,
        )
        val treni = listOf(treno(3214, ms(8, 12), ms(8, 29), true), treno(3216, ms(8, 27), ms(8, 44), false), treno(3220, ms(8, 42), ms(8, 59), false))
        // Con «Porta a porta» spenta restano i treni.
        assertEquals(emptyList(), SchedaPianoB.inCitta(treni, tratta, dati, ms(8, 5)))
        dati.impostaFunzione(Funzione.PORTA, true)
        val metro = SchedaPianoB.inCitta(treni, tratta, dati, ms(8, 5))
        val p = assertNotNull(SchedaPianoB.pagina(treni, tratta, dati, ms(8, 5), metro))
        assertEquals(listOf("8:27 → 8:44", "8:20 → 8:51", "8:42 → 8:59"), p.opzioni.map { it.orari })
        assertEquals("Metro B da Piramide · 12 min a piedi", p.opzioni[1].mezzo)
        assertEquals("Serve un biglietto ATAC", p.opzioni[1].valido)
        assertEquals("+22 min sul previsto", p.opzioni[1].sulPrevisto)
        assertEquals(listOf(false, true, false), p.opzioni.map { it.inCitta })
    }

    @Test
    fun gliOrariNuoviSoloDelleCittaUsate() = runTest {
        val a = archivio()
        val reti = senzaRete(a)
        var chieste = 0
        fun client(testo: ByteArray) = HttpClient(MockEngine { r ->
            chieste++
            respond(if (r.url.encodedPath.endsWith("indice.json")) testo else pacco, HttpStatusCode.OK)
        })
        assertTrue(reti.aggiorna(client(indice("2026-12-15")), "https://esempio.invalid/"))
        assertEquals(0, chieste)
        assertNotNull(reti.per(Punto(41.8640, 12.4830)))
        assertNull(reti.per(Punto(45.0, 9.0)))
        // Un file con un'altra impronta non vale: si riprova domani.
        assertFalse(reti.aggiorna(client(indice("2026-12-15", impronta = "0".repeat(64))), "https://esempio.invalid/"))
        assertNull(a.scaricati["prova.bin"])
        assertTrue(reti.aggiorna(client(indice("2026-12-15")), "https://esempio.invalid/"))
        assertNotNull(a.scaricati["prova.bin"])
        // Adesso è già aggiornato: si guarda solo l'indice.
        chieste = 0
        assertTrue(reti.aggiorna(client(indice("2026-12-15")), "https://esempio.invalid/"))
        assertEquals(1, chieste)
        assertNotNull(reti.per(Punto(41.8640, 12.4830)))
    }

    @Test
    fun leCittaSiScaricanoLaPrimaVolta() = runTest {
        // Nell'app c'è solo l'elenco, di qualche settimana fa: il pacchetto di adesso ha un'altra impronta.
        val a = Archivio(mapOf("indice.json" to indice("2026-11-20", impronta = "0".repeat(64))))
        val chieste = ArrayList<String>()
        var rete = false
        val reti = RetiUrbane(a, "https://esempio.invalid/") {
            HttpClient(MockEngine { r ->
                chieste += r.url.encodedPath.substringAfterLast('/')
                if (!rete) throw IllegalStateException("senza rete")
                respond(if (r.url.encodedPath.endsWith("indice.json")) indice() else pacco, HttpStatusCode.OK)
            })
        }
        // Senza rete si va a piedi, si dice quale città manca e non si insiste a ogni ricerca.
        assertNull(reti.per(Punto(41.8640, 12.4830)))
        assertEquals(listOf("indice.json"), chieste)
        assertEquals(setOf("Prova"), reti.nonScaricate)
        // Con la rete arriva, e resta sul telefono: la volta dopo non si chiede più niente.
        rete = true
        val nuove = RetiUrbane(a, "https://esempio.invalid/") { HttpClient(MockEngine { r -> chieste += r.url.encodedPath.substringAfterLast('/'); respond(if (r.url.encodedPath.endsWith("indice.json")) indice() else pacco, HttpStatusCode.OK) }) }
        chieste.clear()
        assertNotNull(nuove.per(Punto(41.8640, 12.4830)))
        assertEquals(listOf("indice.json", "prova.bin"), chieste)
        assertTrue(nuove.nonScaricate.isEmpty())
        val dopo = RetiUrbane(a, "https://esempio.invalid/") { throw IllegalStateException("non serve") }
        assertNotNull(dopo.per(Punto(41.8640, 12.4830)))
    }

    @Test
    fun unaCittaAggiuntaDopoSiTrova() = runTest {
        // L'elenco dentro l'app non ha ancora nessuna città: dove non c'è niente si guarda quello di adesso, una volta al giorno.
        val a = Archivio(mapOf("indice.json" to """{"formato":"${ReteUrbana.FORMATO}","data":"2026-11-20","citta":[]}""".encodeToByteArray()))
        val chieste = ArrayList<String>()
        val reti = RetiUrbane(a, "https://esempio.invalid/") {
            HttpClient(MockEngine { r ->
                chieste += r.url.encodedPath.substringAfterLast('/')
                respond(if (r.url.encodedPath.endsWith("indice.json")) indice() else pacco, HttpStatusCode.OK)
            })
        }
        assertNotNull(reti.per(Punto(41.8640, 12.4830)))
        assertEquals(listOf("indice.json", "prova.bin"), chieste)
        assertNull(reti.per(Punto(45.0, 9.0)))
        assertEquals(2, chieste.size)
        assertEquals(listOf("Prova"), reti.citta.map { it.nome })
        assertTrue(reti.nonScaricate.isEmpty())
    }

    @Test
    fun laCittaSiSceglieDalleFermateIntorno() {
        // Due righe: la prima con una casella da 3 fermate, quella dopo con due caselle da 2 e 5.
        val c = VoceCitta("x", "X", riquadro = listOf(41.80, 41.90, 12.40, 12.60), celle = listOf(2091, 1, 621, 3, 1, 2, 621, 2, 3, 5))
        assertEquals(5, c.fermateVicine(Punto(41.83, 12.43)))
        assertEquals(5, c.fermateVicine(Punto(41.85, 12.49)))
        assertEquals(0, c.fermateVicine(Punto(41.83, 12.56)))
        assertEquals(0, c.fermateVicine(Punto(45.0, 12.43)))
        assertEquals(1, c.copy(celle = emptyList()).fermateVicine(Punto(41.83, 12.56)))
    }

    @Test
    fun indirizziRecenti() {
        val dati = DatiUtente(Registro(ArchivioInMemoria(), "a"))
        dati.usaLuogo(casa)
        dati.usaLuogo(milano)
        (1..5).forEach { dati.usaLuogo(Luogo.stazione("Via $it", 41.0 + it, 12.0)) }
        dati.usaLuogo(Luogo.stazione("Via 3", 44.0, 12.0))
        assertEquals(listOf("Via 3", "Via 5", "Via 4", "Via 2", "Via 1"), dati.luoghiRecenti().map { it.nome })
        assertEquals("Via Ostiense 100, Roma", casa.nomeBello)
        assertEquals("Via Ostiense 100 → Milano Centrale", Luogo.titolo(casa, milano))
        assertEquals("Colosseo, Roma", Luogo.nome("Colosseo", null, null, "Roma"))
        assertEquals("Via Ostiense 100, Roma", Luogo.nome("100", "Via Ostiense", "100", "Roma"))
        assertNull(Luogo.nome("Roma", null, null, "Roma"))
        assertEquals(41.864, Luogo.punto(casa.codice)?.latitudine)
        assertNull(Luogo.punto("S08409"))
    }
}
