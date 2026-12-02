import java.io.File

/**
 * Legge testi/testi.tsv (chiave + una colonna per lingua) e scrive il codice Kotlin con l'enum delle
 * chiavi e la tabella delle traduzioni. Si ferma con un errore chiaro se:
 * - manca una traduzione o una colonna;
 * - una chiave è doppia o non è un nome valido;
 * - i segnaposto {0} {1} … non sono gli stessi in tutte le lingue.
 *
 * Nel TSV, la sequenza \n diventa un a capo.
 */
object GeneratoreTesti {
    val LINGUE = listOf("it", "en", "fr", "es", "de", "pt")
    private val SEGNAPOSTO = Regex("""\{(\d+)\}""")
    private val CHIAVE = Regex("""^[a-z][a-zA-Z0-9]*$""")
    private val DUE_MAIUSCOLE = Regex("""[A-Z]{2}""")

    /**
     * "inOrario" → "IN_ORARIO". In Kotlin le costanti sono in maiuscolo; Kotlin/Native le esporta
     * a Swift in camelCase, quindi da Swift si scrive di nuovo `.inOrario`.
     */
    fun nomeCostante(chiave: String): String = buildString {
        chiave.forEachIndexed { i, c ->
            if (c.isUpperCase() && i > 0 && (chiave[i - 1].isLowerCase() || chiave[i - 1].isDigit())) append('_')
            append(c.uppercaseChar())
        }
    }

    fun genera(sorgente: File, destinazione: File) {
        val voci = leggi(sorgente)
        val cartella = File(destinazione, "it/miotreno/core/testi")
        cartella.mkdirs()
        File(cartella, "TestiGenerati.kt").writeText(codice(voci), Charsets.UTF_8)
    }

    fun leggi(sorgente: File): LinkedHashMap<String, List<String>> {
        val errori = mutableListOf<String>()
        val righe = sorgente.readLines(Charsets.UTF_8)
        val utili = righe.withIndex().filter { (_, r) -> r.isNotBlank() && !r.startsWith("#") }
        check(utili.isNotEmpty()) { "testi.tsv è vuoto" }
        val intestazione = utili.first().value.split('\t').map { it.trim() }
        val attesa = listOf("chiave") + LINGUE
        if (intestazione != attesa) {
            errori += "Intestazione attesa: ${attesa.joinToString(" | ")}; trovata: ${intestazione.joinToString(" | ")}"
        }
        val voci = LinkedHashMap<String, List<String>>()
        for ((indice, riga) in utili.drop(1)) {
            val n = indice + 1
            val celle = riga.split('\t')
            val chiave = celle[0].trim()
            if (!CHIAVE.matches(chiave)) {
                errori += "riga $n: chiave non valida «$chiave» (solo lettere e cifre, inizia con una minuscola)"
                continue
            }
            if (DUE_MAIUSCOLE.containsMatchIn(chiave)) {
                errori += "riga $n: «$chiave» ha due maiuscole di fila: Swift la vedrebbe con un altro nome"
                continue
            }
            if (chiave in voci || voci.keys.any { nomeCostante(it) == nomeCostante(chiave) }) {
                errori += "riga $n: chiave doppia «$chiave»"
                continue
            }
            if (celle.size != LINGUE.size + 1) {
                errori += "riga $n («$chiave»): ${celle.size - 1} traduzioni invece di ${LINGUE.size}"
                continue
            }
            val testi = celle.drop(1).map { it.trim().replace("\\n", "\n") }
            testi.forEachIndexed { i, t ->
                if (t.isEmpty()) errori += "riga $n: manca la traduzione ${LINGUE[i]} di «$chiave»"
            }
            val attesi = segnaposto(testi[0])
            testi.forEachIndexed { i, t ->
                if (t.isNotEmpty() && segnaposto(t) != attesi) {
                    errori += "riga $n: in ${LINGUE[i]} i segnaposto di «$chiave» sono ${segnaposto(t)} invece di $attesi"
                }
            }
            voci[chiave] = testi
        }
        if (errori.isNotEmpty()) {
            throw IllegalStateException("Errori in testi.tsv (${errori.size}):\n" + errori.joinToString("\n"))
        }
        return voci
    }

    private fun segnaposto(testo: String): Set<String> =
        SEGNAPOSTO.findAll(testo).map { it.groupValues[1] }.toSortedSet()

    private fun letterale(testo: String): String = buildString {
        append('"')
        for (c in testo) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '$' -> append("\\$")
                '\n' -> append("\\n")
                '\r' -> {}
                '\t' -> append("\\t")
                else -> append(c)
            }
        }
        append('"')
    }

    private fun codice(voci: Map<String, List<String>>): String = buildString {
        appendLine("// File generato da shared/testi/testi.tsv: non modificarlo a mano.")
        appendLine("package it.miotreno.core.testi")
        appendLine()
        appendLine("/** Le lingue dell'app, nello stesso ordine delle colonne di testi.tsv. */")
        appendLine("enum class Lingua(val codice: String) {")
        appendLine(LINGUE.joinToString(",\n") { "    ${it.uppercase()}(\"$it\")" } + ";")
        appendLine()
        appendLine("    companion object {")
        appendLine("        /** Dalla lingua del sistema (\"it-IT\", \"pt_BR\"…); inglese se non è tra quelle dell'app. */")
        appendLine("        fun daCodice(codice: String): Lingua {")
        appendLine("            val c = codice.take(2).lowercase()")
        appendLine("            return entries.firstOrNull { it.codice == c } ?: EN")
        appendLine("        }")
        appendLine("    }")
        appendLine("}")
        appendLine()
        appendLine("/** Una chiave per ogni testo dell'app. Da Swift: `Chiave.inOrario`, ecc. */")
        appendLine("enum class Chiave {")
        appendLine(voci.keys.joinToString(",\n") { "    ${nomeCostante(it)}" } + ";")
        appendLine("}")
        appendLine()
        appendLine("internal val NUMERO_TESTI: Int = ${voci.size}")
        appendLine()
        // Una funzione per blocco, per non superare il limite di dimensione dei metodi della JVM.
        val blocchi = voci.values.chunked(150)
        blocchi.forEachIndexed { i, blocco ->
            appendLine("private fun blocco$i(): Array<Array<String>> = arrayOf(")
            for (testi in blocco) {
                appendLine("    arrayOf(${testi.joinToString(", ") { letterale(it) }}),")
            }
            appendLine(")")
            appendLine()
        }
        appendLine("internal val TABELLA_TESTI: Array<Array<String>> by lazy {")
        appendLine("    arrayOf(${blocchi.indices.joinToString(", ") { "*blocco$it()" }})")
        appendLine("}")
    }
}
