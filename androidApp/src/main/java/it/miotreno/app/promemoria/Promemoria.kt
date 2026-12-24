package it.miotreno.app.promemoria

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import it.miotreno.app.MainActivity
import it.miotreno.app.R
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/** Un promemoria semplice: una notifica a un'ora data (sveglia inesatta, nessun permesso speciale). */
object Promemoria {
    private const val CANALE = "promemoria"
    private const val TITOLO = "titolo"
    private const val TESTO = "testo"
    private const val ID = "id"
    private const val DOVE = "dove"

    /** [apri]: la schermata che si apre toccando la notifica (MainActivity.APRI). */
    fun programma(context: Context, istanteMs: Long, id: Int, titolo: String, testo: String, apri: String? = null) {
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        val intento = PendingIntent.getBroadcast(
            context, 1000 + id,
            Intent(context, RicevitorePromemoria::class.java).putExtra(TITOLO, titolo).putExtra(TESTO, testo).putExtra(ID, id).putExtra(DOVE, apri),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        allarmi.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, istanteMs, intento)
    }

    fun annulla(context: Context, id: Int) {
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        allarmi.cancel(
            PendingIntent.getBroadcast(
                context, 1000 + id, Intent(context, RicevitorePromemoria::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
    }

    fun mostra(context: Context, id: Int, titolo: String, testo: String, dove: String? = null) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val gestore = context.getSystemService(NotificationManager::class.java) ?: return
        gestore.createNotificationChannel(
            NotificationChannel(CANALE, Testi.t(Chiave.PROMEMORIA_CANALE), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val apri = PendingIntent.getActivity(
            context, 2000 + id, Intent(context, MainActivity::class.java).putExtra(MainActivity.APRI, dove).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(titolo)
            .setContentText(testo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(testo))
            .setAutoCancel(true)
            .setContentIntent(apri)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(2000 + id, n) }
    }

    internal fun daIntento(context: Context, intent: Intent) {
        mostra(context, intent.getIntExtra(ID, 0), intent.getStringExtra(TITOLO).orEmpty(), intent.getStringExtra(TESTO).orEmpty(), intent.getStringExtra(DOVE))
    }
}

class RicevitorePromemoria : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Promemoria.daIntento(context, intent)
}
