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
import it.miotreno.app.promemoria.Promemoria
import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.sveglia.Sveglia
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    const val CANALE = "sveglia"
    private const val ID_MOTIVO = 13

    /** Dopo un riavvio, una sveglia mancata da più di così non si recupera. */
    private const val RECUPERO_MS = 20 * 60_000L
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

    /** Questa esecuzione dell'app ha già rimesso le sveglie di sistema. */
    private var rimessa = false

    /**
     * Da chiamare quando cambiano i dati e all'avvio. Con le stesse impostazioni si tiene la sveglia già in programma,
     * anche se anticipata, ma la si rimette: un arresto forzato o un riavvio cancellano quella di sistema.
     */
    fun aggiorna(context: Context, firma: String) {
        val p = preferenze(context)
        if (p.getString(FIRMA, null) == firma && p.getLong(PREVISTA, 0L) > 0L) {
            if (!rimessa) ripristina(context)
            return
        }
        p.edit().remove(MOTIVO).remove(ANTICIPO).putString(FIRMA, firma).apply()
        rimessa = true
        programma(context)
    }

    /** Rimette la sveglia in programma e i suoi controlli; se è scaduta da poco e non ha suonato, suona adesso. */
    fun ripristina(context: Context) {
        rimessa = true
        val app = context.applicationContext as MioTrenoApp
        val p = preferenze(context)
        val prevista = p.getLong(PREVISTA, 0L)
        val adesso = adessoMs()
        when {
            !app.dati.attiva(Funzione.SVEGLIA) || prevista == 0L -> programma(context)
            prevista > adesso -> {
                imposta(context, prevista)
                controlli(context, p.getLong(ORIGINALE, prevista))
            }
            // Il telefono era spento o si stava riavviando: meglio tardi che mai, ma non a metà mattina.
            // Ha già suonato prima di sbloccare il telefono, magari in anticipo: la prossima è dopo l'ora scelta di oggi.
            SvegliaAvvio.haSuonato(context, prevista) -> {
                val originale = p.getLong(ORIGINALE, 0L)
                p.edit().remove(MOTIVO).remove(ANTICIPO).apply()
                programma(context, maxOf(adesso, originale))
            }
            prevista > adesso - RECUPERO_MS -> suona(context)
            else -> programma(context)
        }
    }

    /** Programma controllo e sveglia per la prossima volta dopo [dopoMs], o li cancella se la funzione è spenta. */
    fun programma(context: Context, dopoMs: Long = adessoMs()) {
        val app = context.applicationContext as MioTrenoApp
        val am = allarmi(context) ?: return
        am.cancel(intento(context, AZIONE_CONTROLLO, 10))
        am.cancel(intento(context, AZIONE_SUONA, 11))
        am.cancel(intento(context, AZIONE_CONTROLLO, 15))
        SvegliaAvvio.dimentica(context)
        preferenze(context).edit().remove(PREVISTA).remove(ORIGINALE).apply()
        if (!app.dati.attiva(Funzione.SVEGLIA) || !app.dati.svegliaConfermata) return
        val sveglia = Sveglia.prossima(app.dati.sveglia, dopoMs) ?: return
        preferenze(context).edit().putLong(ORIGINALE, sveglia).apply()
        imposta(context, sveglia)
        controlli(context, sveglia)
    }

    /** Il controllo della sera prima e quello di 75 minuti prima. */
    private fun controlli(context: Context, sveglia: Long) {
        val am = allarmi(context) ?: return
        val esatta = puoEsatta(context)
        for ((quando, codice) in listOf(Sveglia.controlloSera(sveglia) to 15, Sveglia.controllo(sveglia) to 10)) {
            if (quando <= adessoMs()) continue
            val pronto = intento(context, AZIONE_CONTROLLO, codice)
            // Esatti: quello dell'alba, un'ora dopo, arriverebbe quando non si può più anticipare.
            val messo = esatta && runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, pronto) }.isSuccess
            if (!messo) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, pronto)
        }
    }

    private fun imposta(context: Context, ms: Long) {
        val am = allarmi(context) ?: return
        preferenze(context).edit().putLong(PREVISTA, ms).apply()
        creaCanale(context)
        SvegliaAvvio.ricorda(context, ms)
        val suona = intento(context, AZIONE_SUONA, 11)
        if (!puoEsatta(context)) {
            // Senza permesso: sveglia inesatta, Android può farla arrivare fino a un'ora dopo (la schermata lo dice).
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
        // Avvisi RFI e calendario degli scioperi insieme, poi il treno: tutto in 9 secondi.
        val avvisi = coroutineScope {
            val rfi = async { withTimeoutOrNull(3_500) { runCatching { app.avvisiRfi.avvisi() }.getOrNull() }.orEmpty() }
            withTimeoutOrNull(3_500) { app.aggiornaScioperi(forza = true) }
            rfi.await()
        }
        val esito = withTimeoutOrNull(5_000) {
            runCatching {
                Sveglia.valuta(app.viaggiaTreno, app.leFrecce, avvisi, app.scioperi.value, app.dati.tratte().firstOrNull(), app.dati.sveglia, originale, adessoMs())
            }.getOrNull()
        } ?: esitoSenzaTreni(app, avvisi, originale)
        if (esito.anticipo <= 0) {
            // Il treno è soppresso ma nessuno prima fa al caso: la sveglia resta com'è, e lo si dice.
            esito.motivo?.let { Promemoria.mostra(context, ID_MOTIVO, Testi.t(Chiave.SVEGLIA_TITOLO), it, "mattino", silenziosa = true) }
            return
        }
        val nuova = maxOf(originale - esito.anticipo * 60_000L, adessoMs() + 5_000L)
        if (nuova >= prevista) return
        imposta(context, nuova)
        preferenze(context).edit().putString(MOTIVO, esito.motivo.orEmpty()).putInt(ANTICIPO, esito.anticipo).apply()
    }

    /** Se i treni non rispondono in tempo, almeno lo sciopero. */
    private suspend fun esitoSenzaTreni(app: MioTrenoApp, avvisi: List<AvvisoRfi>, originale: Long) = Sveglia.valuta(
        app.viaggiaTreno, app.leFrecce, avvisi, app.scioperi.value, app.dati.tratte().firstOrNull(), app.dati.sveglia, originale,
        // Come la sera prima: il treno non si chiede.
        adessoMs = Sveglia.controlloSera(originale),
    )

    /** Suona: notifica a schermo intero che ripete il suono finché non si spegne. Poi programma la prossima. */
    fun suona(context: Context) {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val p = preferenze(context)
        // Se l'app è ripartita proprio per questa sveglia, all'avvio ha già suonato e programmato la prossima.
        if (p.getLong(PREVISTA, 0L).let { it == 0L || it > adessoMs() + 60_000L }) return
        val anticipo = p.getInt(ANTICIPO, 0)
        val motivo = p.getString(MOTIVO, null).orEmpty()
        val titolo = if (anticipo > 0) Testi.t(Chiave.SVEGLIA_ANTICIPATA, anticipo.toString()) else Testi.t(Chiave.SVEGLIA_TITOLO)
        // La prossima si cerca dopo l'ora scelta di oggi: se ha suonato in anticipo, non suona di nuovo.
        val originale = p.getLong(ORIGINALE, 0L)
        p.edit().remove(MOTIVO).remove(ANTICIPO).apply()
        allarme(context, titolo, motivo)
        programma(context, maxOf(adessoMs(), originale))
    }

    fun creaCanale(context: Context) {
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
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(canale)
    }

    private val _suonando = MutableStateFlow(false)

    /** Una sveglia sta suonando: la sua schermata si chiude quando non è più vero. */
    val suonando: StateFlow<Boolean> get() = _suonando

    /** La schermata si è aperta dalla notifica con l'app appena ripartita. */
    fun staSuonando() {
        _suonando.value = true
    }

    /**
     * Una notifica a schermo intero che suona come una sveglia finché non si spegne: la sveglia del mattino e
     * «Sveglia prima di scendere» di Segui il treno.
     */
    fun allarme(context: Context, titolo: String, motivo: String) {
        creaCanale(context)
        _suonando.value = true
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
        _suonando.value = false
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
            else -> SvegliaAndroid.ripristina(context) // avvio, aggiornamento, permesso cambiato
        }
    }
}
