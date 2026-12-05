package it.miotreno.core.abbonamento

import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.riepilogo.TestoNotifica
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.viaggi.Viaggio
import kotlinx.serialization.Serializable

/** I tipi di abbonamento regionale Trenitalia più comuni. */
enum class TipoAbbonamento(val nome: Chiave, val giorni: Int) {
    SETTIMANALE(Chiave.ABBONAMENTO_SETTIMANALE, 7),
    MENSILE(Chiave.ABBONAMENTO_MENSILE, 31),
    ANNUALE(Chiave.ABBONAMENTO_ANNUALE, 365),
    ;

    companion object {
        /** Tutti i tipi, in ordine (comodo da Swift). */
        val tutti: List<TipoAbbonamento> get() = entries.toList()
    }
}

/**
 * Un abbonamento comprato dall'utente. Ogni acquisto resta salvato (serve per le spese del 730);
 * quello «attuale» è il più recente non ancora scaduto. Si sincronizza con gli altri dispositivi.
 */
@Serializable
data class Abbonamento(
    val id: String,
    val tipo: String,
    val da: Stazione,
    val a: Stazione,
    /** Primo giorno di validità (mezzanotte, ora italiana). */
    val inizioMs: Long,
    /** Ultimo giorno di validità (mezzanotte, ora italiana). */
    val scadenzaMs: Long,
    /** Quanto è costato, se l'utente l'ha scritto. */
    val prezzoCentesimi: Int? = null,
) {
    val tipoAbbonamento: TipoAbbonamento get() = TipoAbbonamento.entries.firstOrNull { it.name == tipo } ?: TipoAbbonamento.MENSILE

    /** "Roma Ostiense ↔ Roma Tiburtina". */
    val nome: String get() = "${da.nomeBello} ↔ ${a.nomeBello}"

    /** Valido ancora per tutto il giorno di scadenza. */
    fun valido(adessoMs: Long): Boolean = adessoMs < scadenzaMs + 86_400_000L && adessoMs >= inizioMs

    /** Giorni che mancano alla scadenza (0 = scade oggi; negativo = scaduto). */
    fun giorniAllaScadenza(adessoMs: Long): Int {
        val oggi = OraRoma.mezzanotte(adessoMs)
        return ((scadenzaMs - oggi + 3_600_000L) / 86_400_000L).toInt() - if (scadenzaMs < oggi) 1 else 0
    }

    /** "Scade tra 6 giorni", "Scade oggi", "Scaduto". */
    fun stato(adessoMs: Long): String {
        val giorni = giorniAllaScadenza(adessoMs)
        return when {
            giorni < 0 -> Testi.t(Chiave.ABBONAMENTO_SCADUTO)
            giorni == 0 -> Testi.t(Chiave.ABBONAMENTO_SCADE_OGGI)
            else -> Testi.t(Chiave.ABBONAMENTO_SCADE_TRA, giorni.toString())
        }
    }

    /** "Valido fino al 31/12/2026". */
    val validoFino: String get() = Testi.t(Chiave.ABBONAMENTO_VALIDO_FINO, OraRoma.data(scadenzaMs))

    /** Quando ricordare il rinnovo: [anticipoGiorni] prima della scadenza, alle 9. */
    fun istantePromemoria(anticipoGiorni: Int): Long {
        val d = OraRoma.daEpoch(scadenzaMs - anticipoGiorni * 86_400_000L + 3_600_000L)
        return OraRoma.aEpoch(d.anno, d.mese, d.giorno, 9, 0)
    }

    /** La notifica del promemoria, al momento in cui arriva. */
    fun notificaRinnovo(adessoMs: Long): TestoNotifica =
        TestoNotifica(Testi.t(Chiave.RINNOVO_TITOLO), Testi.t(Chiave.RINNOVO_TESTO, nome, stato(adessoMs)))

    /** Anno (ora italiana) in cui è stato comprato: conta per il 730 di quell'anno. */
    val annoAcquisto: Int get() = OraRoma.daEpoch(inizioMs).anno

    companion object {
        /** Un abbonamento che inizia il giorno [inizioMs]: la scadenza si calcola dal tipo. */
        fun nuovo(tipo: TipoAbbonamento, da: Stazione, a: Stazione, inizioMs: Long, prezzoCentesimi: Int?): Abbonamento {
            val inizio = OraRoma.mezzanotte(inizioMs)
            val d = OraRoma.daEpoch(inizio)
            val scadenza = when (tipo) {
                TipoAbbonamento.SETTIMANALE -> OraRoma.mezzanotte(inizio + 6 * 86_400_000L + 3_600_000L)
                // Mensile: fino all'ultimo giorno del mese solare (come i regionali Trenitalia).
                TipoAbbonamento.MENSILE -> OraRoma.aEpoch(d.anno, d.mese, OraRoma.giorniNelMese(d.anno, d.mese), 0, 0)
                // Annuale: fino al giorno prima, un anno dopo.
                TipoAbbonamento.ANNUALE -> OraRoma.mezzanotte(
                    OraRoma.aEpoch(d.anno + 1, d.mese, minOf(d.giorno, OraRoma.giorniNelMese(d.anno + 1, d.mese)), 12, 0) - 86_400_000L,
                )
            }
            return Abbonamento("${da.codice}-${a.codice}-$inizio", tipo.name, da, a, inizio, scadenza, prezzoCentesimi)
        }
    }
}

