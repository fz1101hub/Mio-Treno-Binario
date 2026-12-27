package it.miotreno.core.schermate

import it.miotreno.core.abbonamento.Abbonamento
import it.miotreno.core.abbonamento.BonusAbbonamento
import it.miotreno.core.abbonamento.ContoAbbonamento
import it.miotreno.core.abbonamento.Conviene
import it.miotreno.core.abbonamento.EsitoPeriodo
import it.miotreno.core.abbonamento.Spese730
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.viaggi.Viaggio

// «Abbonamento», «Indennizzo dell'abbonamento» e «Spese per il 730», uguali su Android e iPhone.

/** La schermata Abbonamento, senza i comandi. */
data class PaginaAbbonamento(
    val abbonamento: Abbonamento,
    /** «Annuale regionale». */
    val tipo: String,
    /** «Scade tra 6 giorni». */
    val stato: String,
    val giorni: Int,
    /** «Valido fino a lunedì 7 dicembre 2026». */
    val validoFino: String,
    /** «Avviso attivo da lunedì 30 novembre…», null se non c'è un promemoria. */
    val notaPromemoria: String?,
    /** «Pianifica propone già Roma Ostiense e Roma Tiburtina». */
    val notaTratta: String,
    /** Null con la funzione spenta. */
    val statoBonus: String?,
    val bonusBuono: Boolean,
    val statoSpese: String?,
)

/** Un mese del grafico dell'indennizzo. */
data class MeseIndennizzo(val iniziale: String, val nome: String, val percentuale: Int, val oltreSoglia: Boolean)

data class PaginaBonus(
    val etichetta: String,
    val titolo: String,
    val righe: List<String>,
    /** «11,4%». */
    val percentuale: String,
    /** «446 su 3.912 treni della tratta controllati da Mio Treno». */
    val suViaggi: String,
    val mesi: List<MeseIndennizzo>,
    /** Il valore in cima al grafico (almeno 20). */
    val massimo: Int,
    val spetta: Boolean,
    val conDati: Boolean,
    /** «Ricordamelo il 8 dicembre». */
    val ricorda: String,
    val chiedibileDaMs: Long,
)

data class VoceSpesa(val nome: String, val nota: String, val avviso: Boolean, val prezzo: String?)

data class PaginaSpese(val anno: Int, val etichetta: String, val detrazione: String, val sotto: String, val voci: List<VoceSpesa>)

/** Un promemoria degli abbonamenti; [quandoMs] null: non serve più, va tolto. */
data class PromemoriaAbbonamento(val nome: String, val quandoMs: Long?, val titolo: String, val testo: String, val apri: String)

/** «Ti conviene l'abbonamento?»: i tre numeri, da correggere, e la risposta. */
data class ContoVista(
    /** «Roma Ostiense ↔ Orte». */
    val tratta: String,
    val da: Stazione,
    val a: Stazione,
    val veloce: Boolean,
    /** «5,20», «55,00»: quello che c'è già nei campi; vuoti se non si sa. */
    val biglietto: String,
    val mese: String,
    val viaggi: Int,
    /** Da dove vengono i viaggi: dal diario, o una stima. */
    val notaViaggi: String,
    /** «L'abbonamento ti conviene»; null se manca un prezzo. */
    val titolo: String?,
    val testo: String?,
    val soglia: String?,
    val conviene: Boolean,
)

