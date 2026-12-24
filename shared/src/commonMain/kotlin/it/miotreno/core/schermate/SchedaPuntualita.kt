package it.miotreno.core.schermate

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.puntualita.GiornoTreno
import it.miotreno.core.puntualita.PuntualitaDellaTratta
import it.miotreno.core.puntualita.PuntualitaTratta
import it.miotreno.core.puntualita.RegistroPreferiti
import it.miotreno.core.puntualita.RigaPuntualita
import it.miotreno.core.puntualita.StatistichePuntualita
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

// «Puntualità delle tratte», uguale su Android e iPhone.

/** Una voce in alto: una tratta salvata, o il ritorno della prima. */
data class SceltaPuntualita(val nome: String, val tratta: Tratta, val ritorno: Boolean)

/** Una riga delle fasce: «1–5′ ▇▇▇ 17 giorni»; [quota] da 0 a 1. */
data class FasciaRitardo(val etichetta: String, val valore: String, val quota: Float)

/** Un giorno del grafico: [posto] da 0 (29 giorni fa) a 29 (oggi). */
data class GiornoGrafico(val posto: Int, val ritardo: Int, val soppresso: Boolean)

/** Il riassunto in cima: percentuale, ritardo medio, fasce e (dal registro) il grafico dei 30 giorni. */
data class RiassuntoPuntualita(
    val titolo: String?,
    val percentuale: Int,
    val media: Int,
    val fasce: List<FasciaRitardo>,
    val grafico: List<GiornoGrafico>,
)

/** «Fascia migliore · 8:10–8:30 · +2′ di media · Reg 3216 29/30». */
data class FasciaPuntuale(val titolo: String, val ore: String, val dettaglio: String)

/** «7:42 Regionale 3212 26/30 +3′». */
data class RigaTrenoPuntuale(val ora: String, val treno: String, val inOrario: String, val media: Int)

/** Le statistiche di Binario per una tratta, oppure il [messaggio] che dice perché non ci sono. */
data class EsitoPuntualita(val dati: PuntualitaDellaTratta?, val messaggio: String?)

object SchedaPuntualita {
    /** Le tratte salvate e, per la prima, il ritorno: l'andata la mattina, il ritorno il pomeriggio. */
    fun scelte(tratte: List<Tratta>): List<SceltaPuntualita> = buildList {
        tratte.forEachIndexed { i, t ->
            add(SceltaPuntualita(t.nomeBreve, t, false))
            if (i == 0) add(SceltaPuntualita(Testi.t(Chiave.RITORNO), t.ritorno(), true))
        }
    }

