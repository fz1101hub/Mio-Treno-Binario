package it.miotreno.core.sincro

/** Il codice QR di «Allinea»: il testo da disegnare e quanto è grande. */
data class CodiceQr(
    val testo: String,
    /** I byte dentro il codice, per «2,1 KB». */
    val byte: Int,
)

/**
 * I dati di Mio Treno in un codice QR, da un telefono all'altro senza rete né account. Una riga per voce (chiave,
 * valore, marca), compressa: con le tratte e i preferiti di solito bastano poche centinaia di byte.
 */
object CodiceAllinea {
    private const val INIZIO = "MT1:"

    /** Oltre, il codice è troppo fitto per essere letto da uno schermo (versione 30, livello L, alfanumerico). */
    private const val MASSIMO_CARATTERI = 2_520
    private const val MASSIMO_BYTE = 200_000

    /** null se i dati sono troppi per un codice: si usa il file. */
    fun crea(stato: StatoSincronizzato): CodiceQr? {
        val voci = stato.daCondividere().voci
        val dispositivi = voci.values.map { it.marca.dispositivo }.distinct()
        val righe = voci.entries.sortedBy { it.key }.map { (chiave, v) ->
            listOf(
                scudo(chiave), v.valore?.let { "=" + scudo(it) }.orEmpty(), v.marca.ms.toString(36), v.marca.contatore.toString(36),
                dispositivi.indexOf(v.marca.dispositivo).toString(36),
            ).joinToString("\t")
        }
        val testo = (listOf(dispositivi.joinToString("\t") { scudo(it) }) + righe).joinToString("\n")
        val compresso = Compressione.comprimi(testo.encodeToByteArray())
        val codice = INIZIO + Compressione.base45(compresso)
        return if (codice.length > MASSIMO_CARATTERI) null else CodiceQr(codice, compresso.size)
    }

    /** null se non è un codice di Mio Treno. */
    internal fun leggi(codice: String): StatoSincronizzato? {
        if (!codice.startsWith(INIZIO)) return null
        val testo = Compressione.daBase45(codice.removePrefix(INIZIO))?.let { Compressione.espandi(it, MASSIMO_BYTE) }?.decodeToString() ?: return null
        val righe = testo.split('\n')
        val dispositivi = righe.first().split('\t').map { senzaScudo(it) }
        val voci = HashMap<String, Voce>()
        for (riga in righe.drop(1)) {
            val c = riga.split('\t')
            if (c.size != 5) return null
            val marca = Marca(c[2].toLongOrNull(36) ?: return null, c[3].toIntOrNull(36) ?: return null, dispositivi.getOrNull(c[4].toIntOrNull(36) ?: return null) ?: return null)
            voci[senzaScudo(c[0])] = Voce(if (c[1].startsWith("=")) senzaScudo(c[1].drop(1)) else null, marca)
        }
        return StatoSincronizzato(voci)
    }

    /** Tabulazioni e a capo dentro un valore non devono spezzare le righe. */
    private fun scudo(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")

    private fun senzaScudo(s: String): String {
        if ('\\' !in s) return s
        return buildString {
            var i = 0
            while (i < s.length) {
                if (s[i] == '\\' && i + 1 < s.length) {
                    append(when (s[++i]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i] })
                } else {
                    append(s[i])
                }
                i++
            }
        }
    }
}
