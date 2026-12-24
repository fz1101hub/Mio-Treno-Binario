package it.miotreno.app.sveglia

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import it.miotreno.app.R
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/**
 * La sveglia dopo un riavvio notturno (un aggiornamento di Android), prima che tu sblocchi il telefono: finché non lo
 * sblocchi l'app non può leggere i suoi dati, e senza questo la sveglia del mattino non suonerebbe. Qui, in un processo a
 * parte (vedi il manifest), si leggono solo l'ora e due parole dalla memoria che Android apre subito.
 */
object SvegliaAvvio {
    /** Il processo di [RicevitoreAvvio]: l'app non deve caricare niente. */
    const val PROCESSO = ":avvio"
    const val AZIONE_SUONA = "it.miotreno.app.sveglia.AVVIO_SUONA"
    const val AZIONE_SPEGNI = "it.miotreno.app.sveglia.AVVIO_SPEGNI"
    private const val ORA = "ora"
    private const val TITOLO = "titolo"
    private const val SPEGNI = "spegni"
    private const val SUONATA = "suonata"

    private fun memoria(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences("sveglia_avvio", Context.MODE_PRIVATE)

    private fun intento(context: Context, azione: String, codice: Int): PendingIntent = PendingIntent.getBroadcast(
        context, codice, Intent(context, RicevitoreAvvio::class.java).setAction(azione), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** L'app ha messo la sua sveglia: quella d'avvio, se c'era, non serve più, ma ne ricorda l'ora per il prossimo riavvio. */
    fun ricorda(context: Context, ms: Long) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intento(context, AZIONE_SUONA, 16))
        memoria(context).edit().putLong(ORA, ms).putString(TITOLO, Testi.t(Chiave.SVEGLIA_TITOLO)).putString(SPEGNI, Testi.t(Chiave.SVEGLIA_SPEGNI)).apply()
    }

    fun dimentica(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intento(context, AZIONE_SUONA, 16))
        memoria(context).edit().remove(ORA).apply()
    }

    fun haSuonato(context: Context, ms: Long): Boolean = memoria(context).getLong(SUONATA, 0L) == ms

    /** Telefono riacceso e ancora bloccato. */
    fun programma(context: Context) {
        val ora = memoria(context).getLong(ORA, 0L)
        if (ora <= adessoMs()) return
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        val suona = intento(context, AZIONE_SUONA, 16)
        val esatta = Build.VERSION.SDK_INT < 31 || allarmi.canScheduleExactAlarms()
        val messa = esatta && runCatching { allarmi.setAlarmClock(AlarmManager.AlarmClockInfo(ora, null), suona) }.isSuccess
        if (!messa) allarmi.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ora, suona)
    }

    fun suona(context: Context) {
        val m = memoria(context)
        m.edit().putLong(SUONATA, m.getLong(ORA, 0L)).commit()
        val n = NotificationCompat.Builder(context, SvegliaAndroid.CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(m.getString(TITOLO, null) ?: "Mio Treno")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .addAction(0, m.getString(SPEGNI, null) ?: "OK", intento(context, AZIONE_SPEGNI, 17))
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT
        runCatching { NotificationManagerCompat.from(context).notify(SvegliaAndroid.ID_NOTIFICA, n) }
    }
}

class RicevitoreAvvio : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> SvegliaAvvio.programma(context)
            SvegliaAvvio.AZIONE_SUONA -> SvegliaAvvio.suona(context)
            SvegliaAvvio.AZIONE_SPEGNI -> NotificationManagerCompat.from(context).cancel(SvegliaAndroid.ID_NOTIFICA)
        }
    }
}
