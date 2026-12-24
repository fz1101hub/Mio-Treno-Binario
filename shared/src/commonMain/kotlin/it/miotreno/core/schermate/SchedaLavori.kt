package it.miotreno.core.schermate

import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.fonti.Lavori
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta

// «Lavori sulle tue tratte», uguale su Android e iPhone.

data class AvvisoLavori(
    val etichetta: String,
    val tocca: Boolean,
    val titolo: String,
    val testo: String,
    val nota: String,
    val link: String,
)

/** «Avvisi ai viaggiatori di RFI · Lazio · controllati alle 18:30» e le schede. */
data class PaginaLavori(val sotto: String?, val schede: List<AvvisoLavori>)

/** Le schede della tavola dagli avvisi RFI. */
fun schedeLavori(voci: List<Lavori.Voce>): List<AvvisoLavori> = voci.map { v ->
    val a = v.avviso
    val giorno = OraRoma.daEpoch(a.dataMs).giornoSettimana
    AvvisoLavori(
        etichetta = when {
            v.tocca -> Testi.t(Chiave.LAVORI_TOCCA)
            giorno >= 6 -> Testi.t(Chiave.LAVORI_FINE_SETTIMANA)
            else -> Testi.t(Chiave.LAVORI_REGIONE)
        },
        tocca = v.tocca,
        titolo = Formati.giornoEsteso(a.dataMs, conAnno = false).replaceFirstChar { it.uppercase() },
        testo = listOf(a.titoloBello, a.testo).filter { it.isNotBlank() }.joinToString(": "),
        nota = if (v.tocca) Testi.t(Chiave.LAVORI_TOCCA_NOTA, v.stazioni.joinToString(", ").ifEmpty { "…" }) else Testi.t(Chiave.LAVORI_NON_TOCCA),
        link = a.link,
    )
}

fun paginaLavori(avvisi: List<AvvisoRfi>, tratte: List<Tratta>, controllatiMs: Long, adessoMs: Long): PaginaLavori {
    val (regioni, voci) = Lavori.regionali(avvisi, tratte, adessoMs)
    return PaginaLavori(
        sotto = if (regioni.isEmpty()) null else Testi.t(Chiave.LAVORI_SOTTO, regioni.joinToString(", "), OraRoma.oraMinuti(controllatiMs)),
        schede = schedeLavori(voci),
    )
}
