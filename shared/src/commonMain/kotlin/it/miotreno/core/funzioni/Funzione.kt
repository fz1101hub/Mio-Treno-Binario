package it.miotreno.core.funzioni

import it.miotreno.core.testi.Chiave

/** I gruppi in cui le funzioni sono mostrate in Impostazioni › Funzioni. */
enum class GruppoFunzioni(val titolo: Chiave) {
    AVVISI(Chiave.GRUPPO_AVVISI),
    SOLDI(Chiave.GRUPPO_SOLDI),
    DATI(Chiave.GRUPPO_DATI),
    ALTRO(Chiave.GRUPPO_ALTRO),
    ;

    companion object {
        /** Tutti i gruppi, in ordine (comodo da Swift). */
        val tutti: List<GruppoFunzioni> get() = entries.toList()
    }
}

/**
 * Le 19 funzioni facoltative. Al primo avvio sono tutte spente: le sceglie l'utente.
 * [chiave] non va mai cambiata: è salvata nei dati sincronizzati.
 */
enum class Funzione(
    val chiave: String,
    val gruppo: GruppoFunzioni,
    val nome: Chiave,
    val nota: Chiave,
    /** Usa la posizione o il calendario: l'app chiede il permesso solo quando la si accende. */
    val chiedePermessi: Boolean = false,
) {
    SVEGLIA("sveglia", GruppoFunzioni.AVVISI, Chiave.FUNZIONE_SVEGLIA, Chiave.FUNZIONE_SVEGLIA_NOTA),
    PIANO_B("pianoB", GruppoFunzioni.AVVISI, Chiave.FUNZIONE_ALTERNATIVE, Chiave.FUNZIONE_ALTERNATIVE_NOTA),
    LAVORI("lavori", GruppoFunzioni.AVVISI, Chiave.FUNZIONE_LAVORI, Chiave.FUNZIONE_LAVORI_NOTA),
    CAMBIO_ORARIO("cambioOrario", GruppoFunzioni.AVVISI, Chiave.FUNZIONE_CAMBIO_ORARIO, Chiave.FUNZIONE_CAMBIO_ORARIO_NOTA),
    ULTIMO("ultimo", GruppoFunzioni.AVVISI, Chiave.FUNZIONE_ULTIMO, Chiave.FUNZIONE_ULTIMO_NOTA, chiedePermessi = true),
    STAZIONE("stazione", GruppoFunzioni.AVVISI, Chiave.FUNZIONE_STAZIONE, Chiave.FUNZIONE_STAZIONE_NOTA, chiedePermessi = true),
    RIEPILOGO("riepilogo", GruppoFunzioni.AVVISI, Chiave.FUNZIONE_RIEPILOGO, Chiave.FUNZIONE_RIEPILOGO_NOTA),
    SALA_BLU("salaBlu", GruppoFunzioni.AVVISI, Chiave.FUNZIONE_SALA_BLU, Chiave.FUNZIONE_SALA_BLU_NOTA),
    BONUS("bonus", GruppoFunzioni.SOLDI, Chiave.FUNZIONE_BONUS, Chiave.FUNZIONE_BONUS_NOTA),
    SPESE("spese", GruppoFunzioni.SOLDI, Chiave.FUNZIONE_SPESE, Chiave.FUNZIONE_SPESE_NOTA),
    NOTA_SPESE("notaSpese", GruppoFunzioni.SOLDI, Chiave.FUNZIONE_NOTA_SPESE, Chiave.FUNZIONE_NOTA_SPESE_NOTA),
    CALENDARIO("calendario", GruppoFunzioni.DATI, Chiave.FUNZIONE_CALENDARIO, Chiave.FUNZIONE_CALENDARIO_NOTA, chiedePermessi = true),
    BIGLIETTO("biglietto", GruppoFunzioni.DATI, Chiave.FUNZIONE_BIGLIETTO, Chiave.FUNZIONE_BIGLIETTO_NOTA),
    CONVALIDA("convalida", GruppoFunzioni.DATI, Chiave.FUNZIONE_CONVALIDA, Chiave.FUNZIONE_CONVALIDA_NOTA),
    STIMA("stima", GruppoFunzioni.DATI, Chiave.FUNZIONE_STIMA, Chiave.FUNZIONE_STIMA_NOTA, chiedePermessi = true),
    PORTA("porta", GruppoFunzioni.ALTRO, Chiave.FUNZIONE_PORTA, Chiave.FUNZIONE_PORTA_NOTA),
    MESE("mese", GruppoFunzioni.ALTRO, Chiave.FUNZIONE_MESE, Chiave.FUNZIONE_MESE_NOTA),
    ANNO("anno", GruppoFunzioni.ALTRO, Chiave.FUNZIONE_ANNO, Chiave.FUNZIONE_ANNO_NOTA),
    VISTA_SEMPLICE("vistaSemplice", GruppoFunzioni.ALTRO, Chiave.FUNZIONE_VISTA_SEMPLICE, Chiave.FUNZIONE_VISTA_SEMPLICE_NOTA),
    ;

    /**
     * La funzione è già sviluppata. Finché non lo è, in Impostazioni › Funzioni compare spenta con
     * «In arrivo», così nessuno accende un interruttore che non fa niente.
     */
    val disponibile: Boolean get() = this in DISPONIBILI

    companion object {
        fun perGruppo(gruppo: GruppoFunzioni): List<Funzione> = entries.filter { it.gruppo == gruppo }

        /** Quante sono in tutto (comodo da Swift). */
        val quante: Int get() = entries.size

        /** Le funzioni già sviluppate: si aggiungono qui man mano. */
        private val DISPONIBILI: Set<Funzione> = setOf(VISTA_SEMPLICE, PIANO_B, RIEPILOGO, SPESE, CAMBIO_ORARIO, MESE, ANNO, BONUS, NOTA_SPESE, LAVORI, CALENDARIO, SALA_BLU, STIMA, STAZIONE, ULTIMO, SVEGLIA, PORTA)
    }
}
