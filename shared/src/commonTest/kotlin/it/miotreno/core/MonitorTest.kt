package it.miotreno.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import it.miotreno.core.fonti.InterpreteMonitor
import it.miotreno.core.fonti.MonitorRfi
import it.miotreno.core.fonti.RigaMonitor
import it.miotreno.core.fonti.SaluteFonti
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Binari
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.TestoRitardo
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.voce.FrasiVoce
import it.miotreno.core.schermate.LeTuePartenze
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tempo.partenzaPrevista
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Binari e ritardi confermati dal monitor di RFI della stazione. I casi sono quelli visti il 28 dicembre 2026. */
class MonitorTest {
    private val adesso = OraRoma.aEpoch(2026, 12, 28, 21, 18)

    private fun riga(numero: Int, ora: String, ritardo: Int?, binario: String?, soppresso: Boolean = false) =
        RigaMonitor("TRENITALIA", "REG", numero, "PIACENZA", ora, ritardo, binario, false, soppresso, null)

    private fun fermata(nome: String, parte: Long, previsto: String?, effettivo: String? = null, partita: Long? = null) =
        Fermata(nome, nome, "F", null, parte, null, partita, 0, previsto, effettivo, false)

    private fun treno(ritardo: Int, nonPartito: Boolean, vararg fermate: Fermata) = Andamento(
        9434, "FR", "A", "B", ritardo, soppresso = false, variato = false, arrivato = false, nonPartito = nonPartito,
        ultimoRilevamentoLuogo = null, ultimoRilevamentoMs = null, fermate = fermate.toList(), codiceOrigine = "S1", dataPartenzaMs = OraRoma.mezzanotte(adesso),
    )

    @Test
    fun loStessoBinario() {
        for ((a, b) in listOf("IV" to "4", "IX" to "9", "1 EST" to "1-EST", "20 BIS" to "20B", "17 AV" to "17", "3" to "3 ", "II TR" to "2")) assertTrue(Binari.stesso(a, b), "$a $b")
        for ((a, b) in listOf("2" to "1EST", "10" to "9", "1 EST" to "1 OVEST", "IV" to "6", "TRONCO" to "1", "14" to "4")) assertTrue(!Binari.stesso(a, b), "$a $b")
        assertEquals(listOf("4", "1 EST", "17 AV"), listOf(Binari.completo("IV", "4"), Binari.completo("1", "1 EST"), Binari.completo("17 AV", "17")))
    }

    @Test
    fun ilMonitorConferma() {
        fun dopo(a: Andamento, r: RigaMonitor) = InterpreteMonitor.conferma(a, 0, r, adesso)
        // Due minuti prima: ViaggiaTreno ha ancora il binario previsto, in stazione ce n'è un altro.
        val firenze = dopo(treno(-1, false, fermata("FIRENZE", adesso + 2 * 60_000L, "10")), riga(9434, "21:20", null, "9"))
        assertEquals(listOf("10", "9"), firenze.fermate[0].let { listOf(it.binarioProgrammato, it.binarioEffettivo) })
        assertEquals(-1, firenze.ritardo)
        // Lo stesso, scritto in un altro modo: confermato, non cambiato.
        val roma = dopo(treno(0, true, fermata("ROMA", adesso + 3 * 60_000L, "20 BIS")), riga(9434, "21:21", null, "20B")).fermate[0]
        assertEquals(roma.binarioProgrammato, roma.binarioEffettivo)
        // «X» è «da decidere»: il binario arriva, non cambia. Un cambio vero invece si dice.
        assertEquals(listOf(null, "13"), dopo(treno(0, true, fermata("NAPOLI", adesso + 9 * 60_000L, "X")), riga(9434, "21:27", null, "13")).fermate[0].let { listOf(it.binarioProgrammato, it.binarioEffettivo) })
        // Fra un'ora resta «previsto», a meno che non sia già un altro.
        val tardi = fermata("BOLOGNA", adesso + 60 * 60_000L, "3")
        assertEquals(null, dopo(treno(0, true, tardi), riga(9434, "22:18", null, "3")).fermate[0].binarioEffettivo)
        assertEquals("5", dopo(treno(0, true, tardi), riga(9434, "22:18", null, "5")).fermate[0].binarioEffettivo)
        // Il ritardo: ViaggiaTreno è al minuto, il monitor va di 5 in 5. Vale il monitor solo se ViaggiaTreno non lo sa ancora, o è rimasto indietro.
        val fra9 = fermata("BOLOGNA", adesso + 9 * 60_000L, "19")
        assertEquals(12, dopo(treno(12, false, fra9), riga(9434, "21:27", 5, "19")).ritardo)
        assertEquals(5, dopo(treno(0, true, fra9), riga(9434, "21:27", 5, "19")).ritardo)
        val doveva = fermata("FIRENZE", adesso - 8 * 60_000L, "6")
        assertEquals(10, dopo(treno(2, false, doveva), riga(9434, "21:10", 10, "5")).ritardo)
        // Già partito da lì, o monitor senza binario: non cambia niente. Soppresso sul monitor: lì non passa.
        val partito = treno(3, false, fermata("PADOVA", adesso - 5 * 60_000L, "5", partita = adesso))
        assertEquals(partito, dopo(partito, riga(9434, "21:13", 15, "8")))
        assertEquals("10", dopo(treno(0, true, fermata("FIRENZE", adesso, "10")), riga(9434, "21:18", null, null)).fermate[0].binario)
        assertTrue(dopo(treno(0, true, fra9), riga(9434, "21:27", null, null, soppresso = true)).fermate[0].soppressa)
    }

