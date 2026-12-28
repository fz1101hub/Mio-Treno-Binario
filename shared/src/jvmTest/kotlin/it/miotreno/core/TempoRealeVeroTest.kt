package it.miotreno.core

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.MonitorRfi
import it.miotreno.core.fonti.TabelloneCompleto
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.orario.Orario
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * L'orario sul telefono contro lefrecce.it, quando la CI l'ha costruito: gli stessi treni diretti, con gli stessi numeri. Su questo si
 * regge la regola che il tempo reale vince (UnisciSoluzioni): i treni di Trenitalia e di Trenitalia Tper che lefrecce non dà non si
 * mostrano. Il 28 dicembre 2026, su dodici tratte e due giorni, i soli treni in più dell'orario erano di Italo.
 */
class TempoRealeVeroTest {
    private val file = listOf("../androidApp/src/main/assets/orario/orario.bin", "androidApp/src/main/assets/orario/orario.bin")
        .map(::File).firstOrNull { it.exists() }

    private val tratte = listOf(
        "Modena–Bologna" to ("S05032" to "S05043"),
        "Vignola–Bologna" to ("S05978" to "S05043"),
        "Rimini–Bologna" to ("S05071" to "S05043"),
        "Roma Termini–Orte" to ("S08409" to "S08209"),
    )

    /**
     * ViaggiaTreno risponde all'app, anche per i treni di Trenitalia Tper? Dal 25 al 28 dicembre 2026 non rispondeva più (rimandava dall'HTTPS
     * all'HTTP) e nessuna prova se n'era accorta: i ritardi mancavano e basta. Una rete che non va non fa fallire, una risposta diversa sì.
     */
    @Test
    fun viaggiaTrenoRisponde() = runBlocking {
        val viaggiaTreno = ViaggiaTreno()
        val partenze = try {
            viaggiaTreno.tabellone(TipoTabellone.PARTENZE, "S05043", adessoMs())
        } catch (e: Exception) {
            println("Bologna Centrale: ${e.message}")
            assertTrue(" risponde " !in e.message.orEmpty(), e.message)
            return@runBlocking
        }
        println("Bologna Centrale: ${partenze.size} partenze su ViaggiaTreno")
        val orario = file?.let { Orario.leggi(it.readBytes()) } ?: return@runBlocking
        for ((nome, coppia) in tratte.take(3)) for (s in orario.diretti(coppia.first, coppia.second, adessoMs() - 30 * 60_000L, adessoMs() + 90 * 60_000L).take(2)) {
            val a = runCatching { viaggiaTreno.andamentoDellaTappa(s.tratte[0]) }
            println("$nome ${s.tratte[0].numero} delle ${s.tratte[0].partenza}: " + (a.getOrNull()?.let { "${it.fermate.size} fermate, ritardo ${it.ritardo}" } ?: a.exceptionOrNull()?.message ?: "non c'è"))
        }
    }

