package it.miotreno.core.ricerca

import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi

/**
 * Una ricerca detta in una frase («Detta» in Pianifica): partenza, arrivo, giorno e ora.
 * I nomi delle stazioni restano testo: l'app li cerca poi con la ricerca delle stazioni.
 */
data class RicercaDettata(
    val da: String?,
    val a: String?,
    /** Giorni da oggi: 0 oggi, 1 domani, 2 dopodomani; null se la frase non lo dice. */
    val giorno: Int?,
    /** Ora e minuti; null = adesso. */
    val ora: Pair<Int, Int>?,
    /** «Devo essere a Milano entro le 9:30»: l'ora è quella di arrivo. */
    val entro: Boolean = false,
    /** «Passando per Bologna», «con una tappa a Bologna». */
    val via: String? = null,
    /** I minuti da passare lì: «fermandomi tre ore a Bologna»; zero = solo di passaggio. */
    val sosta: Int = 0,
)

object Dettato {
    private val PAROLE_DA = listOf("da", "dalla", "dallo", "dal", "from", "de", "du", "desde", "von", "vom", "ab")
    private val PAROLE_A = listOf("a", "ad", "al", "alla", "per", "verso", "to", "à", "au", "pour", "hasta", "nach", "zum", "zur", "para")
    private val GIORNI = mapOf(
        "dopodomani" to 2, "domani" to 1, "oggi" to 0,
        "day after tomorrow" to 2, "tomorrow" to 1, "today" to 0, "tonight" to 0,
        "après-demain" to 2, "demain" to 1, "aujourd'hui" to 0,
        "pasado mañana" to 2, "mañana" to 1, "hoy" to 0,
        "übermorgen" to 2, "morgen" to 1, "heute" to 0,
        "depois de amanhã" to 2, "amanhã" to 1, "hoje" to 0,
    )

    /** «Francavilla al Mare», «San Vito al Tagliamento», «Ponte a Elsa»: qui «al» fa parte del nome della stazione. */
    private val DOPO_AL = setOf("mare", "monte", "tagliamento", "serchio", "piano", "isonzo", "lambro", "adige", "vomano", "natisone", "reghena", "torre", "cesano", "corno", "ionio", "jonio")
    private val DOPO_A = setOf("mare", "elsa", "egola", "moriano", "mozzano", "buggiano", "ripoli")

    private fun nelNome(parole: List<String>, i: Int): Boolean {
        val dopo = parole.getOrNull(i + 1)?.lowercase()
        return i > 0 && when (parole[i].lowercase()) {
            "al" -> dopo in DOPO_AL
            "a" -> dopo in DOPO_A
            else -> false
        }
    }

    /** Le parole che introducono l'ora: «alle 8», «at 8», «à 8h», «a las 8», «um 8 Uhr», «às 8»; poi i minuti. */
    private val ORA = Regex(
        "(?<=\\s)(?:alle|all'|verso le|dopo le|at|around|after|à|vers|après|a las|a la|sobre las|um|gegen|ab|nach|às|as|depois das)\\s*(\\d{1,2})" +
            "(?:\\s*(?:[:.]|h|uhr|heures?|horas?|e|and|et|y|und)?\\s*(\\d{2})|\\s+(?:e|and|et|y|und)\\s+(\\d))?\\s*(?:h|uhr|heures?|horas?|o'clock)?(?=\\s|$|am|pm|a\\.m|p\\.m)",
        RegexOption.IGNORE_CASE,
    )
    /** «Entro le 9», «per le 9», «by 9», «avant 9h», «antes de las 9», «bis 9 Uhr», «até às 9»: poi si legge come «alle 9». */
    private val ENTRO = Regex(
        "(?<=\\s)(?:entro (?:le|l')|entro|per le|by|before|no later than|avant|antes de las?|para las?|bis|vor|até às|até as|até|antes das)\\s*(?=\\d)", RegexOption.IGNORE_CASE,
    )
    private val ENTRO_MEZZOGIORNO = Regex("(?<=\\s)(?:entro|per|before|by|avant|antes del?|bis|vor|até ao?|antes do)\\s+(mezzogiorno|noon|midi|mediodía|mittags?|meio-dia)(?=\\s)", RegexOption.IGNORE_CASE)