    @Test
    fun ilTabelloneConfermato() {
        fun r(orarioMs: Long, ritardo: Int, previsto: String?) =
            RigaTabellone(18534, "REG", "REG 18534", "PISA", orarioMs, OraRoma.oraMinuti(orarioMs), ritardo, previsto, null, false, false, "S1", 0L)
        val tardi = InterpreteMonitor.conferma(r(adesso - 9 * 60_000L, 0, "6"), riga(18534, "21:09", 10, "5"), adesso)
        assertEquals(listOf<Any?>(10, "5", true), listOf(tardi.ritardo, tardi.binario, tardi.binarioCambiato))
        assertEquals(12, InterpreteMonitor.conferma(r(adesso + 9 * 60_000L, 12, null), riga(18534, "21:27", 5, null), adesso).ritardo)
    }

    /** Cinque minuti in anticipo a quattro dalla partenza: è ancora in stazione, non è sparito, e parte alla sua ora. */
    @Test
    fun unTrenoInAnticipoAspetta() {
        val fra4 = adesso + 4 * 60_000L
        val r = RigaTabellone(9592, "FR", "FR 9592", "MILANO", fra4, OraRoma.oraMinuti(fra4), -5, "17", null, false, false, "S1", 0L)
        assertEquals(fra4, r.previstoMs)
        assertEquals(listOf(fra4, fra4, fra4 + 5 * 60_000L), listOf(-5, null, 5).map { partenzaPrevista(fra4, it) })
        assertEquals(fra4, Seguito.partenzaStimata(treno(-5, false, fermata("BOLOGNA", fra4, "17")), null))
    }

    /** Lo stesso treno, −2 minuti: si legge «−2′» dappertutto, con la partenza alla sua ora. */
    @Test
    fun ilRitardoNegativoSiScrive() {
        assertEquals(listOf("+5′", "0′", "−2′"), listOf(5, 0, -2).map(TestoRitardo::numero))
        assertEquals(listOf("+5 min", "in orario", "−2 min"), listOf(5, 0, -2).map(TestoRitardo::inMinuti))
        assertEquals(
            listOf("5 minuti di ritardo", "1 minuto di ritardo", "in orario", "1 minuto di anticipo", "2 minuti di anticipo"),
            listOf(5, 1, 0, -1, -2).map(TestoRitardo::aParole),
        )
        val parte = adesso + 60 * 60_000L
        val tappa = Tappa("Milano Porta Garibaldi", "Roma Ostiense", parte, parte + 8 * 3_600_000L, "22:18", "6:18", "ICN", "InterCityNotte", 797)
        val treno = ProssimoTreno(Soluzione(tappa.origine, tappa.destinazione, parte, tappa.arrivoMs, "22:18", "6:18", "8 h", listOf(tappa), null, ""), -2, false, "14")
        val corsa = LeTuePartenze.corsa(treno, null, emptyMap(), emptySet())
        assertEquals(listOf<Any?>(-2, false, null), listOf(corsa.ritardo, corsa.storico, corsa.parteAlle))
        val voce = FrasiVoce.ritardo(Tratta("t", Stazione("S1", "Milano Porta Garibaldi"), Stazione("S2", "Roma Ostiense")), listOf(treno), adesso, null)
        assertTrue("Ha 2 minuti di anticipo: parte alle 22:18." in voce.frase, voce.frase)
        assertTrue(voce.breve.endsWith("−2′"), voce.breve)
    }

