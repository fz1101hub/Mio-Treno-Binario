package it.miotreno.core

import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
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
            println("$nome: ${righe.size} treni in ${(System.nanoTime() - inizio) / 1_000_000} ms, ${esito.avvisi.size} avvisi")
            for (r in righe) {
                val a = esito.avvisi.firstOrNull { it.numero == r.numero }
                println("   ${r.sigla} ${r.orario} per ${r.luogoBello}: ritardo ${r.ritardo}${if (r.soppresso) " SOPPRESSO" else ""}${if (r.nonPartito) " (non partito)" else ""} → ${a?.let { "«${it.titolo}» ${it.testo}" } ?: "niente"}")
                guardati++
                if (a != null && !r.soppresso && r.ritardo < 3) falsi++
            }
            assertTrue(TrenoDiSempre.controlla(viaggiaTreno, leFrecce, preferiti, scelta, null, esito.detti, adesso).avvisi.size <= 1, "si ripete")
        }
        println("Il treno di sempre: $falsi falsi allarmi su $guardati treni")
        assertTrue(falsi * 10 <= guardati, "$falsi falsi allarmi su $guardati treni")
    }
}