object Abbonamenti {
    /** «Ti conviene?» per l'abbonamento salvato o, senza, per la prima tratta; null se non c'è una tratta. [trovato]: il biglietto di lefrecce.it. */
    fun conto(dati: DatiUtente, stato: StatoSincronizzato, viaggi: List<Viaggio>, trovato: Int?, adessoMs: Long): ContoVista? {
        val abbonamento = attuale(dati.abbonamentiDa(stato), adessoMs)
        val prima = dati.tratteDa(stato).firstOrNull()
        val da = abbonamento?.da ?: prima?.da ?: return null
        val a = abbonamento?.a ?: prima?.a ?: return null
        val veloce = abbonamento?.veloce == true
        val scritto = dati.contoAbbonamento?.takeIf { it.tratta == chiaveConto(da, a) }
        val biglietto = scritto?.bigliettoCentesimi ?: trovato
        val mese = scritto?.meseCentesimi ?: abbonamento?.let(Conviene::alMese)
        val dalDiario = Conviene.viaggiDelMese(viaggi, da, a, veloce, adessoMs)
        val quanti = scritto?.viaggi ?: dalDiario ?: VIAGGI_DI_BASE
        val e = if (biglietto == null || mese == null) null else Conviene.esito(quanti, biglietto, mese)
        return ContoVista(
            tratta = "${da.nomeBello} ↔ ${a.nomeBello}", da = da, a = a, veloce = veloce,
            biglietto = ViaggiLavoro.prezzoDaScrivere(biglietto), mese = ViaggiLavoro.prezzoDaScrivere(mese), viaggi = quanti,
            notaViaggi = if (dalDiario != null) Testi.t(Chiave.CONTO_DAL_DIARIO, dalDiario.toString()) else Testi.t(Chiave.CONTO_STIMA),
            titolo = e?.let { Testi.t(if (it.risparmio > 0) Chiave.CONTO_CONVIENE else if (it.risparmio < 0) Chiave.CONTO_NON_CONVIENE else Chiave.CONTO_UGUALE) },
            testo = e?.let { x ->
                Testi.riempi(Testi.t(Chiave.CONTO_TESTO), listOf(quanti.toString(), Formati.euro(biglietto!!), Formati.euro(x.spesaBiglietti), Formati.euro(mese!!))) +
                    if (x.risparmio == 0) "" else " " + Testi.t(if (x.risparmio > 0) Chiave.CONTO_RISPARMI else Chiave.CONTO_SPENDI, Formati.euro(kotlin.math.abs(x.risparmio)))
            },
            soglia = e?.let { Testi.t(Chiave.CONTO_SOGLIA, it.daViaggi.toString()) },
            conviene = (e?.risparmio ?: 0) > 0,
        )
    }

    private fun chiaveConto(da: Stazione, a: Stazione) = listOf(da.codice, a.codice).sorted().joinToString("-")

    /** Salva quello che si è scritto: un campo lasciato vuoto torna a quello che si sa già. */
    fun scriviConto(dati: DatiUtente, c: ContoVista, biglietto: String? = null, mese: String? = null, viaggi: Int? = null) {
        val chiave = chiaveConto(c.da, c.a)
        val prima = dati.contoAbbonamento?.takeIf { it.tratta == chiave } ?: ContoAbbonamento(chiave)
        dati.contoAbbonamento = prima.copy(
            bigliettoCentesimi = if (biglietto != null) ViaggiLavoro.centesimi(biglietto) else prima.bigliettoCentesimi,
            meseCentesimi = if (mese != null) ViaggiLavoro.centesimi(mese) else prima.meseCentesimi,
            viaggi = viaggi?.coerceIn(1, 200) ?: prima.viaggi,
        )
    }

    /** Venti giorni di lavoro, andata e ritorno. */
    private const val VIAGGI_DI_BASE = 40

    /** Quello valido adesso, o l'ultimo a scadere. */
    fun attuale(abbonamenti: List<Abbonamento>, adessoMs: Long): Abbonamento? =
        abbonamenti.firstOrNull { it.valido(adessoMs) } ?: abbonamenti.maxByOrNull { it.scadenzaMs }

