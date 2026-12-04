package it.miotreno.app.avvisi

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
import it.miotreno.core.fonti.Lavori
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * «Ricordami gli scioperi» (Avvisi e scioperi): ogni giorno alle 18 guarda il calendario del Ministero e, se domani
 * c'è uno sciopero dei treni nazionale o che nomina le tue tratte, manda una notifica.
 */
object PromemoriaScioperi {
    private const val CANALE = "scioperi"
    private const val ID_NOTIFICA = 733

    fun aggiorna(context: Context) {
        val app = context.applicationContext as MioTrenoApp
        if (app.dati.promemoriaScioperi) programma(context) else cancella(context)
    }

    fun programma(context: Context) {
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        allarmi.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prossimo(adessoMs()), intento(context))
    }

    fun cancella(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intento(context))
    }

    /** Le 18 di oggi, o di domani se sono passate. */
    private fun prossimo(adessoMs: Long): Long {
        val d = OraRoma.daEpoch(adessoMs)
        val oggi = OraRoma.aEpoch(d.anno, d.mese, d.giorno, 18, 0)
        if (oggi > adessoMs + 60_000L) return oggi
        val domani = OraRoma.daEpoch(oggi + 86_400_000L + 3_600_000L)
        return OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, 18, 0)
    }

    private fun intento(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 7, Intent(context, RicevitoreScioperi::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    suspend fun controlla(context: Context) {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val app = context.applicationContext as MioTrenoApp
        if (!app.dati.promemoriaScioperi) return
        withTimeoutOrNull(9_000) { app.aggiornaScioperi(forza = true) }
        val parole = Lavori.parole(app.dati.tratte())
        val domani = Scioperi.domani(app.scioperi.value, adessoMs()).filter { s ->
            s.nazionale || (s.titolo + " " + s.testo).uppercase().split(Regex("[^A-ZÀ-Ü']+")).any { it in parole }
        }
        if (domani.isEmpty() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val gestore = context.getSystemService(NotificationManager::class.java) ?: return
        gestore.createNotificationChannel(
            NotificationChannel(CANALE, Testi.t(Chiave.CANALE_SCIOPERI), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val primo = domani.first()
        val testo = listOfNotNull(Scioperi.periodo(primo), primo.titolo).joinToString(" · ")
        val apri = PendingIntent.getActivity(
            context, 8, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(Testi.t(Chiave.SCIOPERO_DOMANI))
            .setContentText(testo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(testo))
            .setAutoCancel(true)
            .setContentIntent(apri)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID_NOTIFICA, n) }
    }
}

/** Riceve la sveglia delle 18 e il riavvio del telefono (che cancella le sveglie). */
class RicevitoreScioperi : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MioTrenoApp
        val attivo = app.dati.promemoriaScioperi
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (attivo) PromemoriaScioperi.programma(context)
            return
        }
        if (!attivo) return
        val inAttesa = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            try {
                PromemoriaScioperi.controlla(context)
            } finally {
                PromemoriaScioperi.programma(context)
                inAttesa.finish()
            }
        }
    }
}
