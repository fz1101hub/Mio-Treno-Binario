package it.miotreno.core.accessibilita

/**
 * Funzione «Accessibilità e Sala Blu»: i contatti delle Sale Blu di RFI (assistenza gratuita alle persone
 * con disabilità e a ridotta mobilità) e i tempi di prenotazione. Fonte: rfi.it › Accessibilità stazioni.
 */
object SalaBlu {
    /** Numero nazionale a tariffazione ordinaria, da fisso, cellulare ed estero. */
    const val TELEFONO = "+39 02 32 32 32"

    /** Numero verde gratuito, solo da telefono fisso in Italia. */
    const val NUMERO_VERDE = "800\u00A090\u00A060\u00A060"

    const val ONLINE = "https://salabluonline.rfi.it"
    const val ASCENSORI = "https://www.rfi.it/it/stazioni/pagine-stazioni/accessibilita/infoaccessibilita.html"

    /** Preavviso: almeno 12 ore (nelle stazioni Fast basta 1 ora per i servizi tra le 7:45 e le 22:30). */
    const val ORE_PREAVVISO = 12

    /** "tel:+3902323232", per aprire il telefono. */
    val uriTelefono: String get() = "tel:" + TELEFONO.filter { it.isDigit() || it == '+' }

    /** "tel:800906060". */
    val uriNumeroVerde: String get() = "tel:" + NUMERO_VERDE.filter { it.isDigit() }
}
