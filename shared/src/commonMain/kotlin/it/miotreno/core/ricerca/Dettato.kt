package it.miotreno.core.ricerca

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

    /** Le parole che introducono l'ora: «alle 8», «at 8», «à 8h», «a las 8», «um 8», «às 8». */
    private val ORA = Regex(
        "(?:\\balle\\b|\\ball'|\\bverso le\\b|\\bat\\b|\\baround\\b|\\bà\\b|\\bvers\\b|\\ba las\\b|\\ba la\\b|\\bum\\b|\\bgegen\\b|\\bàs\\b|\\bas\\b)\\s*(\\d{1,2})(?:\\s*(?:[:.h]|e|and|et|y|und)\\s*(\\d{1,2}))?",
        RegexOption.IGNORE_CASE,
    )
    private val ORA_SOLA = Regex("\\b(\\d{1,2})[:.](\\d{2})\\b")

    fun interpreta(frase: String): RicercaDettata {
        var testo = " " + frase.trim().replace(Regex("[,;!?]"), " ").replace(Regex("\\s+"), " ") + " "

        var ora: Pair<Int, Int>? = null
        val trovataOra = ORA.find(testo) ?: ORA_SOLA.find(testo)
        if (trovataOra != null) {
            val h = trovataOra.groupValues[1].toInt()
            val m = trovataOra.groupValues.getOrNull(2)?.takeIf { it.isNotEmpty() }?.toInt() ?: 0
            if (h in 0..23 && m in 0..59) ora = h to m
            testo = testo.removeRange(trovataOra.range).let { " $it " }
        }

        var giorno: Int? = null
        for ((parola, valore) in GIORNI) {
            val r = Regex("(?<=\\s)" + Regex.escape(parola) + "(?=\\s)", RegexOption.IGNORE_CASE)
            val m = r.find(testo) ?: continue
            giorno = valore
            testo = testo.removeRange(m.range)
            break
        }
        testo = testo.replace(Regex("\\b(di sera|di mattina|stasera|stamattina|in the morning|in the evening|le matin|le soir)\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ").trim()

        val parole = testo.split(' ').filter { it.isNotEmpty() }
        val iDa = parole.indexOfFirst { it.lowercase() in PAROLE_DA }
        // Il primo «a» dopo il nome di partenza; se l'arrivo viene prima («a Bologna da Firenze»), il primo in assoluto.
        fun arrivo(i: Int) = parole[i].lowercase() in PAROLE_A && !nelNome(parole, i)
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
        return RicercaDettata(pulisci(da), pulisci(a), giorno, ora)
    }

    /** Toglie le parole di contorno rimaste attaccate ai nomi: «treno», «stazione di». */
    private fun pulisci(nome: String?): String? {
        if (nome == null) return null
        val via = Regex("^(la stazione di|stazione di|station|la gare de|gare de|estación de|bahnhof)\\s+", RegexOption.IGNORE_CASE)
        val fine = Regex("\\s+(stazione|station|gare|estación|bahnhof)$", RegexOption.IGNORE_CASE)
        return nome.replace(via, "").replace(fine, "").trim().ifEmpty { null }
    }
}
