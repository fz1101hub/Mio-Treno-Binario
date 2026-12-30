package it.miotreno.core.tratte

import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/**
 * Il tipo di biglietto di chi segue un treno: dice se, fino a quando e come si cambia. Regole lette il 29 dicembre 2026 su trenitalia.com («Offerte
 * commerciali») e italotreno.com («Tariffe»).
 */
enum class Tariffa(internal val nome: Chiave) {
    /** Trenitalia: si cambia quante volte si vuole prima della partenza, una volta sola nell'ora dopo e solo in stazione. */
    BASE(Chiave.TARIFFA_BASE),
    /** Trenitalia: un cambio di data o ora, prima della partenza, pagando la differenza dalla Base. */
    ECONOMY(Chiave.TARIFFA_ECONOMY),
    SUPER_ECONOMY(Chiave.TARIFFA_SUPER),
    /** Italo: si cambia fino a tre minuti prima; perso il treno, un'ora di Extra Tempo. */
    FLEX(Chiave.TARIFFA_FLEX),
    /** Italo: come la Flex fino a tre minuti prima, con il 20% in più. */
    ITALO_ECONOMY(Chiave.TARIFFA_ECONOMY),
    /** Italo: si cambiava solo fino a 72 ore prima. */
    LOW_COST(Chiave.TARIFFA_LOW_COST),
    /** Regionale digitale: vale per quel treno, l'ora si cambia fino alla partenza. */
    DIGITALE(Chiave.TARIFFA_DIGITALE),
    CARTA(Chiave.TARIFFA_CARTA),
    ABBONAMENTO(Chiave.TARIFFA_ABBONAMENTO),
    ;

    companion object {
        fun da(nome: String?): Tariffa? = entries.firstOrNull { it.name == nome }
    }
}

/** Una scelta di «Il tuo biglietto»: null è «Non lo dico». */
data class SceltaTariffa(val tariffa: Tariffa?, val nome: String)

object Biglietto {
    private const val MINUTO = 60_000L
    /** Fino a quanti minuti prima della partenza si cambia un biglietto Italo. */
    private const val ITALO_PRIMA = 3L
    private const val ORA = 60 * MINUTO

    /** I biglietti che esistono per un treno [sigla]; vuoto dove non si conoscono le regole (treni esteri, ferrovie locali). */
    fun scelte(sigla: String): List<SceltaTariffa> {
        val t = AltroTreno.tappa(sigla)
        val quali = when {
            t.sigla in ViaggiaTreno.SENZA_VIAGGIATRENO && PreferenzeViaggio.tipoDi(t) != TipoPreferenza.ITALO || t.sigla in it.miotreno.core.fonti.Francia.SIGLE || t.sigla in ESTERI -> emptyList()
            else -> when (PreferenzeViaggio.tipoDi(t)) {
                TipoPreferenza.ITALO -> listOf(Tariffa.FLEX, Tariffa.ITALO_ECONOMY, Tariffa.LOW_COST)
                TipoPreferenza.FRECCE, TipoPreferenza.INTERCITY, TipoPreferenza.NOTTE -> listOf(Tariffa.BASE, Tariffa.ECONOMY, Tariffa.SUPER_ECONOMY)
                TipoPreferenza.REGIONALI -> listOf(Tariffa.DIGITALE, Tariffa.CARTA, Tariffa.ABBONAMENTO)
                TipoPreferenza.BUS -> emptyList()
            }
        }
        return if (quali.isEmpty()) emptyList() else listOf(SceltaTariffa(null, Testi.t(Chiave.TARIFFA_NON_SO))) + quali.map { SceltaTariffa(it, Testi.t(it.nome)) }
    }

    /** L'ultimo momento per cambiare il biglietto da soli, dal telefono, prima di un treno che parte (in orario) a [partenzaMs]; null se non si cambia. */
    fun cambiaEntro(t: Tariffa?, partenzaMs: Long): Long? = when (t) {
        Tariffa.BASE, Tariffa.ECONOMY, Tariffa.DIGITALE -> partenzaMs
        Tariffa.FLEX, Tariffa.ITALO_ECONOMY -> partenzaMs - ITALO_PRIMA * MINUTO
        else -> null
    }