    /** Ritardi e binari di ViaggiaTreno contro i monitor di stazione di RFI: due fonti ufficiali diverse per lo stesso treno, nello stesso minuto. */
    @Test
    fun ritardiConfermatiDaRfi() = runBlocking {
        val viaggiaTreno = ViaggiaTreno()
        val monitor = MonitorRfi()
        var confrontati = 0
        var vicini = 0
        for ((nome, codice) in listOf(
            "Bologna Centrale" to "S05043", "Milano Centrale" to "S01700", "Roma Termini" to "S08409", "Firenze Santa Maria Novella" to "S06421",
            "Napoli Centrale" to "S09218", "Torino Porta Nuova" to "S00219", "Padova" to "S02581", "Rimini" to "S05071",
        )) {
            val adesso = adessoMs()
            val vt = runCatching { viaggiaTreno.tabelloneConRitardatari(TipoTabellone.PARTENZE, codice) }.getOrElse { println("$nome: ${it.message}"); null } ?: continue
            val rfi = runCatching { monitor.righe(TipoTabellone.PARTENZE, nome) }.getOrElse { println("$nome: ${it.message}"); null } ?: continue
            val coppie = vt.mapNotNull { v -> rfi.firstOrNull { it.numero == v.numero && it.orario.padStart(5, '0') == v.orario.padStart(5, '0') }?.let { v to it } }
            val scarti = coppie.map { (v, r) -> v.ritardo - (r.ritardo ?: 0) }
            val conBinario = coppie.filter { (v, r) -> v.binario != null && r.binario != null }
            println(
                "$nome: ViaggiaTreno ${vt.size}, RFI ${rfi.size}, in tutti e due ${coppie.size}; ritardo uguale ${scarti.count { it == 0 }}, entro 2 minuti ${scarti.count { it in -2..2 }}, " +
                    "entro 5 ${scarti.count { it in -5..5 }}; binario uguale ${conBinario.count { (v, r) -> v.binario == r.binario }} su ${conBinario.size}",
            )
            for ((v, r) in coppie) if (v.ritardo - (r.ritardo ?: 0) !in -5..5 || v.soppresso != r.soppresso || r.binario != null && v.binario != null && v.binario != r.binario) {
                println("   ${v.sigla} delle ${v.orario} (fra ${(v.orarioMs - adesso) / 60_000} min): ViaggiaTreno ${v.ritardo}′ bin. ${v.binarioProgrammato}/${v.binarioEffettivo} sopp. ${v.soppresso}; RFI ${r.ritardo}′ bin. ${r.binario} sopp. ${r.soppresso}")
            }
            val completo = runCatching { TabelloneCompleto.carica(viaggiaTreno, monitor, TipoTabellone.PARTENZE, Stazione(codice, nome), adessoMs()) }.getOrDefault(emptyList())
            val vicine = completo.filter { it.previstoMs <= adesso + 30 * 60_000L }
            println("   nell'app, entro mezz'ora: ${vicine.size} treni, ${vicine.count { it.binario != null }} con il binario, ${vicine.count { it.binarioEffettivo != null }} confermati, " +
                "cambiati: ${vicine.filter { it.binarioCambiato }.map { "${it.sigla} ${it.binarioProgrammato}→${it.binarioEffettivo}" }}")
            confrontati += scarti.size
            vicini += scarti.count { it in -5..5 }
        }
        // I nomi delle stazioni grandi si ritrovano nel monitor? Senza, lì il binario non si conferma.
        file?.let { Orario.leggi(it.readBytes()) }?.let { o ->
            val grandi = o.nodi.filter { it.cambio >= 10 && it.codice.startsWith("S") }
            println("Stazioni grandi che il monitor non ha: " + grandi.filter { runCatching { monitor.luogo(it.nome) }.getOrNull() == null }.map { it.nome } + " su ${grandi.size}")
        }
        println("In tutto $confrontati treni, $vicini con lo stesso ritardo (entro 5 minuti)")
        assertTrue(confrontati < 30 || vicini * 10 >= confrontati * 8, "ViaggiaTreno e RFI dicono ritardi diversi: $vicini su $confrontati")
    }

    @Test
    fun gliStessiTreniDiLefrecce() = runBlocking {
        val orario = file?.let { Orario.leggi(it.readBytes()) } ?: return@runBlocking
        val leFrecce = LeFrecce()
        val domani = OraRoma.daEpoch(adessoMs() + 86_400_000L).let { OraRoma.aEpoch(it.anno, it.mese, it.giorno, 7, 0) }
        var vivi = 0
        var uguali = 0
        for ((nome, coppia) in tratte) {
            val (da, a) = coppia
            val vendute = try {
                leFrecce.soluzioni(LeFrecce.idDaCodice(da)!!, LeFrecce.idDaCodice(a)!!, domani)
            } catch (e: Exception) {
                println("$nome: ${e.message}")
                continue
            }
            val fine = vendute.maxOfOrNull { it.partenzaMs } ?: continue
            val dalVivo = vendute.filter { it.tratte.size == 1 }.map { it.tratte[0] }
            val salvati = orario.diretti(da, a, domani, fine).map { it.tratte[0] }
            println("$nome: ${dalVivo.size} treni diretti su lefrecce, ${salvati.size} nell'orario")
            val numeri = salvati.map { it.numero }
            val ore = dalVivo.map { it.numero to it.partenza }
            salvati.filter { (it.numero to it.partenza) !in ore }.forEach { println("   solo nell'orario: ${it.nomeTreno} ${it.partenza}–${it.arrivo}") }
            dalVivo.filter { it.numero !in numeri }.forEach { println("   solo su lefrecce: ${it.nomeTreno} ${it.partenza}–${it.arrivo}") }
            vivi += dalVivo.size
            uguali += dalVivo.count { it.numero in numeri }
        }
        // Le fermate piccole di Tper, senza codice di ViaggiaTreno, su lefrecce si trovano per nome.
        for (codice in listOf("NC000372", "NC000685")) orario.nodo(codice)?.let { orario.nodi[it] }?.let { n ->
            println("${n.nome}: " + runCatching { leFrecce.idDi(Stazione(n.codice, n.nome)) }.getOrElse { it.message })
        }
        // Qualche giorno di lavori può cambiare molto: metà è già un orario che non è più quello.
        assertTrue(vivi < 10 || uguali * 2 >= vivi, "lefrecce ha $vivi treni diretti, l'orario ne conosce $uguali: va guardato")
    }
}
