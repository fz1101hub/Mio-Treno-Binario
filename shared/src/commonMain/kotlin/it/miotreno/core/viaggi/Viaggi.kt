package it.miotreno.core.viaggi

import it.miotreno.core.modello.Andamento
import it.miotreno.core.regole.Puntualita
import it.miotreno.core.sincro.Archivio
import it.miotreno.core.tempo.OraRoma
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Un viaggio registrato: un treno seguito con «Segui» fino all'arrivo (o alla soppressione).
 * Serve per il riepilogo del mese e dell'anno. Resta su questo dispositivo.
 */
@Serializable
data class Viaggio(
    val id: String,
    /** "REG 3216". */
    val sigla: String,
    val categoria: String,
    /** Origine e destinazione del treno, già leggibili. */
    val da: String,
    val a: String,
    /** Partenza programmata dall'origine. */
    val partenzaMs: Long,
    /** Minuti di ritardo all'arrivo (o l'ultimo noto). */
    val ritardo: Int,
    val soppresso: Boolean,
) {
    val inOrario: Boolean get() = !soppresso && Puntualita.inOrario(ritardo, categoria)

    /** "REG 3216 delle 8:27". */
    val nomeConOrario: String get() = "$sigla · ${OraRoma.oraMinuti(partenzaMs)}"

    companion object {
        fun daAndamento(a: Andamento, sigla: String): Viaggio {
            val partenza = a.fermate.firstOrNull()?.partenzaProgrammataMs ?: a.dataPartenzaMs
            return Viaggio(
                id = "${a.numero}-${a.dataPartenzaMs}",
                sigla = sigla,
                categoria = a.categoria,
                da = a.origineBella,
                a = a.destinazioneBella,
                partenzaMs = partenza,
                ritardo = a.ritardo.coerceAtLeast(0),
                soppresso = a.soppresso,
            )
        }
    }
}

/** Il diario dei viaggi, dal più recente. Tiene due anni di viaggi. */
class DiarioViaggi(private val archivio: Archivio) {
    private val json = Json { ignoreUnknownKeys = true }
    private var elenco: List<Viaggio> = carica()
    private val osservatori = mutableListOf<(List<Viaggio>) -> Unit>()

    fun tutti(): List<Viaggio> = elenco

    fun osserva(funzione: (List<Viaggio>) -> Unit) {
        osservatori += funzione
    }

    /** Registra (o aggiorna) il viaggio di un treno seguito, alla fine. */
    fun registra(andamento: Andamento, sigla: String) = aggiungi(Viaggio.daAndamento(andamento, sigla))

    fun aggiungi(viaggio: Viaggio) {
        val limite = viaggio.partenzaMs - 2 * 366 * 86_400_000L
        cambia((listOf(viaggio) + elenco.filterNot { it.id == viaggio.id }).filter { it.partenzaMs >= limite }.sortedByDescending { it.partenzaMs })
    }

    fun togli(id: String) = cambia(elenco.filterNot { it.id == id })

    private fun cambia(nuovo: List<Viaggio>) {
        elenco = nuovo
        runCatching { archivio.scrivi(json.encodeToString(nuovo)) }
        for (o in osservatori.toList()) o(nuovo)
    }

    private fun carica(): List<Viaggio> =
        archivio.leggi()?.let { runCatching { json.decodeFromString<List<Viaggio>>(it) }.getOrNull() } ?: emptyList()
}

/** Un treno nel riepilogo: quante volte, quante in orario, ritardo medio. */
data class TrenoFrequente(val nome: String, val volte: Int, val inOrario: Int, val ritardoMedio: Int)

/** Il riepilogo di un periodo (mese o anno). */
data class RiepilogoViaggi(
    val viaggi: Int,
    val inOrario: Int,
    val soppressi: Int,
    val minutiPersi: Int,
    /** Minuti persi per settimana (mese) o per mese (anno), in ordine. */
    val perPeriodo: List<Int>,
    /** Etichette di [perPeriodo]: "2–6", "9–13"… per il mese; 1…12 per l'anno. */
    val etichette: List<String>,
    val piuAffidabile: TrenoFrequente?,
    val menoAffidabile: TrenoFrequente?,
    val piuPreso: TrenoFrequente?,
    val ritardoPiuLungo: Viaggio?,
) {
    /** Percentuale in orario (0–100), null senza viaggi. */
    val percentualeInOrario: Int? get() = if (viaggi == 0) null else inOrario * 100 / viaggi

    /** Minuti persi a viaggio, con un decimale (×10). */
    val minutiAViaggioPer10: Int get() = if (viaggi == 0) 0 else minutiPersi * 10 / viaggi

    /** Indice del periodo peggiore in [perPeriodo], se ci sono minuti persi. */
    val periodoPeggiore: Int? get() = perPeriodo.indices.maxByOrNull { perPeriodo[it] }?.takeIf { perPeriodo[it] > 0 }
}

