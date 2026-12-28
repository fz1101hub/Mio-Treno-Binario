package it.miotreno.core.modello

/**
 * Lo stesso binario scritto in modi diversi: ViaggiaTreno scrive «IV» e poi «4», «1 EST» e i monitor di RFI «1-EST», «20 BIS» e «20B»,
 * «17 AV» e «17». Senza questo un binario confermato sembrerebbe cambiato.
 */
object Binari {
    private val FORMA = Regex("""(\d+|[IVXL]+(?![A-Z]))[\s-]*([A-Z]*).*""")
    private val ROMANI = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50)

    fun stesso(a: String, b: String): Boolean {
        val (x, y) = listOf(a, b).map { FORMA.matchEntire(it.trim().uppercase()) }
        if (x == null || y == null) return a.trim().equals(b.trim(), ignoreCase = true)
        val (coda, altra) = listOf(x, y).map { it.groupValues[2] }
        return numero(x.groupValues[1]) == numero(y.groupValues[1]) && (coda.startsWith(altra) || altra.startsWith(coda))
    }

    /** Fra due scritture dello stesso binario quella che dice di più: «1 EST» e non «1», che alla stazione è un altro posto. */
    fun completo(a: String, b: String): String = when {
        a.none { it.isDigit() } -> b
        b.none { it.isDigit() } -> a
        else -> if (b.count { it.isLetter() } > a.count { it.isLetter() }) b else a
    }

    /**
     * Il binario [previsto] accanto a quello [effettivo]: scritto uguale se è lo stesso, o sembrerebbe cambiato. Con «X» ViaggiaTreno dice
     * che è ancora da decidere (Intercity Notte a Napoli): quando si sa, non è cambiato niente.
     */
    fun previsto(previsto: String?, effettivo: String?): String? = when {
        previsto == null || effettivo == null -> previsto
        stesso(previsto, effettivo) -> effettivo
        previsto.trim().uppercase() == "X" -> null
        else -> previsto
    }

    private fun numero(t: String): Int = t.toIntOrNull() ?: t.map { ROMANI.getValue(it) }.let { v -> v.indices.sumOf { i -> if (i + 1 < v.size && v[i] < v[i + 1]) -v[i] else v[i] } }
}
