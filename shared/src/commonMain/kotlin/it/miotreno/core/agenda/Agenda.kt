package it.miotreno.core.agenda

import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.tempo.OraRoma
import kotlinx.serialization.Serializable

/** Un viaggio già comprato o deciso, in «Viaggi in programma». Si sincronizza con gli altri dispositivi. */
@Serializable
data class ViaggioInProgramma(
    /** «FR», «IC», «REG»; vuota se il testo non lo dice. */
    val sigla: String,
    val numero: Int,
    /** I nomi delle stazioni; vuoti se il testo non li dice. */
    val da: String,
    val a: String,
    val partenzaMs: Long,
    val arrivoMs: Long,
    /** Minuti prima della partenza; 0 = nessun promemoria. */
    val promemoria: Int = 60,
    /** Il testo dice anche l'arrivo? Se no [arrivoMs] è solo una stima, e non si mostra. */
    val arrivoNoto: Boolean = true,
) {
    val id: String get() = "$numero-$partenzaMs"

    /** «FR 9530». */
    val treno: String get() = "$sigla $numero".trim()

    /** Quando arriva il promemoria; null se è spento o già passato. */
    fun promemoriaMs(adessoMs: Long): Long? = (partenzaMs - promemoria * 60_000L).takeIf { promemoria > 0 && it > adessoMs }

    fun conPromemoria(minuti: Int): ViaggioInProgramma = copy(promemoria = minuti)

    companion object {
        /** Le scelte del promemoria, in minuti. */
        val PROMEMORIA = listOf(30, 60, 120, 0)

        /** Da un treno di una soluzione; null se non ha un numero. */
        fun da(t: Tappa): ViaggioInProgramma? = t.numero?.let { n ->
            ViaggioInProgramma(t.sigla.trim().uppercase(), n, NomiStazioni.bello(t.origine), NomiStazioni.bello(t.destinazione), t.partenzaMs, t.arrivoMs)
        }
    }
}

object Agenda {
    /**
     * Un viaggio di un altro giorno: non si può ancora seguire (i treni dal vivo sono solo quelli di oggi), si mette in
     * agenda. Quello delle 0:10 visto alle 23:50 si segue: è già in viaggio.
     */
    fun futuro(partenzaMs: Long, adessoMs: Long): Boolean = partenzaMs > adessoMs + VICINO_MS && !OraRoma.stessoGiorno(partenzaMs, adessoMs)

    /** Entro queste ore il treno di dopo mezzanotte conta come di oggi. */
    private const val VICINO_MS = 3 * 3_600_000L

    /** Mette in agenda i treni di [s]: il promemoria solo per il primo. False se nessuno ha un numero. */
    fun aggiungi(dati: DatiUtente, s: Soluzione, adessoMs: Long): Boolean {
        val primo = s.tratte.firstOrNull() ?: return false
        val treni = s.tratte.mapNotNull { ViaggioInProgramma.da(it) }
        // Il promemoria conta dal treno: se per arrivare in stazione ci vuole tanto («Porta a porta»), due ore prima.
        val strada = s.prima.firstOrNull()?.let { ((primo.partenzaMs - it.partenzaMs) / 60_000L).toInt() + it.minutiStimati.takeIf { _ -> it.tipo == TipoTratto.MAPPE }.let { m -> m ?: 0 } } ?: 0
        treni.forEachIndexed { i, v -> dati.salvaViaggio(if (i > 0) v.conPromemoria(0) else if (strada > 45) v.conPromemoria(120) else v, adessoMs) }
        return treni.isNotEmpty()
    }
}

/**
 * Legge il treno, il giorno, gli orari e le stazioni da una conferma incollata (mail, SMS, biglietto): in italiano o
 * in inglese. Il testo resta sul telefono e non si salva.
 */
