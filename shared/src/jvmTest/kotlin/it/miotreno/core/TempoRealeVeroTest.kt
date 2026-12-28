package it.miotreno.core

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.orario.Orario
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import java.io.File
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * L'orario sul telefono contro le fonti dal vivo, quando la CI l'ha costruito: quali treni diretti lefrecce.it ha e l'orario no, e
 * viceversa. Serve a decidere a chi credere (sempre al vivo); non fa fallire niente, si legge nel rapporto.
 */
class TempoRealeVeroTest {
    private val file = listOf("../androidApp/src/main/assets/orario/orario.bin", "androidApp/src/main/assets/orario/orario.bin")
        .map(::File).firstOrNull { it.exists() }

    private val tratte = listOf(
        "Modena–Bologna" to ("S05032" to "S05043"),
        "Rimini–Bologna" to ("S05071" to "S05043"),
        "Porretta–Bologna" to ("S05110" to "S05043"),
        "Vignola–Bologna" to ("S05978" to "S05043"),
        "Reggio Emilia–Sassuolo Radici" to ("S05023" to "S05194"),
        "Ferrara–Bologna" to ("S05712" to "S05043"),
        "Milano Centrale–Piacenza" to ("S01700" to "S05000"),
        "Firenze SMN–Prato" to ("S06421" to "S06416"),
        "Torino PN–Asti" to ("S00219" to "S00462"),
        "Napoli C.le–Caserta" to ("S09218" to "S09211"),
        "Roma Termini–Orte" to ("S08409" to "S08209"),
        "Mestre–Padova" to ("S02589" to "S02581"),
    )

    @Test
    fun chiHaPiuTreni() = runBlocking {
        val orario = file?.let { Orario.leggi(it.readBytes()) } ?: return@runBlocking
        val leFrecce = LeFrecce()
        val viaggiaTreno = ViaggiaTreno()
        val adesso = adessoMs()
        val domani = OraRoma.daEpoch(adesso + 86_400_000L).let { OraRoma.aEpoch(it.anno, it.mese, it.giorno, 7, 0) }
        for ((nome, coppia) in tratte) for ((quando, ms) in listOf("oggi" to adesso, "domani" to domani)) {
            val (da, a) = coppia
            val nomi = listOf(da, a).map { c -> orario.nodo(c)?.let { orario.nodi[it].nome } }
            val vendute = try {
                leFrecce.soluzioni(LeFrecce.idDaCodice(da)!!, LeFrecce.idDaCodice(a)!!, ms)
            } catch (e: Exception) {
                println("$nome $quando $nomi: lefrecce ${e.message}")
                continue
            }
            val fine = vendute.maxOfOrNull { it.partenzaMs } ?: continue
            val diretti = vendute.filter { it.tratte.size == 1 }
            val salvati = orario.diretti(da, a, ms, fine)
            val numeri = diretti.mapNotNull { it.tratte[0].numero }.toSet()
            val soloSalvati = salvati.filter { it.tratte[0].numero !in numeri }
            val soloVivi = diretti.filter { v -> salvati.none { it.tratte[0].numero == v.tratte[0].numero } }
            println("$nome $quando $nomi: lefrecce ${vendute.size} viaggi, ${diretti.size} diretti fino alle ${OraRoma.oraMinuti(fine)}; orario ${salvati.size}")
            for (s in soloSalvati) {
                val t = s.tratte[0]
                val vivo = if (quando == "oggi") runCatching { t.numero?.let { viaggiaTreno.cercaTreno(it).size } }.getOrElse { -1 } else null
                println("   solo orario: ${t.sigla} ${t.numero} ${t.partenza}–${t.arrivo} su ViaggiaTreno: $vivo")
            }
            for (s in soloVivi) s.tratte[0].let { println("   solo lefrecce: ${it.sigla} ${it.numero} ${it.partenza}–${it.arrivo}") }
            // I ritardi arrivano anche per questi treni?
            if (quando == "oggi") salvati.take(3).forEach { s ->
                val v = runCatching { viaggiaTreno.andamentoDellaTappa(s.tratte[0]) }.getOrNull()
                println("   dal vivo ${s.tratte[0].numero}: ${v?.let { "ritardo ${it.ritardo}, ${it.fermate.size} fermate, ${it.statoTesto()}" } ?: "niente"}")
            }
        }
    }

    private fun it.miotreno.core.modello.Andamento.statoTesto() = if (soppresso) "soppresso" else if (ritardoNoto) "in viaggio" else "non partito"
}
