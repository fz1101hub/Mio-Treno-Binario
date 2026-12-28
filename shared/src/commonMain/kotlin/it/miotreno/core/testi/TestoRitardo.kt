package it.miotreno.core.testi

/**
 * Come si scrive un ritardo, uguale su telefoni, widget e orologi: «+5′» in ritardo, «0′» in orario, «−2′» in anticipo. L'ora di partenza
 * invece non viene mai prima dell'orario (partenzaPrevista).
 */
object TestoRitardo {
    fun numero(minuti: Int): String = when {
        minuti > 0 -> "+$minuti′"
        minuti < 0 -> "−${-minuti}′"
        else -> "0′"
    }

    /** «+5′», «−2′»; «in orario» quando è zero. */
    fun breve(minuti: Int): String = if (minuti == 0) Testi.t(Chiave.IN_ORARIO) else numero(minuti)

    /** «+5 min», «−2 min», «in orario». */
    fun inMinuti(minuti: Int): String = when {
        minuti > 0 -> Testi.t(Chiave.RITARDO_MIN, minuti.toString())
        minuti < 0 -> Testi.t(Chiave.ANTICIPO_MIN, (-minuti).toString())
        else -> Testi.t(Chiave.IN_ORARIO)
    }

    /** «5 minuti di ritardo», «2 minuti di anticipo», «in orario»: per chi ascolta. */
    fun aParole(minuti: Int): String = when {
        minuti > 1 -> Testi.t(Chiave.RITARDO_LUNGO, minuti.toString())
        minuti == 1 -> Testi.t(Chiave.RITARDO_UNO)
        minuti == 0 -> Testi.t(Chiave.IN_ORARIO)
        minuti == -1 -> Testi.t(Chiave.ANTICIPO_UNO)
        else -> Testi.t(Chiave.ANTICIPO_LUNGO, (-minuti).toString())
    }
}
