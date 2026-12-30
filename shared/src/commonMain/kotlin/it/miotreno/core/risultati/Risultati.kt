package it.miotreno.core.risultati

import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.fonti.Francia
import it.miotreno.core.fonti.InterpreteMonitor
import it.miotreno.core.fonti.Italo
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.puntualita.PuntualitaFermata
import it.miotreno.core.puntualita.StatistichePuntualita
import it.miotreno.core.tempo.OraRoma
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Come sta una coincidenza con i ritardi di adesso (come nella tavola Risultati e nella skill). */
enum class StatoCoincidenza { REGGE, RISCHIO, PERSA, ORARIO }

/** Un treno di una soluzione, con quello che dicono ViaggiaTreno adesso e le statistiche di Binario. */
data class TrattoVivo(
    val tappa: Tappa,
    /** Ritardo alla partenza di questo tratto: null se il treno non è ancora partito o non si sa. */
    val ritardoPartenza: Int?,
    /** Ritardo previsto all'arrivo di questo tratto. */
    val ritardoArrivo: Int?,
    val soppresso: Boolean,
    val binarioPartenza: String?,
    /** Il binario di prima, se quello effettivo è cambiato. */
    val binarioPartenzaPrima: String?,
    val binarioPartenzaConfermato: Boolean,
    val binarioArrivo: String?,
    val codicePartenza: String?,
    val codiceArrivo: String?,
    /** Statistiche alla stazione di partenza e di arrivo del tratto (almeno 5 rilevazioni). */
    val statistichePartenza: PuntualitaFermata?,
    val statisticheArrivo: PuntualitaFermata?,
) {
    /** Le statistiche dicono «in orario» secondo la categoria del treno. */
    fun volteInOrarioArrivo(): Pair<Int, Int>? =
        statisticheArrivo?.let { it.volteInOrario(tappa.sigla.ifEmpty { tappa.categoria }) to it.campioni }
}

/** Una coincidenza tra due tratti. */
data class Coincidenza(
    val stato: StatoCoincidenza,
    /** Dove si cambia. */
    val stazione: String,
    /** Quando arrivi davvero, col ritardo ("20:57"); null se non si sa. */
    val arriviAlle: String?,
    /** Minuti che restano per cambiare, col ritardo di adesso (o quelli previsti dall'orario). */
    val restano: Int,
    /** Minuti che servono per cambiare treno. */
    val servono: Int,
    /** Quante volte, di solito, il treno in arrivo lascia il tempo di cambiare: (volte, rilevazioni). */
    val riesce: Pair<Int, Int>?,
    /** Orario di partenza del treno dopo, per la coincidenza persa. */
    val parteAlle: String,
    /** Non è un cambio: è la tappa scelta con «Passando per». */
    val sosta: Boolean = false,
)

data class SoluzioneViva(
    val soluzione: Soluzione,
    val tratti: List<TrattoVivo>,
    /** Una per ogni cambio (tratti.size - 1). */
    val coincidenze: List<Coincidenza>,
) {
    /** Probabilità (0–1) di arrivare in orario, dalle statistiche: null se mancano. */
    val affidabilita: Double?
        get() {
            var p = 1.0
            for (t in tratti) {
                val (volte, campioni) = t.volteInOrarioArrivo() ?: return null
                p *= volte.toDouble() / campioni
            }
            for (c in coincidenze) {
                val (volte, campioni) = c.riesce ?: continue
                p *= volte.toDouble() / campioni
            }
            return p
        }

    /** La coincidenza messa peggio, per il riassunto in fondo alla scheda. */
    val coincidenzaPeggiore: Coincidenza?
        get() = coincidenze.minByOrNull {
            when (it.stato) {
                StatoCoincidenza.PERSA -> 0
                StatoCoincidenza.RISCHIO -> 1
                StatoCoincidenza.REGGE -> 2
                StatoCoincidenza.ORARIO -> 3
            }
        }
}

enum class FiltroSoluzioni { TUTTI, DIRETTI, PIU_VELOCI, MENO_CAMBI, PIU_AFFIDABILI }

object Risultati {
    /** Sotto questi minuti la coincidenza è persa. */
    const val MINIMO_PER_CAMBIARE = 2

