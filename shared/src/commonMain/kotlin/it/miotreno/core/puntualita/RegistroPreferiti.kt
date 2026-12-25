package it.miotreno.core.puntualita

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.sincro.Registro
import it.miotreno.core.tempo.OraRoma
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Un giorno di un treno preferito (tavola M3-Puntualita, «Registra i miei preferiti»): il ritardo all'arrivo dove
 * scendi e la fermata peggiore. [da] e [a] sono codici ViaggiaTreno.
 */
data class GiornoTreno(
    /** "2026-12-06". */
    val giorno: String,
    val numero: Int,
    val categoria: String,
    val da: String,
    val a: String,
    val ritardo: Int,
    val soppresso: Boolean,
    val peggiore: String?,
    val ritardoPeggiore: Int,
) {
    /** In orario come nelle statistiche di Binario: entro 5 minuti le Frecce, entro 15 gli altri. */
    val inOrario: Boolean
        get() = !soppresso && ritardo <= if (StatistichePuntualita.veloce(categoria)) 5 else 15
}

/** Il registro dei treni preferiti, solo su questo telefono, per [GIORNI] giorni. */
object RegistroPreferiti {
    const val GIORNI = 365

    fun giorno(ms: Long): String {
        val d = OraRoma.daEpoch(ms)
        return "${d.anno}-${d.mese.toString().padStart(2, '0')}-${d.giorno.toString().padStart(2, '0')}"
    }

    private fun giorniDa(giorno: String): Long? {
        val p = giorno.split('-').mapNotNull { it.toIntOrNull() }
        return if (p.size == 3) OraRoma.giorniDaData(p[0], p[1], p[2]) else null
    }

    fun leggi(testo: String): List<GiornoTreno> = testo.lineSequence().mapNotNull { riga ->
        val c = riga.split('\t')
        if (c.size < 9) return@mapNotNull null
        GiornoTreno(
            giorno = c[0], numero = c[1].toIntOrNull() ?: return@mapNotNull null, categoria = c[2], da = c[3], a = c[4],
            ritardo = c[5].toIntOrNull() ?: 0, soppresso = c[6] == "1", peggiore = c[7].ifEmpty { null },
            ritardoPeggiore = c[8].toIntOrNull() ?: 0,
        )
    }.toList()

    fun scrivi(registro: List<GiornoTreno>): String = registro.joinToString("\n") { g ->
        listOf(
            g.giorno, g.numero, g.categoria, g.da, g.a, g.ritardo, if (g.soppresso) "1" else "0",
            g.peggiore.orEmpty().replace('\t', ' '), g.ritardoPeggiore,
        ).joinToString("\t")
    }

    /** Aggiunge (o sostituisce, per lo stesso giorno e treno) e toglie quello che ha più di [GIORNI] giorni. */
    fun aggiungi(registro: List<GiornoTreno>, nuovi: List<GiornoTreno>, adessoMs: Long): List<GiornoTreno> {
        val chiavi = nuovi.map { it.giorno to it.numero }.toSet()
        val oggi = giorniDa(giorno(adessoMs)) ?: return registro + nuovi
        return (registro.filter { (it.giorno to it.numero) !in chiavi } + nuovi)
            .filter { g -> giorniDa(g.giorno)?.let { oggi - it < GIORNI } ?: false }
            .sortedWith(compareBy({ it.giorno }, { it.numero }))
    }

    /** Il registro di un file di «Esporta tutti i dati» unito a [qui]; null se non aggiunge niente. */
    fun unisciFile(testo: String, qui: List<GiornoTreno>, adessoMs: Long): List<GiornoTreno>? {
        val presenti = qui.map { it.giorno to it.numero }.toSet()
        val nuovi = leggi(Registro.file(testo)?.preferiti.orEmpty()).filter { (it.giorno to it.numero) !in presenti }
        return if (nuovi.isEmpty()) null else aggiungi(qui, nuovi, adessoMs)
    }

