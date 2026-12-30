package it.miotreno.core

import it.miotreno.core.linee.FermataLinea
import it.miotreno.core.linee.Finestrino
import it.miotreno.core.linee.GenereLuogo
import it.miotreno.core.linee.Linee
import it.miotreno.core.linee.ViaggioVisto
import it.miotreno.core.orario.Orario
import it.miotreno.core.testi.Lingua
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * «Dal finestrino» sulle linee vere, quando la CI le ha messe accanto all'orario: da che parte stanno il mare, i laghi e i monti si sa dalla carta
 * geografica, e i treni che a Firenze o a Roma cambiano verso devono cambiare lato.
 */
class LineeVereTest {
    private fun file(nome: String) = listOf("../androidApp/src/main/assets/orario/$nome", "androidApp/src/main/assets/orario/$nome").map(::File).firstOrNull { it.exists() }
    private val linee by lazy { file("linee.bin")?.let { Linee.leggi(it.readBytes()) } }
    private val orario by lazy { file("orario.bin")?.let { Orario.leggi(it.readBytes()) } }

    /** Il treno più vicino a mezzogiorno fra due stazioni, con una di queste sigle. */
    private fun viaggio(da: String, a: String, vararg sigle: String): ViaggioVisto? {
        val o = orario ?: return null
        val l = linee ?: return null
        fun nodi(nome: String) = o.nodi.indices.filter { o.nodi[it].nome.equals(nome, true) }.toSet()
        val partenze = nodi(da)
        val arrivi = nodi(a)
        val treno = (0 until o.corse).filter { !o.bus(it) && o.sigla(it) in sigle }.mapNotNull { k ->
            val fermate = o.corsaPrima[k] until o.corsaPrima[k] + o.corsaFermate[k]
            val i = fermate.firstOrNull { o.fermataNodo[it] in partenze } ?: return@mapNotNull null
            val j = fermate.firstOrNull { it > i && o.fermataNodo[it] in arrivi } ?: return@mapNotNull null
            Triple(k, i, j)
        }.minByOrNull { abs(o.fermataPartenza[it.second] - 720) } ?: return null
        val giorno = o.primoGiorno + 3
        return Finestrino.calcola(l, o.sigla(treno.first), (treno.second..treno.third).map { i ->
            val n = o.nodi[o.fermataNodo[i]]
            FermataLinea(n.codice, n.nome, Orario.istante(giorno, o.fermataArrivo[i]), Orario.istante(giorno, o.fermataPartenza[i]))
        })
    }

    @Test
    fun ilMareDallaParteGiusta() {
        if (linee == null || orario == null) return
        // Verso sud l'Adriatico è a sinistra, verso nord a destra; il Tirreno al contrario.
        for ((da, a, destra) in listOf(
            Triple("Ancona", "Pescara Centrale", false), Triple("Pescara Centrale", "Ancona", true), Triple("Genova Piazza Principe", "La Spezia Centrale", true),
            Triple("Grosseto", "Livorno Centrale", false), Triple("Messina Centrale", "Catania Centrale", false), Triple("Messina Centrale", "Palermo Centrale", true),
        )) {
            val v = viaggio(da, a, "REG", "RV", "IC", "FR", "FA", "FB") ?: continue
            println("$da → $a: mare a sinistra ${v.sinistra.minutiMare}', a destra ${v.destra.minutiMare}', gallerie ${v.gallerie.size}")
            val giusta = if (destra) v.destra else v.sinistra
            val altra = if (destra) v.sinistra else v.destra
            assertTrue(giusta.minutiMare > 10, "$da → $a: il mare dalla parte giusta per ${giusta.minutiMare} minuti")
            assertTrue(altra.minutiMare < giusta.minutiMare / 4, "$da → $a: il mare dalla parte sbagliata per ${altra.minutiMare} minuti")
            assertEquals(destra, v.latoVista, "$da → $a")
        }
    }

    @Test
    fun trasimenoEAssisi() {
        val v = viaggio("Terontola-Cortona", "Foligno", "REG", "RV") ?: return
        assertTrue(v.destra.cose.any { it.luogo.genere == GenereLuogo.LAGO }, "il Trasimeno è a destra")
        assertTrue(v.sinistra.cose.any { it.luogo.nome(Lingua.IT).contains("Assisi") }, "Assisi è a sinistra")
    }

    @Test
    fun aFirenzeSiCambiaVerso() {
        val v = viaggio("Roma Termini", "Milano Centrale", "FR") ?: return
        println("Roma → Milano: inversioni ${v.inversioni.map { it.stazione }}, gallerie ${v.gallerie.size} per ${v.gallerie.sumOf { it.metri } / 1000} km")
        assertTrue(v.gallerie.sumOf { it.metri } > 60_000, "fra Firenze e Bologna sono quasi tutte gallerie")
        println("  le più lunghe: " + v.gallerie.sortedByDescending { it.metri }.take(5).joinToString { "${it.metri / 100 / 10.0} km (${it.quante})" })
        // La più lunga d'Italia è quella di Vaglia, 18,7 km: oltre, sono più gallerie di seguito, e va detto.
        assertTrue(v.gallerie.none { it.quante == 1 && it.metri > 19_500 }, "${v.gallerie.filter { it.quante == 1 }.maxOf { it.metri }} metri in una galleria sola")
    }

