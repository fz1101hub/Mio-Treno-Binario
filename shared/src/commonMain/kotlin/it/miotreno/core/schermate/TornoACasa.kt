package it.miotreno.core.schermate

import it.miotreno.core.citta.Luogo
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.citta.TrattoUrbano
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.vicino.UltimoPerCasa

// «Ultimo treno per casa» con l'indirizzo di casa, uguale su Android e iPhone.

/** «22:42 da Roma Termini, a casa alle 23:31», «poi Bus 23 delle 23:08»; [avviso] che cosa succede con il treno dopo. */
data class UltimoVista(val titolo: String, val sotto: String?, val avviso: String?)

object TornoACasa {
    fun vista(u: UltimoPerCasa, verso: Tratta): UltimoVista {
        val avviso = u.dopo?.let { t ->
            val minuti = u.stradaDopo.takeIf { l -> l.isNotEmpty() && l.all { it.tipo == TipoTratto.PIEDI } }?.sumOf { it.arrivoMs - it.partenzaMs }?.let { it / 60_000L }
            if (minuti != null) Testi.t(Chiave.ULTIMO_DOPO_PIEDI, t.partenza, minuti.toString()) else Testi.t(Chiave.ULTIMO_DOPO_NIENTE, t.partenza)
        }
        val utile = u.utile ?: return UltimoVista(Testi.t(Chiave.ULTIMO_NIENTE_MEZZI), null, avviso)
        return UltimoVista(
            Testi.t(Chiave.ULTIMO_UTILE, utile.partenza, verso.da.nomeBello, OraRoma.oraMinuti(u.strada.lastOrNull()?.arrivoMs ?: utile.arrivoMs)),
            Testi.t(Chiave.ULTIMO_POI, utile.tratte.firstOrNull()?.nomeTreno.orEmpty(), strada(u.strada)), avviso,
        )
    }

    /** «Bus 23 delle 23:08 + Metro B», «a piedi 8 min». */
    private fun strada(l: List<TrattoUrbano>): String {
        val mezzi = l.filter { it.tipo == TipoTratto.MEZZO }
        val primo = mezzi.firstOrNull() ?: return SchedaUrbana.mezzi(l).replaceFirstChar { it.lowercase() }
        return (listOf(Testi.t(Chiave.ULTIMO_MEZZO_DELLE, SchedaUrbana.nome(primo), OraRoma.oraMinuti(primo.partenzaMs))) + mezzi.drop(1).map { SchedaUrbana.nome(it) }).joinToString(" + ")
    }

    /** Un indirizzo resta com'è; di una stazione scelta al suo posto si prende il punto. Null se non si sa dov'è. */
    fun indirizzo(s: Stazione): Stazione? = if (Luogo.vale(s.codice)) s else SchedaFermate.punto(s)?.let { Luogo.stazione(s.nomeBello, it.latitudine, it.longitudine) }

    /** «Casa: Via Ostiense 100», senza la città. */
    fun casa(s: Stazione): String = Testi.t(Chiave.ULTIMO_CASA, s.nome.substringBefore(','))
}
