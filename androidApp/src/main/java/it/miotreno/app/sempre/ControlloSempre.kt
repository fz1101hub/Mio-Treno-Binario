package it.miotreno.app.sempre

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import it.miotreno.app.LinguaApp
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.R
import it.miotreno.app.promemoria.SveglieInesatte
import it.miotreno.core.sempre.TrenoDiSempre
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * «Il treno di sempre» (in Treni preferiti): mezz'ora prima e dodici minuti prima che parta un treno scelto, nei giorni
 * scelti, guarda com'è e scrive solo se c'è un problema. Spento finché non si accende un treno.
 */
object ControlloSempre {
    const val NOME = "sempre"
    private const val CANALE = "sempre"
    private const val ID_NOTIFICA = 740

    /** La sveglia del prossimo controllo, o nessuna. Da rifare quando cambiano i preferiti o la scelta. */
    fun programma(context: Context) {
        val app = context.applicationContext as MioTrenoApp
        val quando = TrenoDiSempre.prossimoMs(app.dati.treniPreferiti(), app.locali.sempre, adessoMs())
        if (quando == null) SveglieInesatte.nessuna(context, NOME, intento(context)) else SveglieInesatte.metti(context, NOME, quando, intento(context))
    }

    fun annulla(context: Context) = SveglieInesatte.togli(context, NOME, intento(context))

    private fun intento(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, RicevitoreSempre::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Al massimo nove secondi: poi Android chiude il ricevitore. */
    suspend fun controlla(context: Context) {
        LinguaApp.applica(context)
        val app = context.applicationContext as MioTrenoApp
        if (!app.locali.sempre.attiva || !app.locali.avvisi || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val esito = withTimeoutOrNull(9_000) {
            try {
                withContext(Dispatchers.IO) {
                    val adesso = adessoMs()
                    TrenoDiSempre.controlla(
                        app.viaggiaTreno, app.leFrecce, app.dati.treniPreferiti(), app.locali.sempre, app.dati.trenoSeguito(adesso)?.numero, app.locali.sempreDetti, adesso,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        } ?: return
        app.locali.sempreDetti = esito.detti
        val gestore = context.getSystemService(NotificationManager::class.java) ?: return
        gestore.createNotificationChannel(NotificationChannel(CANALE, Testi.t(Chiave.SEMPRE_CANALE), NotificationManager.IMPORTANCE_HIGH))
        esito.avvisi.forEach { a ->
            val apri = PendingIntent.getActivity(
                // Uno per treno, come la notifica: con lo stesso codice quella vecchia aprirebbe il treno nuovo.
                context, 1_000 + a.numero, Intent(context, MainActivity::class.java).putExtra(MainActivity.APRI, MainActivity.APRI_TRENO + a.numero).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, CANALE)
                .setSmallIcon(R.drawable.ic_notifica)
                .setContentTitle(a.titolo)
                .setContentText(a.testo)
                .setStyle(NotificationCompat.BigTextStyle().bigText(a.testo))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setSilent(app.locali.inSilenzio(adessoMs()))
                .setContentIntent(apri)
                .build()
            // Una per treno: quella di dodici minuti prima prende il posto di quella di mezz'ora prima.
            runCatching { NotificationManagerCompat.from(context).notify("sempre-${a.numero}", ID_NOTIFICA, n) }
        }
    }
}

/** La sveglia del controllo e il riavvio del telefono (che cancella le sveglie). */
class RicevitoreSempre : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MioTrenoApp
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (app.locali.sempre.attiva) ControlloSempre.programma(context)
            return
        }
        SveglieInesatte.arrivata(context, ControlloSempre.NOME)
        if (!app.locali.sempre.attiva) return
        val inAttesa = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            try {
                ControlloSempre.controlla(context)
            } finally {
                ControlloSempre.programma(context)
                inAttesa.finish()
            }
        }
    }
}
