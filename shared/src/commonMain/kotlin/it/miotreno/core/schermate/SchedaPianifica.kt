package it.miotreno.core.schermate

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.CasaLavoro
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

/** Il giorno (da oggi: 0 = oggi) e l'ora del ritorno, in «Andata e ritorno». */
data class QuandoTorno(val giorno: Int, val ora: Int, val minuto: Int)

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

    /**
     * Il ritorno da mostrare: quello scelto, se non è prima dell'andata; altrimenti (o appena si passa ad «Andata e
     * ritorno») le 18 dello stesso giorno, o del giorno dopo se si parte dalle 15 in poi. Con l'andata «Adesso» un
     * ritorno appena passato resta: il tempo corre mentre si guardano i treni.
     */
    fun ritorno(scelto: QuandoTorno?, giorno: Int, ora: Int?, minuto: Int?, adessoMs: Long): QuandoTorno {
        val andata = OraRoma.daEpoch(quandoMs(giorno, ora, minuto, adessoMs)).let { giorno * 1440 + it.ora * 60 + it.minuto }
        val tolleranza = if (ora == null) 60 else 0
        if (scelto != null && scelto.giorno * 1440 + scelto.ora * 60 + scelto.minuto >= andata - tolleranza) return scelto
        val stessoGiorno = andata - giorno * 1440 < ANDATA_FINO_A * 60
        return QuandoTorno(if (stessoGiorno) giorno else giorno + 1, ORA_RITORNO, 0)
    }

    /** L'ora proposta per il ritorno, e fino a che ora dell'andata si torna in giornata. */
    private const val ORA_RITORNO = 18
    private const val ANDATA_FINO_A = 15

    /**
     * «Arrivo entro»: il giorno da cercare. Un'ora di oggi già passata è di domani: chi alle 22 deve essere a Milano entro
     * le 9:30 parla di domani mattina.
     */
    fun giornoEntro(giorno: Int, ora: Int, minuto: Int, adessoMs: Long): Int =
        if (giorno == 0 && quandoMs(0, ora, minuto, adessoMs) <= adessoMs) 1 else giorno

    /**
     * «Oggi · Solo andata»; per il ritorno «Domani 18:00 · Andata e ritorno», con l'ora se è stata scelta; con [entro]
     * «Domani entro le 9:30 · Solo andata».
     */
    fun sottoRisultati(giorno: Int, ora: Int?, minuto: Int?, entro: Boolean, andataRitorno: Boolean, adessoMs: Long): String {
        val quando = testoGiorno(giorno, adessoMs) + if (ora == null) "" else " " + if (entro) Testi.t(Chiave.ENTRO_LE, testoOra(ora, minuto)) else testoOra(ora, minuto)
        return quando + " · " + Testi.t(if (andataRitorno) Chiave.ANDATA_RITORNO else Chiave.SOLO_ANDATA)
    }

    /** Il campo dell'ora: «Adesso», «8:30» o «Entro le 9:30». */
    fun campoOra(ora: Int?, minuto: Int?, entro: Boolean): String =
        if (ora == null || !entro) testoOra(ora, minuto) else Testi.t(Chiave.ENTRO_LE, testoOra(ora, minuto)).replaceFirstChar { it.uppercase() }

    /** Mezzogiorno del giorno: così il cambio dell'ora legale non sposta la data. */
    fun giornoMs(giorno: Int, adessoMs: Long): Long {
        val d = OraRoma.daEpoch(adessoMs)
        return OraRoma.aEpoch(d.anno, d.mese, d.giorno, 12, 0) + giorno * 86_400_000L
    }

    /** «Oggi», «Domani» o «7 dicembre». */
    fun testoGiorno(giorno: Int, adessoMs: Long): String = when (giorno) {
        0 -> Testi.t(Chiave.OGGI)
        1 -> Testi.t(Chiave.DOMANI)
        else -> Formati.giornoBreve(giornoMs(giorno, adessoMs))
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

    /**
     * I risultati della ricerca per un viaggio: le stazioni di ViaggiaTreno e, dall'orario sul telefono, quelle che non ha
     * (ferrovie regionali, Riviera francese). Quelle con un codice di ViaggiaTreno le trova già lui, se la rete c'è e il
     * nome è quello: servono solo se non ha trovato niente («Mentone»).
     */
    fun stazioniTrovate(daViaggiaTreno: List<Stazione>, dalTelefono: List<Stazione>): List<Stazione> {
        val codici = daViaggiaTreno.map { it.codice }.toSet()
        return daViaggiaTreno + dalTelefono.filter { it.codice !in codici && (daViaggiaTreno.isEmpty() || !ViaggiaTreno.conosce(it.codice)) }.take(6)
    }

    /** Le partenze suggerite nella ricerca: casa e lavoro, le preferite e le stazioni delle tratte, senza doppioni. */
    fun stazioniSuggerite(dati: DatiUtente): List<Stazione> {
        val tratte = dati.tratte()
        val mie = tratte.filter { it.casaLavoro == CasaLavoro.ANDATA }.flatMap { listOf(it.da, it.a) }
        return (mie + dati.stazioniPreferite() + tratte.flatMap { listOf(it.da, it.a) }).distinctBy { it.codice }.take(8)
    }
}
