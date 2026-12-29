package it.miotreno.core

import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.http.encodedPath
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.fonti.creaClientHttp
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.schermate.Preferiti
import it.miotreno.core.schermate.RicercaSoluzioni
import it.miotreno.core.schermate.SostaViaggio
import it.miotreno.core.schermate.rigaDa
import it.miotreno.core.sempre.SceltaSempre
import it.miotreno.core.sempre.TrenoDiSempre
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking

/** I viaggi con una tappa e «Il treno di sempre» con i dati veri di adesso, quando le fonti rispondono. */
class QuattroVeroTest {
    @BeforeTest
    fun prima() {
        val o = listOf("../androidApp/src/main/assets/orario/orario.bin", "androidApp/src/main/assets/orario/orario.bin")
            .map(::File).firstOrNull { it.exists() }?.let { Orario.leggi(it.readBytes()) } ?: return
        val p = Pianificatore(o)
        ProssimiTreni.calcolo = object : CalcoloSulTelefono {
            override val orario: Orario get() = o
            override fun soluzioni(da: String, a: String, partenzaMs: Long) = p.soluzioni(da, a, partenzaMs, quante = 8)
        }
    }

    @AfterTest
    fun dopo() {
        ProssimiTreni.calcolo = null
    }

    @Test
    fun conUnaTappa() = runBlocking {
        val domani = OraRoma.daEpoch(adessoMs() + 86_400_000L)
        val leFrecce = LeFrecce()
        for ((nomi, codici, minuti) in listOf(
            Triple(listOf("ROMA TERMINI", "BOLOGNA CENTRALE", "MILANO CENTRALE"), listOf("S08409", "S05043", "S01700"), 180),
            Triple(listOf("ROMA TERMINI", "BOLOGNA CENTRALE", "MILANO CENTRALE"), listOf("S08409", "S05043", "S01700"), 0),
            Triple(listOf("NAPOLI CENTRALE", "FORMIA-GAETA", "ROMA TERMINI"), listOf("S09218", "S08506", "S08409"), 120),
        )) {
            val (da, via, a) = nomi.zip(codici).map { (n, c) -> Stazione(c, n) }
            val inizio = System.nanoTime()
            val r = RicercaSoluzioni(leFrecce, ViaggiaTreno())
            val quando = OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, 9, 0)
            val riuscita = runCatching { r.cercaVia(da, SostaViaggio(via, minuti), a, quando, null) }.getOrElse { println("${nomi[0]}: ${it.message}"); false }
            if (!riuscita) continue
            val primi = r.soluzioni.size
            println("${nomi.joinToString(" → ")}, $minuti min, in ${"%.1f".format((System.nanoTime() - inizio) / 1e9)} s:")
            r.altre(emptyList(), null)
            println("   $primi viaggi, ${r.soluzioni.size} con quelli dopo")
            r.soluzioni.forEach { v -> rigaDa(v, false).let { println("   ${it.parte}–${it.arriva} ${it.treni} · ${it.durata} · ${it.cambi} · ${it.nota} · ${it.prezzo}") } }
            assertTrue(primi > 0, "nessun viaggio")
            assertEquals(r.soluzioni.size, r.soluzioni.map { v -> v.soluzione.partenzaMs to v.soluzione.tratte.map { it.numero } }.distinct().size)
            for (v in r.soluzioni) {
                val i = v.soluzione.sosta ?: continue
                val ferma = (v.soluzione.tratte[i].partenzaMs - v.soluzione.tratte[i - 1].arrivoMs) / 60_000L
                assertTrue(ferma >= minuti, "solo $ferma minuti")
            }
        }
    }

    /** Quanto ci mettono i pezzi di una ricerca: per capire dove va il tempo di un viaggio con una tappa. */
    @Test
    fun quantoCiMette() = runBlocking {
        val leFrecce = LeFrecce()
        val vt = ViaggiaTreno()
        val roma = Stazione("S08409", "ROMA TERMINI")
        val bologna = Stazione("S05043", "BOLOGNA CENTRALE")
        val milano = Stazione("S01700", "MILANO CENTRALE")
        val domani = OraRoma.daEpoch(adessoMs() + 86_400_000L)
        val quando = OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, 9, 0)
        suspend fun <T> tempo(nome: String, fai: suspend () -> T): T? {
            val inizio = System.nanoTime()
            val esito = runCatching { fai() }
            println("$nome: ${"%.1f".format((System.nanoTime() - inizio) / 1e9)} s${esito.exceptionOrNull()?.let { " (${it.message})" } ?: ""}")
            return esito.getOrNull()
        }
        val ids = tempo("tre stazioni") { listOf(roma, bologna, milano).map { leFrecce.idDi(it)!! } } ?: return@runBlocking
        val prime = tempo("lefrecce Roma-Bologna") { leFrecce.soluzioni(ids[0], ids[1], quando) }.orEmpty()
        tempo("lefrecce Bologna-Milano, due pagine insieme") {
            coroutineScope { listOf(4, 5).map { h -> async { leFrecce.soluzioni(ids[1], ids[2], quando + h * 3_600_000L) } }.awaitAll() }
        }
        tempo("telefono") { ProssimiTreni.calcolo?.soluzioni(roma.codice, bologna.codice, quando) }
        tempo("ritardi di ${prime.size} viaggi") { Risultati.arricchisci(vt, null, prime) }
        tempo("ricerca normale Roma-Milano") { RicercaSoluzioni(leFrecce, vt).cerca(roma, milano, quando, ProssimiTreni.calcolo?.soluzioni(roma.codice, milano.codice, quando).orEmpty(), null) }
        // Le richieste di un viaggio con una tappa, una per una: quando partono e quando arriva la risposta.
        var zero = System.nanoTime()
        fun adesso() = "%.1f".format((System.nanoTime() - zero) / 1e9)
        fun spiato(nome: String) = creaClientHttp().also { c ->
            c.plugin(HttpSend).intercept { r ->
                val parte = adesso()
                execute(r).also { println("   $nome $parte → ${adesso()} ${it.response.status.value} ${r.url.encodedPath.takeLast(50)}") }
            }
        }
        val r = RicercaSoluzioni(LeFrecce(spiato("lefrecce")), ViaggiaTreno(spiato("viaggiatreno")))
        zero = System.nanoTime()
        tempo("con una tappa") { r.cercaVia(roma, SostaViaggio(bologna, 180), milano, quando, null) }
        Unit
    }

    /** I treni che partono fra poco, come se fossero tutti preferiti: chi è in ritardo si dice, chi è a posto no. */
    @Test
    fun trenoDiSempre() = runBlocking {
        val viaggiaTreno = ViaggiaTreno()
        val leFrecce = LeFrecce()
        val tutti = SceltaSempre(giorni = (1..7).toSet())
        var falsi = 0
        var guardati = 0
        for ((codice, nome) in listOf("S08409" to "ROMA TERMINI", "S01700" to "MILANO CENTRALE", "S05043" to "BOLOGNA CENTRALE", "S09218" to "NAPOLI CENTRALE")) {
            val adesso = adessoMs()
            val righe = runCatching { viaggiaTreno.tabellone(TipoTabellone.PARTENZE, codice, adesso) }.getOrElse { println("$nome: ${it.message}"); emptyList() }
                .filter { it.orarioMs in adesso + 3 * 60_000L..adesso + 34 * 60_000L && it.categoria !in ViaggiaTreno.SENZA_VIAGGIATRENO }.take(12)
            if (righe.isEmpty()) continue
            val da = Stazione(codice, nome)
            val preferiti = righe.map { TrenoPreferito(it.numero, it.sigla.replace(Regex("\\s+"), " "), OraRoma.oraMinuti(it.orarioMs), da, null) }
            val scelta = tutti.copy(treni = preferiti.map { it.numero }.toSet())
            val inizio = System.nanoTime()
            val esito = TrenoDiSempre.controlla(viaggiaTreno, leFrecce, preferiti, scelta, null, null, adesso)
            // Le Frecce hanno la loro sigla anche nell'andamento.
            println("$nome, sigle: " + righe.take(6).map { r -> "${r.sigla} = «${runCatching { viaggiaTreno.andamento(r.codiceOrigine, r.numero, r.dataPartenzaMs).categoria }.getOrNull()}»" })
            println("$nome: ${righe.size} treni in ${(System.nanoTime() - inizio) / 1_000_000} ms, ${esito.avvisi.size} avvisi")
            for (r in righe) {
                val a = esito.avvisi.firstOrNull { it.numero == r.numero }
                println("   ${r.sigla} ${r.orario} per ${r.luogoBello}: ritardo ${r.ritardo}${if (r.soppresso) " SOPPRESSO" else ""}${if (r.nonPartito) " (non partito)" else ""} → ${a?.let { "«${it.titolo}» ${it.testo}" } ?: "niente"}")
                guardati++
                val male = r.ritardo >= 5 || r.soppresso
                if (male && a == null) {
                    // Il tabellone lo dà in ritardo e l'avviso non c'è: che cosa sa ViaggiaTreno del treno?
                    val t = preferiti.first { it.numero == r.numero }
                    println("      ritardo non detto: " + runCatching { Preferiti.andamento(viaggiaTreno, t) }.fold({ x -> "andamento ${x?.ritardo}, non partito ${x?.nonPartito}, visto a ${x?.ultimoRilevamentoLuogo}, da qui ${x?.fermate?.firstOrNull { f -> f.codice == codice }}" }, { e -> "errore ${e.message}" }))
                }
                if (male && a != null) {
                    // Come lo vede chi ha salvato anche dove scende: c'è un treno che arriva prima?
                    val fine = runCatching { Preferiti.andamento(viaggiaTreno, preferiti.first { it.numero == r.numero }) }.getOrNull()?.fermate?.last() ?: continue
                    val t = preferiti.first { it.numero == r.numero }.copy(a = Stazione(fine.codice, fine.nome))
                    TrenoDiSempre.controlla(viaggiaTreno, leFrecce, listOf(t), scelta, null, null, adesso).avvisi.forEach { println("      fino a ${fine.nomeBello}: ${it.testo}") }
                }
                if (a != null && !r.soppresso && r.ritardo < 3) falsi++
            }
            assertTrue(TrenoDiSempre.controlla(viaggiaTreno, leFrecce, preferiti, scelta, null, esito.detti, adesso).avvisi.size <= 1, "si ripete")
        }
        println("Il treno di sempre: $falsi falsi allarmi su $guardati treni")
        assertTrue(falsi * 10 <= guardati, "$falsi falsi allarmi su $guardati treni")
    }
}
