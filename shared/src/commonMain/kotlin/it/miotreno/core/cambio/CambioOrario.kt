package it.miotreno.core.cambio

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tratte.Tratta
import kotlin.math.abs

/**
 * Funzione «Cambio orario»: due volte l'anno (dopo il secondo sabato di dicembre e di giugno) cambia l'orario dei
 * treni. Dal mese prima a una settimana dopo, controlla i tuoi treni in un giorno feriale dopo il cambio.
 */
object CambioOrario {
    const val GIORNI_PRIMA = 30
    const val GIORNI_DOPO = 7
    private const val MS_GIORNO = 86_400_000L

    /** La mezzanotte dopo il secondo sabato del [mese] (12 o 6) dell'[anno]: la regola europea per l'orario ferroviario. */
    fun data(anno: Int, mese: Int): Long {
        val primo = OraRoma.giorniDaData(anno, mese, 1)
        val giornoSettimana = OraRoma.giornoSettimana(primo) // 1 = lunedì … 7 = domenica
        val primoSabato = 1 + (6 - giornoSettimana + 7) % 7
        return OraRoma.aEpoch(anno, mese, primoSabato + 8, 0, 0)
    }

    /** Il cambio da mostrare adesso (da [GIORNI_PRIMA] giorni prima a [GIORNI_DOPO] dopo), se c'è. */
    fun inEvidenza(adessoMs: Long): Long? {
        val anno = OraRoma.daEpoch(adessoMs).anno
        return listOf(data(anno - 1, 12), data(anno, 6), data(anno, 12), data(anno + 1, 6))
            .firstOrNull { adessoMs >= it - GIORNI_PRIMA * MS_GIORNO && adessoMs < it + GIORNI_DOPO * MS_GIORNO }
    }

    /** "13/12/2026". */
    fun dataScritta(cambioMs: Long): String = OraRoma.data(cambioMs)

    /** Il martedì dopo il cambio: un giorno feriale tipico. */
    fun giornoConfronto(cambioMs: Long): Long = OraRoma.mezzanotte(cambioMs + 2 * MS_GIORNO + 3_600_000L)

    /** Partenze dirette tra le [daOra] e le [aOra] del giorno: un treno come "orario + numero". */
    fun finestra(soluzioni: List<Soluzione>, giornoMs: Long, daOra: Int, aOra: Int): List<Partenza> {
        val inizio = giornoMs + daOra * 3_600_000L
        val fine = giornoMs + aOra * 3_600_000L
        return soluzioni
            .filter { it.partenzaMs in inizio until fine }
            .map { s ->
                val primo = s.tratte.firstOrNull()
                Partenza(
                    minuti = ((s.partenzaMs - giornoMs) / 60_000L).toInt(),
                    orario = s.partenza,
                    treno = primo?.nomeTreno ?: "",
                    numero = primo?.numero,
                    sigla = primo?.sigla ?: "",
                )
            }
            .distinctBy { it.minuti to it.treno }
    }

    /** Il tuo treno con l'orario nuovo: stesso numero; o stessa categoria entro 10 minuti; o non c'è più. */
    fun perTreno(tuo: TuoTreno, dopo: List<Partenza>): CambioTreno {
        if (dopo.isEmpty()) return CambioTreno(tuo, EsitoCambio.NON_SI_SA, null)
        dopo.firstOrNull { it.numero == tuo.numero }?.let { d ->
            return CambioTreno(tuo, if (d.minuti == tuo.partenzaMinuti) EsitoCambio.UGUALE else EsitoCambio.CAMBIA, d)
        }
        val sigla = tuo.nome.substringBeforeLast(' ').trim()
        dopo.filter { it.sigla == sigla && abs(it.minuti - tuo.partenzaMinuti) <= 10 }
            .minByOrNull { abs(it.minuti - tuo.partenzaMinuti) }
            ?.let { return CambioTreno(tuo, EsitoCambio.CAMBIA, it) }
        // Si dice «non c'è più» solo se le partenze di dopo coprono l'ora del treno.
        val coperto = tuo.partenzaMinuti in dopo.minOf { it.minuti }..dopo.maxOf { it.minuti }
        return CambioTreno(tuo, if (coperto) EsitoCambio.SPARITO else EsitoCambio.NON_SI_SA, null)
    }

    /** Scarica l'orario nuovo (il martedì dopo il cambio) intorno all'ora di ciascun tuo treno. */
    @Throws(Exception::class)
    suspend fun tuoi(leFrecce: LeFrecce, treni: List<TuoTreno>, cambioMs: Long): CambioTuoi {
        val dopo = giornoConfronto(cambioMs)
        var pronto = false
        val esiti = treni.groupBy { it.tratta.id to it.ritorno }.flatMap { (_, gruppo) ->
            val t = gruppo.first()
            val da = if (t.ritorno) t.tratta.a else t.tratta.da
            val a = if (t.ritorno) t.tratta.da else t.tratta.a
            val idDa = leFrecce.idDi(da)
            val idA = leFrecce.idDi(a)
            val inizio = dopo + (gruppo.minOf { it.partenzaMinuti } - 20).coerceAtLeast(0) * 60_000L
            val partenze = if (idDa != null && idA != null) finestra(leFrecce.soluzioni(idDa, idA, inizio), dopo, 0, 24) else emptyList()
            if (partenze.isNotEmpty()) pronto = true
            gruppo.map { perTreno(it, partenze) }
        }
        return CambioTuoi(cambioMs, esiti, pronto)
    }
}

/** Un treno che prendi di solito (della sveglia o tra i preferiti), sulla [tratta] o al contrario se [ritorno]. */
data class TuoTreno(
    val etichetta: String,
    val numero: Int,
    /** "REG 3214". */
    val nome: String,
    val partenzaMinuti: Int,
    val tratta: Tratta,
    val ritorno: Boolean,
    val sveglia: Boolean = false,
)

enum class EsitoCambio { UGUALE, CAMBIA, SPARITO, NON_SI_SA }

/** Come va un tuo treno con l'orario nuovo: [nuovo] è il treno di dopo (stesso numero, o il più vicino). */
data class CambioTreno(val tuo: TuoTreno, val esito: EsitoCambio, val nuovo: Partenza?)

/** Il risultato della schermata «Cambio orario»: [pronto] false se il nuovo orario non è ancora caricato. */
data class CambioTuoi(val cambioMs: Long, val treni: List<CambioTreno>, val pronto: Boolean) {
    val cambiano: Int get() = treni.count { it.esito == EsitoCambio.CAMBIA || it.esito == EsitoCambio.SPARITO }
}

/** Una partenza nella finestra di confronto. [minuti]: dalla mezzanotte. */
data class Partenza(val minuti: Int, val orario: String, val treno: String, val numero: Int?, val sigla: String)
