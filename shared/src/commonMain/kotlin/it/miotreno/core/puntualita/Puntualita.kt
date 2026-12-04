package it.miotreno.core.puntualita

import kotlin.math.roundToInt

/**
 * Le statistiche di puntualità di Binario (non ufficiali, dati ViaggiaTreno degli ultimi 30 giorni), copiate
 * nell'app a ogni build dalla CI (.github/scripts/statistiche-binario.py). Servono per «di solito», «Più
 * affidabili», la puntualità delle tratte e l'affidabilità nel dettaglio. Nessuna richiesta dal telefono.
 */
data class PuntualitaFermata(
    val stazione: String,
    /** Giorni in cui il treno è passato da qui con un orario reale. */
    val campioni: Int,
    /** Ritardo medio in minuti (gli anticipi contano zero). */
    val ritardoMedio: Double,
    /** Quante volte con ritardo entro 0, 2, 5, 10, 15, 20, 30 e 60 minuti ([StatistichePuntualita.FASCE]). */
    val cumulativi: List<Int>,
    /** Giorni in cui la fermata è stata soppressa mentre il treno viaggiava. */
    val soppressi: Int,
    val binarioSolito: String?,
    val volteSulBinario: Int,
) {
    val entro5: Int get() = cumulativi.getOrElse(2) { 0 }
    val entro15: Int get() = cumulativi.getOrElse(4) { 0 }

    /**
     * Quante volte il ritardo è stato al massimo di [minuti], per difetto (la fascia più larga che sta dentro):
     * serve per «la coincidenza di solito riesce 25 volte su 30».
     */
    fun entro(minuti: Int): Int {
        if (minuti < 0) return 0
        val i = StatistichePuntualita.FASCE.indexOfLast { it <= minuti }
        return if (i < 0) 0 else cumulativi.getOrElse(i) { 0 }
    }

    /** «Di solito +3′»: il ritardo medio arrotondato. */
    val ritardoSolito: Int get() = ritardoMedio.roundToInt()

    /** Le volte in orario: entro 5 minuti per Frecce, Eurocity, Euronight e Italo, entro 15 per gli altri. */
    fun volteInOrario(categoria: String): Int = if (StatistichePuntualita.veloce(categoria)) entro5 else entro15
}

data class PuntualitaTreno(
    val numero: String,
    val origine: String,
    val categoria: String,
    /** Giorni della finestra in cui il treno è stato visto. */
    val giorni: Int,
    /** Giorni in cui è stato soppresso del tutto. */
    val cancellati: Int,
    val fermate: List<PuntualitaFermata>,
)

class StatistichePuntualita(private val testo: String) {
    /** Primo e ultimo giorno della finestra, «AAAA-MM-GG». */
    val inizio: String
    val fine: String
    val fonte: String
    private val indice: Map<String, List<Int>>

    init {
        val prima = testo.substringBefore('\n')
        val intestazione = prima.removePrefix("# ").split('\t')
        require(prima.startsWith("# ") && intestazione.firstOrNull() == SCHEMA) { "statistiche in un formato sconosciuto" }
        inizio = intestazione.getOrElse(1) { "" }
        fine = intestazione.getOrElse(2) { "" }
        fonte = intestazione.getOrElse(3) { "" }
        val mappa = HashMap<String, MutableList<Int>>()
        var i = testo.indexOf('\n') + 1
        while (i in 1 until testo.length) {
            val tab = testo.indexOf('\t', i)
            val fineRiga = testo.indexOf('\n', i).let { if (it < 0) testo.length else it }
            if (tab in (i + 1) until fineRiga) mappa.getOrPut(testo.substring(i, tab)) { mutableListOf() }.add(i)
            i = fineRiga + 1
        }
        indice = mappa
    }

    /** Quanti treni ci sono. */
    val quantiTreni: Int get() = indice.values.sumOf { it.size }

    /** I treni con questo numero (di solito uno; a volte lo stesso numero parte da origini diverse). */
    fun treni(numero: String): List<PuntualitaTreno> =
        indice[numero].orEmpty().mapNotNull { leggi(it) }

    /**
     * La puntualità di un treno a una stazione, solo con almeno [MINIMO_CAMPIONI] rilevazioni.
     * Se ci sono più treni con lo stesso numero, quello che passa da quella stazione.
     */
    fun fermata(numero: Int, stazione: String): Pair<PuntualitaTreno, PuntualitaFermata>? {
        for (t in treni(numero.toString())) {
            val f = t.fermate.firstOrNull { it.stazione == stazione } ?: continue
            if (f.campioni >= MINIMO_CAMPIONI) return t to f
        }
        return null
    }

    private fun leggi(inizioRiga: Int): PuntualitaTreno? {
        val fineRiga = testo.indexOf('\n', inizioRiga).let { if (it < 0) testo.length else it }
        val campi = testo.substring(inizioRiga, fineRiga).split('\t')
        if (campi.size < 6) return null
        val fermate = campi[5].split(';').mapNotNull { pezzo ->
            val v = pezzo.split('|')
            if (v.size < 7) return@mapNotNull null
            PuntualitaFermata(
                stazione = v[0],
                campioni = v[1].toIntOrNull() ?: return@mapNotNull null,
                ritardoMedio = v[2].toDoubleOrNull() ?: return@mapNotNull null,
                cumulativi = v[3].split(',').map { it.toIntOrNull() ?: 0 },
                soppressi = v[4].toIntOrNull() ?: 0,
                binarioSolito = v[5].ifEmpty { null },
                volteSulBinario = v[6].toIntOrNull() ?: 0,
            )
        }
        return PuntualitaTreno(campi[0], campi[1], campi[2], campi[3].toIntOrNull() ?: 0, campi[4].toIntOrNull() ?: 0, fermate)
    }

    companion object {
        const val SCHEMA = "binario-punctuality-v1"

        /** Sotto queste rilevazioni a una fermata non si mostra niente, come in Binario. */
        const val MINIMO_CAMPIONI = 5

        /** Le fasce dei conteggi cumulativi, in minuti di ritardo. */
        val FASCE = listOf(0, 2, 5, 10, 15, 20, 30, 60)

        private val VELOCI = setOf("FR", "FA", "FB", "EC", "ES", "ESC", "EN", "ITA", "IT", "ITALO")

        fun veloce(categoria: String): Boolean = categoria.trim().uppercase() in VELOCI
    }
}
