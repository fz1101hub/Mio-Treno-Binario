package it.miotreno.app.posizione

import kotlinx.coroutines.channels.Channel
import android.os.Looper
import android.os.Bundle
import android.location.LocationListener
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import it.miotreno.core.stima.Posizione
import kotlinx.coroutines.withTimeoutOrNull

/** La posizione del telefono, una volta sola e solo quando la chiede l'utente. Non esce dal telefono. */
object PosizioneTelefono {
    fun permesso(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * Prima l'ultima nota, se è di adesso; poi GPS e rete insieme, e vale la prima risposta abbastanza precisa: al chiuso il
     * GPS può non rispondere mai. Se non arriva niente, l'ultima nota di meno di 5 minuti fa.
     */
    @SuppressLint("MissingPermission")
    suspend fun attuale(context: Context): Posizione? {
        if (!permesso(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val fornitori = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val trovata = nota(lm, fornitori, 45_000L) ?: chiedi(context, lm, fornitori) ?: nota(lm, fornitori, 5 * 60_000L)
        return trovata?.let { Posizione(it.latitude, it.longitude) }
    }

    @SuppressLint("MissingPermission")
    private fun nota(lm: LocationManager, fornitori: List<String>, massimoMs: Long): Location? =
        fornitori.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
            ?.takeIf { System.currentTimeMillis() - it.time <= massimoMs }

    @SuppressLint("MissingPermission")
    private suspend fun chiedi(context: Context, lm: LocationManager, fornitori: List<String>): Location? {
        val risposte = Channel<Location?>(Channel.UNLIMITED)
        val annulla = CancellationSignal()
        val ascoltatore = object : LocationListener {
            override fun onLocationChanged(l: Location) {
                risposte.trySend(l)
            }

            // Prima di Android 11 questi non hanno un'implementazione di base.
            override fun onProviderEnabled(provider: String) = Unit

            override fun onProviderDisabled(provider: String) = Unit

            @Deprecated("Serve solo ad Android 9 e precedenti")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        var migliore: Location? = null
        try {
            for (f in fornitori) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= 30) {
                        lm.getCurrentLocation(f, annulla, context.mainExecutor) { risposte.trySend(it) }
                    } else {
                        @Suppress("DEPRECATION")
                        lm.requestSingleUpdate(f, ascoltatore, Looper.getMainLooper())
                    }
                }.onFailure { risposte.trySend(null) }
            }
            withTimeoutOrNull(12_000) {
                repeat(fornitori.size) {
                    val l = risposte.receive() ?: return@repeat
                    if (migliore.let { m -> m == null || l.accuracy < m.accuracy }) migliore = l
                    if (l.accuracy <= PRECISIONE_METRI) return@withTimeoutOrNull
                }
            }
        } finally {
            annulla.cancel()
            lm.removeUpdates(ascoltatore)
        }
        return migliore
    }

    /** Per la stazione vicina e i minuti a piedi basta sapere dove sei entro qualche isolato. */
    private const val PRECISIONE_METRI = 250f
}