object LettoreBiglietto {
    private val I = RegexOption.IGNORE_CASE
    private val TIPI = listOf(
        "regionale veloce" to "RV", "regio express" to "RE", "intercity notte" to "ICN", "frecciarossa" to "FR", "frecciargento" to "FA", "frecciabianca" to "FB",
        "intercity" to "IC", "eurocity" to "EC", "euronight" to "EN", "regionale" to "REG", "italo" to "ITALO",
    )
    private val SIGLE = setOf("FR", "FA", "FB", "ICN", "IC", "EC", "EN", "RV", "REG", "RE")
    private const val PAROLE_TRENO = "frecciarossa|frecciargento|frecciabianca|intercity\\s+notte|intercity|eurocity|euronight|regionale\\s+veloce|regionale|regio\\s*express|" +
        "italo|treno|train|FR|FA|FB|ICN|IC|EC|EN|RV|REG|RE"
    private val TRENO = Regex("\\b($PAROLE_TRENO)\\s*(?:AV\\s*)?(?:(?:n(?:umero|\\.|°|º)?|no\\.?|:)\\s*)?(\\d{3,5})\\b", I)
    private val MESI = listOf("gen|jan", "feb", "mar", "apr", "mag|may", "giu|jun", "lug|jul", "ago|aug", "set|sep", "ott|oct", "nov", "dic|dec")
    /** Lo stesso segno due volte: «10.30-12.45» sono due orari. */
    private val DATA_NUMERI = Regex("\\b(\\d{1,2})([/.-])(\\d{1,2})\\2(\\d{4}|\\d{2})\\b")
    private val SPAZI = Regex("[ \\t]+")
    private val A_CAPO = Regex(" ?\\n[ \\n]*")
    private val DATA_PAROLE = Regex("\\b(\\d{1,2})(?:st|nd|rd|th|°|º)?\\s+(${MESI.joinToString("|")})[a-z]*\\.?(?:\\s+(\\d{4}))?\\b", I)
    private val PREZZO = Regex("(?:€|eur(?:o)?)\\s*\\d+[.,]\\d{2}|\\d+[.,]\\d{2}\\s*(?:€|eur(?:o)?\\b)", I)
    private val ORA = Regex("\\b([01]?\\d|2[0-3])[:.]([0-5]\\d)\\b")
    private const val NOME = "\\p{L}[\\p{L}.'’ ]{1,40}?"
    private const val HM = "(?:[01]?\\d|2[0-3])[:.][0-5]\\d"
    private const val PRIMA_ORA = "\\s*[,(]?\\s*(?:ore|alle|at|h)?\\s*"
    private const val FRECCIA = "\\s*\\)?\\s*(?:→|->|=>|>|–|—|-|/|\\n|\\ba\\b|\\bto\\b)+\\s*"
    private val NOME_ORA = Regex("($NOME)$PRIMA_ORA$HM$FRECCIA($NOME)$PRIMA_ORA$HM", I)
    private val PARTENZA = Regex("(?:stazione\\s+di\\s+)?(?:partenza|departure|parte)\\s*(?:da|from|:)?\\s*(?:$HM\\s*)?:?\\s*($NOME)\\s*(?=[\\n,;(·|]|$HM|$)", I)
    private val ARRIVO = Regex("(?:stazione\\s+di\\s+)?(?:arrivo|arrival|destinazione|arriva)\\s*(?:a|at|to|:)?\\s*(?:$HM\\s*)?:?\\s*($NOME)\\s*(?=[\\n,;(·|]|$HM|$)", I)
    private val DA_A = Regex("\\b(?:da|from)\\s+($NOME)\\s+(?:a|to|per)\\s+($NOME)\\s*(?=[\\n,;(·|.]|\\bil\\b|\\bon\\b|\\bdel\\b|\\balle\\b|$HM|$)", I)
    private val FRECCIA_NOMI = Regex("($NOME)\\s*(?:→|->|=>|–|—)\\s*($NOME)\\s*(?=[\\n,;(·|]|$HM|$)", I)
    private val PAROLE_VUOTE = Regex("^(?:da|a|il|dal|from|to|at|ore|alle|partenza|arrivo|departure|arrival|stazione di)\\s+", I)

    private val NUMERO_DOPO = Regex("^\\s*(?:n(?:umero|\\.|°|º)?\\s*)?\\d{3,5}\\b", I)
    private val MODELLO = Regex("\\b(frecciarossa|FR)\\s+1000(?=\\s*(?:n(?:umero|\\.|°|º)?\\s*)?\\d{3,5}\\b)", I)

    private val VUOTE = setOf("da", "a", "il", "dal", "alle", "ore", "at", "from", "to", "on", "h")

