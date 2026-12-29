package it.miotreno.core.risultati

import it.miotreno.core.citta.PortaAPorta

/** Quanti minuti servono per cambiare treno: dieci, o quelli scelti nelle preferenze di viaggio. */
object TempoCambio {
    const val PREDEFINITO = 10
    val SCELTE = listOf(5, 10, 15, 20)

    fun scelto(): Int = PortaAPorta.preferenze?.invoke()?.cambio ?: PREDEFINITO

    /**
     * I minuti che servono per una coincidenza che ne ha [previsti] nell'orario. Di norma quelli dell'orario bastano, anche se sono meno di
     * dieci: la ferrovia la vende così. Chi ha chiesto più tempo (valigie, bambini, una sedia a rotelle) ne ha bisogno comunque.
     */
    fun servono(previsti: Int, scelto: Int = scelto()): Int = if (scelto > PREDEFINITO) scelto else minOf(scelto, previsti.coerceAtLeast(0))
}
