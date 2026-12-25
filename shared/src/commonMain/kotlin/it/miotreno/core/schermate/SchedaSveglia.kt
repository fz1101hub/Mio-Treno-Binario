package it.miotreno.core.schermate

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.sveglia.FasciaGarantita
import it.miotreno.core.sveglia.ImpostazioniSveglia
import it.miotreno.core.sveglia.Sveglia
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.OrarioTratta
import it.miotreno.core.tratte.Tratta

// «Sveglia che segue il treno», uguale su Android e iPhone.

/** Un giorno di «I prossimi giorni»: «Giovedì 3 dicembre · Sciopero: può suonare dalle 6:15 · 6:45». */
data class GiornoSveglia(val giorno: String, val nota: String, val ora: String)

data class PaginaSveglia(
    val ora: String,
    /** «Nei giorni feriali» o «Nei giorni L M M». */
    val giorni: String,
    /** «Per il Regionale 3214, Casa → Lavoro», o l'invito a scegliere un treno. */
    val treno: String,
    val massimo: Int,
    val notaMassimo: String,
    val prossimi: List<GiornoSveglia>,
)

object SchedaSveglia {
    /** Di quanto si può anticipare. */
    val MASSIMI = listOf(15, 30, 45)

    private fun orario(minuti: Int): String = "${minuti / 60}:${(minuti % 60).toString().padStart(2, '0')}"

    fun pagina(imp: ImpostazioniSveglia, tratta: Tratta?, scioperi: List<Sciopero>, adessoMs: Long): PaginaSveglia {
        val massimo = if (imp.anticipoSciopero in MASSIMI) imp.anticipoSciopero else 30
        val limite = orario((imp.ora * 60 + imp.minuto - massimo).coerceAtLeast(0))
        val iniziali = Testi.t(Chiave.GIORNI_BREVI).split(',')
        return PaginaSveglia(
            ora = imp.orario,
            giorni = if (imp.giorni == "12345") Testi.t(Chiave.SVEGLIA_GIORNI_FERIALI) else
                Testi.t(Chiave.SVEGLIA_NEI_GIORNI, imp.giorni.map { iniziali.getOrElse(it.digitToInt() - 1) { "" } }.joinToString(" ")),
            treno = imp.treno?.let { Testi.t(Chiave.SVEGLIA_PER_TRENO, it, tratta?.nome ?: "") } ?: Testi.t(Chiave.SVEGLIA_SENZA_TRENO),
            massimo = massimo,
            notaMassimo = Testi.t(Chiave.ANTICIPA_NOTA, massimo.toString(), limite),
            prossimi = prossimi(imp, tratta, scioperi, limite, adessoMs),
        )
    }

    /** I prossimi quattro giorni di sveglia, con gli scioperi del calendario. */
    private fun prossimi(
        imp: ImpostazioniSveglia, tratta: Tratta?, scioperi: List<Sciopero>, limite: String, adessoMs: Long,
    ): List<GiornoSveglia> {
        val elenco = mutableListOf<GiornoSveglia>()
        var da = adessoMs
        repeat(4) {
            val quando = Sveglia.prossima(imp, da) ?: return elenco
            val sciopero = Sveglia.scioperoDellaMattina(scioperi, imp, tratta, quando)
            // Uno sciopero che comincia più tardi non tocca il mattino, ma si dice.
            val dopo = scioperi.firstOrNull { s ->
                val inizio = s.inizioMs
                inizio != null && inizio > quando && OraRoma.stessoGiorno(inizio, quando) && Avvisi.toccaLeTratte(s, listOfNotNull(tratta))
            }?.inizioMs
            val partenza = imp.partenzaMinuti
            val fascia = partenza?.let { FasciaGarantita.di(imp.sigla, it, quando) }
            elenco += GiornoSveglia(
                Formati.giornoEsteso(quando, conAnno = false).replaceFirstChar { it.uppercase() },
                when {
                    sciopero == null -> if (dopo == null) Testi.t(Chiave.NESSUNO_SCIOPERO) else Testi.t(Chiave.SCIOPERO_DOPO, OraRoma.oraMinuti(dopo).removeSuffix(":00"))
                    fascia != null && partenza != null -> Testi.t(Chiave.SCIOPERO_FASCIA_GARANTITA, imp.numero?.toString() ?: imp.sigla, orario(partenza), fascia)
                    else -> Testi.t(Chiave.SCIOPERO_PUO_SUONARE, limite)
                },
                imp.orario,
            )
            da = quando + 60_000L
        }
        return elenco
    }

    /** I giorni dopo aver toccato [giorno] (1 lunedì … 7 domenica). */
    fun conGiorno(imp: ImpostazioniSveglia, giorno: Int): ImpostazioniSveglia = imp.copy(
        giorni = if (imp.giorno(giorno)) imp.giorni.replace(giorno.toString(), "") else (imp.giorni + giorno).toCharArray().sorted().joinToString(""),
    )

    fun conOra(imp: ImpostazioniSveglia, ora: Int, minuto: Int): ImpostazioniSveglia = imp.copy(ora = ora, minuto = minuto)

    fun conMassimo(imp: ImpostazioniSveglia, minuti: Int): ImpostazioniSveglia = imp.copy(anticipoSciopero = minuti)

    /** Il treno della mattina; se è già quello scelto, lo toglie. */
    fun conTreno(imp: ImpostazioniSveglia, s: Soluzione): ImpostazioniSveglia {
        val primo = s.tratte.firstOrNull()
        if (primo?.numero != null && primo.numero == imp.numero) return imp.copy(numero = null, sigla = "", partenzaMinuti = null)
        val d = OraRoma.daEpoch(s.partenzaMs)
        return imp.copy(numero = primo?.numero, sigla = primo?.nomeTreno ?: "", partenzaMinuti = d.ora * 60 + d.minuto)
    }

    /** I treni della tratta nel prossimo giorno di sveglia (il sabato sera quelli di lunedì), dopo l'ora scelta. */
    @Throws(Exception::class)
    suspend fun treni(leFrecce: LeFrecce, tratta: Tratta, imp: ImpostazioniSveglia, adessoMs: Long): List<Soluzione> {
        val domani = OraRoma.daEpoch(OraRoma.mezzanotte(adessoMs) + 30 * 3_600_000L)
        val sveglia = Sveglia.prossima(imp, adessoMs) ?: OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, imp.ora, imp.minuto)
        val da = sveglia + 20 * 60_000L
        return OrarioTratta.fra(leFrecce, tratta.da, tratta.a)?.soluzioni(da).orEmpty().take(6)
    }
}
