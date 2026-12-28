package it.miotreno.core.schermate

import it.miotreno.core.fonti.PartenzaSvizzera
import it.miotreno.core.fonti.TabelloneSvizzero
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

// «Treni all'estero»: la Svizzera, uguale su Android e iPhone. La Francia è in SchedaFrancia.

data class RigaEstero(
    val chiave: String,
    val ora: String,
    val luogo: String,
    /** «EuroCity 317 · arriva alle 18:45». */
    val treno: String,
    val binario: String?,
    val binarioPrima: String?,
    val ritardo: Int,
)

object SchedaEstero {
    /** Le partenze svizzere che si vedono subito, come nella tavola: sotto c'è «Francia e Riviera». */
    const val PRIME = 4

    /** Le stazioni svizzere più usate da chi parte dall'Italia, dal confine in su. */
    val STAZIONI = listOf(
        "Lugano", "Chiasso", "Mendrisio", "Bellinzona", "Locarno", "Brig", "Domodossola", "Tirano", "St. Moritz", "Zürich HB", "Luzern", "Bern", "Basel SBB", "Genève",
    )

    private val NOMI = mapOf(
        "EC" to "EuroCity", "IC" to "InterCity", "IR" to "InterRegio", "RE" to "RegioExpress", "R" to "Regio", "ICE" to "ICE", "TGV" to "TGV", "NJ" to "Nightjet",
        "PE" to "Panorama Express",
    )

    fun righe(t: TabelloneSvizzero, adessoMs: Long): List<RigaEstero> =
        t.partenze.filter { partenzaPrevista(it.partenzaMs, it.ritardo) >= adessoMs - 60_000L }.map(::riga)

    private fun riga(p: PartenzaSvizzera): RigaEstero {
        // «S10» si scrive attaccato; i numeri di servizio lunghi (000123) non servono a chi viaggia.
        val numero = p.numero.trimStart('0').takeIf { it.length <= 4 }.orEmpty()
        val nome = NOMI[p.categoria]
        val treno = if (nome == null) p.categoria + numero else "$nome $numero".trim()
        return RigaEstero(
            chiave = "${p.partenzaMs}-${p.categoria}${p.numero}-${p.verso}", ora = OraRoma.oraMinuti(p.partenzaMs), luogo = p.verso,
            treno = listOfNotNull(treno, p.arrivoMs?.let { Testi.t(Chiave.ESTERO_ARRIVA, OraRoma.oraMinuti(it)) }).joinToString(" · "),
            binario = p.binario, binarioPrima = p.binarioPrima, ritardo = p.ritardo,
        )
    }

    /** «Dati FFS via transport.opendata.ch · 17:28». */
    fun fonte(quandoMs: Long): String = Testi.t(Chiave.ESTERO_FONTE, OraRoma.oraMinuti(quandoMs))
}
