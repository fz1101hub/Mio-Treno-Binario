package it.miotreno.core.schermate

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta

/** Una riga di «Le tue tratte» in Pianifica: nome corto, prossimo treno e colonna del ritardo. */
data class RigaTrattaBreve(
    val id: String,
    val nome: String,
    val sotto: String,
    /** null = il ritardo non c'è ancora (treno non partito o dato non arrivato). */
    val ritardo: Int?,
    val storico: Boolean = false,
    val preferita: Boolean = false,
    val soppresso: Boolean = false,
)

/** Pianifica, uguale su Android e iPhone: le tratte, il giorno e l'ora scelti, da dove si parte. */
object SchedaPianifica {
    const val MASSIMO_TRATTE = 5

    /** [tratta] com'è salvata; [verso] è quella mostrata adesso (dopo le 13 il ritorno). */
    fun riga(tratta: Tratta, verso: Tratta, prossimo: ProssimoTreno?, prima: Boolean): RigaTrattaBreve = RigaTrattaBreve(
        id = tratta.id,
        nome = verso.nomeBreve,
        sotto = prossimo?.let { p ->
            val binario = p.binario
            if (binario.isNullOrBlank()) Testi.t(Chiave.PROSSIMO_SENZA_BINARIO, p.soluzione.partenza)
            else Testi.t(Chiave.PROSSIMO_BINARIO, p.soluzione.partenza, binario)
        } ?: "",
        ritardo = prossimo?.ritardo,
        preferita = prima,
        soppresso = prossimo?.soppresso == true,
    )

    /** L'istante da cercare: [giorno] da oggi (0 = oggi) e l'ora scelta, in ora italiana; senza ora, adesso. */
    fun quandoMs(giorno: Int, ora: Int?, minuto: Int?, adessoMs: Long): Long {
        val d = OraRoma.daEpoch(giornoMs(giorno, adessoMs))
        val adesso = OraRoma.daEpoch(adessoMs)
        if (ora == null && giorno == 0) return adessoMs
        return OraRoma.aEpoch(d.anno, d.mese, d.giorno, ora ?: adesso.ora, if (ora == null) adesso.minuto else minuto ?: 0)
    }

    /** Mezzogiorno del giorno: così il cambio dell'ora legale non sposta la data. */
    fun giornoMs(giorno: Int, adessoMs: Long): Long {
        val d = OraRoma.daEpoch(adessoMs)
        return OraRoma.aEpoch(d.anno, d.mese, d.giorno, 12, 0) + giorno * 86_400_000L
    }

    /** «Oggi», «Domani» o «7 dicembre». */
    fun testoGiorno(giorno: Int, adessoMs: Long): String = when (giorno) {
        0 -> Testi.t(Chiave.OGGI)
        1 -> Testi.t(Chiave.DOMANI)
        else -> OraRoma.daEpoch(giornoMs(giorno, adessoMs)).let { "${it.giorno} ${Formati.nomeMese(it.mese)}" }
    }

    /** «Adesso» o «8:30». */
    fun testoOra(ora: Int?, minuto: Int?): String =
        if (ora == null) Testi.t(Chiave.ADESSO) else "$ora:${(minuto ?: 0).toString().padStart(2, '0')}"

    /** «Parti dalla tratta dell'abbonamento»: le stazioni da proporre quando Pianifica è vuota, nel verso del momento. */
    fun stazioniAbbonamento(dati: DatiUtente): Pair<Stazione, Stazione>? {
        if (!dati.partiDaAbbonamento) return null
        val a = dati.abbonamentoAttuale(adessoMs()) ?: return null
        val ritorno = dati.ritornoDalle13 && OraRoma.daEpoch(adessoMs()).ora >= Tratta.ORA_RITORNO
        return if (ritorno) a.a to a.da else a.da to a.a
    }

    /** Le partenze suggerite nella ricerca: le preferite e le stazioni delle tratte, senza doppioni. */
    fun stazioniSuggerite(dati: DatiUtente): List<Stazione> =
        (dati.stazioniPreferite() + dati.tratte().flatMap { listOf(it.da, it.a) }).distinctBy { it.codice }.take(8)
}
