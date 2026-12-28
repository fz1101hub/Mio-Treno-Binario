package it.miotreno.core.schermate

import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.puntualita.PuntualitaFermata
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave

// Il tabellone di una stazione, uguale su Android e iPhone.

/** Oltre quanti minuti da adesso un treno con ritardo zero mostra «di solito». */
private const val MINUTI_DI_SOLITO = 10

/** I tipi di treno del tabellone (filtri della tavola M3-Stazione). */
enum class TipoTreno(val nome: Chiave) {
    TUTTI(Chiave.FILTRO_TUTTI), FRECCE(Chiave.FILTRO_FRECCE), INTERCITY(Chiave.FILTRO_INTERCITY),
    REGIONALI(Chiave.FILTRO_REGIONALI), ITALO(Chiave.FILTRO_ITALO);

    companion object {
        fun di(categoria: String, sigla: String): TipoTreno {
            val c = categoria.trim().uppercase()
            return when {
                c.startsWith("IT") || sigla.uppercase().startsWith("ITALO") -> ITALO
                c in setOf("FR", "FA", "FB", "ES", "ESC", "AV") || c.startsWith("FRECCIA") -> FRECCE
                c in setOf("IC", "ICN", "EC", "EN", "EXP") || c.startsWith("INTERCITY") -> INTERCITY
                else -> REGIONALI
            }
        }
    }
}

data class RigaStazione(
    val chiave: String,
    val ora: String,
    val luogo: String,
    val treno: String,
    val binario: String?,
    val statoBinario: StatoBinario,
    val binarioPrima: String?,
    val ritardo: Int?,
    val storico: Boolean,
    val soppresso: Boolean,
    val nota: String? = null,
    val tipo: TipoTreno,
)

/** Da una riga di ViaggiaTreno (o Italo) alla riga della tavola; ritardo e binario «di solito» finché quelli veri non si sanno. */
fun rigaStazione(r: RigaTabellone, giorni: PuntualitaFermata?): RigaStazione {
    val diSolito = giorni?.ritardoSolito
    val effettivo = r.binarioEffettivo
    val programmato = r.binarioProgrammato
    val cambiato = effettivo != null && programmato != null && effettivo != programmato
    val lontano = r.orarioMs > adessoMs() + MINUTI_DI_SOLITO * 60_000L
    val storico = r.ritardo == 0 && !r.inStazione && effettivo == null && lontano && diSolito != null
    return RigaStazione(
        chiave = "${r.codiceOrigine}/${r.numero}/${r.dataPartenzaMs}",
        ora = r.orario,
        luogo = NomiStazioni.bello(r.luogo),
        treno = listOfNotNull(
            r.impresa?.let { impresaBella(it) }, r.sigla,
            giorni?.diSolitoAlBinario?.breve.takeIf { effettivo == null && programmato == null && !r.soppresso },
        ).joinToString(" · "),
        binario = effettivo ?: programmato,
        statoBinario = when {
            cambiato -> StatoBinario.CAMBIATO
            effettivo != null -> StatoBinario.CONFERMATO
            else -> StatoBinario.PREVISTO
        },
        binarioPrima = if (cambiato) programmato else null,
        ritardo = if (storico) diSolito else r.ritardo,
        storico = storico,
        soppresso = r.soppresso,
        tipo = TipoTreno.di(r.categoria, r.sigla),
    )
}

/** «ARENAWAYS» → «Arenaways». */
fun impresaBella(impresa: String): String =
    impresa.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }

/** Le fermate del monitor: «FERMA A: MANTA (09:38) - VERZUOLO (09:42)» → «Manta 9:38», «Verzuolo 9:42». */
fun fermateMonitor(testo: String?): List<Pair<String, String>> {
    val corpo = testo?.substringAfter(':', "")?.trim().orEmpty()
    val voce = Regex("""(.+?)\s*\((\d{1,2}):(\d{2})\)""")
    return corpo.split(" - ").mapNotNull { pezzo ->
        voce.find(pezzo.trim())?.let { m -> NomiStazioni.bello(m.groupValues[1].trim()) to "${m.groupValues[2].toInt()}:${m.groupValues[3]}" }
    }
}
