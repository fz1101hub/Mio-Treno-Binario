package it.miotreno.core.sveglia

import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.fonti.ErroreFonte
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/**
 * Le impostazioni della funzione «Sveglia»: l'ora, i giorni (1 = lunedì … 7 = domenica) e il treno della
 * mattina sulla prima tratta. Si sincronizzano con gli altri dispositivi.
 */
@Serializable
data class ImpostazioniSveglia(
    val ora: Int = 6,
    val minuto: Int = 30,
    val giorni: String = "12345",
    /** Il treno di tutte le mattine (primo treno della soluzione), se scelto. */
    val numero: Int? = null,
    val sigla: String = "",
    /** Partenza del treno, in minuti dalla mezzanotte. */
    val partenzaMinuti: Int? = null,
    /** Di quanto anticipare se c'è sciopero (0 = non anticipare). */
    val anticipoSciopero: Int = 30,
) {
    fun giorno(n: Int): Boolean = n.toString() in giorni

    /** "6:30". */
    val orario: String get() = "$ora:${if (minuto < 10) "0$minuto" else minuto.toString()}"

    /** "REG 3216 delle 7:42", se c'è. */
    val treno: String?
        get() {
            val p = partenzaMinuti ?: return null
            return Testi.t(Chiave.SVEGLIA_TRENO, sigla, "${p / 60}:${if (p % 60 < 10) "0${p % 60}" else (p % 60).toString()}")
        }
}

/**
 * Le fasce garantite degli scioperi per i treni regionali: 6–9 e 18–21. I treni a lunga percorrenza garantiti
 * sono un elenco, non una fascia: per quelli la sveglia anticipa comunque.
 */
object FasciaGarantita {
    private val REGIONALI = setOf("R", "REG", "RV", "RE", "IR", "S", "SUB", "MET", "REGIONALE", "REGIONALE VELOCE")

    /** "6–9" o "18–21" se il treno [sigla] che parte a [partenzaMinuti] è un regionale in fascia garantita. */
    fun di(sigla: String, partenzaMinuti: Int): String? {
        val categoria = sigla.trim().substringBeforeLast(' ', "").trim().uppercase()
        if (categoria !in REGIONALI) return null
        return when (partenzaMinuti) {
            in 6 * 60 until 9 * 60 -> "6–9"
            in 18 * 60 until 21 * 60 -> "18–21"
            else -> null
        }
    }
}

/** Com'è andato il controllo della mattina. */
data class EsitoSveglia(
    /** Minuti di anticipo (0 = la sveglia resta com'è). */
    val anticipo: Int,
    /** Perché, già scritto: "il REG 3216 delle 7:42 è soppresso: prendi quello delle 7:12". */
    val motivo: String?,
)

/**
 * Funzione «Sveglia»: anticipa la sveglia se il treno della mattina salta o c'è sciopero; non la posticipa mai.
 * Il controllo si fa [CONTROLLO_PRIMA_MINUTI] minuti prima della sveglia.
 */
object Sveglia {
    const val CONTROLLO_PRIMA_MINUTI = 75

    /** Il controllo della sera prima, alle 21: solo scioperi (il treno di domani non ha ancora dati). */
    fun controlloSera(svegliaMs: Long): Long = OraRoma.mezzanotte(svegliaMs) - 3 * 3_600_000L

    /** Il prossimo istante della sveglia (nei giorni scelti), dopo [adessoMs]. */
    fun prossima(imp: ImpostazioniSveglia, adessoMs: Long): Long? {
        if (imp.giorni.isEmpty()) return null
        val oggi = OraRoma.daEpoch(adessoMs)
        val giorniOggi = OraRoma.giorniDaData(oggi.anno, oggi.mese, oggi.giorno)
        for (i in 0..7) {
            val (a, m, g) = OraRoma.daGiorni(giorniOggi + i)
            if (!imp.giorno(OraRoma.giornoSettimana(giorniOggi + i))) continue
            val istante = OraRoma.aEpoch(a, m, g, imp.ora, imp.minuto)
            if (istante > adessoMs) return istante
        }
        return null
    }

    fun controllo(svegliaMs: Long): Long = svegliaMs - CONTROLLO_PRIMA_MINUTI * 60_000L

    /** Uno sciopero che tocca il giorno della sveglia (avvisi RFI con «SCIOPERO» nel titolo, di quel giorno o della sera prima). */
    fun sciopero(avvisi: List<AvvisoRfi>, svegliaMs: Long): Boolean {
        val giorno = OraRoma.mezzanotte(svegliaMs)
        return avvisi.any {
            "SCIOPERO" in it.titolo.uppercase() && it.dataMs in (giorno - 6 * 3_600_000L) until (giorno + 86_400_000L)
        }
    }

