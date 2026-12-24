package it.miotreno.core.schermate

import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.seguito.OpzioniSegui
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TrattoSeguente
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

// Il foglio «Segui il treno», uguale su Android e iPhone.

/** Una riga di «Segui il treno»: titolo, spiegazione, interruttore. */
data class OpzioneVista(val titolo: String, val sotto: String, val acceso: Boolean)

/** Le scelte possibili, nell'ordine della tavola. */
enum class Opzione { PARTENZA, ARRIVO, USCIRE, BINARIO, RITARDO, COINCIDENZA, SVEGLIA, EVIDENZA }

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
    /** Il treno da seguire con le scelte fatte. */
    fun treno(opzioni: OpzioniSegui, anticipo: Int, piedi: Int?): TrenoSeguito = Seguito.daAndamento(andamento).copy(
        sali = sali,
        scendi = scendi,
        attesoA = attesoA,
        minutiAPiedi = piedi,
        partenzaMs = (Seguito.fermata(andamento, sali) ?: andamento.fermate.firstOrNull())?.partenzaProgrammataMs,
        seguenti = seguenti,
        opzioni = opzioni.copy(anticipoArrivo = anticipo, uscire = opzioni.uscire && piedi != null),
    )

    companion object {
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

/** Le righe con i nomi delle stazioni giuste. */
fun opzioniVista(r: RichiestaSegui, o: OpzioniSegui, minutiAPiedi: Int?): List<OpzioneVista> {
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
        OpzioneVista(Testi.t(Chiave.OPZ_EVIDENZA), Testi.t(Chiave.OPZ_EVIDENZA_SOTTO), o.inEvidenza),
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
}
