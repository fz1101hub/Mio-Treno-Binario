package it.miotreno.core.cambio

import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException
import kotlin.math.abs

/** Un treno che cambia orario: "7:42" → "7:45". */
data class Spostamento(val treno: String, val prima: String, val dopo: String)

/** Come cambiano gli orari di punta di una tratta con il nuovo orario. */
data class Confronto(
    val tratta: Tratta,
    val cambioMs: Long,
    val spostati: List<Spostamento>,
    /** Partenze che non ci sono più, es. "8:12 REG 3218". */
    val spariti: List<String>,
    /** Partenze nuove. */
    val nuovi: List<String>,
) {
    val uguale: Boolean get() = spostati.isEmpty() && spariti.isEmpty() && nuovi.isEmpty()

    /** Le righe da mostrare: "7:42 → 7:45 (REG 3216)", "Non c'è più: 8:12 REG 3218", "Nuovo: 8:20 REG 3220". */
    val righe: List<String>
        get() = spostati.map { Testi.t(Chiave.CAMBIO_SPOSTATO, it.prima, it.dopo, it.treno) } +
            spariti.map { Testi.t(Chiave.CAMBIO_SPARITO, it) } +
            nuovi.map { Testi.t(Chiave.CAMBIO_NUOVO, it) }
}

/**
 * Funzione «Cambio orario»: due volte l'anno (seconda domenica di dicembre e di giugno) cambia l'orario
 * dei treni. Dal mese prima a una settimana dopo, confronta le partenze di punta delle tratte salvate
 * (andata 6–10, ritorno 16–20) in un giorno feriale prima e uno dopo il cambio.
 */
object CambioOrario {
    const val GIORNI_PRIMA = 30
    const val GIORNI_DOPO = 7
    private const val MS_GIORNO = 86_400_000L

    /** Mezzanotte della seconda domenica del [mese] (12 o 6) dell'[anno], ora italiana. */
    fun data(anno: Int, mese: Int): Long {
        val primo = OraRoma.giorniDaData(anno, mese, 1)
        val giornoSettimana = OraRoma.giornoSettimana(primo) // 1 = lunedì … 7 = domenica
        val primaDomenica = 1 + (7 - giornoSettimana)
        return OraRoma.aEpoch(anno, mese, primaDomenica + 7, 0, 0)
    }

    /** Il cambio da mostrare adesso (da [GIORNI_PRIMA] giorni prima a [GIORNI_DOPO] dopo), se c'è. */
    fun inEvidenza(adessoMs: Long): Long? {
        val anno = OraRoma.daEpoch(adessoMs).anno
        return listOf(data(anno - 1, 12), data(anno, 6), data(anno, 12), data(anno + 1, 6))
            .firstOrNull { adessoMs >= it - GIORNI_PRIMA * MS_GIORNO && adessoMs < it + GIORNI_DOPO * MS_GIORNO }
    }

    /** "13/12/2026". */
    fun dataScritta(cambioMs: Long): String = OraRoma.data(cambioMs)

    /** Il martedì prima e il martedì dopo il cambio (giorni feriali tipici). */
    fun giorniConfronto(cambioMs: Long): Pair<Long, Long> =
        OraRoma.mezzanotte(cambioMs - 5 * MS_GIORNO + 3_600_000L) to OraRoma.mezzanotte(cambioMs + 2 * MS_GIORNO + 3_600_000L)

    /** Scarica e confronta gli orari di punta della tratta (andata la mattina, ritorno il pomeriggio). */
    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun confronta(leFrecce: LeFrecce, tratta: Tratta, cambioMs: Long): Confronto? {
        val idDa = leFrecce.idDi(tratta.da) ?: return null
        val idA = leFrecce.idDi(tratta.a) ?: return null
        val (prima, dopo) = giorniConfronto(cambioMs)
        val andataPrima = leFrecce.soluzioni(idDa, idA, prima + 6 * 3_600_000L)
        val andataDopo = leFrecce.soluzioni(idDa, idA, dopo + 6 * 3_600_000L)
        val ritornoPrima = leFrecce.soluzioni(idA, idDa, prima + 16 * 3_600_000L)
        val ritornoDopo = leFrecce.soluzioni(idA, idDa, dopo + 16 * 3_600_000L)
        val andata = differenze(finestra(andataPrima, prima, 6, 10), finestra(andataDopo, dopo, 6, 10))
        val ritorno = differenze(finestra(ritornoPrima, prima, 16, 20), finestra(ritornoDopo, dopo, 16, 20))
        return Confronto(
            tratta, cambioMs,
            andata.spostati + ritorno.spostati, andata.spariti + ritorno.spariti, andata.nuovi + ritorno.nuovi,
        )
    }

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

    /**
     * Abbina le partenze di prima e di dopo: stesso numero di treno, oppure stessa categoria entro 10 minuti.
     * Si confronta solo fino all'ultima partenza vista in entrambe le liste (lefrecce ne dà al massimo 10).
     */
    fun differenze(prima: List<Partenza>, dopo: List<Partenza>): Confronto {
        val nessuna = Tratta("", Stazione("", ""), Stazione("", ""))
        if (prima.isEmpty() || dopo.isEmpty()) return Confronto(nessuna, 0L, emptyList(), emptyList(), emptyList())
        val orizzonte = minOf(prima.maxOf { it.minuti }, dopo.maxOf { it.minuti })
        val a = prima.filter { it.minuti <= orizzonte }.toMutableList()
        val b = dopo.filter { it.minuti <= orizzonte }.toMutableList()
        val spostati = mutableListOf<Spostamento>()
        // 1. stesso numero
        for (p in a.toList()) {
            val d = b.firstOrNull { p.numero != null && it.numero == p.numero } ?: continue
            if (d.minuti != p.minuti) spostati += Spostamento(d.treno, p.orario, d.orario)
            a.remove(p)
            b.remove(d)
        }
        // 2. stessa categoria, entro 10 minuti (il numero a volte cambia con l'orario nuovo)
        for (p in a.toList()) {
            val d = b.filter { it.sigla == p.sigla && abs(it.minuti - p.minuti) <= 10 }.minByOrNull { abs(it.minuti - p.minuti) } ?: continue
            if (d.minuti != p.minuti) spostati += Spostamento(d.treno, p.orario, d.orario)
            a.remove(p)
            b.remove(d)
        }
        return Confronto(
            nessuna, 0L,
            spostati.sortedBy { it.prima.padStart(5, '0') },
            a.map { "${it.orario} ${it.treno}".trim() },
            b.map { "${it.orario} ${it.treno}".trim() },
        )
    }
}

/** Una partenza nella finestra di confronto. [minuti]: dalla mezzanotte. */
data class Partenza(val minuti: Int, val orario: String, val treno: String, val numero: Int?, val sigla: String)
