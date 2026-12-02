package it.miotreno.core.funzioni

import it.miotreno.core.testi.Chiave

/** I gruppi in cui le funzioni sono mostrate in Impostazioni › Funzioni. */
enum class GruppoFunzioni(val titolo: Chiave) {
    AVVISI(Chiave.gruppoAvvisi),
    SOLDI(Chiave.gruppoSoldi),
    DATI(Chiave.gruppoDati),
    ALTRO(Chiave.gruppoAltro),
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
    SVEGLIA("sveglia", GruppoFunzioni.AVVISI, Chiave.funzioneSveglia, Chiave.funzioneSvegliaNota),
    PIANO_B("pianoB", GruppoFunzioni.AVVISI, Chiave.funzionePianoB, Chiave.funzionePianoBNota),
    LAVORI("lavori", GruppoFunzioni.AVVISI, Chiave.funzioneLavori, Chiave.funzioneLavoriNota),
    CAMBIO_ORARIO("cambioOrario", GruppoFunzioni.AVVISI, Chiave.funzioneCambioOrario, Chiave.funzioneCambioOrarioNota),
    ULTIMO("ultimo", GruppoFunzioni.AVVISI, Chiave.funzioneUltimo, Chiave.funzioneUltimoNota, chiedePermessi = true),
    STAZIONE("stazione", GruppoFunzioni.AVVISI, Chiave.funzioneStazione, Chiave.funzioneStazioneNota, chiedePermessi = true),
    RIEPILOGO("riepilogo", GruppoFunzioni.AVVISI, Chiave.funzioneRiepilogo, Chiave.funzioneRiepilogoNota),
    SALA_BLU("salaBlu", GruppoFunzioni.AVVISI, Chiave.funzioneSalaBlu, Chiave.funzioneSalaBluNota),
    BONUS("bonus", GruppoFunzioni.SOLDI, Chiave.funzioneBonus, Chiave.funzioneBonusNota),
    SPESE("spese", GruppoFunzioni.SOLDI, Chiave.funzioneSpese, Chiave.funzioneSpeseNota),
    NOTA_SPESE("notaSpese", GruppoFunzioni.SOLDI, Chiave.funzioneNotaSpese, Chiave.funzioneNotaSpeseNota),
    CALENDARIO("calendario", GruppoFunzioni.DATI, Chiave.funzioneCalendario, Chiave.funzioneCalendarioNota, chiedePermessi = true),
    BIGLIETTO("biglietto", GruppoFunzioni.DATI, Chiave.funzioneBiglietto, Chiave.funzioneBigliettoNota),
    CONVALIDA("convalida", GruppoFunzioni.DATI, Chiave.funzioneConvalida, Chiave.funzioneConvalidaNota),
    STIMA("stima", GruppoFunzioni.DATI, Chiave.funzioneStima, Chiave.funzioneStimaNota, chiedePermessi = true),
    PORTA("porta", GruppoFunzioni.ALTRO, Chiave.funzionePorta, Chiave.funzionePortaNota),
    MESE("mese", GruppoFunzioni.ALTRO, Chiave.funzioneMese, Chiave.funzioneMeseNota),
    ANNO("anno", GruppoFunzioni.ALTRO, Chiave.funzioneAnno, Chiave.funzioneAnnoNota),
    VISTA_SEMPLICE("vistaSemplice", GruppoFunzioni.ALTRO, Chiave.funzioneVistaSemplice, Chiave.funzioneVistaSempliceNota),
    ;

    companion object {
        fun perGruppo(gruppo: GruppoFunzioni): List<Funzione> = entries.filter { it.gruppo == gruppo }

        /** Quante sono in tutto (comodo da Swift). */
        val quante: Int get() = entries.size
    }
}
