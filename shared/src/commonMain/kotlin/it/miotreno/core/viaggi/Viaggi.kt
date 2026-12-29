package it.miotreno.core.viaggi

import it.miotreno.core.modello.Andamento
import it.miotreno.core.regole.Puntualita
import it.miotreno.core.sincro.Archivio
import it.miotreno.core.sincro.Registro
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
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
    /** Funzione «Viaggi di lavoro»: segnato come viaggio di lavoro, con il prezzo del biglietto. */
    val lavoro: Boolean = false,
    val prezzoCentesimi: Int? = null,
    /** Arrivo programmato e reale dove scendi, per il riepilogo del ritardo e l'indennizzo. */
    val arrivoMs: Long? = null,
    val arrivoRealeMs: Long? = null,
    /** I codici delle stazioni dove il treno si è fermato, da dove sali a dove scendi: per «La tua Italia in treno». */
    val fermate: List<String> = emptyList(),
) {
    val inOrario: Boolean get() = !soppresso && Puntualita.inOrario(ritardo, categoria)

    /** "REG 3216 delle 8:27". */
    val nomeConOrario: String get() = "$sigla · ${OraRoma.oraMinuti(partenzaMs)}"

    companion object {
        /** Il viaggio tra dove sali e dove scendi (codici ViaggiaTreno; null = i capolinea del treno). */
        fun daAndamento(a: Andamento, sigla: String, sali: String? = null, scendi: String? = null): Viaggio {
            val da = a.fermate.firstOrNull { it.codice == sali }
            val fine = a.fermate.firstOrNull { it.codice == scendi }
            val inizio = da ?: a.fermate.firstOrNull()
            val ultima = fine ?: a.fermate.lastOrNull { !it.soppressa }
            val ritardo = if (fine != null && fine.arrivoRealeMs != null) fine.ritardo else a.ritardo
            return Viaggio(
                id = "${a.numero}-${a.dataPartenzaMs}",
                sigla = sigla,
                categoria = a.categoria,
                da = da?.nomeBello ?: a.origineBella,
                a = fine?.nomeBello ?: a.destinazioneBella,
                partenzaMs = inizio?.partenzaProgrammataMs ?: a.dataPartenzaMs,
                ritardo = ritardo.coerceAtLeast(0),
                soppresso = a.soppresso || fine?.soppressa == true,
                arrivoMs = ultima?.arrivoProgrammatoMs,
                arrivoRealeMs = ultima?.arrivoRealeMs,
                fermate = a.fermate.filter { !it.soppressa }.let { f ->
                    val i = f.indexOfFirst { it.codice == inizio?.codice }.coerceAtLeast(0)
                    val j = f.indexOfLast { it.codice == ultima?.codice }
                    if (j > i) f.subList(i, j + 1).map { it.codice } else emptyList()
                },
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

    /** Registra (o aggiorna) il viaggio di un treno seguito, alla fine. Lavoro e prezzo già segnati restano. */
    fun registra(andamento: Andamento, sigla: String, sali: String? = null, scendi: String? = null) {
        val nuovo = Viaggio.daAndamento(andamento, sigla, sali, scendi)
        val prima = elenco.firstOrNull { it.id == nuovo.id }
        aggiungi(if (prima == null) nuovo else nuovo.copy(lavoro = prima.lavoro, prezzoCentesimi = prima.prezzoCentesimi))
    }

    fun aggiungi(viaggio: Viaggio) {
        val limite = viaggio.partenzaMs - 2 * 366 * 86_400_000L
        cambia((listOf(viaggio) + elenco.filterNot { it.id == viaggio.id }).filter { it.partenzaMs >= limite }.sortedByDescending { it.partenzaMs })
    }

    fun togli(id: String) = cambia(elenco.filterNot { it.id == id })

    /** Segna (o toglie) un viaggio come viaggio di lavoro, con il prezzo del biglietto se si conosce. */
    fun segnaLavoro(id: String, lavoro: Boolean, prezzoCentesimi: Int?) =
        cambia(elenco.map { if (it.id == id) it.copy(lavoro = lavoro, prezzoCentesimi = prezzoCentesimi) else it })

    /** I viaggi di un file di «Esporta tutti i dati» che qui non ci sono; vero se ne ha aggiunti. */
    fun unisciFile(testo: String): Boolean {
        val qui = elenco.map { it.id }.toSet()
        val nuovi = Registro.file(testo)?.viaggi.orEmpty().filter { it.id !in qui }.distinctBy { it.id }
        if (nuovi.isNotEmpty()) cambia((elenco + nuovi).sortedByDescending { it.partenzaMs })
        return nuovi.isNotEmpty()
    }

    /** Come [Registro.ricarica]. */
    fun ricarica() {
        val letti = carica()
        if (letti.isEmpty()) return
        val qui = letti.map { it.id }.toSet()
        elenco = (letti + elenco.filter { it.id !in qui }).sortedByDescending { it.partenzaMs }
        for (o in osservatori.toList()) o(elenco)
    }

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

/** Funzione «Viaggi di lavoro»: i viaggi del mese segnati come lavoro, da esportare per la nota spese. */
object NotaSpese {
    fun delMese(viaggi: List<Viaggio>, anno: Int, mese: Int): List<Viaggio> =
        viaggi.filter { val d = OraRoma.daEpoch(it.partenzaMs); it.lavoro && d.anno == anno && d.mese == mese }
            .sortedBy { it.partenzaMs }

    fun totale(viaggi: List<Viaggio>): Int = viaggi.sumOf { it.prezzoCentesimi ?: 0 }

    /** Il file CSV (separatore «;», come lo apre Excel in Italia), con il totale in fondo. */
    fun csv(viaggi: List<Viaggio>): String = buildString {
        append(Testi.t(Chiave.NOTA_SPESE_COLONNE)).append("\r\n")
        for (v in viaggi) {
            val campi = listOf(
                OraRoma.data(v.partenzaMs), OraRoma.oraMinuti(v.partenzaMs), v.sigla, v.da, v.a,
                v.prezzoCentesimi?.let { importo(it) } ?: "",
            )
            append(campi.joinToString(";") { cella(it) }).append("\r\n")
        }
        append(listOf("", "", "", "", Testi.t(Chiave.NOTA_SPESE_TOTALE), importo(totale(viaggi))).joinToString(";") { cella(it) })
        append("\r\n")
    }

    /** "12,50" (senza simbolo, per i fogli di calcolo). */
    private fun importo(centesimi: Int): String {
        val resto = centesimi % 100
        return "${centesimi / 100}," + if (resto < 10) "0$resto" else resto.toString()
    }

    private fun cella(testo: String): String =
        if (testo.any { it == ';' || it == '"' || it == '\n' }) "\"" + testo.replace("\"", "\"\"") + "\"" else testo

    /** Nome del file: "mio-treno-lavoro-2026-11.csv". */
    fun nomeFile(anno: Int, mese: Int): String = "mio-treno-lavoro-$anno-${if (mese < 10) "0$mese" else mese.toString()}.csv"
}
