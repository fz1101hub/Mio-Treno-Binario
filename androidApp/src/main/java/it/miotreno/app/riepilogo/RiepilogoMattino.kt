package it.miotreno.app.riepilogo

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
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.R
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.riepilogo.Riepilogo
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Funzione «Riepilogo del mattino»: nei giorni feriali verso le 7:30 una notifica con i prossimi treni
 * della prima tratta salvata. Sveglia inesatta (nessun permesso speciale): può arrivare qualche minuto dopo.
 */
object RiepilogoMattino {
    private const val CANALE = "riepilogo"
    private const val ID_NOTIFICA = 730

    fun programma(context: Context) {
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        allarmi.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Riepilogo.prossimoMs(adessoMs()), intento(context))
    }

    fun cancella(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intento(context))
    }

    private fun intento(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, RicevitoreRiepilogo::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Scarica i treni e mostra la notifica (al massimo 9 secondi: poi Android chiude il ricevitore). */
    suspend fun mostra(context: Context) {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val app = context.applicationContext as MioTrenoApp
        if (!app.dati.attiva(Funzione.RIEPILOGO)) return
        val tratta = app.dati.tratte().firstOrNull() ?: return
        val treni = withTimeoutOrNull(9_000) {
            runCatching { ProssimiTreni.cerca(app.leFrecce, app.viaggiaTreno, tratta, 3) }.getOrNull()
        }
        val testo = if (treni == null) Riepilogo.generica(tratta) else Riepilogo.conTreni(tratta, treni)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val gestore = context.getSystemService(NotificationManager::class.java) ?: return
        gestore.createNotificationChannel(
            NotificationChannel(CANALE, Testi.t(Chiave.RIEPILOGO_CANALE), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val apri = PendingIntent.getActivity(
            context, 3, Intent(context, MainActivity::class.java).putExtra(MainActivity.APRI, "mattino").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(testo.titolo)
            .setContentText(testo.testo.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(testo.testo))
            .setAutoCancel(true)
            .setContentIntent(apri)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID_NOTIFICA, n) }
    }
}

/** Riceve la sveglia delle 7:30 e il riavvio del telefono (che cancella le sveglie). */
class RicevitoreRiepilogo : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MioTrenoApp
        val attivo = app.dati.attiva(Funzione.RIEPILOGO)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (attivo) RiepilogoMattino.programma(context)
            return
        }
        if (!attivo) return
        val inAttesa = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            try {
                RiepilogoMattino.mostra(context)
            } finally {
                RiepilogoMattino.programma(context)
                inAttesa.finish()
            }
        }
    }
}
