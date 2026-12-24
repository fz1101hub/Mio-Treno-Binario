package it.miotreno.app.abbonamento

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.R
import it.miotreno.app.promemoria.SveglieInesatte
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import java.util.Locale

/**
 * Promemoria per il rinnovo dell'abbonamento: una notifica 1, 3 o 7 giorni prima della scadenza, alle 9.
 * Sveglia inesatta, nessun permesso speciale. Se nel frattempo l'utente ha salvato un abbonamento nuovo,
 * la sveglia si sposta su quello.
 */
object PromemoriaRinnovo {
    const val NOME = "rinnovo"
    private const val CANALE = "rinnovo"
    private const val ID_NOTIFICA = 731

    /** Programma la sveglia per il prossimo promemoria, o la cancella se non ce n'è. */
    fun aggiorna(context: Context, quando: Long?) {
        if (quando == null) SveglieInesatte.nessuna(context, NOME, intento(context)) else SveglieInesatte.metti(context, NOME, quando, intento(context))
    }

    private fun intento(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 1, Intent(context, RicevitoreRinnovo::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun mostra(context: Context) {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val app = context.applicationContext as MioTrenoApp
        val adesso = adessoMs()
        val abbonamento = app.dati.abbonamentoDaRinnovare(adesso) ?: return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val gestore = context.getSystemService(NotificationManager::class.java) ?: return
        gestore.createNotificationChannel(
            NotificationChannel(CANALE, Testi.t(Chiave.PROMEMORIA_RINNOVO), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val testo = abbonamento.notificaRinnovo(adesso)
        val apri = PendingIntent.getActivity(
            context, 4, Intent(context, MainActivity::class.java).putExtra(MainActivity.APRI, "abbonamento").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(testo.titolo)
            .setContentText(testo.testo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(testo.testo))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(apri)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID_NOTIFICA, n) }
    }
}

/** Riceve la sveglia del promemoria e il riavvio del telefono (che cancella le sveglie). */
class RicevitoreRinnovo : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MioTrenoApp
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            PromemoriaRinnovo.aggiorna(context, app.dati.prossimoPromemoriaRinnovo(adessoMs()))
            return
        }
        SveglieInesatte.arrivata(context, PromemoriaRinnovo.NOME)
        PromemoriaRinnovo.mostra(context)
        PromemoriaRinnovo.aggiorna(context, app.dati.prossimoPromemoriaRinnovo(adessoMs()))
    }
}