/** Detrazione degli abbonamenti al trasporto pubblico nel 730: 19% della spesa, fino a 250 euro di spesa. */
object Spese730 {
    const val TETTO_CENTESIMI = 25_000
    const val PERCENTUALE = 19

    fun totale(abbonamenti: List<Abbonamento>, anno: Int): Int =
        abbonamenti.filter { it.annoAcquisto == anno }.sumOf { it.prezzoCentesimi ?: 0 }

    fun detrazione(totaleCentesimi: Int): Int = minOf(totaleCentesimi, TETTO_CENTESIMI) * PERCENTUALE / 100

    /** "2026: spesi 300,00 €, detrazione 47,50 €". */
    fun riassunto(abbonamenti: List<Abbonamento>, anno: Int): String {
        val totale = totale(abbonamenti, anno)
        return Testi.t(Chiave.SPESE730_TESTO, anno.toString(), Formati.euro(totale), Formati.euro(detrazione(totale)))
    }

    /** Abbonamenti dell'anno senza prezzo: il totale potrebbe essere incompleto. */
    fun senzaPrezzo(abbonamenti: List<Abbonamento>, anno: Int): Int =
        abbonamenti.count { it.annoAcquisto == anno && it.prezzoCentesimi == null }
}

/** Un mese del periodo dell'abbonamento: viaggi e disservizi. */
data class MeseBonus(val anno: Int, val mese: Int, val viaggi: Int, val disservizi: Int) {
    val percentuale: Int get() = if (viaggi == 0) 0 else disservizi * 100 / viaggi
}

/** L'indennizzo su tutto il periodo dell'abbonamento. */
data class EsitoPeriodo(
    val viaggi: Int,
    val disservizi: Int,
    /** Percentuale in millesimi (114 = 11,4%). */
    val millesimi: Int,
    val mesi: List<MeseBonus>,
    val stimabile: Boolean,
    val spetta: Boolean,
    /** Il 10% del prezzo, se si conosce. */
    val importoCentesimi: Int?,
    /** Da quando si può chiedere: il giorno dopo la scadenza. */
    val chiedibileDaMs: Long,
)

/** Com'è andato un mese per l'indennizzo dell'abbonamento. */
data class EsitoBonus(
    val anno: Int,
    val mese: Int,
    val viaggi: Int,
    /** Viaggi con più di 15 minuti di ritardo o soppressi. */
    val disservizi: Int,
    /** Ci sono abbastanza viaggi per una stima. */
    val stimabile: Boolean,
    val spetta: Boolean,
    /** Quanto vale, se si conosce il prezzo dell'abbonamento. */
    val importoCentesimi: Int?,
) {
    val percentuale: Int get() = if (viaggi == 0) 0 else disservizi * 100 / viaggi
}

/**
 * Funzione «Indennizzo dell'abbonamento» (misure ART, delibera 106/2018): per ogni mese in cui almeno il 10%
 * dei treni della tratta ha più di 15 minuti di ritardo o è soppresso, all'abbonato spetta il 10%
 * dell'abbonamento mensile o settimanale, 1/12 del 10% di quello annuale. Le Regioni possono avere regole loro.
 * Qui è una stima sui viaggi registrati (i treni seguiti fino all'arrivo).
 */
