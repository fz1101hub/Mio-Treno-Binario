package it.miotreno.core.citta

import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione

/**
 * Un indirizzo al posto di una stazione, per «Porta a porta»: viaggia nell'app come una [Stazione] il cui codice sono le
 * coordinate («luogo:41.86021,12.48011») e il nome l'indirizzo.
 */
object Luogo {
    private const val PREFISSO = "luogo:"

    fun stazione(nome: String, latitudine: Double, longitudine: Double): Stazione =
        Stazione(PREFISSO + cinque(latitudine) + "," + cinque(longitudine), nome.trim())

    fun vale(codice: String): Boolean = codice.startsWith(PREFISSO)

    fun punto(codice: String): Punto? {
        if (!vale(codice)) return null
        val c = codice.removePrefix(PREFISSO).split(',').mapNotNull { it.toDoubleOrNull() }
        return if (c.size == 2) Punto(c[0], c[1]) else null
    }

    /** Il titolo dei risultati: «Roma → Torino», «Via Ostiense 100 → Torino Porta Nuova» (gli indirizzi senza la città). */
    fun titolo(da: Stazione, a: Stazione): String {
        fun breve(s: Stazione) = if (vale(s.codice)) s.nome.substringBefore(',') else s.nomeBello
        return if (vale(da.codice) || vale(a.codice)) "${breve(da)} → ${breve(a)}" else NomiStazioni.tratta(da.nomeBello, a.nomeBello)
    }

    /**
     * Il nome di un indirizzo trovato dal telefono: «Via Ostiense 100, Roma», «Colosseo, Roma»; null se è solo una città (per
     * quella ci sono le stazioni).
     */
    fun nome(nome: String?, via: String?, civico: String?, citta: String?): String? {
        val strada = via?.trim().orEmpty()
        val numero = civico?.trim().orEmpty()
        val suo = nome?.trim().orEmpty()
        val dove = citta?.trim().orEmpty()
        // Un luogo con un nome suo («Colosseo») vale più della strada; un civico o la strada stessa no.
        // Una regione o una provincia da sola non è un posto dove andare.
        if (strada.isEmpty() && dove.isEmpty()) return null
        val famoso = suo.isNotEmpty() && !suo.first().isDigit() && !suo.equals(dove, ignoreCase = true) && (strada.isEmpty() || !suo.contains(strada, ignoreCase = true))
        val principale = if (famoso) suo else "$strada $numero".trim()
        if (principale.isEmpty()) return null
        // «Fiera Milano» dice già la città; «Via Milano 20» no, ed è a Milano solo se lo si scrive.
        val laDice = famoso && Regex("(?<![\\p{L}])" + Regex.escape(dove) + "(?![\\p{L}])", RegexOption.IGNORE_CASE).containsMatchIn(principale)
        return if (dove.isEmpty() || laDice) principale else "$principale, $dove"
    }

    /** Cinque decimali: un metro. */
    private fun cinque(x: Double): Double = kotlin.math.round(x * 100_000) / 100_000
}
