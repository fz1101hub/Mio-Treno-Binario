package it.miotreno.core.regole

import it.miotreno.core.fonti.Francia
import it.miotreno.core.fonti.Italo
import it.miotreno.core.puntualita.StatistichePuntualita
import it.miotreno.core.modello.Andamento
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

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

    /**
     * Come [percentualeUe], più il bonus del 25% che Trenitalia dà sulle Frecce da 30 a 59 minuti. Per i treni di SNCF 0:
     * hanno regole loro e non si chiede niente a Trenitalia.
     */
    fun percentuale(ritardoMinuti: Int, categoria: String): Int {
        if (categoria.trim().uppercase() in Francia.SIGLE) return 0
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

/** Come le statistiche di Binario: in orario entro 5 minuti per Frecce, Italo ed Eurocity, 15 per gli altri treni. */
object Puntualita {
    private val FRECCE = setOf("FR", "FA", "FB", "FRECCIAROSSA", "FRECCIARGENTO", "FRECCIABIANCA")

    fun freccia(categoria: String): Boolean = categoria.trim().uppercase() in FRECCE

    fun soglia(categoria: String): Int = if (freccia(categoria) || StatistichePuntualita.veloce(categoria)) 5 else 15

    fun inOrario(ritardoMinuti: Int, categoria: String): Boolean = ritardoMinuti <= soglia(categoria)

    /** Percentuale (0–100) di viaggi in orario; null se non ci sono viaggi. */
    fun percentuale(ritardi: List<Int>, categoria: String): Int? {
        if (ritardi.isEmpty()) return null
        return ritardi.count { inOrario(it, categoria) } * 100 / ritardi.size
    }
}

/** Che cosa spetta per un treno arrivato in ritardo (biglietto singolo). */
data class EsitoIndennizzo(
    val percentuale: Int,
    val ritardo: Int,
    /** Il 25% da 30 a 59 minuti è un bonus Trenitalia sulle Frecce, non il regolamento europeo. */
    val bonusFrecce: Boolean,
    val italo: Boolean,
    val destinazione: String,
) {
    /** "Ti spetta il 25% del biglietto". */
    val titolo: String get() = Testi.t(Chiave.INDENNIZZO_SPETTA, percentuale.toString())

    /** "se il tuo viaggio finiva a Torino Porta Nuova." */
    val condizione: String get() = Testi.t(Chiave.INDENNIZZO_SE, destinazione)

    /** Indice della fascia (0 = 30–59, 1 = 60–119, 2 = da 120). */
    val fascia: Int get() = when {
        ritardo >= 120 -> 2
        ritardo >= 60 -> 1
        else -> 0
    }

    /** Dove chiederlo: Trenitalia ha un modulo; Italo lo riconosce da solo, si verifica nel «Fai da te». */
    val link: String get() = if (italo) IndennizzoTreno.ITALO else IndennizzoTreno.TRENITALIA
}

object IndennizzoTreno {
    const val TRENITALIA = "https://www.trenitalia.com/content/trenitalia/it/informazioni/la-guida-del-viaggiatore/indennita-per-ritardo.html"
    const val ITALO = "https://www.italotreno.com/it/contatti-supporto"
    const val TRENORD = "https://www.trenord.it/assistenza/servizi/rimborsi-e-indennizzi/rimborso-per-altre-cause/"

    fun italo(categoria: String): Boolean = categoria.trim().uppercase().let { it == "ITALO" || it == Italo.SIGLA }

    /** Le linee S, i RegioExpress e il Malpensa Express sono di Trenord: Trenitalia non risponde dei suoi ritardi. */
    fun trenord(categoria: String): Boolean = categoria.trim().uppercase() in setOf("S", "RE", "REX", "MXP", "SUB")

    /** Dove si chiede l'indennizzo per un treno di questa categoria. */
    fun link(categoria: String): String = if (italo(categoria)) ITALO else if (trenord(categoria)) TRENORD else TRENITALIA

    /** Solo per i treni arrivati: il ritardo che conta è quello all'arrivo. */
    fun esito(a: Andamento): EsitoIndennizzo? {
        if (!a.arrivato || a.soppresso) return null
        val italo = a.categoria.uppercase() == "ITALO"
        val percentuale = Indennizzo.percentuale(a.ritardo, a.categoria)
        if (percentuale == 0) return null
        return EsitoIndennizzo(percentuale, a.ritardo, a.ritardo < 60, italo, a.destinazioneBella)
    }

    /** Le tre fasce, da mostrare in tabella: (minuti, che cosa spetta). */
    fun fasce(): List<Pair<String, String>> = listOf(
        Testi.t(Chiave.INDENNIZZO_FASCIA1) to Testi.t(Chiave.INDENNIZZO_BONUS),
        Testi.t(Chiave.INDENNIZZO_FASCIA2) to Testi.t(Chiave.INDENNIZZO_PERCENTO, "25"),
        Testi.t(Chiave.INDENNIZZO_FASCIA3) to Testi.t(Chiave.INDENNIZZO_PERCENTO, "50"),
    )

}