    /** «Devo essere a Milano alle 9», «arrivare a Milano alle 9»: anche così l'ora è quella di arrivo. Le parole si tolgono dai nomi. */
    private val ARRIVARE = Regex(
        "(?<=\\s)(?:(?:devo|voglio|vorrei|dobbiamo|vogliamo|per|I (?:need|have|want) to|I'd like to|je (?:dois|veux)|tengo que|quiero|ich (?:muss|will|möchte)|(?:tenho|quero)(?: de| que)?)\\s+)?" +
            "(?:essere|arrivare|arrivo|arrivando|arrivi|be(?= (?:in|at) )|arrive|arriving|être|arriver|estar|llegar|chegar|ankommen|sein)(?=\\s)",
        RegexOption.IGNORE_CASE,
    )
    private val ORA_SOLA = Regex("\\b(\\d{1,2})[:.](\\d{2})\\b")
    private val ORA_INGLESE = Regex("(?<=\\s)(\\d{1,2})(?:[:.](\\d{2}))?(?=\\s?[ap]\\.?m\\b)", RegexOption.IGNORE_CASE)
    private val MEZZOGIORNO = Regex("(?<=\\s)(?:a mezzogiorno|at noon|à midi|al mediodía|a mediodía|mittags|zu mittag|ao meio-dia)(?=\\s)", RegexOption.IGNORE_CASE)

    /** Quello che segue l'ora: «e mezza», «et quart», «meno un quarto». */
    private val FRAZIONI = listOf("e mezza" to 30, "e mezzo" to 30, "e un quarto" to 15, "e tre quarti" to 45, "meno un quarto" to -15, "meno venti" to -20, "meno 20" to -20, "meno dieci" to -10, "meno 10" to -10, "meno cinque" to -5, "meno 5" to -5, "e cinque" to 5, "e dieci" to 10, "e venti" to 20, "e venticinque" to 25, "et demie" to 30, "et demi" to 30, "et quart" to 15, "moins le quart" to -15, "y media" to 30, "y cuarto" to 15, "menos cuarto" to -15, "e meia" to 30)

    /** [NOTTE] a cavallo della mezzanotte: «stanotte alle 2» è già domani, «stanotte alle 11» no. */
    private enum class Parte(val ora: Int) { MATTINA(7), POMERIGGIO(14), SERA(18), NOTTE(22) }

    /** Le parti del giorno; quelle che dicono anche il giorno («stasera», «domattina») stanno in [CON_GIORNO]. Prima le più lunghe. */
    private val PARTI = listOf(
        Parte.POMERIGGIO to "del pomeriggio|di pomeriggio|nel pomeriggio|pomeriggio|in the afternoon|afternoon|de l'après-midi|dans l'après-midi|après-midi|de la tarde|por la tarde|nachmittags?|am nachmittag|da tarde|à tarde",
        Parte.SERA to "della sera|di sera|in serata|sera|in the evening|evening|du soir|dans la soirée|le soir|soir|abends?|am abend",
        Parte.NOTTE to "della notte|di notte|la notte|notte|at night|de la nuit|la nuit|nuit|de la noche|por la noche|nachts|da noite|à noite",
        Parte.MATTINA to "del mattino|della mattina|di mattina|la mattina|mattina|in the morning|morning|du matin|dans la matinée|le matin|matin|de la mañana|por la mañana|morgens|am morgen|früh|vormittags|da manhã|de manhã",
    ).map { (parte, parole) -> parte to Regex("(?<=\\s)(?:$parole)(?=\\s)", RegexOption.IGNORE_CASE) }
    private val INGLESE = Regex("(?<=\\s|\\d)([ap])\\.?m\\.?(?=\\s)", RegexOption.IGNORE_CASE)
    private val CON_GIORNO = listOf(
        Triple("domattina", 1, Parte.MATTINA), Triple("stamattina", 0, Parte.MATTINA), Triple("stamani", 0, Parte.MATTINA), Triple("stasera", 0, Parte.SERA),
        Triple("stanotte", 0, Parte.NOTTE), Triple("tonight", 0, Parte.NOTTE), Triple("cette nuit", 0, Parte.NOTTE), Triple("heute nacht", 0, Parte.NOTTE), Triple("ce soir", 0, Parte.SERA), Triple("ce matin", 0, Parte.MATTINA),
        Triple("esta noche", 0, Parte.NOTTE), Triple("esta tarde", 0, Parte.POMERIGGIO), Triple("esta mañana", 0, Parte.MATTINA),
        Triple("heute abend", 0, Parte.SERA), Triple("heute nachmittag", 0, Parte.POMERIGGIO), Triple("heute morgen", 0, Parte.MATTINA), Triple("heute früh", 0, Parte.MATTINA),
        Triple("morgen früh", 1, Parte.MATTINA), Triple("esta noite", 0, Parte.NOTTE), Triple("esta manhã", 0, Parte.MATTINA),
    )

