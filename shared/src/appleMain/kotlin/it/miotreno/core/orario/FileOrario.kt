package it.miotreno.core.orario

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

/**
 * Su iPhone e Apple Watch: l'orario letto da un file (quello dentro l'app o quello scaricato) e il salvataggio di
 * quello nuovo, senza passare i byte uno per uno da Swift.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object FileOrario {
    fun leggi(percorso: String): Orario? = byte(percorso)?.let { Orario.leggi(it) }

    /** I byte di un file, o null se non c'è o è vuoto. */
    internal fun byte(percorso: String): ByteArray? {
        val dati = NSData.dataWithContentsOfFile(percorso) ?: return null
        val n = dati.length.toInt()
        if (n <= 0) return null
        val byte = ByteArray(n)
        byte.usePinned { memcpy(it.addressOf(0), dati.bytes, n.convert()) }
        return byte
    }

    /** Salva [dati] in [percorso] (scrive prima una copia e poi la sposta). */
    fun salva(dati: ByteArray, percorso: String): Boolean {
        if (dati.isEmpty()) return false
        val nsdata = dati.usePinned { NSData.dataWithBytes(it.addressOf(0), dati.size.convert()) }
        return nsdata.writeToFile(percorso, atomically = true)
    }
}

/**
 * L'aggiornamento settimanale dell'orario su iPhone: chiede a [AggiornamentoOrario] e salva il file nuovo in
 * [percorso]. Restituisce 0 se GitHub non ha risposto (si riprova al prossimo avvio), 1 se non c'è niente di nuovo
 * o il file non va, 2 se c'è un orario nuovo, già salvato e pronto in [nuovo].
 */
class AggiornamentoSuFile(private val percorso: String) {
    var nuovo: Orario? = null
        private set

    @Throws(Exception::class)
    suspend fun controlla(attuale: Orario?): Int = when (val esito = AggiornamentoOrario().controlla(attuale)) {
        AggiornamentoOrario.Esito.NonRaggiungibile -> 0
        is AggiornamentoOrario.Esito.Nuovo -> if (FileOrario.salva(esito.dati, percorso)) {
            nuovo = esito.orario
            2
        } else {
            1
        }
        else -> 1
    }
}