    /**
     * Quanti minuti anticipare (tavola M3-Sveglia, «Anticipa al massimo di»): se il treno salta, la differenza con
     * il treno prima; se c'è sciopero, tutto l'anticipo scelto. Mai più del massimo, mai più tardi dell'ora scelta.
     */
    fun anticipo(saltaDi: Int?, sciopero: Boolean, massimo: Int): Int =
        maxOf(saltaDi ?: 0, if (sciopero) massimo else 0, 0).coerceAtMost(maxOf(massimo, 0))

    /**
     * Il controllo: avvisi RFI (sciopero, se il treno non è in fascia garantita); la mattina stessa anche il treno
     * della prima tratta (soppresso, o con il ritardo previsto perde la coincidenza). Senza rete: nessun anticipo.
     */
    @Throws(ErroreFonte::class, CancellationException::class)
    suspend fun valuta(
        viaggiaTreno: ViaggiaTreno,
        leFrecce: LeFrecce,
        avvisi: List<AvvisoRfi>,
        tratta: Tratta?,
        imp: ImpostazioniSveglia,
        svegliaMs: Long,
        adessoMs: Long = svegliaMs,
    ): EsitoSveglia {
        val numero = imp.numero
        val partenzaMinuti = imp.partenzaMinuti
        val garantito = partenzaMinuti != null && FasciaGarantita.di(imp.sigla, partenzaMinuti) != null
        val sciopero = imp.anticipoSciopero > 0 && !garantito && sciopero(avvisi, svegliaMs)
        var saltaDi: Int? = null
        var motivo: String? = null
        val stessoGiorno = OraRoma.mezzanotte(adessoMs) == OraRoma.mezzanotte(svegliaMs)
        if (numero != null && partenzaMinuti != null && tratta != null && stessoGiorno) {
            val andamento = try {
                viaggiaTreno.andamentoDiOggi(numero)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val fermata = andamento?.fermate?.firstOrNull { LeFrecce.somiglianza(it.nome, tratta.da.nome) > 0.85 }
            val soppresso = andamento?.soppresso == true || fermata?.soppressa == true
            val d = OraRoma.daEpoch(svegliaMs)
            val partenza = OraRoma.aEpoch(d.anno, d.mese, d.giorno, partenzaMinuti / 60, partenzaMinuti % 60)
            // Le soluzioni da un'ora e mezza prima: c'è quella del treno di sempre (per la coincidenza) e quelle prima.
            val soluzioni = if (soppresso || (andamento != null && andamento.ritardo > 0)) {
                val idDa = leFrecce.idDi(tratta.da)
                val idA = leFrecce.idDi(tratta.a)
                if (idDa != null && idA != null) leFrecce.soluzioni(idDa, idA, partenza - 90 * 60_000L) else emptyList()
            } else {
                emptyList()
            }
            val prima = soluzioni
                .filter { it.partenzaMs < partenza && it.tratte.firstOrNull()?.numero != numero }
                .maxByOrNull { it.partenzaMs }
            val persa = !soppresso && soluzioni
                .firstOrNull { it.tratte.size > 1 && it.tratte.first().numero == numero }
                ?.let { s ->
                    val primo = Risultati.tratto(s.tratte[0], andamento, true, null)
                    val secondo = Risultati.tratto(s.tratte[1], null, true, null)
                    Risultati.coincidenza(primo, secondo).stato == StatoCoincidenza.PERSA
                } == true
            if (soppresso || persa) {
                if (prima != null) {
                    saltaDi = ((partenza - prima.partenzaMs) / 60_000L).toInt()
                    motivo = Testi.t(if (persa) Chiave.SVEGLIA_COINCIDENZA else Chiave.SVEGLIA_SOPPRESSO, imp.treno ?: imp.sigla, prima.partenza)
                } else if (soppresso) {
                    motivo = Testi.t(Chiave.SVEGLIA_SOPPRESSO_SENZA, imp.treno ?: imp.sigla)
                }
            }
        }
        val minuti = anticipo(saltaDi, sciopero, imp.anticipoSciopero)
        if (sciopero && (saltaDi ?: 0) < imp.anticipoSciopero) motivo = Testi.t(Chiave.SVEGLIA_SCIOPERO)
        return EsitoSveglia(minuti, if (minuti > 0) motivo else null)
    }

    /** "Sveglia anticipata di 30 minuti: c'è sciopero". */
    fun titolo(esito: EsitoSveglia): String =
        if (esito.anticipo > 0) Testi.t(Chiave.SVEGLIA_ANTICIPATA, esito.anticipo.toString()) else Testi.t(Chiave.SVEGLIA_TITOLO)

    /** "Gio 03/12 alle 6:30" scritto in breve per la schermata. */
    fun descrizione(svegliaMs: Long): String = Testi.t(Chiave.SVEGLIA_PROSSIMA, OraRoma.data(svegliaMs), OraRoma.oraMinuti(svegliaMs))
}
