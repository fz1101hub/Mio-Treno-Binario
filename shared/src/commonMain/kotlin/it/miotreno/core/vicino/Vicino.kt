package it.miotreno.core.vicino

import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.stima.Posizione
import it.miotreno.core.stima.Stima
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException

/**
 * Funzione «Arrivo in stazione», senza posizione in background: quando apri l'app vicino a una delle tue
 * stazioni (preferite o delle tratte), Partenze si apre su quella. La posizione si legge una volta e resta
 * sul telefono; a ViaggiaTreno vanno solo i codici delle tue stazioni, per averne le coordinate.
 */
object ArrivoInStazione {
    const val RAGGIO_KM = 0.6

    /** Non più di un controllo ogni tanto, per non cambiare scheda mentre usi l'app. */
    const val INTERVALLO_MS = 15 * 60_000L

    /** Le stazioni da guardare: preferite e quelle delle tratte, senza doppioni. */
    fun stazioni(preferite: List<Stazione>, tratte: List<Tratta>): List<Stazione> =
        (preferite + tratte.flatMap { listOf(it.da, it.a) }).distinctBy { it.codice }.take(12)

    /** La stazione più vicina entro [RAGGIO_KM], se c'è. */
    fun vicina(coordinate: Map<Stazione, Posizione>, tu: Posizione): Stazione? =
        coordinate.entries
            .map { it.key to Stima.distanzaKm(it.value, tu) }
            .filter { it.second <= RAGGIO_KM }
            .minByOrNull { it.second }
            ?.first

    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun cerca(viaggiaTreno: ViaggiaTreno, stazioni: List<Stazione>, tu: Posizione): Stazione? {
        val coordinate = mutableMapOf<Stazione, Posizione>()
        for (s in stazioni) {
            val p = try {
                viaggiaTreno.posizioneStazione(s.codice)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: continue
            coordinate[s] = p
            // Basta la prima abbastanza vicina: le altre non servono.
            if (Stima.distanzaKm(p, tu) <= RAGGIO_KM / 2) break
        }
        return vicina(coordinate, tu)
    }

    /** "Sei a Roma Tiburtina: ecco le partenze". */
    fun messaggio(stazione: Stazione): String = Testi.t(Chiave.STAZIONE_VICINA, stazione.nomeBello)
}

/**
 * Funzione «Non perdere l'ultimo treno»: la sera, in Per te, gli ultimi treni per casa (il ritorno della
 * prima tratta: da dove arrivi la mattina a dove parti).
 */
object UltimoTreno {
    /** Dalle 18 si mostra; il giorno di servizio finisce alle 3 di notte. */
    const val DALLE = 18
    const val FINE_ORA = 3

    fun daMostrare(adessoMs: Long): Boolean {
        val ora = OraRoma.daEpoch(adessoMs).ora
        return ora >= DALLE || ora < FINE_ORA
    }

    /** La fine del giorno di servizio: le 3 di notte dopo [adessoMs]. */
    fun fineServizio(adessoMs: Long): Long {
        val d = OraRoma.daEpoch(adessoMs)
        if (d.ora < FINE_ORA) return OraRoma.aEpoch(d.anno, d.mese, d.giorno, FINE_ORA, 0)
        val domani = OraRoma.daEpoch(OraRoma.mezzanotte(adessoMs) + 26 * 3_600_000L)
        return OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, FINE_ORA, 0)
    }

    /** Gli ultimi [quanti] treni tra adesso e la fine del servizio. */
    fun ultimi(soluzioni: List<Soluzione>, adessoMs: Long, quanti: Int): List<Soluzione> {
        val fine = fineServizio(adessoMs)
        return soluzioni
            .filter { it.partenzaMs in adessoMs until fine }
            .distinctBy { it.partenzaMs to it.arrivoMs }
            .sortedBy { it.partenzaMs }
            .takeLast(quanti)
    }

    /** Scarica le soluzioni fino alla fine del servizio (al massimo 5 pagine da 10). */
    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun cerca(leFrecce: LeFrecce, tratta: Tratta, adessoMs: Long, quanti: Int): List<Soluzione> {
        val idDa = leFrecce.idDi(tratta.da) ?: return emptyList()
        val idA = leFrecce.idDi(tratta.a) ?: return emptyList()
        val fine = fineServizio(adessoMs)
        val d = OraRoma.daEpoch(adessoMs)
        // Si parte dalle 20 (o da adesso, se è più tardi): gli ultimi treni non sono prima.
        var da = maxOf(adessoMs, if (d.ora >= DALLE) OraRoma.aEpoch(d.anno, d.mese, d.giorno, 20, 0) else adessoMs)
        val tutte = mutableListOf<Soluzione>()
        for (pagina in 0 until 5) {
            val trovate = leFrecce.soluzioni(idDa, idA, da)
            if (trovate.isEmpty()) break
            tutte += trovate
            val ultima = trovate.maxOf { it.partenzaMs }
            if (ultima >= fine || ultima < da) break
            da = ultima + 60_000L
        }
        return ultimi(tutte, adessoMs, quanti)
    }

    /** "Ultimo treno per Roma Ostiense: 23:42 da Roma Tiburtina, arrivo 0:03 (REG 3290)". */
    fun descrizione(s: Soluzione, verso: Tratta): String = Testi.riempi(
        Testi.t(Chiave.ULTIMO_DESCRIZIONE),
        listOf(verso.a.nomeBello, s.partenza, verso.da.nomeBello, s.arrivo, s.tratte.firstOrNull()?.nomeTreno ?: ""),
    )
}