    fun pagina(dati: DatiUtente, abbonamenti: List<Abbonamento>, viaggi: List<Viaggio>, adessoMs: Long): PaginaAbbonamento? {
        val a = attuale(abbonamenti, adessoMs) ?: return null
        val bonus = BonusAbbonamento.periodo(viaggi, a)
        val anno = OraRoma.daEpoch(adessoMs).anno
        return PaginaAbbonamento(
            abbonamento = a,
            tipo = a.nomeTipo,
            stato = a.stato(adessoMs),
            giorni = a.giorniAllaScadenza(adessoMs),
            validoFino = Testi.t(Chiave.VALIDO_FINO_A, Formati.giornoEsteso(a.scadenzaMs, conAnno = true)),
            notaPromemoria = dati.prossimoPromemoriaRinnovo(adessoMs)?.let { Testi.t(Chiave.NOTA_RINNOVO, Formati.giornoEsteso(it, conAnno = false)) },
            notaTratta = Testi.t(Chiave.PARTI_DA_TRATTA_NOTA, a.da.nomeBello, a.a.nomeBello),
            statoBonus = if (dati.attiva(Funzione.BONUS)) statoBonus(bonus) else null,
            bonusBuono = bonus.spetta,
            statoSpese = if (dati.attiva(Funzione.SPESE)) {
                Testi.t(Chiave.SPESE_STATO, anno.toString(), Formati.euro(Spese730.detrazione(Spese730.totale(abbonamenti, anno))))
            } else {
                null
            },
        )
    }

    private fun statoBonus(e: EsitoPeriodo): String = when {
        !e.stimabile -> Testi.t(Chiave.BONUS_STATO_POCHI, BonusAbbonamento.MINIMO_VIAGGI.toString())
        e.spetta -> Testi.t(Chiave.BONUS_STATO_SPETTA, Formati.giornoBreve(e.chiedibileDaMs))
        e.sottoMinimo -> Testi.t(Chiave.BONUS_SOTTO_MINIMO)
        else -> Testi.t(Chiave.BONUS_STATO_SOTTO, percentuale(e.millesimi))
    }

    /** 114 → "11,4%". */
    fun percentuale(millesimi: Int): String = Formati.decimi(millesimi) + "%"

    /** "Ostiense ↔ Tiburtina": senza la città, se è la stessa. */
    fun trattaSenzaCitta(a: Abbonamento): String {
        val primo = a.da.nomeBello.substringBefore(' ')
        return if (a.da.nomeBello.startsWith("$primo ") && a.a.nomeBello.startsWith("$primo ")) {
            "${a.da.nomeBello.removePrefix("$primo ")} ↔ ${a.a.nomeBello.removePrefix("$primo ")}"
        } else {
            a.nome
        }
    }

    fun bonus(a: Abbonamento, viaggi: List<Viaggio>): PaginaBonus {
        val e = BonusAbbonamento.periodo(viaggi, a)
        val iniziali = Testi.t(Chiave.INIZI_MESI).split(',')
        val importo = e.importoCentesimi
        val prezzo = a.prezzoCentesimi
        return PaginaBonus(
            etichetta = "${Testi.t(a.tipoAbbonamento.nome)} · ${trattaSenzaCitta(a)}",
            titolo = Testi.t(
                when {
                    !e.stimabile -> Chiave.BONUS_TITOLO_POCHI
                    e.spetta -> Chiave.BONUS_TITOLO_SPETTA
                    e.sottoMinimo -> Chiave.BONUS_TITOLO_MINIMO
                    else -> Chiave.BONUS_TITOLO_SOTTO
                },
            ),
            righe = when {
                !e.stimabile -> listOf(Testi.t(Chiave.BONUS_STATO_POCHI, BonusAbbonamento.MINIMO_VIAGGI.toString()))
                e.spetta -> listOfNotNull(
                    if (importo != null && prezzo != null) Testi.t(Chiave.BONUS_CIRCA, Formati.euroBreve(importo), Formati.euroBreve(prezzo)) else null,
                    Testi.t(Chiave.BONUS_CHIEDI_DA, Formati.giornoEsteso(e.chiedibileDaMs, conAnno = false)),
                )
                e.sottoMinimo -> listOf(Testi.t(Chiave.BONUS_SOTTO_MINIMO))
                else -> emptyList()
            },
            percentuale = percentuale(e.millesimi),
            suViaggi = Testi.t(Chiave.BONUS_SU_VIAGGI, Formati.migliaia(e.disservizi), Formati.migliaia(e.viaggi)),
            mesi = e.mesi.map {
                MeseIndennizzo(iniziali.getOrElse(it.mese - 1) { "" }, Formati.nomeMese(it.mese), it.percentuale, it.percentuale >= BonusAbbonamento.SOGLIA_PERCENTUALE)
            },
            massimo = maxOf(20, e.mesi.maxOfOrNull { it.percentuale } ?: 0),
            spetta = e.spetta,
            conDati = e.viaggi > 0,
            ricorda = Testi.t(Chiave.RICORDAMI_IL, Formati.giornoBreve(e.chiedibileDaMs)),
            chiedibileDaMs = e.chiedibileDaMs,
        )
    }

