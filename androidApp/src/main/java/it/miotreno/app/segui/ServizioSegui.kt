package it.miotreno.app.segui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.R
import it.miotreno.core.seguito.Riassunto
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Segue un treno: una notifica fissa con ritardo, prossima fermata e arrivo, aggiornata ogni minuto
 * dal telefono (nessun server). Finisce quando il treno arriva, se è soppresso o se l'utente la ferma.
 */
class ServizioSegui : Service() {
    private val ambito = MainScope()
    private var lavoro: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val app = application as MioTrenoApp
        if (intent?.action == AZIONE_FERMA) {
            app.dati.smettiDiSeguire()
            fermati()
            return START_NOT_STICKY
        }
        val treno = app.dati.trenoSeguito(adessoMs())
        if (treno == null) {
            fermati()
            return START_NOT_STICKY
        }
        creaCanale(this)
        ServiceCompat.startForeground(
            this,
            ID_NOTIFICA,
            notifica(treno, null),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        lavoro?.cancel()
        lavoro = ambito.launch {
            while (isActive) {
                val attuale = app.dati.trenoSeguito(adessoMs()) ?: break
                try {
                    val a = app.viaggiaTreno.andamento(attuale.codiceOrigine, attuale.numero, attuale.dataPartenzaMs)
                    val r = Seguito.riassunto(a, attuale.sigla)
                    if (r.concluso) {
                        // L'ultima notifica resta (arrivato o soppresso), ma non è più fissa.
                        app.dati.smettiDiSeguire()
                        ServiceCompat.stopForeground(this@ServizioSegui, ServiceCompat.STOP_FOREGROUND_DETACH)
                        mostra(notifica(attuale, r))
                        stopSelf()
                        return@launch
                    }
                    mostra(notifica(attuale, r))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // rete assente: si riprova al giro dopo, la notifica resta com'era
                }
                delay(60_000)
            }
            fermati()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        ambito.cancel()
        super.onDestroy()
    }

    private fun fermati() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun mostra(n: android.app.Notification) {
        if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            runCatching { NotificationManagerCompat.from(this).notify(ID_NOTIFICA, n) }
        }
    }

    private fun notifica(treno: TrenoSeguito, r: Riassunto?): android.app.Notification {
        val apri = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val ferma = PendingIntent.getService(
            this, 1, Intent(this, ServizioSegui::class.java).setAction(AZIONE_FERMA),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val ritardo = when {
            r == null -> ""
            r.soppresso -> " · " + Testi.t(Chiave.SOPPRESSO)
            r.ritardo > 0 -> " · " + Testi.t(Chiave.RITARDO_MINUTI, r.ritardo.toString())
            else -> " · " + Testi.t(Chiave.IN_ORARIO)
        }
        val testo = when {
            r == null -> Testi.t(Chiave.SEGUI_SPIEGAZIONE)
            r.arrivato -> Testi.t(Chiave.ARRIVATO_A, r.destinazione)
            else -> listOfNotNull(
                if (r.prossima != null) Testi.t(Chiave.PROSSIMA_FERMATA, r.prossima ?: "", r.orarioProssima ?: "") else null,
                Testi.t(Chiave.ARRIVO_PREVISTO, r.arrivo) + (r.binarioArrivo?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""),
            ).joinToString("\n")
        }
        return NotificationCompat.Builder(this, CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle("${treno.sigla} → ${treno.destinazione}$ritardo")
            .setContentText(testo.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(testo))
            .setOngoing(r?.concluso != true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(apri)
            .addAction(0, Testi.t(Chiave.SMETTI_DI_SEGUIRE), ferma)
            .build()
    }

    companion object {
        private const val CANALE = "treno_seguito"
        private const val ID_NOTIFICA = 9518
        private const val AZIONE_FERMA = "it.miotreno.app.SMETTI_DI_SEGUIRE"

        fun creaCanale(context: Context) {
            val canale = NotificationChannel(CANALE, Testi.t(Chiave.TRENO_SEGUITO), NotificationManager.IMPORTANCE_DEFAULT)
            canale.setShowBadge(false)
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(canale)
        }

        fun avvia(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ServizioSegui::class.java))
        }

        fun ferma(context: Context) {
            context.startService(Intent(context, ServizioSegui::class.java).setAction(AZIONE_FERMA))
        }
    }
}
