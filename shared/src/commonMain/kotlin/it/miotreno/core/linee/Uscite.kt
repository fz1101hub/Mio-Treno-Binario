package it.miotreno.core.linee

import it.miotreno.core.dati.DatiUtente

/** Dove si trova l'uscita rispetto al treno com'è arrivato. */
enum class Uscita(internal val lettera: Char) {
    TESTA('T'), CENTRO('C'), CODA('D');

    internal fun alContrario(): Uscita = when (this) { TESTA -> CODA; CENTRO -> CENTRO; CODA -> TESTA }
}

/**
 * «La carrozza giusta»: dov'era l'uscita l'ultima volta in ogni stazione, segnata da chi viaggia. Si ricorda anche da che parte arrivava il treno: chi
 * arriva dall'altro lato trova la stessa scala in coda invece che in testa. Resta su questo dispositivo e su quelli allineati.
 */
class Uscite(private val dati: DatiUtente) {
    /** [rotta] in duecentocinquantaseiesimi di giro; null se la linea non si conosce. */
    fun segna(codice: String, dove: Uscita, rotta: Int?) = dati.segnaUscita(codice, "${dove.lettera}|${rotta ?: ""}")

    /** Si chiede dov'è l'uscita se non si sa ancora, o se la risposta di allora non dice da che parte arrivava il treno e adesso si sa. */
    fun daChiedere(codice: String, rotta: Int?): Boolean {
        val (dove, allora) = leggi(codice) ?: return true
        return dove != Uscita.CENTRO && allora == null && rotta != null
    }

    /**
     * Dove salire: [rotta] è la direzione d'arrivo di questo viaggio, [girato] se fra la partenza e l'arrivo il treno riparte al contrario un numero
     * dispari di volte (chi sale in testa a Roma, dopo Milano è in coda). null anche se non si può dire: di una delle due volte non si sa da che parte
     * arriva il treno, o come si gira per strada, e testa e coda si potrebbero scambiare.
     */
    fun doveSalire(codice: String, rotta: Int?, girato: Boolean?): Uscita? {
        val (dove, allora) = leggi(codice) ?: return null
        if (dove == Uscita.CENTRO) return dove
        if (girato == null || (rotta == null) != (allora == null)) return null
        val opposta = rotta != null && allora != null && kotlin.math.abs(rotta - allora).let { if (it > 128) 256 - it else it } > 64
        return if (opposta != girato) dove.alContrario() else dove
    }

    private fun leggi(codice: String): Pair<Uscita, Int?>? {
        val t = dati.uscita(codice) ?: return null
        val dove = Uscita.entries.firstOrNull { it.lettera == t.firstOrNull() } ?: return null
        return dove to t.substringAfter('|', "").toIntOrNull()
    }
}
