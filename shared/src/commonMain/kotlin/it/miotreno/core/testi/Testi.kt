package it.miotreno.core.testi

/**
 * I testi dell'app nella lingua scelta. Le traduzioni stanno in shared/testi/testi.tsv.
 *
 * Uso: `Testi.t(Chiave.PARTENZE)`, oppure con segnaposto `Testi.t(Chiave.RITARDO_MINUTI, "5")`.
 */
object Testi {
    /** La lingua [codice] («it-IT», «pt_BR») è fra quelle dell'app. */
    fun conosce(codice: String): Boolean = Lingua.entries.any { it.codice == codice.take(2).lowercase() }

    var lingua: Lingua = Lingua.IT

    fun t(chiave: Chiave): String = inLingua(chiave, lingua)

    fun t(chiave: Chiave, a: String): String = riempi(t(chiave), listOf(a))

    fun t(chiave: Chiave, a: String, b: String): String = riempi(t(chiave), listOf(a, b))

    fun t(chiave: Chiave, a: String, b: String, c: String): String = riempi(t(chiave), listOf(a, b, c))

    fun t(chiave: Chiave, a: String, b: String, c: String, d: String): String = riempi(t(chiave), listOf(a, b, c, d))

    fun inLingua(chiave: Chiave, lingua: Lingua): String = TABELLA_TESTI[chiave.ordinal][lingua.ordinal]

    /** Il nome di ogni lingua, scritto in quella lingua, da mostrare in «Lingua». */
    fun nomeLingua(l: Lingua): String = when (l) {
        Lingua.IT -> "Italiano"
        Lingua.EN -> "English"
        Lingua.FR -> "Français"
        Lingua.ES -> "Español"
        Lingua.DE -> "Deutsch"
        Lingua.PT -> "Português"
    }

    /** Sostituisce {0}, {1}… con i valori dati. */
    fun riempi(modello: String, valori: List<String>): String {
        var risultato = modello
        valori.forEachIndexed { i, valore -> risultato = risultato.replace("{$i}", valore) }
        // «1 giorni» → «1 giorno», in ogni lingua: i testi hanno solo il plurale.
        if (valori.any { it == "1" }) risultato = alSingolare(risultato)
        if (lingua == Lingua.IT) risultato = conApostrofo(risultato)
        return if (unisciNumeri) unisci(risultato, valori.filter { v -> v.length in 1..5 && v.all { it.isDigit() } }.toSet()) else risultato
    }

    /** Le app lo accendono all'avvio: «12 min», «8 fermate» e «Regionale 3214» non si spezzano a fine riga. */
    var unisciNumeri = false

    private fun unisci(testo: String, numeri: Set<String>): String {
        if (numeri.isEmpty()) return testo
        val lettere = testo.toCharArray()
        for (i in 1 until testo.length - 1) {
            if (testo[i] != ' ') continue
            val prima = testo.substring(0, i).takeLastWhile { it.isDigit() }
            val dopo = testo.substring(i + 1).takeWhile { it.isDigit() }
            // «12 min»: il numero con la sua parola. «Regionale 3214 delle»: la parola con il suo numero.
            val conMisura = prima in numeri && misura(testo, i + 1) && testo.getOrNull(i - prima.length - 1)?.let { it in ":.,/" } != true
            val seguito = i + 1 + dopo.length
            val conNumero = dopo in numeri && testo[i - 1].isLetter() && testo.getOrNull(seguito)?.let { it in ":.,/" } != true &&
                !(testo.getOrNull(seguito) == ' ' && misura(testo, seguito + 1))
            if (conMisura || conNumero) lettere[i] = '\u00A0'
        }
        return lettere.concatToString()
    }

    /** Da [i] comincia una parola che si conta: «minuti», «fermate», «km». */
    private fun misura(testo: String, i: Int): Boolean {
        val parola = testo.substring(i).takeWhile { it.isLetter() }
        val conosciute = SINGOLARI[lingua.ordinal]
        return parola in MISURE || parola in conosciute || conosciute.containsValue(parola)
    }

    private val MISURE = setOf("min", "km", "kg", "h", "m")

    private fun alSingolare(testo: String): String {
        val parole = SINGOLARI[lingua.ordinal]
        return DOPO_UNO.replace(testo) { m ->
            val prima = parole[m.groupValues[1]] ?: return@replace m.value
            val spazio = m.groupValues[2]
            val seconda = m.groupValues[3]
            "1 $prima$spazio${parole[seconda] ?: seconda}"
        }
    }

    /** «1 giorni feriali»: il numero da solo (non «11», «8:01», «+1»), la parola dopo e quella dopo ancora, se c'è. */
    private val DOPO_UNO = Regex("(?<![\\p{L}\\p{N}.,:/+′-])1 (\\p{L}+)(\\s?)(\\p{L}*)")

    /** Le parole che i testi scrivono dopo un numero, dal plurale al singolare, nell'ordine di [Lingua]. */
    private val SINGOLARI: List<Map<String, String>> = listOf(
        "minuti minuto giorni giorno ore ora viaggi viaggio volte volta avvisi avviso scioperi sciopero fermate fermata tratte tratta preferiti preferito soluzioni soluzione feriali feriale registrati registrato nominano nomina treni treno nascosti nascosto persi perso",
        "minutes minute days day hours hour trips trip times time notices notice strikes strike stops stop routes route favourites favourite options option weekdays weekday name names trains train",
        "minutes minute jours jour heures heure trajets trajet grèves grève arrêts arrêt favoris favori solutions solution voyages voyage perdues perdue enregistrés enregistré citent cite trains train masqués masqué",
        "minutos minuto días día horas hora viajes viaje veces vez avisos aviso huelgas huelga paradas parada trayectos trayecto favoritos favorito opciones opción próximas próxima laborables laborable perdidos perdido registrados registrado nombran nombra trenes tren ocultos oculto",
        "Minuten Minute Tagen Tag Tage Tag Stunden Stunde Fahrten Fahrt Reisen Reise Meldungen Meldung Streiks Streik Halten Halt Haltestellen Haltestelle Strecken Strecke Favoriten Favorit Verbindungen Verbindung Werktage Werktag stehen steht nennen nennt Züge Zug",
        "minutos minuto dias dia horas hora viagens viagem vezes vez avisos aviso greves greve paragens paragem trajetos trajeto favoritos favorito soluções solução úteis útil perdidos perdido registadas registada nomeiam nomeia comboios comboio ocultos oculto",
    ).map { riga -> riga.split(' ').chunked(2).associate { it[0] to it[1] } }

    /** In italiano «il 8 dicembre» si scrive «l'8 dicembre», «al 11/01» «all'11/01», «il Intercity» «l'Intercity». */
    private fun conApostrofo(testo: String): String = DA_ELIDERE.replace(testo) { m ->
        val articolo = when (m.groupValues[1]) {
            "Il" -> "L'"
            "il" -> "l'"
            else -> m.groupValues[1] + "l'"
        }
        articolo + m.groupValues[2]
    }

    /** Davanti a una data («8 dicembre», «11/01/2027»), non a numeri di treno o a ore, e ai treni che cominciano per vocale. */
    private val DA_ELIDERE = Regex(
        "\\b([Ii]l|[Dd]al|[Aa]l|[Dd]el|[Ss]ul|[Nn]el) ((?:8|11)(?=/| \\p{L})|(?:Intercity|Interregionale|Italo|ITALO|ITA|Eurocity|Euronight|Eurostar|IC|ICN|IREG|EC|EN|ES|EAV|ARST|Alta)(?= |$))",
    )
}
