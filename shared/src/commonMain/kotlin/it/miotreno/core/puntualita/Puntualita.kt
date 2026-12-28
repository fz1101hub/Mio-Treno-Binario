package it.miotreno.core.puntualita

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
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

    /** Il binario da cui passa quasi sempre: almeno sei volte su dieci, altrimenti «di solito» non vuol dire niente. */
    val diSolitoAlBinario: BinarioSolito?
        get() = binarioSolito?.takeIf { it.isNotBlank() && volteSulBinario >= StatistichePuntualita.MINIMO_CAMPIONI && volteSulBinario * 10 >= campioni * 6 }
            ?.let { BinarioSolito(it, volteSulBinario, maxOf(campioni, volteSulBinario)) }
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

/** «Di solito bin. 8, 28 volte su 30»: si mostra solo finché il binario vero non si sa. */
data class BinarioSolito(val binario: String, val volte: Int, val su: Int) {
    /** «di solito bin. 8». */
    val breve: String get() = Testi.t(Chiave.BINARIO_DI_SOLITO, binario)

    /** «28 volte su 30». */
    val conteggio: String get() = Testi.t(Chiave.BINARIO_DI_SOLITO_VOLTE, volte.toString(), su.toString())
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

    /** Il ritardo «di solito» di un treno a una stazione, in minuti. */
    fun diSolito(numero: Int, codiceStazione: String): Int? = fermata(numero, codiceStazione)?.second?.ritardoSolito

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

/** Un treno diretto della tratta, dall'orario di lefrecce: "8:12", "REG 3214". */
data class TrenoTratta(val orario: String, val minuti: Int, val nome: String, val numero: Int, val categoria: String)

/** La puntualità di un treno all'arrivo della tratta (statistiche di Binario). */
data class RigaPuntualita(val treno: TrenoTratta, val inOrario: Int, val campioni: Int, val media: Int)

/** Una fascia di 20 minuti con il suo treno: "8:10–8:30". */
data class FasciaOraria(val da: String, val a: String, val riga: RigaPuntualita)

/** Tavola M3-Puntualita: la tratta negli ultimi 30 giorni. */
data class PuntualitaDellaTratta(
    val righe: List<RigaPuntualita>,
    val percentuale: Int,
    val media: Int,
    /** Volte con ritardo 0′, 1–5′, 6–15′, 16–30′, oltre 30′. */
    val distribuzione: List<Int>,
    val migliore: FasciaOraria?,
    val peggiore: FasciaOraria?,
)

object PuntualitaTratta {
    /** Le finestre in cui si cercano i treni: l'andata la mattina, il ritorno il pomeriggio (come il cambio orario). */
    val MATTINA = 6 to 10
    val SERA = 16 to 20

    private fun ora(minuti: Int): String = "${minuti / 60}:${(minuti % 60).toString().padStart(2, '0')}"

    /**
     * I treni diretti da [da] ad [a] tra le ore di [finestra] di un martedì prossimo (giorno feriale tipico), da
     * lefrecce: al massimo tre pagine.
     */
    @Throws(Exception::class)
    suspend fun treni(leFrecce: LeFrecce, da: Stazione, a: Stazione, finestra: Pair<Int, Int>, adessoMs: Long): List<TrenoTratta> {
        val idDa = leFrecce.idDi(da) ?: return emptyList()
        val idA = leFrecce.idDi(a) ?: return emptyList()
        val d = OraRoma.daEpoch(adessoMs)
        val oggi = OraRoma.giorniDaData(d.anno, d.mese, d.giorno)
        // Il primo martedì che non è festa: a Natale o all'Immacolata girano altri treni.
        val martedi = (1..28).map { oggi + it }.first { g ->
            OraRoma.giornoSettimana(g) == 2 && OraRoma.daGiorni(g).let { (a, m, d) -> !OraRoma.festivo(OraRoma.aEpoch(a, m, d, 12, 0)) }
        }
        val (anno, mese, giorno) = OraRoma.daGiorni(martedi)
        val mezzanotte = OraRoma.aEpoch(anno, mese, giorno, 0, 0)
        val fine = mezzanotte + finestra.second * 3_600_000L
        var da2 = mezzanotte + finestra.first * 3_600_000L
        val trovati = mutableListOf<TrenoTratta>()
        for (giro in 1..3) {
            val pagina = leFrecce.soluzioni(idDa, idA, da2).filter { it.partenzaMs >= da2 }
            if (pagina.isEmpty()) break
            for (s in pagina) {
                if (s.partenzaMs >= fine) continue
                val t = s.tratte.singleOrNull() ?: continue
                val numero = t.numero ?: continue
                trovati += TrenoTratta(s.partenza, ((s.partenzaMs - mezzanotte) / 60_000L).toInt(), t.nomeTreno, numero, t.sigla)
            }
            val ultima = pagina.maxOf { it.partenzaMs }
            if (ultima >= fine) break
            da2 = ultima + 60_000L
        }
        return trovati.distinctBy { it.numero }
    }

    /** I numeri all'arrivo [arrivo] (codice ViaggiaTreno) dei [treni]; null se Binario non ha nessuno di questi treni. */
    fun calcola(stat: StatistichePuntualita, treni: List<TrenoTratta>, arrivo: String): PuntualitaDellaTratta? {
        val conDati = treni.distinctBy { it.numero }.mapNotNull { t ->
            val (treno, f) = stat.fermata(t.numero, arrivo) ?: return@mapNotNull null
            Triple(t, f, treno)
        }
        if (conDati.isEmpty()) return null
        val righe = conDati.map { (t, f, _) ->
            RigaPuntualita(t, f.volteInOrario(t.categoria), f.campioni, f.ritardoSolito)
        }.sortedBy { it.treno.minuti }
        val campioni = conDati.sumOf { it.second.campioni }
        val inOrario = righe.sumOf { it.inOrario }
        val media = conDati.sumOf { it.second.ritardoMedio * it.second.campioni } / campioni
        val distribuzione = listOf(0, 0, 0, 0, 0).toMutableList()
        for ((_, f, _) in conDati) {
            val c = f.cumulativi
            val entro0 = c.getOrElse(0) { 0 }
            val entro5 = c.getOrElse(2) { 0 }
            val entro15 = c.getOrElse(4) { 0 }
            val entro30 = c.getOrElse(6) { 0 }
            distribuzione[0] += entro0
            distribuzione[1] += entro5 - entro0
            distribuzione[2] += entro15 - entro5
            distribuzione[3] += entro30 - entro15
            distribuzione[4] += f.campioni - entro30
        }
        fun fascia(r: RigaPuntualita): FasciaOraria {
            val inizio = r.treno.minuti / 10 * 10
            return FasciaOraria(ora(inizio), ora(inizio + 20), r)
        }
        val ordinate = righe.sortedWith(compareBy<RigaPuntualita> { it.media }.thenByDescending { it.inOrario.toDouble() / it.campioni })
        val migliore = ordinate.first()
        val peggiore = ordinate.last()
        return PuntualitaDellaTratta(
            righe = righe,
            percentuale = (inOrario * 100.0 / campioni).let { kotlin.math.round(it).toInt() },
            media = kotlin.math.round(media).toInt(),
            distribuzione = distribuzione,
            migliore = if (righe.size >= 2) fascia(migliore) else null,
            peggiore = if (righe.size >= 2 && peggiore !== migliore) fascia(peggiore) else null,
        )
    }
}
