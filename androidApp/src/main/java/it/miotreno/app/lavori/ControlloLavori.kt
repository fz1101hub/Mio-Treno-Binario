package it.miotreno.app.lavori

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
import it.miotreno.core.funzioni.Funzione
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
 * Funzione «Lavori e bus sostitutivi»: ogni sera verso le 18:30 scarica gli avvisi RFI e manda una notifica
 * se ce ne sono di nuovi sulle tratte salvate. La prima volta segna come visti quelli che ci sono già.
 */
object ControlloLavori {
    private const val CANALE = "lavori"
    private const val ID_NOTIFICA = 732
    private const val PREFERENZE = "lavori"
    private const val VISTI = "visti"

    fun programma(context: Context) {
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        allarmi.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prossimo(adessoMs()), intento(context))
    }

    fun cancella(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intento(context))
        context.getSharedPreferences(PREFERENZE, Context.MODE_PRIVATE).edit().remove(VISTI).apply()
    }

    /** Le 18:30 di oggi, o di domani se sono passate. */
    private fun prossimo(adessoMs: Long): Long {
        val d = OraRoma.daEpoch(adessoMs)
        val oggi = OraRoma.aEpoch(d.anno, d.mese, d.giorno, 18, 30)
        if (oggi > adessoMs + 60_000L) return oggi
        val domani = OraRoma.daEpoch(oggi + 86_400_000L + 3_600_000L)
        return OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, 18, 30)
    }

    private fun intento(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 2, Intent(context, RicevitoreLavori::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    suspend fun controlla(context: Context) {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val app = context.applicationContext as MioTrenoApp
        if (!app.dati.attiva(Funzione.LAVORI)) return
        val tratte = app.dati.tratte()
        if (tratte.isEmpty()) return
        val adesso = adessoMs()
        val tutti = withTimeoutOrNull(9_000) { runCatching { app.avvisiRfi.avvisi() }.getOrNull() } ?: return
        val perTratte = Lavori.perTratte(tutti, tratte, adesso)
        val preferenze = context.getSharedPreferences(PREFERENZE, Context.MODE_PRIVATE)
        val visti = preferenze.getStringSet(VISTI, null)
        val giorni = app.locali.lavoriGiorniPrima
        // La prima volta non si avvisa: quelli di adesso si vedono già nella schermata.
        val nuovi = if (visti == null) emptyList() else Lavori.daAvvisare(perTratte, visti, giorni, adesso)
        val segnati = if (visti == null) perTratte.filter { it.dataMs <= adesso + giorni * 86_400_000L } else nuovi
        preferenze.edit().putStringSet(VISTI, segnati.map { it.link }.toSet() + (visti ?: emptySet())).apply()
        if (nuovi.isEmpty() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val gestore = context.getSystemService(NotificationManager::class.java) ?: return
        gestore.createNotificationChannel(
            NotificationChannel(CANALE, Testi.t(Chiave.LAVORI_CANALE), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val testo = Lavori.notifica(nuovi)
        val apri = PendingIntent.getActivity(
            context, 5, Intent(context, MainActivity::class.java).putExtra(MainActivity.APRI, "lavori").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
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

/** Riceve la sveglia delle 18:30 e il riavvio del telefono (che cancella le sveglie). */
class RicevitoreLavori : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MioTrenoApp
        val attivo = app.dati.attiva(Funzione.LAVORI)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (attivo) ControlloLavori.programma(context)
            return
        }
        if (!attivo) return
        val inAttesa = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            try {
                ControlloLavori.controlla(context)
            } finally {
                ControlloLavori.programma(context)
                inAttesa.finish()
            }
        }
    }
}
