package it.miotreno.app.sveglia

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.R
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.sveglia.Sveglia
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
 * Funzione «Sveglia» su Android: l'app ha una sveglia sua (`setAlarmClock`, compare anche nella barra di stato).
 * La sera prima (alle 21) controlla gli scioperi; 75 minuti prima treno, coincidenza e scioperi: se serve, la
 * sposta prima. Mai dopo, e gli anticipi non si sommano: valgono sempre dall'ora scelta.
 */
object SvegliaAndroid {
    const val AZIONE_CONTROLLO = "it.miotreno.app.sveglia.CONTROLLO"
    const val AZIONE_SUONA = "it.miotreno.app.sveglia.SUONA"
    const val AZIONE_SPEGNI = "it.miotreno.app.sveglia.SPEGNI"
    const val ID_NOTIFICA = 733
    private const val CANALE = "sveglia"
    private const val PREFERENZE = "sveglia"
    private const val PREVISTA = "prevista"
    private const val MOTIVO = "motivo"
    private const val ANTICIPO = "anticipo"
    private const val ORIGINALE = "originale"

    private fun allarmi(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun preferenze(context: Context) = context.getSharedPreferences(PREFERENZE, Context.MODE_PRIVATE)

    /** Si può suonare all'ora esatta (su Android 12+ serve il permesso «Sveglie e promemoria»). */
    fun puoEsatta(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || allarmi(context)?.canScheduleExactAlarms() == true

    private fun intento(context: Context, azione: String, codice: Int): PendingIntent = PendingIntent.getBroadcast(
        context, codice, Intent(context, RicevitoreSveglia::class.java).setAction(azione),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Il prossimo suono programmato (anche se anticipato), per mostrarlo nella schermata. */
    fun prevista(context: Context): Long = preferenze(context).getLong(PREVISTA, 0L)

    private const val FIRMA = "firma"

    /**
     * Da chiamare quando cambiano i dati: riprogramma solo se sono cambiate funzione o impostazioni, o se non c'è
     * una sveglia in programma (così un riavvio dell'app non annulla una sveglia già anticipata).
     */
    fun aggiorna(context: Context, firma: String) {
        val p = preferenze(context)
        if (p.getString(FIRMA, null) == firma && p.getLong(PREVISTA, 0L) > adessoMs()) return
        if (p.getString(FIRMA, null) != firma) p.edit().remove(MOTIVO).remove(ANTICIPO).apply()
        p.edit().putString(FIRMA, firma).apply()
        programma(context)
    }

    /** Programma controllo e sveglia per la prossima volta, o li cancella se la funzione è spenta. */
    fun programma(context: Context) {
        val app = context.applicationContext as MioTrenoApp
        val am = allarmi(context) ?: return
        am.cancel(intento(context, AZIONE_CONTROLLO, 10))
        am.cancel(intento(context, AZIONE_SUONA, 11))
        am.cancel(intento(context, AZIONE_CONTROLLO, 15))
        preferenze(context).edit().remove(PREVISTA).remove(ORIGINALE).apply()
        if (!app.dati.attiva(Funzione.SVEGLIA)) return
        val sveglia = Sveglia.prossima(app.dati.sveglia, adessoMs()) ?: return
        preferenze(context).edit().putLong(ORIGINALE, sveglia).apply()
        imposta(context, sveglia)
        val sera = Sveglia.controlloSera(sveglia)
        if (sera > adessoMs()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, sera, intento(context, AZIONE_CONTROLLO, 15))
        }
        val controllo = Sveglia.controllo(sveglia)
        if (controllo > adessoMs()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, controllo, intento(context, AZIONE_CONTROLLO, 10))
        }
    }

    private fun imposta(context: Context, ms: Long) {
        val am = allarmi(context) ?: return
        preferenze(context).edit().putLong(PREVISTA, ms).apply()
        val suona = intento(context, AZIONE_SUONA, 11)
        if (!puoEsatta(context)) {
            // Senza permesso: sveglia inesatta (può arrivare qualche minuto dopo).
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, suona)
            return
        }
        val mostra = PendingIntent.getActivity(
            context, 12, Intent(context, MainActivity::class.java).putExtra(MainActivity.APRI, "sveglia").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(ms, mostra), suona) }
            .onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, suona) }
    }

    /** Il controllo della sera prima o di 75 minuti prima (al massimo 9 secondi: poi Android chiude il ricevitore). */
    suspend fun controlla(context: Context) {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val app = context.applicationContext as MioTrenoApp
        if (!app.dati.attiva(Funzione.SVEGLIA)) return
        val prevista = prevista(context)
        if (prevista <= adessoMs()) return
        val originale = preferenze(context).getLong(ORIGINALE, prevista).takeIf { it >= prevista } ?: prevista
        val avvisi = withTimeoutOrNull(3_500) { runCatching { app.avvisiRfi.avvisi() }.getOrNull() }.orEmpty()
        val esito = withTimeoutOrNull(5_000) {
            runCatching {
                Sveglia.valuta(app.viaggiaTreno, app.leFrecce, avvisi, app.dati.tratte().firstOrNull(), app.dati.sveglia, originale, adessoMs())
            }.getOrNull()
        } ?: return
        if (esito.anticipo <= 0) return
        val nuova = maxOf(originale - esito.anticipo * 60_000L, adessoMs() + 5_000L)
        if (nuova >= prevista) return
        imposta(context, nuova)
        preferenze(context).edit().putString(MOTIVO, esito.motivo.orEmpty()).putInt(ANTICIPO, esito.anticipo).apply()
    }

    /** Suona: notifica a schermo intero che ripete il suono finché non si spegne. Poi programma la prossima. */
    fun suona(context: Context) {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val p = preferenze(context)
        val anticipo = p.getInt(ANTICIPO, 0)
        val motivo = p.getString(MOTIVO, null).orEmpty()
        val titolo = if (anticipo > 0) Testi.t(Chiave.SVEGLIA_ANTICIPATA, anticipo.toString()) else Testi.t(Chiave.SVEGLIA_TITOLO)
        p.edit().remove(MOTIVO).remove(ANTICIPO).apply()
        allarme(context, titolo, motivo)
        programma(context)
    }

    /**
     * Una notifica a schermo intero che suona come una sveglia finché non si spegne: la sveglia del mattino e
     * «Sveglia prima di scendere» di Segui il treno.
     */
    fun allarme(context: Context, titolo: String, motivo: String) {
        val gestore = context.getSystemService(NotificationManager::class.java)
        if (gestore != null) {
            val canale = NotificationChannel(CANALE, Testi.t(Chiave.SVEGLIA_TITOLO), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                enableVibration(true)
            }
            gestore.createNotificationChannel(canale)
        }
        val schermo = PendingIntent.getActivity(
            context, 13,
            Intent(context, AttivitaSveglia::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(AttivitaSveglia.TITOLO, titolo)
                .putExtra(AttivitaSveglia.MOTIVO, motivo),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(titolo)
            .setContentText(motivo.ifEmpty { null })
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setFullScreenIntent(schermo, true)
            .setContentIntent(schermo)
            .setOngoing(true)
            .addAction(0, Testi.t(Chiave.SVEGLIA_SPEGNI), intento(context, AZIONE_SPEGNI, 14))
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT
        runCatching { NotificationManagerCompat.from(context).notify(ID_NOTIFICA, n) }
    }

    fun spegni(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_NOTIFICA)
    }
}

/** Controllo, suono, spegnimento; e il riavvio del telefono (che cancella le sveglie). */
class RicevitoreSveglia : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            SvegliaAndroid.AZIONE_SUONA -> SvegliaAndroid.suona(context)
            SvegliaAndroid.AZIONE_SPEGNI -> SvegliaAndroid.spegni(context)
            SvegliaAndroid.AZIONE_CONTROLLO -> {
                val inAttesa = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
                    try {
                        SvegliaAndroid.controlla(context)
                    } finally {
                        inAttesa.finish()
                    }
                }
            }
            else -> SvegliaAndroid.programma(context) // avvio, aggiornamento, permesso cambiato
        }
    }
}
