package it.miotreno.core.citta

import it.miotreno.core.orario.FileOrario
import platform.Foundation.NSBundle

/**
 * Su iPhone: i pacchetti delle città dentro l'app e quelli scaricati nella [cartella] (fuori dal backup), letti e scritti
 * senza passare i byte uno per uno da Swift.
 */
class CittaSuFile(private val cartella: String) : ArchivioCitta {
    override fun dallApp(nome: String): ByteArray? =
        NSBundle.mainBundle.pathForResource(nome.substringBeforeLast('.'), nome.substringAfterLast('.'))?.let { FileOrario.byte(it) }

    override fun scaricato(nome: String): ByteArray? = FileOrario.byte("$cartella/$nome")

    override fun salva(nome: String, dati: ByteArray): Boolean = FileOrario.salva(dati, "$cartella/$nome")
}
