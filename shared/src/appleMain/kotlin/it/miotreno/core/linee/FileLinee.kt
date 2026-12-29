package it.miotreno.core.linee

import it.miotreno.core.orario.FileOrario

/** Su iPhone: le linee vere lette dal file dentro l'app. */
object FileLinee {
    fun leggi(percorso: String): Linee? = FileOrario.byte(percorso)?.let { Linee.leggi(it) }
}