    fun spese(abbonamenti: List<Abbonamento>, anno: Int): PaginaSpese {
        val totale = Spese730.totale(abbonamenti, anno)
        return PaginaSpese(
            anno = anno,
            etichetta = Testi.t(Chiave.SPESE_ETICHETTA, anno.toString(), (anno + 1).toString()),
            detrazione = Formati.euro(Spese730.detrazione(totale)),
            sotto = Testi.t(if (totale > Spese730.TETTO_CENTESIMI) Chiave.SPESE_OLTRE_TETTO else Chiave.SPESE_HAI_SPESO, Formati.euroBreve(totale)),
            voci = abbonamenti.filter { it.annoAcquisto == anno }.sortedBy { it.inizioMs }.map { a ->
                VoceSpesa(
                    nome = "${a.nomeTipo} ${trattaSenzaCitta(a)}",
                    nota = Testi.t(Chiave.ABBONAMENTO_DAL, Formati.giornoBreve(a.inizioMs)) +
                        if (a.prezzoCentesimi == null) " · " + Testi.t(Chiave.PREZZO_DA_AGGIUNGERE) else "",
                    avviso = a.prezzoCentesimi == null,
                    prezzo = a.prezzoCentesimi?.let { Formati.euroBreve(it) },
                )
            },
        )
    }

    /**
     * I promemoria legati agli abbonamenti, da rimettere a ogni avvio e a ogni cambiamento:
     * - l'indennizzo, alle 9 del primo giorno in cui si può chiedere (il giorno dopo la scadenza, anche se hai già rinnovato);
     * - il 730, il 30 aprile dell'anno dopo le spese, quando di solito c'è già il precompilato.
     */
    fun promemoria(dati: DatiUtente, abbonamenti: List<Abbonamento>, adessoMs: Long): List<PromemoriaAbbonamento> {
        fun alle9(ms: Long) = OraRoma.daEpoch(ms).let { OraRoma.aEpoch(it.anno, it.mese, it.giorno, 9, 0) }
        val bonus = if (dati.attiva(Funzione.BONUS) && dati.ricordaIndennizzo) abbonamenti.map { alle9(it.fineMs) }.filter { it > adessoMs }.minOrNull() else null
        val anno = OraRoma.daEpoch(adessoMs).anno
        val spese = if (dati.attiva(Funzione.SPESE) && dati.ricorda730) {
            listOf(anno - 1, anno).firstOrNull { promemoria730(it) > adessoMs && Spese730.totale(abbonamenti, it) > 0 }
        } else {
            null
        }
        return listOf(
            PromemoriaAbbonamento("bonus", bonus, Testi.t(Chiave.PROMEMORIA_BONUS_TITOLO), Testi.t(Chiave.PROMEMORIA_BONUS_TESTO), "bonus"),
            PromemoriaAbbonamento("730", spese?.let(::promemoria730), Testi.t(Chiave.PROMEMORIA730_TITOLO), testo730(abbonamenti, spese ?: anno), "spese730"),
        )
    }

    private fun promemoria730(annoSpese: Int): Long = OraRoma.aEpoch(annoSpese + 1, 4, 30, 9, 0)

    private fun testo730(abbonamenti: List<Abbonamento>, anno: Int): String =
        Testi.t(Chiave.PROMEMORIA730_TESTO, anno.toString(), Formati.euro(Spese730.detrazione(Spese730.totale(abbonamenti, anno))))
}