object Statistiche {
    /** Servono almeno 3 viaggi con lo stesso treno per dire se è affidabile. */
    const val MINIMO_VIAGGI = 3

    fun mese(viaggi: List<Viaggio>, anno: Int, mese: Int): RiepilogoViaggi {
        val delMese = viaggi.filter { val d = OraRoma.daEpoch(it.partenzaMs); d.anno == anno && d.mese == mese }
        // Settimane da lunedì a venerdì, come nel calendario: "2–6", "9–13"…
        val giorni = OraRoma.giorniNelMese(anno, mese)
        val settimane = mutableListOf<Pair<Int, Int>>()
        var inizio = 1
        for (g in 1..giorni) {
            val domenica = OraRoma.giornoSettimana(OraRoma.giorniDaData(anno, mese, g)) == 7
            if (domenica || g == giorni) {
                settimane += inizio to g
                inizio = g + 1
            }
        }
        // Un pezzo di settimana senza giorni feriali (sabato e domenica a inizio o fine mese) va con quella accanto.
        fun senzaFeriali(p: Pair<Int, Int>) = (p.first..p.second).none { feriale(anno, mese, it) }
        if (settimane.size > 1 && senzaFeriali(settimane.first())) {
            settimane[1] = settimane[0].first to settimane[1].second
            settimane.removeAt(0)
        }
        if (settimane.size > 1 && senzaFeriali(settimane.last())) {
            val n = settimane.size
            settimane[n - 2] = settimane[n - 2].first to settimane[n - 1].second
            settimane.removeAt(n - 1)
        }
        val perSettimana = settimane.map { (da, a) ->
            delMese.filter { OraRoma.daEpoch(it.partenzaMs).giorno in da..a }.sumOf { it.ritardo }
        }
        val etichette = settimane.map { (da, a) -> etichettaSettimana(anno, mese, da, a) }
        return riepilogo(delMese, perSettimana, etichette)
    }

    fun anno(viaggi: List<Viaggio>, anno: Int): RiepilogoViaggi {
        val dellAnno = viaggi.filter { OraRoma.daEpoch(it.partenzaMs).anno == anno }
        val perMese = (1..12).map { m -> dellAnno.filter { OraRoma.daEpoch(it.partenzaMs).mese == m }.sumOf { it.ritardo } }
        return riepilogo(dellAnno, perMese, (1..12).map { it.toString() })
    }

    private fun feriale(anno: Int, mese: Int, giorno: Int): Boolean =
        OraRoma.giornoSettimana(OraRoma.giorniDaData(anno, mese, giorno)) <= 5

    /** "2–6" (dal lunedì al venerdì dentro il mese), o "30" se c'è un giorno solo. */
    private fun etichettaSettimana(anno: Int, mese: Int, da: Int, a: Int): String {
        val feriali = (da..a).filter { feriale(anno, mese, it) }
        if (feriali.isEmpty()) return "$da–$a"
        return if (feriali.first() == feriali.last()) "${feriali.first()}" else "${feriali.first()}–${feriali.last()}"
    }

    private fun riepilogo(viaggi: List<Viaggio>, perPeriodo: List<Int>, etichette: List<String>): RiepilogoViaggi {
        val treni = viaggi.groupBy { it.sigla }.map { (_, lista) ->
            TrenoFrequente(
                nome = lista.first().nomeConOrario,
                volte = lista.size,
                inOrario = lista.count { it.inOrario },
                ritardoMedio = lista.sumOf { it.ritardo } / lista.size,
            )
        }
        val abituali = treni.filter { it.volte >= MINIMO_VIAGGI }
        val piuAffidabile = abituali.maxWithOrNull(compareBy<TrenoFrequente> { it.inOrario * 1000 / it.volte }.thenBy { it.volte })
        val menoAffidabile = abituali.maxWithOrNull(compareBy<TrenoFrequente> { it.ritardoMedio }.thenBy { it.volte })
            ?.takeIf { it.nome != piuAffidabile?.nome && it.ritardoMedio > 0 }
        return RiepilogoViaggi(
            viaggi = viaggi.size,
            inOrario = viaggi.count { it.inOrario },
            soppressi = viaggi.count { it.soppresso },
            minutiPersi = viaggi.sumOf { it.ritardo },
            perPeriodo = perPeriodo,
            etichette = etichette,
            piuAffidabile = piuAffidabile,
            menoAffidabile = menoAffidabile,
            piuPreso = treni.maxByOrNull { it.volte }?.takeIf { it.volte >= 2 },
            ritardoPiuLungo = viaggi.filter { it.ritardo > 0 }.maxByOrNull { it.ritardo },
        )
    }
}
