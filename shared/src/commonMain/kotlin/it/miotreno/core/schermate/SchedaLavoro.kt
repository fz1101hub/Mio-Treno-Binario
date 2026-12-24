package it.miotreno.core.schermate

import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.viaggi.NotaSpese
import it.miotreno.core.viaggi.Viaggio

// «Viaggi di lavoro», uguale su Android e iPhone.

/** Un viaggio della lista: «Giovedì 12 novembre · Roma Termini → Milano Centrale · Frecciarossa 9524 · 7:10». */
data class VoceLavoro(val id: String, val data: String, val tratta: String, val treno: String, val prezzo: String?)

data class PaginaLavoro(
    /** «Novembre 2026». */
    val mese: String,
    /** «Novembre 2026 · 4 viaggi». */
    val etichetta: String,
    val totale: String,
    val daCompletare: Int,
    /** «1 prezzo da completare», «Prezzi completi»; null senza viaggi. */
    val stato: String?,
    /** I viaggi segnati come lavoro. */
    val voci: List<VoceLavoro>,
    /** Gli altri viaggi del mese, da segnare con un tocco. */
    val altri: List<VoceLavoro>,
    /** I viaggi da mettere nei file. */
    val viaggi: List<Viaggio>,
)

object ViaggiLavoro {
    fun pagina(viaggi: List<Viaggio>, anno: Int, mese: Int): PaginaLavoro {
        val lavoro = NotaSpese.delMese(viaggi, anno, mese)
        val altri = viaggi.filter { val d = OraRoma.daEpoch(it.partenzaMs); !it.lavoro && d.anno == anno && d.mese == mese }.sortedBy { it.partenzaMs }
        val nome = "${Formati.nomeMese(mese).replaceFirstChar { it.uppercase() }} $anno"
        val mancano = lavoro.count { it.prezzoCentesimi == null }
        return PaginaLavoro(
            mese = nome,
            etichetta = if (lavoro.size == 1) Testi.t(Chiave.NOTA_SPESE_ETICHETTA_UNO, nome) else Testi.t(Chiave.NOTA_SPESE_ETICHETTA, nome, lavoro.size.toString()),
            totale = Formati.euro(NotaSpese.totale(lavoro)),
            daCompletare = mancano,
            stato = when {
                lavoro.isEmpty() -> null
                mancano == 0 -> Testi.t(Chiave.PREZZI_COMPLETI)
                mancano == 1 -> Testi.t(Chiave.UN_PREZZO_DA_COMPLETARE)
                else -> Testi.t(Chiave.PREZZI_DA_COMPLETARE, mancano.toString())
            },
            voci = lavoro.map(::voce),
            altri = altri.map(::voce),
            viaggi = lavoro,
        )
    }

    private fun voce(v: Viaggio): VoceLavoro {
        val nome = "${NomiTreni.lungo(v.categoria)} ${v.sigla.substringAfterLast(' ')}".trim()
        return VoceLavoro(
            v.id, Formati.giornoEsteso(v.partenzaMs, conAnno = false).replaceFirstChar { it.uppercase() }, "${v.da} → ${v.a}",
            "$nome · ${OraRoma.oraMinuti(v.partenzaMs)}", v.prezzoCentesimi?.let { Formati.euro(it) },
        )
    }

    /** "35", "35,50", "35.5" → centesimi; vuoto o non valido → null. */
    fun centesimi(testo: String): Int? {
        val valore = testo.trim().replace(',', '.').toDoubleOrNull() ?: return null
        return (valore * 100 + 0.5).toInt().takeIf { it > 0 }
    }

    /** "35,50" per riscriverlo nel campo del prezzo; vuoto se non c'è. */
    fun prezzoDaScrivere(centesimi: Int?): String =
        centesimi?.let { Formati.euro(it).filter { c -> c.isDigit() || c == ',' || c == '.' } } ?: ""
}
