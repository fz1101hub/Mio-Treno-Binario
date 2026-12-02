package it.miotreno.core.regole

/** Rimborsi per ritardo: Regolamento UE 2021/782 e bonus Trenitalia sulle Frecce. */
object Indennizzo {
    /** Sotto questo importo l'indennizzo non è dovuto (centesimi). */
    const val MINIMO_CENTESIMI = 400

    /** Percentuale del biglietto per ritardo all'arrivo: 25% da 60 a 119 minuti, 50% da 120. */
    fun percentualeUe(ritardoMinuti: Int): Int = when {
        ritardoMinuti >= 120 -> 50
        ritardoMinuti >= 60 -> 25
        else -> 0
    }

    /** Come [percentualeUe], più il bonus del 25% che Trenitalia dà sulle Frecce da 30 a 59 minuti. */
    fun percentuale(ritardoMinuti: Int, categoria: String): Int {
        val ue = percentualeUe(ritardoMinuti)
        if (ue > 0) return ue
        return if (Puntualita.freccia(categoria) && ritardoMinuti >= 30) 25 else 0
    }

    /** Quanto spetta, in centesimi; 0 se sotto il minimo. */
    fun importoCentesimi(prezzoCentesimi: Int, percentuale: Int): Int {
        val importo = prezzoCentesimi * percentuale / 100
        return if (importo < MINIMO_CENTESIMI) 0 else importo
    }
}

/** Come le statistiche di Binario: in orario entro 5 minuti per le Frecce, 15 per gli altri treni. */
object Puntualita {
    private val FRECCE = setOf("FR", "FA", "FB", "FRECCIAROSSA", "FRECCIARGENTO", "FRECCIABIANCA")

    fun freccia(categoria: String): Boolean = categoria.trim().uppercase() in FRECCE

    fun soglia(categoria: String): Int = if (freccia(categoria)) 5 else 15

    fun inOrario(ritardoMinuti: Int, categoria: String): Boolean = ritardoMinuti <= soglia(categoria)

    /** Percentuale (0–100) di viaggi in orario; null se non ci sono viaggi. */
    fun percentuale(ritardi: List<Int>, categoria: String): Int? {
        if (ritardi.isEmpty()) return null
        return ritardi.count { inOrario(it, categoria) } * 100 / ritardi.size
    }
}
