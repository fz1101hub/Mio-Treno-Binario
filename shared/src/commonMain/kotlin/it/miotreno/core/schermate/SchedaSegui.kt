package it.miotreno.core.schermate

import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.seguito.OpzioniSegui
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TrattoSeguente
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.stima.Stima
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Biglietto
import it.miotreno.core.tratte.SceltaTariffa
import it.miotreno.core.tratte.Tariffa

// Il foglio «Segui il treno», uguale su Android e iPhone.

/** Una riga di «Segui il treno»: titolo, spiegazione, interruttore. */
data class OpzioneVista(val titolo: String, val sotto: String, val acceso: Boolean)

/** Le scelte possibili, nell'ordine della tavola. */
enum class Opzione { PARTENZA, ARRIVO, USCIRE, BINARIO, RITARDO, COINCIDENZA, SVEGLIA, EVIDENZA, FINESTRINO }

/** Cosa seguire: il primo treno (già trovato su ViaggiaTreno), dove sali e scendi, i treni dopo. */
data class RichiestaSegui(
    val titolo: String,
    val sottotitolo: String,
    val andamento: Andamento,
    /** Codici ViaggiaTreno; null = capolinea. */
    val sali: String?,
    val scendi: String?,
    val attesoA: String?,
    val seguenti: List<TrattoSeguente> = emptyList(),
) {
    /** Quando parte da dove sali, com'è in orario. */
    val partenzaMs: Long? get() = (Seguito.fermata(andamento, sali) ?: andamento.fermate.firstOrNull())?.partenzaProgrammataMs

    /** Il treno da seguire con le scelte fatte. */
    fun treno(opzioni: OpzioniSegui, anticipo: Int, piedi: Int?): TrenoSeguito = Seguito.daAndamento(andamento).copy(
        sali = sali,
        scendi = scendi,
        attesoA = attesoA,
        minutiAPiedi = piedi,
        partenzaMs = partenzaMs,
        seguenti = seguenti,
        opzioni = opzioni.copy(anticipoArrivo = anticipo, uscire = opzioni.uscire && piedi != null),
    )

    companion object {
        /** Tutto il treno, dal tabellone o dalla ricerca per numero. */
        fun perTreno(a: Andamento): RichiestaSegui {
            val primo = a.fermate.firstOrNull()
            val ultimo = a.fermate.lastOrNull { !it.soppressa }
            val ore = listOfNotNull(
                primo?.let { f -> f.orarioProgrammatoMs?.let { "${f.nomeBello} ${OraRoma.oraMinuti(it)}" } },
                ultimo?.let { f -> (f.arrivoProgrammatoMs ?: f.orarioProgrammatoMs)?.let { "${f.nomeBello} ${OraRoma.oraMinuti(it)}" } },
            )
            return RichiestaSegui(
                titolo = Testi.t(Chiave.SEGUI_IL_TRENO, "${NomiTreni.lungo(a.categoria)} ${a.numero}".trim()),
                sottotitolo = ore.joinToString(" → "),
                andamento = a,
                sali = null,
                scendi = null,
                attesoA = ultimo?.codice,
            )
        }

        /** Un treno solo, da dove sali a dove scendi. */
        fun perTappa(tappa: Tappa, a: Andamento): RichiestaSegui {
            val arrivo = a.fermate.getOrNull(trovaFermata(a.fermate, tappa.destinazione))?.codice
            return RichiestaSegui(
                titolo = Testi.t(Chiave.SEGUI_IL_TRENO, "${tappa.categoria.ifBlank { tappa.sigla }} ${tappa.numero ?: ""}".trim()),
                sottotitolo = "${NomiStazioni.bello(tappa.origine)} ${tappa.partenza} → ${NomiStazioni.bello(tappa.destinazione)} ${tappa.arrivo}",
                andamento = a,
                sali = a.fermate.getOrNull(trovaFermata(a.fermate, tappa.origine))?.codice,
                scendi = arrivo,
                attesoA = arrivo,
            )
        }
    }
}