    /** Che cosa permette il biglietto, in una frase: «Puoi cambiare l'ora fino alle 8:12.» */
    fun regola(t: Tariffa?, partenzaMs: Long): String? {
        val ora = OraRoma.oraMinuti(cambiaEntro(t, partenzaMs) ?: partenzaMs)
        val dopo = OraRoma.oraMinuti(partenzaMs + ORA)
        return when (t) {
            null -> null
            Tariffa.BASE -> Testi.t(Chiave.REGOLA_BASE, ora, dopo)
            Tariffa.ECONOMY -> Testi.t(Chiave.REGOLA_ECONOMY, ora)
            Tariffa.SUPER_ECONOMY -> Testi.t(Chiave.REGOLA_SUPER)
            Tariffa.FLEX -> Testi.t(Chiave.REGOLA_FLEX, ora)
            Tariffa.ITALO_ECONOMY -> Testi.t(Chiave.REGOLA_ITALO_ECONOMY, ora)
            Tariffa.LOW_COST -> Testi.t(Chiave.REGOLA_LOW_COST)
            Tariffa.DIGITALE -> Testi.t(Chiave.REGOLA_DIGITALE, ora)
            Tariffa.CARTA -> Testi.t(Chiave.REGOLA_CARTA)
            Tariffa.ABBONAMENTO -> Testi.t(Chiave.REGOLA_ABBONAMENTO)
        }
    }

    /** «Non fai in tempo? Cambia l'ora del biglietto entro le 8:12.», da aggiungere all'avviso della partenza; null se non serve. */
    fun promemoria(t: Tariffa?, partenzaMs: Long, adessoMs: Long): String? {
        val entro = cambiaEntro(t, partenzaMs)?.takeIf { it > adessoMs + MINUTO } ?: return null
        return Testi.t(Chiave.BIGLIETTO_NON_FAI_IN_TEMPO, OraRoma.oraMinuti(entro))
    }

    /** Con questo biglietto si può passare a un altro treno anche se il proprio è solo un po' in ritardo: subito, o fino a un'ora dopo la partenza. */
    fun cambiaDaSolo(t: Tariffa?, partenzaMs: Long, adessoMs: Long): Boolean = when (t) {
        Tariffa.BASE, Tariffa.FLEX -> adessoMs < partenzaMs + ORA
        Tariffa.ECONOMY, Tariffa.ITALO_ECONOMY -> (cambiaEntro(t, partenzaMs) ?: 0) > adessoMs
        else -> false
    }

    /**
     * I diritti quando il treno è [soppresso] o ha almeno un'ora di ritardo (Regolamento UE 2021/782, articoli 18 e 19): una riga per ognuno. Vuoto se il
     * ritardo è più corto.
     */
    fun diritti(treno: List<Tappa>, soppresso: Boolean, ritardo: Int, inViaggio: Boolean): List<String> {
        if (!soppresso && ritardo < AltroTreno.RITARDO_PRENOTATI) return emptyList()
        val italo = treno.any { PreferenzeViaggio.tipoDi(it) == TipoPreferenza.ITALO }
        return buildList {
            if (inViaggio && soppresso) add(Testi.t(Chiave.DIRITTO_PROSEGUIRE)) else if (!inViaggio) {
                add(Testi.t(Chiave.DIRITTO_RIMBORSO))
                add(Testi.t(Chiave.DIRITTO_ALTRO_TRENO))
            }
            if (!soppresso) add(Testi.t(if (ritardo >= 120) Chiave.DIRITTO_INDENNIZZO50 else Chiave.DIRITTO_INDENNIZZO25))
            add(Testi.t(if (italo) Chiave.DIRITTO_CHI_ITALO else Chiave.DIRITTO_CHI))
        }
    }

    private val ESTERI = setOf("EC", "EN", "RJ", "NJ", "TGV", "S")
}
