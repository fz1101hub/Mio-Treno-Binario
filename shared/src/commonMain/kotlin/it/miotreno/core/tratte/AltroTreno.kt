package it.miotreno.core.tratte

import it.miotreno.core.fonti.Francia
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/**
 * Con il biglietto di un treno si può salire su un altro? Su Frecce, Intercity e Italo no: il biglietto vale per quel treno e quel posto, e
 * chi sale su un altro è senza biglietto (la tariffa Base di Trenitalia lo permette pagando, le altre no). Diventa un diritto se il treno è
 * soppresso o ha almeno un'ora di ritardo (Regolamento UE 2021/782): lo sistema l'impresa, sui suoi treni. Sui regionali l'abbonamento e il
 * biglietto di carta valgono anche per il treno dopo; quello digitale solo per il treno scelto, ma l'ora si cambia fino alla partenza.
 *
 * Ogni proposta di un altro treno passa da qui: «Piano B», il treno di sempre, il riepilogo, la sveglia, le coincidenze perse.
 */
object AltroTreno {
    /** Minuti di ritardo da cui chi ha un posto prenotato può chiedere di cambiare treno. */
    const val RITARDO_PRENOTATI = 60

    private enum class Impresa { REGIONALI, TRENITALIA, ITALO, FRANCIA }

    private fun impresa(t: Tappa): Impresa = when {
        t.sigla in Francia.SIGLE -> Impresa.FRANCIA
        else -> when (PreferenzeViaggio.tipoDi(t)) {
            TipoPreferenza.ITALO -> Impresa.ITALO
            TipoPreferenza.FRECCE, TipoPreferenza.INTERCITY, TipoPreferenza.NOTTE -> Impresa.TRENITALIA
            TipoPreferenza.REGIONALI, TipoPreferenza.BUS -> Impresa.REGIONALI
        }
    }

    /** Un treno di cui si sa solo la [sigla] («FR», «REG 3214»). */
    fun tappa(sigla: String): Tappa = sigla.trim().substringBefore(' ').let { Tappa("", "", 0L, 0L, "", "", it, NomiTreni.lungo(it), null) }

    /** Il biglietto vale solo per quel treno. */
    fun prenotato(tratte: List<Tappa>): Boolean = tratte.any { impresa(it) != Impresa.REGIONALI }

    /** Da quanti minuti di ritardo si può proporre un altro treno: [regionali] se il biglietto lo permette, un'ora se no. */
    fun soglia(mie: List<Tappa>, regionali: Int): Int = if (prenotato(mie)) maxOf(RITARDO_PRENOTATI, regionali) else regionali

    /** Come [soglia], ma con una Base o una Flex si cambia treno da soli: non serve aspettare l'ora di ritardo. */
    fun soglia(mie: List<Tappa>, regionali: Int, tariffa: Tariffa?, partenzaMs: Long, adessoMs: Long): Int =
        if (prenotato(mie) && Biglietto.cambiaDaSolo(tariffa, partenzaMs, adessoMs)) regionali else soglia(mie, regionali)

    /** Chi viaggia sui treni [mie] può salire su [altre]: la stessa impresa, e mai un treno più caro del suo. */
    fun vale(mie: List<Tappa>, altre: List<Tappa>): Boolean {
        val imprese = mie.map { impresa(it) }.toSet()
        val locali = mie.map { it.sigla }.filter { it in ViaggiaTreno.SENZA_VIAGGIATRENO }.toSet()
        return altre.isNotEmpty() && altre.all { t ->
            val i = impresa(t)
            when {
                // EAV, Arenaways e le altre ferrovie locali hanno i loro biglietti.
                i == Impresa.REGIONALI && t.sigla in ViaggiaTreno.SENZA_VIAGGIATRENO -> t.sigla in locali
                // Con una Freccia soppressa si può finire su un regionale; con un Italo no.
                i == Impresa.REGIONALI -> mie.isEmpty() || Impresa.TRENITALIA in imprese || mie.any { impresa(it) == Impresa.REGIONALI && it.sigla !in locali }
                else -> i in imprese
            }
        }
    }

    /** Che cosa fare del biglietto prima di salire su un altro treno; [partenzaMs] è l'orario del proprio. */
    fun nota(mie: List<Tappa>, partenzaMs: Long, adessoMs: Long): String = when {
        prenotato(mie) -> Testi.t(Chiave.ALTRO_TRENO_CHIEDI)
        partenzaMs > adessoMs -> Testi.t(Chiave.ALTRO_TRENO_DIGITALE, OraRoma.oraMinuti(partenzaMs))
        else -> Testi.t(Chiave.ALTRO_TRENO_TARDI)
    }

    /**
     * «Se la perdi: Frecciarossa 9641 alle 16:07», per chi doveva prendere [persa] dopo [prima]. Con un posto prenotato lo sistema il
     * personale se il biglietto è uno solo; fra due imprese, o dopo una tappa scelta, i biglietti sono due e ne serve uno nuovo.
     */
    fun seLaPerdi(prima: Tappa, persa: Tappa, dueBiglietti: Boolean, altro: Soluzione): String? {
        if (!vale(listOf(persa), altro.tratte)) return null
        val chiave = when {
            !prenotato(listOf(persa)) -> Chiave.SE_LA_PERDI
            dueBiglietti || impresa(persa) == Impresa.ITALO && impresa(prima) != Impresa.ITALO || impresa(persa) != Impresa.ITALO && impresa(prima) == Impresa.ITALO -> Chiave.SE_LA_PERDI_BIGLIETTO
            else -> Chiave.SE_LA_PERDI_CHIEDI
        }
        return altro.tratte.first().let { Testi.t(chiave, "${it.categoria.ifBlank { it.sigla }} ${it.numero ?: ""}".trim(), altro.partenza) }
    }
}
