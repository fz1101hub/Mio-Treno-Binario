package it.miotreno.core.schermate

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.risultati.SoluzioneViva
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi

// «Arrivo entro», uguale su Android e iPhone: l'ultimo treno comodo e quello prima, per stare tranquilli.

/** Come arriva una soluzione rispetto all'ora voluta. */
enum class Comodita { ULTIMO, PRIMA, AL_LIMITE }

/** «L'ultimo comodo», «arrivi 12 min prima». */
data class EtichettaEntro(val comodita: Comodita, val titolo: String, val testo: String)

object ArrivoEntro {
    /** Quante soluzioni si mostrano: l'ultima comoda, quella prima e qualcuna di scorta. */
    internal const val QUANTE = 6
    private const val ORA_MS = 3_600_000L

    /**
     * Le ultime soluzioni che arrivano entro [entroMs], da una fonte che sa cercare solo per ora di partenza ([cerca]). Si comincia
     * poco prima dell'ora a cui bisogna partire, che dipende da quanto dura il viaggio ([durataMs], se si sa), e si va più
     * indietro solo se sono meno di [bastano]: ogni richiesta costa.
     */
    internal suspend fun ultime(adessoMs: Long, entroMs: Long, durataMs: Long?, bastano: Int = 3, cerca: suspend (Long) -> List<Soluzione>): List<Soluzione> {
        val trovate = LinkedHashMap<String, Soluzione>()
        var guardatoDa = Long.MAX_VALUE
        var finestra = (durataMs ?: (2 * ORA_MS)) + ORA_MS + ORA_MS / 4
        for (tentativo in 0 until TENTATIVI) {
            val inizio = maxOf(adessoMs, entroMs - finestra)
            if (inizio >= guardatoDa || inizio >= entroMs) break
            var da = inizio
            for (pagina in 0 until PAGINE) {
                val queste = cerca(da)
                for (s in queste) if (s.partenzaMs >= adessoMs && s.arrivoMs <= entroMs) trovate[chiaveSoluzione(s)] = s
                val ultima = queste.maxOfOrNull { it.partenzaMs } ?: break
                val veloce = queste.minOf { it.arrivoMs - it.partenzaMs }
                if (ultima >= guardatoDa || ultima + veloce > entroMs || ultima < da) break
                da = ultima + 60_000L
            }
            if (trovate.size >= bastano || inizio == adessoMs) break
            guardatoDa = inizio
            finestra = maxOf(2 * finestra, 6 * ORA_MS)
        }
        return trovate.values.sortedBy { it.partenzaMs }
    }

    /**
     * Senza i viaggi con cambi che non servono: partono prima di un altro, arrivano dopo e non hanno meno cambi. I treni diretti restano
     * tutti: il regionale più lento è quello che costa meno, o quello dell'abbonamento.
     */
    internal fun utili(soluzioni: List<Soluzione>): List<Soluzione> = soluzioni.filter { s ->
        s.cambi == 0 || soluzioni.none { a ->
            a !== s && a.partenzaMs >= s.partenzaMs && a.arrivoMs <= s.arrivoMs && a.cambi <= s.cambi && (a.partenzaMs > s.partenzaMs || a.arrivoMs < s.arrivoMs || a.cambi < s.cambi)
        }
    }

    private const val TENTATIVI = 3
    private const val PAGINE = 4

    /** Quando si arriva davvero: con il ritardo di adesso o, se non si sa, con quello di tutti i giorni; un anticipo non conta. */
    private fun previsto(v: SoluzioneViva): Long {
        val ultimo = v.tratti.lastOrNull() ?: return v.soluzione.arrivoMs
        val ritardo = ultimo.ritardoArrivo ?: ultimo.statisticheArrivo?.ritardoSolito ?: 0
        return v.soluzione.arrivoMs + ritardo.coerceAtLeast(0) * 60_000L
    }

    private fun sicura(v: SoluzioneViva): Boolean =
        v.tratti.none { it.soppresso } && v.coincidenze.none { it.stato == StatoCoincidenza.PERSA || it.stato == StatoCoincidenza.RISCHIO }

    /** Un treno è comodo se avanzano almeno questi minuti: scendere e uscire dalla stazione non è immediato. */
    private const val MARGINE_MS = 5 * 60_000L

    /**
     * Le etichette da mettere sopra le schede, per chiave: niente su quelle in più. «Quello prima» deve anche arrivare prima, se no non
     * dà nessuna sicurezza.
     */
    fun etichette(soluzioni: List<SoluzioneViva>, entroMs: Long): Map<String, EtichettaEntro> {
        val fuori = HashMap<String, EtichettaEntro>()
        var ultimoArrivoMs = 0L
        var comode = 0
        for (v in soluzioni.sortedWith(compareByDescending<SoluzioneViva> { it.soluzione.partenzaMs }.thenBy { it.soluzione.arrivoMs })) {
            val s = v.soluzione
            val arrivo = previsto(v)
            val chiave = chiaveSoluzione(s)
            if (arrivo > entroMs) {
                val vivo = v.tratti.lastOrNull()?.ritardoArrivo != null
                fuori[chiave] = EtichettaEntro(
                    Comodita.AL_LIMITE, Testi.t(Chiave.ENTRO_AL_LIMITE), Testi.t(if (vivo) Chiave.ENTRO_CON_RITARDO else Chiave.ENTRO_DI_SOLITO, OraRoma.oraMinuti(arrivo)),
                )
                continue
            }
            if (!sicura(v)) continue
            // Con il ritardo di adesso conta quello; senza, l'orario: il ritardo solito serve a scegliere.
            val vero = if (v.tratti.lastOrNull()?.ritardoArrivo != null) arrivo else s.arrivoMs
            val prima = ((entroMs - vero) / 60_000L).toInt()
            val testo = if (prima <= 0) Testi.t(Chiave.ENTRO_IN_PUNTO) else Testi.t(Chiave.ENTRO_PRIMA, Formati.durataCorta(prima))
            if (arrivo > entroMs - MARGINE_MS) {
                fuori[chiave] = EtichettaEntro(Comodita.AL_LIMITE, Testi.t(Chiave.ENTRO_AL_LIMITE), testo)
            } else if (comode == 0) {
                comode = 1
                ultimoArrivoMs = arrivo
                fuori[chiave] = EtichettaEntro(Comodita.ULTIMO, Testi.t(Chiave.ENTRO_ULTIMO), testo)
            } else if (comode == 1 && arrivo <= ultimoArrivoMs - MARGINE_MS) {
                comode = 2
                fuori[chiave] = EtichettaEntro(Comodita.PRIMA, Testi.t(Chiave.ENTRO_QUELLO_PRIMA), testo)
            }
        }
        return fuori
    }

    /** «Nessun treno arriva entro le 9:30…», quando la ricerca è vuota. */
    fun nessuna(entroMs: Long): String = Testi.t(Chiave.ENTRO_NESSUNA, OraRoma.oraMinuti(entroMs))
}