    @Test
    fun iNomiAbbreviati() {
        val nomi = mapOf("FIRENZE SANTA MARIA NOVELLA" to 1, "FIRENZE STATUTO" to 2, "S.GIOVANNI VALDARNO" to 3, "MILANO CENTRALE" to 4)
        assertEquals(listOf(1, 3, 4, null), listOf("Firenze S. M. Novella", "San Giovanni Valdarno", "Milano Centrale", "Firenze Rifredi").map { InterpreteMonitor.abbreviato(it, nomi) })
    }

    /** ViaggiaTreno fermo: ritardo e binario arrivano dal monitor, con una pagina sola per tutti i treni della stazione. */
    @Test
    fun senzaViaggiaTrenoBastaIlMonitor() = runTest { withContext(Dispatchers.Default) {  // Il monitor ha un tempo massimo: serve l'orologio vero.
        SaluteFonti.azzera()
        val ora = adessoMs()
        fun tappa(numero: Int, fra: Int): Tappa {
            val parte = ora + fra * 60_000L
            return Tappa("Bologna Centrale", "Rimini", parte, parte + 60 * 60_000L, OraRoma.oraMinuti(parte), OraRoma.oraMinuti(parte + 60 * 60_000L), "REG", "Regionale", numero)
        }
        fun htmlRiga(t: Tappa, ritardo: String, binario: String) = """<tr id="${t.numero}" name="treno"><td id="RTreno">${t.numero}</td><td id="RStazione"><div>ANCONA</div></td>
            <td id="ROrario">${t.partenza}</td><td id="RRitardo" aria-label="Nessuno">$ritardo</td><td id="RBinario"><div> $binario </div></td></tr>"""
        val (uno, due, tre) = listOf(tappa(101, 10), tappa(102, 50), tappa(103, 20))
        var pagine = 0
        var acceso = true
        val client = HttpClient(MockEngine { r ->
            val u = r.url.toString()
            when {
                "viaggiatreno" in u || !acceso -> respond("", HttpStatusCode.InternalServerError)
                "/Home" in u -> respond("""<option value="7">BOLOGNA CENTRALE</option>""", HttpStatusCode.OK)
                else -> respond(htmlRiga(uno, "15", "6") + htmlRiga(due, "", "3"), HttpStatusCode.OK).also { pagine++ }
            }
        })
        val vt = ViaggiaTreno(client, null, null, MonitorRfi(client))
        val a = assertNotNull(vt.andamentoDellaTappa(uno))
        assertEquals(listOf<Any?>(15, "6", true), listOf(a.ritardo, a.fermate[0].binario, a.ritardoNoto))
        fun soluzione(t: Tappa) = Soluzione(t.origine, t.destinazione, t.partenzaMs, t.arrivoMs, t.partenza, t.arrivo, "1 h", listOf(t), null, "")
        val vive = Risultati.arricchisci(vt, null, listOf(uno, due, tre).map(::soluzione)).map { it.tratti[0] }
        // Il 102 sul monitor non ha ritardi: prima della partenza non si promette che è puntuale. Il 103 non c'è.
        assertEquals(listOf(15, null, null), vive.map { it.ritardoPartenza })
        assertEquals(listOf("6", "3", null), vive.map { it.binarioPartenza })
        assertEquals(1, pagine)
        assertTrue(SaluteFonti.conRitardi(adessoMs()))
        // Se non risponde nemmeno il monitor lo si dice: gli orari di lefrecce.it ci sono, i ritardi no.
        SaluteFonti.azzera()
        acceso = false
        val spento = ViaggiaTreno(client, null, null, MonitorRfi(client))
        assertTrue(runCatching { spento.andamentoDellaTappa(uno) }.isFailure)
        SaluteFonti.segna(SaluteFonti.LEFRECCE, true)
        assertTrue(!SaluteFonti.vivi(adesso) && "non disponibili" in SaluteFonti.aggiornati(adesso, breve = true), SaluteFonti.aggiornati(adesso, breve = true))
        SaluteFonti.segna(SaluteFonti.VIAGGIATRENO, true)
        assertEquals("Tempo reale · aggiornati alle 21:18", SaluteFonti.aggiornati(adesso, breve = true))
        SaluteFonti.azzera()
    } }
}
