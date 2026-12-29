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

    @Test
    fun leLineeSonoTutte() {
        val l = linee ?: return
        assertTrue(l.metriTotali > 15_000_000L, "${l.metriTotali / 1000} km di linee")
        assertNotNull(l.percorso("S08409", "S01700", true), "Roma–Milano")
        assertTrue(l.conosce("S00219") && l.conosce("S11119") && l.conosce("S12009"), "Torino, Bari e Palermo")
    }
}