    /** Non lancia errori di rete: li dice in [EsitoPuntualita.messaggio]. */
    @Throws(CancellationException::class)
    suspend fun carica(leFrecce: LeFrecce, statistiche: StatistichePuntualita?, scelta: SceltaPuntualita?): EsitoPuntualita {
        if (scelta == null) return EsitoPuntualita(null, Testi.t(Chiave.PUNTUALITA_SENZA_TRATTE))
        return try {
            val treni = PuntualitaTratta.treni(
                leFrecce, scelta.tratta.da, scelta.tratta.a, if (scelta.ritorno) PuntualitaTratta.SERA else PuntualitaTratta.MATTINA, adessoMs(),
            )
            val r = statistiche?.let { PuntualitaTratta.calcola(it, treni, scelta.tratta.a.codice) }
            if (r == null) EsitoPuntualita(null, Testi.t(Chiave.PUNTUALITA_NESSUNA)) else EsitoPuntualita(r, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            EsitoPuntualita(null, Testi.t(Chiave.ERRORE_RETE))
        }
    }

    /** I giorni del registro con il loro posto nel grafico, da 0 (29 giorni fa) a 29 (oggi). */
    fun giorni(registro: List<GiornoTreno>, tratta: Tratta, adessoMs: Long): List<Pair<Int, GiornoTreno>> {
        val oggi = RegistroPreferiti.giorno(adessoMs)
        return RegistroPreferiti.perTratta(registro, tratta.da.codice, tratta.a.codice, adessoMs)
            .map { (29 - giorniTra(it.giorno, oggi)) to it }.filter { it.first in 0..29 }
    }

    /** Il riassunto dai giorni veri dei treni preferiti; null se non ce ne sono. */
    fun riassunto(giorni: List<Pair<Int, GiornoTreno>>, tratta: String?): RiassuntoPuntualita? {
        if (giorni.isEmpty()) return null
        val soli = giorni.map { it.second }
        val conRitardo = soli.filter { !it.soppresso }
        return RiassuntoPuntualita(
            titolo = tratta?.let { Testi.t(Chiave.ULTIMI_TRENTA_GIORNI, it) },
            percentuale = (soli.count { it.inOrario } * 100.0 / soli.size).roundToInt(),
            media = if (conRitardo.isEmpty()) 0 else conRitardo.map { it.ritardo }.average().roundToInt(),
            fasce = fasce(RegistroPreferiti.distribuzione(soli), inGiorni = true),
            grafico = giorni.map { (posto, g) -> GiornoGrafico(posto, g.ritardo, g.soppresso) },
        )
    }

    /** Il riassunto dal registro dei treni preferiti (i giorni veri degli ultimi 30); null se non ce ne sono. */
    fun daRegistro(registro: List<GiornoTreno>, tratta: Tratta, adessoMs: Long): RiassuntoPuntualita? =
        riassunto(giorni(registro, tratta, adessoMs), tratta.nome)

    /** Il riassunto dalle statistiche di Binario. */
    fun daStatistiche(d: PuntualitaDellaTratta, tratta: String?): RiassuntoPuntualita = RiassuntoPuntualita(
        titolo = tratta?.let { Testi.t(Chiave.ULTIMI_TRENTA_GIORNI, it) },
        percentuale = d.percentuale, media = d.media, fasce = fasce(d.distribuzione, inGiorni = false), grafico = emptyList(),
    )

    private fun fasce(distribuzione: List<Int>, inGiorni: Boolean): List<FasciaRitardo> {
        val etichette = Testi.t(Chiave.FASCE_RITARDO).split(',')
        val totale = distribuzione.sum().coerceAtLeast(1)
        return distribuzione.mapIndexed { i, n ->
            FasciaRitardo(
                etichette.getOrElse(i) { "" },
                when {
                    inGiorni && n == 1 -> Testi.t(Chiave.UN_GIORNO)
                    inGiorni -> Testi.t(Chiave.GIORNI_N, n.toString())
                    n == 1 -> Testi.t(Chiave.UNA_VOLTA)
                    else -> Testi.t(Chiave.VOLTE_N, n.toString())
                },
                n.toFloat() / totale,
            )
        }
    }

    fun migliore(d: PuntualitaDellaTratta): FasciaPuntuale? =
        d.migliore?.let { FasciaPuntuale(Testi.t(Chiave.FASCIA_MIGLIORE), "${it.da}–${it.a}", dettaglio(it.riga)) }

    fun peggiore(d: PuntualitaDellaTratta): FasciaPuntuale? =
        d.peggiore?.let { FasciaPuntuale(Testi.t(Chiave.FASCIA_PEGGIORE), "${it.da}–${it.a}", dettaglio(it.riga)) }

    fun treni(d: PuntualitaDellaTratta): List<RigaTrenoPuntuale> =
        d.righe.map { RigaTrenoPuntuale(it.treno.orario, nomeEsteso(it.treno.nome), "${it.inOrario}/${it.campioni}", it.media) }

    private fun nomeEsteso(nome: String): String =
        "${NomiTreni.lungo(nome.substringBeforeLast(' ', nome))} ${nome.substringAfterLast(' ', "")}".trim()

    private fun dettaglio(r: RigaPuntualita): String {
        val sigla = r.treno.nome.substringBeforeLast(' ', r.treno.nome).lowercase().replaceFirstChar { it.uppercase() }
        return Testi.t(Chiave.FASCIA_DETTAGLIO, r.media.toString(), "$sigla ${r.treno.numero}", r.inOrario.toString(), r.campioni.toString())
    }

    /** Giorni tra due date «AAAA-MM-GG». */
    private fun giorniTra(da: String, a: String): Int {
        fun g(t: String): Long? = t.split('-').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 3 }?.let { OraRoma.giorniDaData(it[0], it[1], it[2]) }
        val x = g(da) ?: return Int.MAX_VALUE
        val y = g(a) ?: return Int.MAX_VALUE
        return (y - x).toInt()
    }
}
