package it.miotreno.core.schermate

import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.Italo
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni

// «Treni preferiti», uguale su Android e iPhone.

/** Come sta un treno preferito adesso. */
enum class StatoPreferito { RITARDO, PARTITO, SOPPRESSO, NON_CIRCOLA, NON_SI_SA }

data class SchedaPreferito(
    val numero: Int,
    val ora: String,
    val treno: String,
    val tratta: String,
    val binario: String?,
    val statoBinario: StatoBinario,
    val binarioPrima: String?,
    val stato: StatoPreferito,
    val ritardo: Int = 0,
    /** Sotto il numero: «parte 7:45», «alle 7:00», «oggi». */
    val sotto: String? = null,
    val nota: String? = null,
    /** Per i treni già partiti, l'ora reale di partenza. */
    val partitoAlle: String? = null,
)

/** Lo stato di adesso di un treno preferito, dall'andamento di oggi. */
fun schedaPreferito(t: TrenoPreferito, andamento: Andamento?): SchedaPreferito {
    val da = t.da
    val a = t.a
    val tratta = if (da != null && a != null) "${da.nomeBello} → ${a.nomeBello}" else ""
    val base = SchedaPreferito(t.numero, t.partenza, t.nome, tratta, null, StatoBinario.PREVISTO, null, StatoPreferito.NON_SI_SA)
    // Le ferrovie che nessuna fonte segue: non si sa, che è diverso da «oggi non circola».
    if (andamento == null && t.sigla in ViaggiaTreno.SENZA_VIAGGIATRENO) return base
    if (andamento == null) return base.copy(stato = StatoPreferito.NON_CIRCOLA, sotto = Testi.t(Chiave.OGGI_PAROLA))
    val fermata = da?.let { s -> andamento.fermate.firstOrNull { s.codice.isNotEmpty() && it.codice == s.codice } ?: andamento.fermate.maxByOrNull { LeFrecce.somiglianza(it.nome, s.nome) } }
    val effettivo = fermata?.binarioEffettivo
    val programmato = fermata?.binarioProgrammato
    val conBinario = base.copy(
        binario = fermata?.binario,
        statoBinario = when {
            effettivo != null && programmato != null && effettivo != programmato -> StatoBinario.CAMBIATO
            effettivo != null -> StatoBinario.CONFERMATO
            else -> StatoBinario.PREVISTO
        },
        binarioPrima = if (effettivo != null && programmato != null && effettivo != programmato) programmato else null,
    )
    val partitoMs = fermata?.partenzaRealeMs
    val scende = a?.let { s -> andamento.fermate.firstOrNull { s.codice.isNotEmpty() && it.codice == s.codice } ?: andamento.fermate.firstOrNull { LeFrecce.somiglianza(it.nome, s.nome) > 0.85 } }
    return when {
        andamento.soppresso || fermata?.soppressa == true || partitoMs == null && scende?.soppressa == true -> conBinario.copy(stato = StatoPreferito.SOPPRESSO)
        partitoMs != null -> conBinario.copy(
            stato = StatoPreferito.PARTITO,
            sotto = Testi.t(Chiave.ALLE_ORE, OraRoma.oraMinuti(partitoMs)),
            partitoAlle = OraRoma.oraMinuti(partitoMs),
        )
        !andamento.ritardoNoto -> conBinario
        else -> conBinario.copy(
            stato = StatoPreferito.RITARDO,
            ritardo = andamento.ritardo,
            sotto = fermata?.partenzaProgrammataMs?.takeIf { andamento.ritardo > 0 }
                ?.let { Testi.t(Chiave.PARTE_ALLE, OraRoma.oraMinuti(it + andamento.ritardo * 60_000L)) },
        )
    }
}

object Preferiti {
    /**
     * L'andamento di oggi di un treno preferito: fra due treni con lo stesso numero quello che passa da dove lo prendi, anche
     * se è partito ieri sera ed è ancora in viaggio. Null se le fonti hanno risposto e oggi non circola; se non rispondono
     * l'errore esce: «non si sa» non è «non circola». Italo conosce solo i treni già in viaggio: che oggi non circola lo può dire
     * solo l'orario sul telefono.
     */
    @Throws(Exception::class)
    suspend fun andamento(viaggiaTreno: ViaggiaTreno, t: TrenoPreferito): Andamento? {
        val a = ViaggiaTreno.scegliAlle(viaggiaTreno.andamentiPerSigla(t.sigla, t.numero), t.da, t.partenza)
            ?: if (t.sigla == Italo.SIGLA && italoOggi(t.numero) != false) throw ErroreFonte("Italo conosce solo i treni in viaggio") else return null
        val adesso = adessoMs()
        val passaOggi = OraRoma.stessoGiorno(a.dataPartenzaMs, adesso) || a.fermate.any { f -> f.orarioProgrammatoMs?.let { OraRoma.stessoGiorno(it, adesso) } == true }
        return a.takeIf { passaOggi }?.let { if (t.da == null) it else viaggiaTreno.confermato(it, t.da.codice) }
    }

    /** Il treno Italo [numero] è nell'orario di oggi; null se l'orario non c'è o non lo ha in nessun giorno. */
    private fun italoOggi(numero: Int): Boolean? {
        val o = ProssimiTreni.calcolo?.orario ?: return null
        val oggi = OraRoma.daEpoch(adessoMs()).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno) }.toInt()
        val corse = (0 until o.corse).filter { o.numero(it) == numero && o.sigla(it) == Italo.SIGLA }
        return if (corse.isEmpty()) null else corse.any { o.attiva(it, oggi) }
    }
}

/** Prima che arrivino i dati: orario e tratta, senza stato. */
fun schedaPreferitoInAttesa(t: TrenoPreferito): SchedaPreferito = schedaPreferito(t, null).copy(stato = StatoPreferito.NON_SI_SA, sotto = null)