    /** I giorni della settimana, da lunedì; in ogni lingua. */
    private val SETTIMANA = listOf(
        "lunedì|lunedi|monday|lundi|lunes|montag|segunda-feira|segunda", "martedì|martedi|tuesday|mardi|martes|dienstag|terça-feira|terça",
        "mercoledì|mercoledi|wednesday|mercredi|miércoles|mittwoch|quarta-feira|quarta", "giovedì|giovedi|thursday|jeudi|jueves|donnerstag|quinta-feira|quinta",
        "venerdì|venerdi|friday|vendredi|viernes|freitag|sexta-feira|sexta", "sabato|saturday|samedi|sábado|samstag|sonnabend", "domenica|sunday|dimanche|domingo|sonntag",
    ).map {
        Regex("(?<=\\s)(?:(?:di|il|la|on|next|le|el|este|am|nächsten|na|no|próxima|próximo)\\s+)?(?<!santa\\s)(?:$it)(?:\\s+(?:prossimo|prossima|prochain|próximo|próxima|que viene))?(?=\\s)", RegexOption.IGNORE_CASE)
    }

    /** Quanto ci si ferma: «tre ore», «per un'ora», «for 2 hours», «2 Stunden». */
    private val NUMERI = listOf(
        "un|un'|una|uno|one|an|une|ein|eine|einer|um|uma" to 1, "due|two|deux|dos|zwei|duas" to 2, "tre|three|trois|tres|drei|três" to 3, "quattro|four|quatre|cuatro|vier|quatro" to 4,
        "cinque|five|cinq|cinco|fünf" to 5, "sei|six|seis|sechs" to 6,
    )
    private val QUANTO = "(?:(?:per|for|pendant|durante|por|für)\\s+)?(\\d{1,2}|" + NUMERI.joinToString("|") { it.first } + ")\\s*(?:ore|ora|hours?|heures?|horas?|stunden?)(?:\\s+lang)?"
    private val DURATA = Regex("(?<=\\s)$QUANTO(?=\\s)", RegexOption.IGNORE_CASE)

    /** Chi dice solo dove passa non si ferma. */
    private val PASSANDO = Regex("(?<=\\s)(?:passando (?:per|da|dalla|dal|por|em)|passing through|en passant par|pasando por|über)\\s+", RegexOption.IGNORE_CASE)
    private val FERMANDOSI = Regex(
        "(?<=\\s)(?:(?:con|with|avec|mit|com)\\s+(?:(?:una|un|a|une|einem|uma)\\s+)?(?:tappa|sosta|fermata|stopover|stop|étape|arrêt|escale|parada|paragem|zwischenstopp|stopp|halt|aufenthalt)|" +
            "fermando(?:mi|ci)|e mi fermo|stopping(?: over)?|en m'arrêtant|parando|quedándome|ficando)(?:\\s+(?:di\\s+|of\\s+|de\\s+)?$QUANTO)?\\s+(?:a|ad|in|at|à|en|em)\\s+",
        RegexOption.IGNORE_CASE,
    )

    /** «Via Bologna»: in italiano è il nome di una strada. */
    private val VIA = Regex("(?<=\\s)via\\s+(?=[^\\d\\s])", RegexOption.IGNORE_CASE)

    private fun minuti(m: MatchResult?): Int? {
        val detto = m?.groupValues?.getOrNull(1)?.lowercase()?.ifEmpty { null } ?: return null
        return (detto.toIntOrNull() ?: NUMERI.firstOrNull { (parole, _) -> detto in parole.split('|') }?.second)?.times(60)
    }

    fun interpreta(frase: String): RicercaDettata = OraRoma.daEpoch(adessoMs()).let { interpreta(frase, it.giornoSettimana, it.ora) }