    fun leggi(testo: String, adessoMs: Long): ViaggioInProgramma? {
        // Spazi e righe vuote ripetuti (le mail ne sono piene) si riducono a uno: le ricerche qui sotto restano veloci.
        val t = testo.take(20_000).replace('\r', '\n').replace('\u00A0', ' ').replace(SPAZI, " ").replace(A_CAPO, "\n")
        // «Frecciarossa 1000 9530»: 1000 è il modello del treno, non il numero.
        val treno = TRENO.findAll(t).firstOrNull { m -> m.groupValues[2] != "1000" || !NUMERO_DOPO.containsMatchIn(t.substring(m.range.last + 1)) }
            ?: TRENO.find(t.replace(MODELLO, "$1     ")) ?: return null
        val numero = treno.groupValues[2].toIntOrNull() ?: return null
        val giorno = giorno(t, treno.range.first, adessoMs) ?: return null
        // Le date e i prezzi non sono orari: «04.12» e «49.90 €» si cancellano, lasciando le posizioni com'erano.
        var pulito = t
        for (r in listOf(DATA_NUMERI, PREZZO)) pulito = r.replace(pulito) { " ".repeat(it.value.length) }
        val ore = ORA.findAll(pulito).toList()
        val dopo = ore.filter { it.range.first > treno.range.first }.takeIf { it.size >= 2 } ?: ore
        val parte = dopo.firstOrNull() ?: return null
        val arriva = dopo.getOrNull(1)
        val (anno, mese, d) = giorno
        fun ms(m: MatchResult) = OraRoma.aEpoch(anno, mese, d, m.groupValues[1].toInt(), m.groupValues[2].toInt())
        val partenzaMs = ms(parte)
        var arrivoMs = arriva?.let { ms(it) } ?: (partenzaMs + 3_600_000L)
        if (arrivoMs < partenzaMs) arrivoMs += 86_400_000L
        val (da, a) = stazioni(pulito)
        return ViaggioInProgramma(sigla(treno.groupValues[1], t), numero, da, a, partenzaMs, arrivoMs, arrivoNoto = arriva != null)
    }

    private fun sigla(parola: String, testo: String): String {
        val p = parola.lowercase().replace(Regex("\\s+"), " ")
        TIPI.firstOrNull { it.first == p }?.let { return it.second }
        if (p.uppercase() in SIGLE) return p.uppercase()
        // «Treno 9530»: il tipo può essere scritto altrove.
        val tutto = testo.lowercase()
        return TIPI.firstOrNull { it.first in tutto }?.second ?: ""
    }

    /** La data più vicina al treno, tra quelle da oggi in poi (la data dell'acquisto non è quella del viaggio). */
    private fun giorno(t: String, treno: Int, adessoMs: Long): Triple<Int, Int, Int>? {
        val oggi = OraRoma.daEpoch(adessoMs)
        val oggiGiorni = OraRoma.giorniDaData(oggi.anno, oggi.mese, oggi.giorno)
        fun buona(anno: Int, mese: Int, g: Int): Triple<Int, Int, Int>? {
            if (mese !in 1..12 || anno !in 2020..2100 || g !in 1..OraRoma.giorniNelMese(anno, mese)) return null
            return Triple(anno, mese, g).takeIf { OraRoma.giorniDaData(anno, mese, g) >= oggiGiorni }
        }
        val trovate = ArrayList<Pair<Int, Triple<Int, Int, Int>>>()
        for (m in DATA_NUMERI.findAll(t)) {
            val (g, _, mese, a) = m.destructured
            val anno = a.toInt().let { if (it < 100) 2000 + it else it }
            buona(anno, mese.toInt(), g.toInt())?.let { trovate += m.range.first to it }
        }
        for (m in DATA_PAROLE.findAll(t)) {
            val nome = m.groupValues[2].lowercase()
            val mese = MESI.indexOfFirst { nome in it.split('|') } + 1
            val g = m.groupValues[1].toInt()
            val scritto = m.groupValues[3].toIntOrNull()
            // Senza l'anno: la prossima volta che quel giorno arriva.
            val data = if (scritto != null) buona(scritto, mese, g) else buona(oggi.anno, mese, g) ?: buona(oggi.anno + 1, mese, g)
            data?.let { trovate += m.range.first to it }
        }
        trovate.minByOrNull { (posto, _) -> if (posto >= treno) posto - treno else treno - posto }?.let { return it.second }
        val parole = t.lowercase()
        val fra = when {
            Regex("\\bdomani\\b|\\btomorrow\\b").containsMatchIn(parole) -> 1
            Regex("\\boggi\\b|\\btoday\\b").containsMatchIn(parole) -> 0
            else -> return null
        }
        return OraRoma.daGiorni(oggiGiorni + fra)
    }

    private fun stazioni(t: String): Pair<String, String> {
        for (r in listOf(NOME_ORA, DA_A, FRECCIA_NOMI)) {
            val m = r.find(t) ?: continue
            val da = nome(m.groupValues[1])
            val a = nome(m.groupValues[2])
            if (da.length > 2 && a.length > 2) return da to a
        }
        return PARTENZA.find(t)?.let { nome(it.groupValues[1]) }.orEmpty() to ARRIVO.find(t)?.let { nome(it.groupValues[1]) }.orEmpty()
    }

    private fun nome(s: String): String {
        var n = s.trim().trimEnd('.', ' ').replace(Regex("\\s+"), " ")
        while (PAROLE_VUOTE.containsMatchIn(n)) n = PAROLE_VUOTE.replace(n, "")
        if (n.lowercase() in VUOTE) return ""
        // «S.M.N.» conserva il suo punto finale.
        if (s.trim().endsWith(".") && n.contains('.')) n += "."
        return NomiStazioni.bello(n)
    }
}
