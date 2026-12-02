package it.miotreno.core.testi

/**
 * I testi dell'app nella lingua scelta. Le traduzioni stanno in shared/testi/testi.tsv.
 *
 * Uso: `Testi.t(Chiave.PARTENZE)`, oppure con segnaposto `Testi.t(Chiave.RITARDO_MINUTI, "5")`.
 */
object Testi {
    var lingua: Lingua = Lingua.IT

    fun t(chiave: Chiave): String = inLingua(chiave, lingua)

    fun t(chiave: Chiave, a: String): String = riempi(t(chiave), listOf(a))

    fun t(chiave: Chiave, a: String, b: String): String = riempi(t(chiave), listOf(a, b))

    fun t(chiave: Chiave, a: String, b: String, c: String): String = riempi(t(chiave), listOf(a, b, c))

    fun t(chiave: Chiave, a: String, b: String, c: String, d: String): String = riempi(t(chiave), listOf(a, b, c, d))

    fun inLingua(chiave: Chiave, lingua: Lingua): String = TABELLA_TESTI[chiave.ordinal][lingua.ordinal]

    /** Sostituisce {0}, {1}… con i valori dati. */
    fun riempi(modello: String, valori: List<String>): String {
        var risultato = modello
        valori.forEachIndexed { i, valore -> risultato = risultato.replace("{$i}", valore) }
        return risultato
    }
}