    /** [oggi] è il giorno della settimana (1 lunedì … 7 domenica): serve per «lunedì»; [oraAdesso] per «stanotte». */
    fun interpreta(frase: String, oggi: Int, oraAdesso: Int = 12): RicercaDettata {
        var testo = " " + frase.trim().replace('’', '\'').replace(Regex("[,;!?]"), " ").replace(Regex("\\s+"), " ") + " "
        testo = testo.replace(Regex("(?<=\\s)(?:entro|per) l'una(?=\\s)", RegexOption.IGNORE_CASE), "entro le 13")
        testo = testo.replace(Regex("(?<=\\s)all'una(?=\\s(?:di|della) notte)", RegexOption.IGNORE_CASE), "alle 1").replace(Regex("(?<=\\s)all'una(?=\\s)", RegexOption.IGNORE_CASE), "alle 13")
        fun togli(r: Regex): MatchResult? = r.find(testo)?.also { testo = testo.replaceRange(it.range, " ") }

        // «Entro le 9:30» diventa «alle 9:30», e resta segnato che è un'ora di arrivo.
        var entro = false
        ENTRO_MEZZOGIORNO.find(testo)?.let { entro = true; testo = testo.replaceRange(it.range, "alle 12") }
        ENTRO.find(testo)?.let { entro = true; testo = testo.replaceRange(it.range, "alle ") }
        if (togli(ARRIVARE) != null) entro = true

        // L'ora per prima: le parole vicine («8 di sera») poi si tolgono dai nomi.
        var ora: Pair<Int, Int>? = null
        val trovata = ORA.find(testo)?.takeIf { it.groupValues[1].toInt() in 0..23 } ?: ORA_SOLA.find(testo) ?: ORA_INGLESE.find(testo)
        if (trovata != null) {
            val h = trovata.groupValues[1].toInt()
            var m = trovata.groupValues.drop(2).firstNotNullOfOrNull { it.toIntOrNull() } ?: 0
            var fine = trovata.range.last + 1
            val dopo = testo.substring(fine).trimStart().lowercase()
            if (m == 0) FRAZIONI.firstOrNull { (parole, _) -> dopo == parole || dopo.startsWith("$parole ") }?.let { (parole, minuti) ->
                m = minuti
                fine = testo.indexOf(parole, fine, ignoreCase = true) + parole.length
            }
            if (h in 0..23 && m in -20..59) ora = if (m < 0) (h + 23) % 24 to 60 + m else h to m
            testo = testo.substring(0, trovata.range.first) + " " + testo.substring(fine)
        } else if (togli(MEZZOGIORNO) != null) {
            ora = 12 to 0
        }

        var giorno: Int? = null
        var parte: Parte? = null
        for ((parole, valore, p) in CON_GIORNO) {
            togli(Regex("(?<=\\s)" + Regex.escape(parole) + "(?=\\s)", RegexOption.IGNORE_CASE)) ?: continue
            giorno = valore
            parte = p
            break
        }
        for ((p, r) in PARTI) if (togli(r) != null && parte == null) parte = p
        val inglese = if (ora != null) togli(INGLESE)?.also { parte = if (it.groupValues[1].lowercase() == "p") Parte.SERA else Parte.MATTINA } else null
        if (giorno == null) {
            for ((parola, valore) in GIORNI) {
                togli(Regex("(?<=\\s)" + Regex.escape(parola) + "(?=\\s)", RegexOption.IGNORE_CASE)) ?: continue
                giorno = valore
                break
            }
        }
        if (giorno == null) {
            val i = SETTIMANA.indexOfFirst { togli(it) != null }
            // «Lunedì» detto di lunedì è quello che viene.
            if (i >= 0) giorno = (i + 1 - oggi).mod(7).let { if (it == 0) 7 else it }
        }
        // «Le 8 di sera» sono le 20; «domani mattina» senza un'ora comincia alle 7.
        val p = parte
        val detta = ora
        val dopoMezzanotte = detta != null && p == Parte.NOTTE && (detta.first in 0..4 || detta.first == 12)
        if (dopoMezzanotte || detta != null && detta.first == 12 && p == Parte.SERA && inglese == null) {
            // «Stanotte alle 2», «le 12 di sera»: è già il giorno dopo, se non si è già nella notte.
            ora = detta!!.first % 12 to detta.second
            if ((giorno ?: 0) == 0) giorno = if (oraAdesso < 5) 0 else 1
        } else if (detta != null && (p == Parte.SERA || p == Parte.POMERIGGIO || p == Parte.NOTTE) && detta.first in 1..11) ora = detta.first + 12 to detta.second
        else if (detta != null && detta.first == 12 && inglese != null && p == Parte.MATTINA) ora = 0 to detta.second
        else if (detta == null && p != null && (giorno ?: 0) > 0) ora = p.ora to 0
        // La tappa: dalle sue parole fino al prossimo «da» o «a».
        var via: String? = null
        var sosta = 0
        val passando = PASSANDO.find(testo) ?: VIA.find(testo)?.takeIf { v ->
            Testi.lingua != Lingua.IT && testo.substring(0, v.range.first).trim().substringAfterLast(' ').lowercase().let { it.isNotEmpty() && it !in PAROLE_DA && it !in PAROLE_A }
        }
        val fermandosi = FERMANDOSI.find(testo)
        (fermandosi ?: passando)?.let { m ->
            var resto = " " + testo.substring(m.range.last + 1) + " "
            val quanto = if (fermandosi != null) minuti(m) else null
            val dopo = if (quanto == null) DURATA.find(resto)?.also { resto = resto.replaceRange(it.range, " ") } else null
            sosta = (quanto ?: minuti(dopo) ?: if (fermandosi != null) 60 else 0).coerceAtMost(12 * 60)
            val nomi = resto.split(' ').filter { it.isNotEmpty() }
            val fine = nomi.indices.firstOrNull { i -> i > 0 && (nomi[i].lowercase() in PAROLE_DA || nomi[i].lowercase() in PAROLE_A && !nelNome(nomi, i)) } ?: nomi.size
            via = pulisci(nomi.take(fine).joinToString(" "))
            testo = testo.substring(0, m.range.first) + " " + nomi.drop(fine).joinToString(" ") + " "
        }
        testo = testo.replace(Regex("\\s+"), " ").trim()

        val parole = testo.split(' ').filter { it.isNotEmpty() }
        val iDa = parole.indexOfFirst { it.lowercase() in PAROLE_DA }
        // Il primo «a» dopo il nome di partenza; se l'arrivo viene prima («a Bologna da Firenze»), il primo in assoluto.
        // «Be in Milan by 9», «estar en Milán antes de las 9».
        val versi = if (entro && parole.none { it.lowercase() in PAROLE_A }) listOf("in", "en", "em", "at") else PAROLE_A
        fun arrivo(i: Int) = parole[i].lowercase() in versi && !nelNome(parole, i)
        val iA = parole.indices.firstOrNull { i -> arrivo(i) && (iDa < 0 || i > iDa + 1) }
            ?: parole.indices.firstOrNull { i -> arrivo(i) && i < iDa }
            ?: -1
        fun pezzo(inizio: Int, fine: Int): String? =
            parole.subList(inizio.coerceAtLeast(0), fine.coerceAtMost(parole.size)).joinToString(" ").trim().ifEmpty { null }

        val da: String?
        val a: String?
        when {
            iDa >= 0 && iA > iDa -> {
                da = pezzo(iDa + 1, iA)
                a = pezzo(iA + 1, parole.size)
            }
            iA >= 0 && iDa > iA -> {
                a = pezzo(iA + 1, iDa)
                da = pezzo(iDa + 1, parole.size)
            }
            iA >= 0 -> {
                da = null
                a = pezzo(iA + 1, parole.size)
            }
            iDa >= 0 -> {
                da = pezzo(iDa + 1, parole.size)
                a = null
            }
            else -> {
                da = null
                a = null
            }
        }
        return RicercaDettata(pulisci(da), pulisci(a), giorno, ora, entro && ora != null, via, sosta)
    }

    /** Toglie le parole di contorno rimaste attaccate ai nomi: «treno», «stazione di». */
    private fun pulisci(nome: String?): String? {
        if (nome == null) return null
        val via = Regex("^(la stazione di|stazione di|station|la gare de|gare de|estación de|bahnhof)\\s+", RegexOption.IGNORE_CASE)
        val fine = Regex("\\s+(stazione|station|gare|estación|bahnhof)$", RegexOption.IGNORE_CASE)
        return nome.replace(via, "").replace(fine, "").trim().ifEmpty { null }
    }
}