    /** Tutti i treni di un giorno, messi sulle linee: (sigla, numero, fermate, quello che si vede). */
    private fun tutti(o: Orario, l: Linee): Sequence<Triple<String, List<FermataLinea>, ViaggioVisto>> {
        val g = o.primoGiorno + 7
        return (0 until o.corse).asSequence().filter { !o.bus(it) && o.attiva(it, g) }.mapNotNull { k ->
            val fermate = (o.corsaPrima[k] until o.corsaPrima[k] + o.corsaFermate[k]).map { i ->
                val n = o.nodi[o.fermataNodo[i]]
                FermataLinea(n.codice, n.nome, Orario.istante(g, o.fermataArrivo[i]), Orario.istante(g, o.fermataPartenza[i]))
            }
            Finestrino.calcola(l, o.sigla(k), fermate)?.let { Triple("${o.sigla(k)} ${o.numero(k)}", fermate, it) }
        }
    }

    @Test
    fun siInverteDoveSiInverteDavvero() {
        val o = orario ?: return
        val l = linee ?: return
        val inversioni = HashMap<String, Int>()
        val arrivi = HashMap<String, HashMap<Int, Int>>()
        val strane = HashMap<String, String>()
        for ((treno, fermate, v) in tutti(o, l)) {
            for (i in v.inversioni) {
                inversioni.merge(i.stazione, 1, Int::plus)
                val sosta = fermate.first { it.nome == i.stazione && it.partenzaMs == i.quandoMs }.sostaMs / 60_000
                // In uno, due o tre minuti nessuno porta il banco di guida dall'altra parte: o la strada è sbagliata, o lo è il posto della stazione.
                if (sosta in 1..3) strane.getOrPut(i.stazione) { "$treno in $sosta minuti" }
            }
            v.rottaArrivo?.let { r -> arrivi.getOrPut(fermate.last().nome) { HashMap() }.merge(r, 1, Int::plus) }
        }
        // Una stazione nuova messa male in un orario appena pubblicato si scrive; se sono tante si è rotto qualcosa.
        if (strane.isNotEmpty()) println("inversioni troppo rapide: $strane")
        assertTrue(strane.size <= 3, "inversioni troppo rapide: $strane")
        println("inversioni: " + inversioni.entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" })
        for (s in listOf("Firenze S. M. Novella", "Roma Termini", "Napoli Centrale", "Milano Centrale")) assertTrue((inversioni[s] ?: 0) > 20, "a $s si inverte: ${inversioni[s]} treni")
        // In una stazione di testa si arriva da una parte sola.
        for (s in listOf("Torino Porta Nuova", "Milano Centrale", "Roma Termini", "Firenze S. M. Novella", "Venezia S. Lucia")) {
            val rotte = arrivi[s].orEmpty().keys
            println("$s: arrivi da ${arrivi[s]}")
            for (x in rotte) for (y in rotte) assertTrue(abs(x - y).let { minOf(it, 256 - it) } < 64, "a $s si arriva da $x e da $y")
        }
    }

    @Test
    fun aPisaSiTiraDritto() {
        val v = viaggio("Viareggio", "Livorno Centrale", "IC", "FB", "REG", "RV") ?: return
        assertTrue(v.inversioni.isEmpty(), "Viareggio → Livorno inverte a ${v.inversioni.map { it.stazione }}")
        // Da Ventimiglia a Roma il mare è sempre a destra, anche dopo Pisa.
        viaggio("Ventimiglia", "Roma Termini", "IC")?.let { assertEquals(true, it.latoVista, "Ventimiglia → Roma: a sinistra ${it.sinistra.punti}, a destra ${it.destra.punti}") }
    }

    @Test
    fun unTrenoNonPassaDallaMetropolitana() {
        // Da Milano Garibaldi si esce da nord e si passa da Lambrate senza invertire: il Garda è a sinistra. Con le gallerie della M2 era a destra.
        val v = viaggio("Milano Porta Garibaldi", "Verona Porta Nuova", "RE", "REG", "RV") ?: return
        assertTrue(v.inversioni.isEmpty(), "inverte a ${v.inversioni.map { it.stazione }}")
        assertTrue(v.sinistra.cose.any { it.luogo.genere == GenereLuogo.LAGO }, "il Garda è a sinistra")
    }

    @Test
    fun iDatiCiSono() {
        // Su GitHub le prove sui dati veri non devono saltare in silenzio.
        if (System.getenv("GITHUB_ACTIONS") == "true") assertTrue(linee != null && orario != null, "orario.bin o linee.bin non sono stati scaricati: vedi il passo «Orario sul telefono»")
    }

    @Test
    fun leLineeSonoTutte() {
        val l = linee ?: return
        assertTrue(l.metriTotali > 15_000_000L, "${l.metriTotali / 1000} km di linee")
        assertNotNull(l.percorso("S08409", "S01700", true), "Roma–Milano")
        assertTrue(l.conosce("S00219") && l.conosce("S11119") && l.conosce("S12009"), "Torino, Bari e Palermo")
    }
}
