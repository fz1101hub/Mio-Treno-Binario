package it.miotreno.core.ricerca

/**
 * Quello che si scrive è una stazione o un indirizzo? A ViaggiaTreno va solo quello che può essere una stazione: «via Ostiense
 * 100» lo cerca il servizio del telefono, e nessun altro deve saperlo.
 */
object CercaStazioni {
    private val STRADE = setOf(
        "via", "viale", "v.le", "vle", "piazza", "p.za", "pza", "piazzale", "p.le", "ple", "corso", "c.so", "cso", "largo", "l.go", "vicolo", "strada", "lungotevere", "lungarno",
        "lungomare", "salita", "contrada", "borgata", "circonvallazione", "rione", "calle", "campiello", "fondamenta", "traversa", "rotonda", "vico", "street", "rue", "avenida", "strasse",
    )

    /** Le stazioni che si chiamano come una via: mentre le si scrive restano stazioni. */
    private val COME_VIE = listOf(
        "piazza al serchio", "strada casale", "via gianturco", "rione trieste", "via s. antonio", "via sant'antonio", "via del monte", "via cangiani", "vico equense",
        "via vittorio veneto", "corso v. emanuele", "corso vittorio emanuele", "rione traiano", "via chiari", "marilleva 900",
    )

    /** Una via con il suo nome, o qualcosa con un numero civico. */
    fun sembraIndirizzo(testo: String): Boolean {
        val scritto = testo.trim().lowercase().replace('’', '\'')
        if (COME_VIE.any { it.startsWith(scritto) }) return false
        val parole = testo.trim().lowercase().split(' ', ',').filter { it.isNotEmpty() }
        return parole.size > 1 && (parole.first() in STRADE || parole.drop(1).any { it.first().isDigit() })
    }
}
