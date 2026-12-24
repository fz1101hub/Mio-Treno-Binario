package it.miotreno.core.schermate

import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.orario.CorsaLinea
import it.miotreno.core.orario.LineaRegionale
import it.miotreno.core.orario.LineeRegionali
import it.miotreno.core.orario.Orario
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi

// «Ferrovie regionali», uguale su Android e iPhone.

data class CorsaRegionale(val parte: String, val arriva: String)

data class PaginaRegionale(
    val nome: String,
    /** «Montesanto → Torregaveta · EAV». */
    val sotto: String,
    /** «arriva a Torregaveta alle». */
    val arrivaA: String,
    val corse: List<CorsaRegionale>,
    /** Ce ne sono altre dopo quelle mostrate. */
    val altre: Boolean,
    /** «Primo 5:20 · ultimo 23:30»; null se quel giorno non ci sono treni. */
    val primoUltimo: String?,
    /** «Da Montesanto, oggi». */
    val daDove: String,
)

object SchedaRegionali {
    fun pagina(o: Orario, linea: LineaRegionale, inversa: Boolean, quante: Int, adessoMs: Long): PaginaRegionale {
        val da = nome(o, if (inversa) linea.a else linea.da)
        val a = nome(o, if (inversa) linea.da else linea.a)
        val giorno = LineeRegionali.giorno(adessoMs)
        val adesso = OraRoma.daEpoch(adessoMs).let { it.ora * 60 + it.minuto }
        val diOggi = LineeRegionali.corse(o, linea, inversa, giorno)
        // Dopo mezzanotte girano ancora gli ultimi treni di ieri.
        val diIeri = LineeRegionali.corse(o, linea, inversa, giorno - 1).map { CorsaLinea(it.parte - 1440, it.arriva - 1440) }
        val restano = (diIeri + diOggi).filter { it.parte >= adesso }
        // Finiti i treni di oggi si mostrano quelli del primo giorno che ne ha.
        val dopo = if (restano.isEmpty()) (1..7).firstOrNull { LineeRegionali.corse(o, linea, inversa, giorno + it).isNotEmpty() } else null
        val quelle = if (dopo == null) restano else LineeRegionali.corse(o, linea, inversa, giorno + dopo)
        val delGiorno = if (dopo == null) diOggi else quelle
        return PaginaRegionale(
            nome = linea.nome, sotto = "$da → $a · ${linea.operatore}", arrivaA = Testi.t(Chiave.REGIONALI_ARRIVA, a),
            corse = quelle.take(quante).map { CorsaRegionale(ora(it.parte), ora(it.arriva)) }, altre = quelle.size > quante,
            primoUltimo = if (delGiorno.isEmpty()) null else Testi.t(Chiave.REGIONALI_PRIMO_ULTIMO, ora(delGiorno.first().parte), ora(delGiorno.last().parte)),
            daDove = when (dopo) {
                null -> Testi.t(Chiave.REGIONALI_DA_OGGI, da)
                1 -> Testi.t(Chiave.REGIONALI_DA_DOMANI, da)
                else -> Testi.t(Chiave.REGIONALI_DA_GIORNO, da, Formati.nomeGiorno(OraRoma.giornoSettimana(giorno.toLong() + dopo)))
            },
        )
    }

    private fun nome(o: Orario, codice: String): String {
        val nome = o.nodo(codice)?.let { NomiStazioni.bello(pulito(o.nodi[it].nome)) } ?: return codice
        // «Roma» e «Ostia» servono nella ricerca; sulla linea bastano «Porta San Paolo» e «Cristoforo Colombo».
        return if (codice.startsWith("cotral:")) nome.removePrefix("Roma ").removePrefix("Ostia ") else nome
    }

    /** «Arezzo Rfi», «Male' Ferrovia»: senza la coda che serve solo a chi gestisce i dati. */
    private fun pulito(nome: String): String = nome.substringBefore('/').replace(Regex("\\s+(RFI|Rfi|FAL|Ftm|Ferrovia)$"), "").trim()

    private fun ora(minuti: Int): String {
        val m = ((minuti % 1440) + 1440) % 1440
        return "${m / 60}:${(m % 60).toString().padStart(2, '0')}"
    }
}