/** Le righe con i nomi delle stazioni giuste; su [iphone] «In evidenza» è la Live Activity, su Android il Live Update. */
fun opzioniVista(r: RichiestaSegui, o: OpzioniSegui, minutiAPiedi: Int?, iphone: Boolean): List<OpzioneVista> {
    val a = r.andamento
    val sali = (Seguito.fermata(a, r.sali) ?: a.fermate.firstOrNull())?.nomeBello ?: ""
    val scendi = (Seguito.fermata(a, r.scendi) ?: a.fermate.lastOrNull { !it.soppressa })?.nomeBello ?: ""
    val atteso = (Seguito.fermata(a, r.attesoA) ?: a.fermate.lastOrNull { !it.soppressa })?.nomeBello ?: ""
    return listOf(
        OpzioneVista(Testi.t(Chiave.OPZ_PARTENZA), Testi.t(Chiave.OPZ_PARTENZA_SOTTO), o.primaDellaPartenza),
        OpzioneVista(Testi.t(Chiave.OPZ_ARRIVO_A, atteso), Testi.t(Chiave.OPZ_ARRIVO_SOTTO), o.arrivoA),
        OpzioneVista(
            Testi.t(Chiave.OPZ_USCIRE),
            if (minutiAPiedi != null) Testi.t(Chiave.OPZ_USCIRE_SOTTO, minutiAPiedi.toString(), sali) else Testi.t(Chiave.OPZ_USCIRE_SENZA, sali),
            o.uscire && minutiAPiedi != null,
        ),
        OpzioneVista(Testi.t(Chiave.OPZ_BINARIO), Testi.t(Chiave.OPZ_BINARIO_SOTTO), o.binario),
        OpzioneVista(Testi.t(Chiave.OPZ_RITARDO), Testi.t(Chiave.OPZ_RITARDO_SOTTO), o.ritardo),
        OpzioneVista(Testi.t(Chiave.OPZ_COINCIDENZA), Testi.t(Chiave.OPZ_COINCIDENZA_SOTTO), o.coincidenza),
        OpzioneVista(Testi.t(Chiave.OPZ_SVEGLIA), Testi.t(Chiave.OPZ_SVEGLIA_SOTTO, scendi), o.sveglia),
        if (iphone) OpzioneVista(Testi.t(Chiave.OPZ_EVIDENZA_IPHONE), Testi.t(Chiave.OPZ_EVIDENZA_IPHONE_SOTTO), o.inEvidenza)
        else OpzioneVista(Testi.t(Chiave.OPZ_EVIDENZA), Testi.t(Chiave.OPZ_EVIDENZA_SOTTO), o.inEvidenza),
        OpzioneVista(Testi.t(Chiave.OPZ_FINESTRINO), Testi.t(Chiave.OPZ_FINESTRINO_SOTTO), o.finestrino),
    )
}

fun OpzioniSegui.con(quale: Opzione, acceso: Boolean): OpzioniSegui = when (quale) {
    Opzione.PARTENZA -> copy(primaDellaPartenza = acceso)
    Opzione.ARRIVO -> copy(arrivoA = acceso)
    Opzione.USCIRE -> copy(uscire = acceso)
    Opzione.BINARIO -> copy(binario = acceso)
    Opzione.RITARDO -> copy(ritardo = acceso)
    Opzione.COINCIDENZA -> copy(coincidenza = acceso)
    Opzione.SVEGLIA -> copy(sveglia = acceso)
    Opzione.EVIDENZA -> copy(inEvidenza = acceso)
    Opzione.FINESTRINO -> copy(finestrino = acceso)
}

/** Per Swift, dove `copy` vuole tutti i campi. */
fun OpzioniSegui.conStima(accesa: Boolean): OpzioniSegui = copy(stima = accesa)

fun TrenoSeguito.conOpzioni(opzioni: OpzioniSegui): TrenoSeguito = copy(opzioni = opzioni)

fun TrenoSeguito.conTariffa(tariffa: Tariffa?): TrenoSeguito = copy(tariffa = tariffa?.name)

/** «Il tuo biglietto» nel foglio «Segui il treno»: le scelte, e che cosa permette quella fatta. */
data class BigliettoVista(val scelte: List<SceltaTariffa>, val scelta: Int, val regola: String)

/** Null dove le regole non si conoscono. */
fun bigliettoVista(r: RichiestaSegui, tariffa: Tariffa?): BigliettoVista? {
    val scelte = Biglietto.scelte("${r.andamento.categoria} ${r.andamento.numero}").ifEmpty { return null }
    val scelta = scelte.indexOfFirst { it.tariffa == tariffa }.coerceAtLeast(0)
    return BigliettoVista(scelte, scelta, r.partenzaMs?.let { Biglietto.regola(scelte[scelta].tariffa, it) } ?: Testi.t(Chiave.TARIFFA_SOTTO))
}

/** Le scelte di partenza: nei viaggi con cambio anche «Se la coincidenza è a rischio». */
fun RichiestaSegui.opzioniIniziali(): OpzioniSegui = OpzioniSegui(coincidenza = seguenti.isNotEmpty())

/** «Stima dalla tua posizione» in In viaggio: titolo e spiegazione. */
data class TestoStima(val titolo: String, val sotto: String)

fun testoStima(treno: TrenoSeguito, a: Andamento, minuti: Int?): TestoStima {
    if (!treno.opzioni.stima || minuti == null) return TestoStima(Testi.t(Chiave.STIMA_TITOLO), Testi.t(Chiave.STIMA_SPENTA_SOTTO))
    val arrivo = Seguito.arrivoStimato(a, treno.scendi)?.let { it + (minuti - a.ritardo) * 60_000L }
    return TestoStima(
        Stima.testo(minuti),
        listOfNotNull(arrivo?.let { Testi.t(Chiave.ARRIVO_CIRCA, OraRoma.oraMinuti(it)) }, Testi.t(Chiave.STIMA_NOTA)).joinToString(" "),
    )
}
