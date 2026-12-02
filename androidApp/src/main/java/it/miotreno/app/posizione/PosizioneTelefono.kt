package it.miotreno.app.posizione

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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** La posizione del telefono, una volta sola e solo quando la chiede l'utente. Non esce dal telefono. */
object PosizioneTelefono {
    fun permesso(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun attuale(context: Context): Posizione? {
        if (!permesso(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val fornitori = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (Build.VERSION.SDK_INT >= 30) {
            for (fornitore in fornitori) {
                val l = withTimeoutOrNull(15_000) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        val annulla = CancellationSignal()
                        cont.invokeOnCancellation { annulla.cancel() }
                        runCatching {
                            lm.getCurrentLocation(fornitore, annulla, context.mainExecutor) { cont.resume(it) }
                        }.onFailure { cont.resume(null) }
                    }
                }
                if (l != null) return Posizione(l.latitude, l.longitude)
            }
        }
        // Ripiego: l'ultima posizione nota, se è di meno di 5 minuti fa.
        val ultima = fornitori.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
            ?: return null
        if (System.currentTimeMillis() - ultima.time > 5 * 60_000L) return null
        return Posizione(ultima.latitude, ultima.longitude)
    }
}
