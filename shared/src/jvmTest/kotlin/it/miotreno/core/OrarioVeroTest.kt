package it.miotreno.core

import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.Svizzera
import it.miotreno.core.orario.LineeRegionali
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.schermate.SchedaEstero
import it.miotreno.core.schermate.SchedaRegionali
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Prova sull'orario vero, quando la CI l'ha costruito (androidApp/src/main/assets/orario/orario.bin): Roma–Milano
 * deve avere treni; per le altre tratte (Italo, le ferrovie regionali) stampa le soluzioni, per controllarle a occhio
 * nel rapporto dei test, perché i pack regionali scadono al cambio orario finché non arriva quello nuovo.
 */
class OrarioVeroTest {
    private val file = listOf("../androidApp/src/main/assets/orario/orario.bin", "androidApp/src/main/assets/orario/orario.bin")
        .map(::File).firstOrNull { it.exists() }

    private val tratte = listOf(
        "Roma–Milano" to ("S08409" to "S01700"),
        "Napoli–Torino" to ("S09218" to "S00219"),
        "Milano Cadorna–Como Lago (Trenord)" to ("S01066" to "S01765"),
        "Bolzano–Merano (Alto Adige)" to ("S02026" to "S02216"),
        "Napoli Centrale–Sorrento (EAV)" to ("S09218" to "S09986"),
        "Bari Centrale–Matera (FAL)" to ("S11119" to "NC000969"),
        "Bari Centrale–Ruvo (Ferrotramviaria)" to ("S11119" to "NC001161"),
        "San Severo–Peschici (Gargano)" to ("S11025" to "NC000319"),
        "Arezzo–Stia (TFT)" to ("S06915" to "tft:STIA_22"),
        "Trento–Malè" to ("S02038" to "trentino:2600"),
        "Udine–Villach (Mi.Co.Tra.)" to ("S03026" to "NC000503"),
        "Genova Manin–Casella" to ("NC001831" to "NC001849"),
        "Sassari–Alghero (ARST)" to ("S12807" to "NC000005"),
        "Vignola–Bologna (Trenitalia Tper)" to ("S05978" to "S05043"),
        "Reggio Emilia–Ciano d'Enza (Trenitalia Tper)" to ("S05023" to "S05921"),
        "Milano Centrale–Merano" to ("S01700" to "S02216"),
    )

    @Test
    fun viaggiVeri() {
        val f = file ?: return
        val inizio = System.nanoTime()
        val orario = Orario.leggi(f.readBytes())
        assertNotNull(orario)
        println("orario: ${orario.nodi.size} nodi, ${orario.corse} corse, letto in ${(System.nanoTime() - inizio) / 1_000_000} ms")
        orario.pack.forEach { println("  pack ${it.id}: fino al ${OraRoma.daGiorni(it.ultimoGiorno.toLong())}${if (it.locale) " (del posto)" else ""}") }
        val p = Pianificatore(orario)
        // Il prossimo mercoledì alle 7: un giorno feriale.
        val oggi = OraRoma.daEpoch(adessoMs())
        var g = OraRoma.giorniDaData(oggi.anno, oggi.mese, oggi.giorno) + 1
        while (OraRoma.giornoSettimana(g) != 3) g++
        val (a, m, d) = OraRoma.daGiorni(g)
        val partenza = OraRoma.aEpoch(a, m, d, 7, 0)
        for ((nome, coppia) in tratte) {
            val (da, verso) = coppia
            val t = System.nanoTime()
            val s = p.soluzioni(da, verso, partenza, quante = 4)
            println("$nome ($d/$m) in ${(System.nanoTime() - t) / 1_000_000} ms${if (s.isEmpty()) ": NESSUNA SOLUZIONE" else ""}")
            s.forEach { v ->
                println("   ${v.partenza}–${v.arrivo} " + v.tratte.joinToString(" | ") {
                    (it.piediPrimaMinuti?.let { m -> "a piedi $m' → " } ?: "") +
                        "${it.nomeTreno} ${it.origine} ${it.partenza} → ${it.destinazione} ${it.arrivo}" +
                        (it.piediDopoMinuti?.let { m -> " → a piedi $m'" } ?: "")
                })
            }
        }
        val romaMilano = p.soluzioni("S08409", "S01700", partenza, quante = 8)
        assertTrue(romaMilano.isNotEmpty(), "nessuna soluzione Roma–Milano")
        if (romaMilano.none { v -> v.tratte.any { it.sigla == "ITA" } }) println("ATTENZIONE: Roma–Milano senza Italo, orario Italo da aggiornare")
        println("stazioni «Sorr»: " + orario.cercaStazioni("Sorr", 5).joinToString { "${it.nome} (${it.codice})" })
    }

    /** Le ferrovie regionali: ogni linea del catalogo con i treni di oggi, da controllare a occhio nel rapporto. */
    @Test
    fun lineeRegionali() {
        val f = file ?: return
        val orario = assertNotNull(Orario.leggi(f.readBytes()))
        val adesso = adessoMs()
        val attive = LineeRegionali.attive(orario, adesso)
        for (l in LineeRegionali.TUTTE) {
            if (l !in attive) println("${l.nome}: NESSUN TRENO (nodi ${orario.nodo(l.da)} ${orario.nodo(l.a)})")
            else SchedaRegionali.pagina(orario, l, false, 7, adesso).let { p ->
                println("${p.nome}: ${p.sotto} · ${p.primoUltimo} · ${p.daDove} · " + p.corse.joinToString { "${it.parte}–${it.arriva}" })
            }
        }
        assertTrue(attive.size >= LineeRegionali.TUTTE.size / 2, "troppe linee regionali senza treni")
    }

    /** Il tabellone svizzero vero, se la rete c'è: il formato deve essere quello che l'app sa leggere. */
    @Test
    fun svizzeraVera() = kotlinx.coroutines.runBlocking {
        val t = try {
            Svizzera().partenze("Lugano", 10)
        } catch (e: ErroreFonte) {
            println("Svizzera: ${e.message}")
            return@runBlocking
        }
        println("Svizzera: ${t.stazione}, ${t.partenze.size} treni")
        SchedaEstero.righe(t, adessoMs()).forEach { println("   $it") }
        assertTrue(t.partenze.isNotEmpty())
    }
}
