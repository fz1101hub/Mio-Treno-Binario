package it.miotreno.app.calendario

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import it.miotreno.core.calendario.Appuntamento

/** Legge gli appuntamenti dal calendario del telefono (solo lettura, solo sul telefono). */
object LettoreCalendario {
    fun permesso(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Gli appuntamenti tra [daMs] e [aMs], senza quelli di tutto il giorno. */
    fun appuntamenti(context: Context, daMs: Long, aMs: Long): List<Appuntamento> {
        if (!permesso(context)) return emptyList()
        val proiezione = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.ALL_DAY,
        )
        val risultato = mutableListOf<Appuntamento>()
        runCatching {
            CalendarContract.Instances.query(context.contentResolver, proiezione, daMs, aMs)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(3) == 1) continue
                    risultato += Appuntamento(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getLong(2))
                }
            }
        }
        return risultato
    }
}
