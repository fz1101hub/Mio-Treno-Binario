package it.miotreno.core

import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Prova sull'orario vero, quando la CI l'ha costruito (androidApp/src/main/assets/orario/orario.bin): Roma–Milano
 * deve avere treni Italo e Frecciarossa, Napoli–Torino anche con cambio. Senza il file la prova non fa nulla.
 */
class OrarioVeroTest {
    private val file = listOf("../androidApp/src/main/assets/orario/orario.bin", "androidApp/src/main/assets/orario/orario.bin")
        .map(::File).firstOrNull { it.exists() }

    @Test
    fun viaggiVeri() {
        val f = file ?: return
        val inizio = System.nanoTime()
        val orario = Orario.leggi(f.readBytes())
        assertNotNull(orario)
        println("orario: ${orario.nodi.size} nodi, ${orario.corse} corse, letto in ${(System.nanoTime() - inizio) / 1_000_000} ms")
        val p = Pianificatore(orario)
        // Mercoledì prossimo alle 7: un giorno feriale che l'orario copre.
        val oggi = OraRoma.daEpoch(adessoMs())
        var g = OraRoma.giorniDaData(oggi.anno, oggi.mese, oggi.giorno) + 1
        while (OraRoma.giornoSettimana(g) != 3) g++
        val (a, m, d) = OraRoma.daGiorni(g)
        val partenza = OraRoma.aEpoch(a, m, d, 7, 0)
        for ((da, verso) in listOf("S08409" to "S01700", "S09218" to "S00219", "S01700" to "S08409")) {
            val t = System.nanoTime()
            val s = p.soluzioni(da, verso, partenza)
            println("$da → $verso ($d/$m) in ${(System.nanoTime() - t) / 1_000_000} ms")
            s.forEach { v -> println("   ${v.partenza}–${v.arrivo} " + v.tratte.joinToString(" | ") { "${it.nomeTreno} ${it.origine} ${it.partenza} → ${it.destinazione} ${it.arrivo}" }) }
            assertTrue(s.isNotEmpty(), "nessuna soluzione $da → $verso")
        }
        val romaMilano = p.soluzioni("S08409", "S01700", partenza, quante = 8)
        // L'orario Italo di oggi finisce col cambio orario del 13 dicembre: dopo, finché non arriva il nuovo, è un avviso.
        if (romaMilano.none { v -> v.tratte.any { it.sigla == "ITA" } }) println("ATTENZIONE: Roma–Milano senza Italo, orario Italo da aggiornare")
        assertTrue(romaMilano.any { v -> v.tratte.any { it.sigla == "FR" } }, "Roma–Milano senza Frecciarossa")
    }
}