object BonusAbbonamento {
    const val RITARDO_MINUTI = 15
    const val SOGLIA_PERCENTUALE = 10
    const val MINIMO_VIAGGI = 5

    fun disservizio(v: Viaggio): Boolean = v.soppresso || v.ritardo > RITARDO_MINUTI

    fun mese(viaggi: List<Viaggio>, abbonamento: Abbonamento?, anno: Int, mese: Int): EsitoBonus {
        val delMese = viaggi.filter { val d = OraRoma.daEpoch(it.partenzaMs); d.anno == anno && d.mese == mese }
        val disservizi = delMese.count { disservizio(it) }
        val stimabile = delMese.size >= MINIMO_VIAGGI
        val spetta = stimabile && disservizi * 100 >= SOGLIA_PERCENTUALE * delMese.size
        val prezzo = abbonamento?.prezzoCentesimi
        val importo = if (!spetta || prezzo == null) null else when (abbonamento.tipoAbbonamento) {
            TipoAbbonamento.ANNUALE -> prezzo * SOGLIA_PERCENTUALE / 100 / 12
            else -> prezzo * SOGLIA_PERCENTUALE / 100
        }
        return EsitoBonus(anno, mese, delMese.size, disservizi, stimabile, spetta, importo)
    }

    /**
     * Tutto il periodo dell'abbonamento, come nella tavola M3-Bonus: la percentuale di viaggi con più di 15 minuti
     * o soppressi su tutta la validità, mese per mese, e il 10% del prezzo se si supera la soglia.
     */
    fun periodo(viaggi: List<Viaggio>, abbonamento: Abbonamento): EsitoPeriodo {
        val validi = viaggi.filter { it.partenzaMs in abbonamento.inizioMs until abbonamento.scadenzaMs + 86_400_000L }
        val disservizi = validi.count { disservizio(it) }
        val mesi = mutableListOf<MeseBonus>()
        val d = OraRoma.daEpoch(abbonamento.inizioMs)
        var anno = d.anno
        var mese = d.mese
        val fine = OraRoma.daEpoch(abbonamento.scadenzaMs)
        while (anno < fine.anno || (anno == fine.anno && mese <= fine.mese)) {
            val delMese = validi.filter { val x = OraRoma.daEpoch(it.partenzaMs); x.anno == anno && x.mese == mese }
            mesi += MeseBonus(anno, mese, delMese.size, delMese.count { disservizio(it) })
            if (++mese > 12) {
                mese = 1
                anno++
            }
        }
        val stimabile = validi.size >= MINIMO_VIAGGI
        val millesimi = if (validi.isEmpty()) 0 else disservizi * 1000 / validi.size
        val spetta = stimabile && millesimi >= SOGLIA_PERCENTUALE * 10
        return EsitoPeriodo(
            viaggi = validi.size,
            disservizi = disservizi,
            millesimi = millesimi,
            mesi = mesi,
            stimabile = stimabile,
            spetta = spetta,
            importoCentesimi = abbonamento.prezzoCentesimi?.let { it * SOGLIA_PERCENTUALE / 100 },
            chiedibileDaMs = OraRoma.mezzanotte(abbonamento.scadenzaMs + 36 * 3_600_000L),
        )
    }

    /** "novembre: 4 viaggi su 30 con più di 15 minuti di ritardo o soppressi (13%)". */
    fun descrizione(e: EsitoBonus): String =
        Testi.t(Chiave.BONUS_MESE, Formati.nomeMese(e.mese), e.disservizi.toString(), e.viaggi.toString(), e.percentuale.toString())

    /** "Probabilmente ti spetta il 10%: circa 3,50 €", "Sotto la soglia del 10%", "Servono almeno 5 viaggi…". */
    fun verdetto(e: EsitoBonus): String = when {
        !e.stimabile -> Testi.t(Chiave.BONUS_POCHI_VIAGGI, MINIMO_VIAGGI.toString())
        !e.spetta -> Testi.t(Chiave.BONUS_NON_SPETTA)
        e.importoCentesimi != null -> Testi.t(Chiave.BONUS_SPETTA_IMPORTO, Formati.euro(e.importoCentesimi))
        else -> Testi.t(Chiave.BONUS_SPETTA)
    }
}