    /**
     * Aggiunge alle soluzioni di lefrecce.it ritardi, binari e coincidenze di adesso (ViaggiaTreno) e le
     * statistiche di Binario. I ritardi di adesso valgono solo per i treni di oggi.
     */
    suspend fun arricchisci(
        viaggiaTreno: ViaggiaTreno,
        statistiche: StatistichePuntualita?,
        soluzioni: List<Soluzione>,
    ): List<SoluzioneViva> = coroutineScope {
        // Per numero e sigla (Italo si chiede a Italo, le ferrovie che ViaggiaTreno non segue non si chiedono); poi
        // ogni tratta tiene l'andamento solo se è proprio il suo treno (ViaggiaTreno.scegli).
        // Quelli che partono fra poco si guardano anche sul monitor della stazione, per il binario.
        val tappe = soluzioni.flatMap { it.tratte }.distinct()
        val monitorati = tappe.filter { viaggiaTreno.daConfermare(it) }.map { t -> async { t to viaggiaTreno.rigaMonitor(t) } }
        val numeri = soluzioni.flatMap { s -> s.tratte.mapNotNull { t -> t.numero?.let { chiaveTreno(t.sigla) to it } } }.distinct()
        val andamenti = numeri.map { chiave ->
            async {
                chiave to try {
                    val (sigla, n) = chiave
                    viaggiaTreno.andamentiPerSigla(sigla, n)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        }.awaitAll().toMap()
        // Dove ViaggiaTreno non ha risposto basta il monitor di RFI.
        fun chiave(t: Tappa) = t.numero?.let { chiaveTreno(t.sigla) to it }
        fun muto(t: Tappa) = chiave(t).let { it in andamenti && andamenti[it] == null }
        val righe = monitorati.awaitAll().toMap() +
            tappe.filter { muto(it) && !viaggiaTreno.daConfermare(it) }.map { t -> async { t to viaggiaTreno.rigaMonitor(t) } }.awaitAll()
        soluzioni.map { s ->
            val tratti = s.tratte.map { t ->
                val andamento = chiave(t)?.let { andamenti[it] }?.let { ViaggiaTreno.scegli(it, t) }?.let { viaggiaTreno.confermato(it, t, righe[t]) }
                    ?: righe[t]?.takeIf { muto(t) }?.let { InterpreteMonitor.andamento(it, t) }
                tratto(t, andamento, andamento != null && ViaggiaTreno.diQuestaCorsa(andamento, t), statistiche)
            }
            SoluzioneViva(s, tratti, coincidenze(s, tratti))
        }
    }

    /** Le sigle che si chiedono allo stesso modo diventano una sola chiave (tutto ViaggiaTreno: ""). */
    private fun chiaveTreno(sigla: String): String =
        if (sigla == Italo.SIGLA || sigla in Francia.SIGLE || sigla in ViaggiaTreno.SENZA_VIAGGIATRENO) sigla else ""

    fun tratto(t: Tappa, andamento: Andamento?, diOggi: Boolean, statistiche: StatistichePuntualita?): TrattoVivo {
        val da = andamento?.fermate?.let { trova(it, t.origine) }
        val a = andamento?.fermate?.let { trova(it, t.destinazione) }
        val vivo = diOggi && andamento?.ritardoNoto == true
        val numero = t.numero
        val statDa = if (numero != null && da != null) statistiche?.fermata(numero, da.codice)?.second else null
        val statA = if (numero != null && a != null) statistiche?.fermata(numero, a.codice)?.second else null
        return TrattoVivo(
            tappa = t,
            ritardoPartenza = when {
                !vivo -> null
                da != null && da.passata -> da.ritardo
                else -> andamento?.ritardo
            },
            ritardoArrivo = when {
                !vivo -> null
                a != null && a.passata -> a.ritardo
                else -> andamento?.ritardo
            },
            soppresso = diOggi && (andamento?.soppresso == true || da?.soppressa == true || a?.soppressa == true),
            // Il binario di oggi non dice niente di domani: vale quello previsto.
            binarioPartenza = if (diOggi) da?.binario else da?.binarioProgrammato,
            binarioPartenzaPrima = da?.let { f ->
                val effettivo = f.binarioEffettivo
                val programmato = f.binarioProgrammato
                if (diOggi && effettivo != null && programmato != null && effettivo != programmato) programmato else null
            },
            binarioPartenzaConfermato = diOggi && da?.binarioEffettivo != null,
            binarioArrivo = if (diOggi) a?.binario else a?.binarioProgrammato,
            codicePartenza = da?.codice,
            codiceArrivo = a?.codice,
            statistichePartenza = statDa,
            statisticheArrivo = statA,
        )
    }

    /** I cambi di [s]; dove ci si ferma apposta non è un cambio, e si perde solo se il treno arriva dopo che l'altro è partito. */
    fun coincidenze(s: Soluzione, tratti: List<TrattoVivo>): List<Coincidenza> = tratti.zipWithNext { x, y -> coincidenza(x, y) }.mapIndexed { i, c ->
        if (i + 1 != s.sosta) c
        else c.copy(
            stato = if (c.stato == StatoCoincidenza.PERSA) c.stato else StatoCoincidenza.ORARIO, riesce = null, sosta = true,
            arriviAlle = c.arriviAlle ?: tratti[i].tappa.arrivo,
        )
    }

    fun coincidenza(arrivo: TrattoVivo, partenza: TrattoVivo): Coincidenza {
        // Con un tratto a piedi fra le due stazioni, i minuti per camminare non sono tempo per cambiare.
        val previsti = ((partenza.tappa.partenzaMs - arrivo.tappa.arrivoMs) / 60_000L).toInt() - (partenza.tappa.piediPrimaMinuti ?: 0)
        val servono = TempoCambio.servono(previsti)
        val ritArrivo = arrivo.ritardoArrivo
        val restano = previsti + (partenza.ritardoPartenza ?: 0) - (ritArrivo ?: 0)
        val stato = when {
            partenza.soppresso -> StatoCoincidenza.PERSA
            // Senza ritardi da guardare, è stretta solo per chi ha chiesto più tempo di quello che c'è.
            ritArrivo == null -> if (previsti < servono) StatoCoincidenza.RISCHIO else StatoCoincidenza.ORARIO
            restano < MINIMO_PER_CAMBIARE -> StatoCoincidenza.PERSA
            restano < servono -> StatoCoincidenza.RISCHIO
            else -> StatoCoincidenza.REGGE
        }
        val riesce = arrivo.statisticheArrivo?.takeIf { previsti >= servono }?.let { it.entro(previsti - servono) to it.campioni }
        return Coincidenza(
            stato = stato,
            stazione = arrivo.tappa.destinazione,
            arriviAlle = (ritArrivo ?: 0.takeIf { stato == StatoCoincidenza.RISCHIO })?.let { OraRoma.oraMinuti(arrivo.tappa.arrivoMs + it * 60_000L) },
            restano = restano,
            servono = servono,
            riesce = riesce,
            parteAlle = partenza.tappa.partenza,
        )
    }

    /** «Porta a porta» con il treno in ritardo: la strada dopo si rifà da quando si scende davvero. */
    suspend fun conRitardo(v: SoluzioneViva): SoluzioneViva {
        val ritardo = v.tratti.lastOrNull()?.ritardoArrivo ?: return v
        return if (ritardo < RITARDO_DA_RIFARE || v.soluzione.dopo.isEmpty()) v else v.copy(soluzione = PortaAPorta.conRitardo(v.soluzione, ritardo))
    }

    /** Sotto questi minuti la strada dopo il treno resta quella dell'orario. */
    private const val RITARDO_DA_RIFARE = 3

    fun filtra(soluzioni: List<SoluzioneViva>, filtro: FiltroSoluzioni): List<SoluzioneViva> = when (filtro) {
        FiltroSoluzioni.TUTTI -> soluzioni
        FiltroSoluzioni.DIRETTI -> soluzioni.filter { it.soluzione.cambi == 0 }
        FiltroSoluzioni.PIU_VELOCI -> soluzioni.sortedWith(compareBy({ it.soluzione.durataStimata }, { it.soluzione.partenzaMs }))
        FiltroSoluzioni.MENO_CAMBI -> soluzioni.sortedWith(compareBy({ it.soluzione.cambi }, { it.soluzione.partenzaMs }))
        FiltroSoluzioni.PIU_AFFIDABILI -> soluzioni.sortedWith(
            compareByDescending<SoluzioneViva> { it.affidabilita ?: -1.0 }.thenBy { it.soluzione.partenzaMs },
        )
    }

    private fun trova(fermate: List<Fermata>, nome: String): Fermata? =
        fermate.filter { LeFrecce.somiglianza(it.nome, nome) > 0.85 }.maxByOrNull { LeFrecce.somiglianza(it.nome, nome) }
}