    /**
     * Le corse di oggi dei preferiti già arrivate; nelle prime ore quelle partite ieri (il controllo della sera può arrivare
     * dopo mezzanotte).
     */
    @Throws(Exception::class)
    suspend fun diStasera(viaggiaTreno: ViaggiaTreno, treni: List<TrenoPreferito>, adessoMs: Long): List<GiornoTreno> = coroutineScope {
        val quando = if (OraRoma.daEpoch(adessoMs).ora < 4) adessoMs - 5 * 3_600_000L else adessoMs
        treni.map { t ->
            async {
                withTimeoutOrNull(7_000) {
                    try {
                        viaggiaTreno.andamentoDelGiorno(t.sigla, t.numero, quando, t.da, t.partenza)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                }?.let { daAndamento(it, t, adessoMs) }
            }
        }.awaitAll().filterNotNull()
    }

    /**
     * Il giorno del treno dalla sua corsa: null se non è ancora arrivato dove scendi (e non è soppresso).
     * Dove scendi è [TrenoPreferito.a], o il capolinea.
     */
    fun daAndamento(a: Andamento, t: TrenoPreferito, adessoMs: Long): GiornoTreno? {
        val discesa = t.a?.let { s -> a.fermate.firstOrNull { s.codice.isNotEmpty() && it.codice == s.codice } ?: a.fermate.firstOrNull { LeFrecce.somiglianza(it.nome, s.nome) > 0.85 } }
            ?: a.fermate.lastOrNull()
        val soppresso = a.soppresso || discesa?.soppressa == true
        val arrivato = discesa?.arrivoRealeMs != null || (a.arrivato && discesa == a.fermate.lastOrNull())
        if (!soppresso && !arrivato) return null
        val passate = a.fermate.filter { it.passata && !it.soppressa }
        val peggiore = passate.maxByOrNull { it.ritardo }?.takeIf { it.ritardo > 0 }
        return GiornoTreno(
            // Il giorno della corsa, non quello del controllo: dopo mezzanotte il treno di ieri resta di ieri.
            giorno = giorno(if (a.dataPartenzaMs > 0L) a.dataPartenzaMs else adessoMs), numero = t.numero, categoria = a.categoria.ifEmpty { t.nome.substringBefore(' ') },
            da = t.da?.codice.orEmpty(), a = t.a?.codice?.ifEmpty { null } ?: discesa?.codice.orEmpty(),
            ritardo = if (soppresso) 0 else (discesa?.ritardo ?: a.ritardo).coerceAtLeast(0),
            soppresso = soppresso, peggiore = peggiore?.nomeBello, ritardoPeggiore = peggiore?.ritardo ?: 0,
        )
    }

    /** I giorni degli ultimi [giorni] sulla tratta [da] → [a]: per ogni giorno il treno andato peggio. */
    fun perTratta(registro: List<GiornoTreno>, da: String, a: String, adessoMs: Long, giorni: Int = 30): List<GiornoTreno> {
        val oggi = giorniDa(giorno(adessoMs)) ?: return emptyList()
        return registro
            .filter { it.da == da && it.a == a }
            .filter { g -> giorniDa(g.giorno)?.let { oggi - it in 0 until giorni } ?: false }
            .groupBy { it.giorno }
            .map { (_, lista) -> lista.firstOrNull { it.soppresso } ?: lista.maxBy { it.ritardo } }
            .sortedBy { it.giorno }
    }

    /** I giorni divisi nelle fasce della tavola: 0′, 1–5′, 6–15′, 16–30′, oltre 30′ (i soppressi qui). */
    fun distribuzione(giorni: List<GiornoTreno>): List<Int> {
        val d = MutableList(5) { 0 }
        for (g in giorni) {
            val i = when {
                g.soppresso -> 4
                g.ritardo <= 0 -> 0
                g.ritardo <= 5 -> 1
                g.ritardo <= 15 -> 2
                g.ritardo <= 30 -> 3
                else -> 4
            }
            d[i]++
        }
        return d
    }
}
