package it.miotreno.core.schermate

import it.miotreno.core.linee.FermataLinea
import it.miotreno.core.linee.Finestrino
import it.miotreno.core.linee.Linee
import it.miotreno.core.linee.TrattoPercorso
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.orario.Orario
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.viaggi.Viaggio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

// «La tua Italia in treno»: le linee percorse davvero, uguale su Android e iPhone.

/** Una linea da disegnare: i punti a coppie x, y, fra 0 e 1 ([MappaItalia.alta] dice quanto è alta la mappa rispetto alla larghezza). */
class LineaDisegnata(val punti: FloatArray, val fatta: Boolean)

class MappaItalia(val linee: List<LineaDisegnata>, val alta: Float)

data class PaginaItalia(
    val mappa: MappaItalia,
    /** «12% delle linee», «1.930 km diversi su 16.787». Null finché non c'è un viaggio. */
    val percento: String?,
    val km: String?,
    /** I chilometri fatti nell'anno, contando ogni viaggio; null se nemmeno uno si riesce a mettere sulla linea. */
    val kmAnno: Int?,
    val nota: String,
    val voce: String,
)

object SchedaItalia {
    /** La strada di un viaggio registrato, o null se le sue stazioni non sono su linee conosciute. */
    internal fun strada(l: Linee, o: Orario?, v: Viaggio): List<TrattoPercorso>? {
        val codici = v.fermate.ifEmpty {
            // I viaggi di prima hanno solo i nomi.
            val da = codice(o, v.da) ?: return null
            val a = codice(o, v.a) ?: return null
            listOf(da, a)
        }.filter { l.conosce(it) }
        if (codici.size < 2) return null
        val minuti = v.arrivoMs?.let { (it - v.partenzaMs) / 60_000.0 }?.takeIf { it > 0 } ?: 0.0
        return codici.zipWithNext().flatMap { (x, y) -> Finestrino.strada(l, x, y, v.categoria, minuti / (codici.size - 1))?.passi ?: emptyList() }.ifEmpty { null }
    }

    private fun codice(o: Orario?, nome: String): String? = o?.nodi?.firstOrNull { it.codice.isNotEmpty() && NomiStazioni.bello(it.nome).equals(nome, ignoreCase = true) }?.codice

    /** La pagina con i [viaggi] registrati; [anno] è quello di «Il tuo anno in treno». Null se nell'app non ci sono le linee. */
    @Throws(Exception::class)
    suspend fun pagina(viaggi: List<Viaggio>, anno: Int): PaginaItalia? = withContext(Dispatchers.Default) {
        val calcolo = ProssimiTreni.calcolo ?: return@withContext null
        calcolo.linee?.let { pagina(it, calcolo.orario, viaggi, anno) }
    }

    internal fun pagina(l: Linee, o: Orario?, viaggi: List<Viaggio>, anno: Int): PaginaItalia {
        val fatti = HashSet<Int>()
        var metriAnno = 0L
        var contati = 0
        var dellAnno = 0
        for (v in viaggi) {
            if (v.soppresso) continue
            val quello = it.miotreno.core.tempo.OraRoma.daEpoch(v.partenzaMs).anno == anno
            if (quello) dellAnno++
            val s = strada(l, o, v) ?: continue
            s.forEach { fatti += it.tratto }
            if (quello) { contati++; metriAnno += s.sumOf { l.tratti[it.tratto].metri.toLong() } }
        }
        val km = (fatti.sumOf { l.tratti[it].metri.toLong() } / 1000).toInt()
        val tutti = (l.metriTotali / 1000).toInt()
        val percento = if (fatti.isEmpty()) null else (km * 100.0 / tutti).let { if (it < 1) Testi.t(Chiave.ITALIA_MENO_DI_UNO) else Testi.t(Chiave.ITALIA_PERCENTO, it.roundToInt().toString()) }
        val quanti = if (fatti.isEmpty()) null else Testi.t(Chiave.ITALIA_KM, Formati.migliaia(km), Formati.migliaia(tutti))
        return PaginaItalia(
            mappa(l, fatti), percento, quanti,
            // I viaggi che non si riescono a mettere sulla linea (all'estero) contano come la media degli altri.
            if (contati == 0) null else (metriAnno / 1000.0 / contati * dellAnno).roundToInt(),
            Testi.t(if (fatti.isEmpty()) Chiave.ITALIA_VUOTA else Chiave.ITALIA_NOTA),
            listOfNotNull(Testi.t(Chiave.ITALIA_TITOLO), percento, quanti).joinToString(", "),
        )
    }

    /** Le linee sul piano, sfoltite: su un telefono un chilometro è un puntino. */
    internal fun mappa(l: Linee, fatti: Set<Int>): MappaItalia {
        val scala = cos(LAT_MEDIA * PI / 180)
        val alta = ((LAT_MASSIMA - LAT_MINIMA) / ((LON_MASSIMA - LON_MINIMA) * scala)).toFloat()
        val larga = LON_MASSIMA - LON_MINIMA
        fun x(lon: Int) = ((lon / 1e5 - LON_MINIMA) / larga).toFloat()
        fun y(lat: Int) = ((LAT_MASSIMA - lat / 1e5) / (LAT_MASSIMA - LAT_MINIMA)).toFloat() * alta
        val linee = l.tratti.mapIndexed { i, t ->
            val n = t.punti.size / 2
            val punti = ArrayList<Float>()
            var px = -9f
            var py = -9f
            for (j in 0 until n) {
                val a = x(t.punti[2 * j + 1])
                val b = y(t.punti[2 * j])
                if (j == 0 || j == n - 1 || kotlin.math.abs(a - px) + kotlin.math.abs(b - py) > PASSO) { punti += a; punti += b; px = a; py = b }
            }
            LineaDisegnata(punti.toFloatArray(), i in fatti)
        }
        // Quelle fatte sopra le altre.
        return MappaItalia(linee.sortedBy { it.fatta }, alta)
    }

    private const val LON_MINIMA = 6.5
    private const val LON_MASSIMA = 18.6
    private const val LAT_MINIMA = 36.6
    private const val LAT_MASSIMA = 47.1
    private const val LAT_MEDIA = 42.0
    private const val PASSO = 0.006f
}
