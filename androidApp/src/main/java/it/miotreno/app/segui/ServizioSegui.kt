package it.miotreno.app.segui

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.R
import it.miotreno.core.seguito.AvvisoSeguito
import it.miotreno.core.seguito.ControlloAvvisi
import it.miotreno.core.seguito.Riassunto
import it.miotreno.core.seguito.StatoViaggio
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Andamento
import it.miotreno.core.schermate.SchedaPianoB
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TipoAvvisoSeguito
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.app.sveglia.SvegliaAndroid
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
            notifica(treno, null, null, null),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        lavoro?.cancel()
        lavoro = ambito.launch {
            var controllo = ControlloAvvisi()
            var attesa = 60_000L
            while (isActive) {
                val attuale = app.dati.trenoSeguito(adessoMs()) ?: break
                try {
                    val a = app.viaggiaTreno.andamento(attuale.codiceOrigine, attuale.numero, attuale.dataPartenzaMs)
                    val r = Seguito.riassunto(a, attuale.sigla)
                    val adesso = adessoMs()
                    controllo.controllaTutto(r, a, attuale, adesso).forEachIndexed { i, avviso -> avvisa(avviso, i, pianoB(avviso, attuale, a)) }
                    // Viaggio con cambio: sceso dal primo treno, si segue il seguente con le stesse scelte.
                    val dopo = Seguito.trenoDopo(attuale, a)
                    if (dopo != null) {
                        val b = app.viaggiaTreno.andamentoDiOggi(dopo.numero)
                        if (b != null) {
                            app.diario.registra(a, attuale.sigla, attuale.sali, attuale.scendi)
                            app.dati.segui(Seguito.seguente(attuale, dopo, b))
                            controllo = ControlloAvvisi()
                            continue
                        }
                    }
                    // Lontano dalla partenza basta un controllo ogni 5 minuti.
                    val partenza = Seguito.partenzaStimata(a, attuale.sali)
                    attesa = if (partenza != null && partenza - adesso > 70 * 60_000L) 5 * 60_000L else 60_000L
                    val stato = Seguito.statoViaggio(attuale, a)
                    if (r.concluso) {
                        // L'ultima notifica resta (arrivato o soppresso) per 30 minuti, ma non è più fissa.
                        app.diario.registra(a, attuale.sigla, attuale.sali, attuale.scendi)
                        app.dati.smettiDiSeguire()
                        ServiceCompat.stopForeground(this@ServizioSegui, ServiceCompat.STOP_FOREGROUND_DETACH)
                        mostra(notifica(attuale, r, stato, Seguito.avanzamento(attuale, a)))
                        stopSelf()
                        return@launch
                    }
                    mostra(notifica(attuale, r, stato, Seguito.avanzamento(attuale, a)))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // rete assente: si riprova al giro dopo, la notifica resta com'era
                }
                delay(attesa)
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

    /** Un avviso che suona una volta: cambio di binario, ritardo che cresce, soppressione. */
    private fun avvisa(avviso: AvvisoSeguito, indice: Int, pianoB: String?) {
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return
        val locali = (application as MioTrenoApp).locali
        // «Avvisi su questo dispositivo» spento: nessun avviso qui (la notifica fissa resta).
        if (!locali.avvisi) return
        if (avviso.tipo == TipoAvvisoSeguito.SVEGLIA) {
            // «Sveglia prima di scendere»: suona come una sveglia, anche se dormi.
            SvegliaAndroid.allarme(this, avviso.titolo, avviso.testo)
            return
        }
        val apri = PendingIntent.getActivity(
            this, if (pianoB == null) 2 else 4,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.APRI, pianoB ?: MainActivity.APRI_IN_VIAGGIO)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CANALE_AVVISI)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(avviso.titolo)
            .setContentText(avviso.testo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(avviso.testo))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            // Ore di silenzio: l'avviso arriva ma senza suono (la sveglia di fermata suona sempre).
            .setSilent(locali.inSilenzio(adessoMs()))
            .setAutoCancel(true)
            .setContentIntent(apri)
            .build()
        runCatching { NotificationManagerCompat.from(this).notify(ID_AVVISO + indice, n) }
    }

    /** Con «Piano B» acceso, l'avviso di un treno soppresso o molto in ritardo apre le alternative. */
    private fun pianoB(avviso: AvvisoSeguito, treno: TrenoSeguito, a: Andamento): String? {
        if (!(application as MioTrenoApp).dati.attiva(Funzione.PIANO_B)) return null
        if (avviso.tipo != TipoAvvisoSeguito.SOPPRESSO && avviso.tipo != TipoAvvisoSeguito.RITARDO) return null
        return SchedaPianoB.indirizzo(treno, a)?.let { MainActivity.APRI_PIANO_B + it }
    }

    private fun mostra(n: android.app.Notification) {
        if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            runCatching { NotificationManagerCompat.from(this).notify(ID_NOTIFICA, n) }
        }
    }

    /** Come nella tavola: «FR 9518 · +6 min · scendi tra 4 fermate», «Prossima: Bologna C. 19:55 · arrivo 22:11, bin. 17». */
    private fun notifica(treno: TrenoSeguito, r: Riassunto?, stato: StatoViaggio?, fermate: Pair<Int, Int>?): android.app.Notification {
        val apri = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).putExtra(MainActivity.APRI, MainActivity.APRI_IN_VIAGGIO)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val aggiorna = PendingIntent.getService(
            this, 3, Intent(this, ServizioSegui::class.java).setAction(AZIONE_AGGIORNA),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val ferma = PendingIntent.getService(
            this, 1, Intent(this, ServizioSegui::class.java).setAction(AZIONE_FERMA),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val concluso = r?.concluso == true
        val titolo = stato?.notificaTitolo ?: "${treno.sigla} → ${treno.destinazione}"
        val testo = stato?.notificaTesto?.ifEmpty { null } ?: Testi.t(Chiave.SEGUI_SPIEGAZIONE)
        val evidenza = treno.opzioni.inEvidenza && !concluso
        val costruttore = NotificationCompat.Builder(this, CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(titolo)
            .setContentText(testo)
            .setStyle(if (evidenza && fermate != null && Build.VERSION.SDK_INT >= 36) barra(fermate) else NotificationCompat.BigTextStyle().bigText(testo))
            .setOngoing(!concluso)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(apri)
            // Android 16: chiede di mostrarla come «Live Update» (in alto, sempre visibile), con il ritardo nella
            // barra di stato. Le versioni precedenti ignorano l'indicazione.
            .addExtras(
                Bundle().apply {
                    putBoolean(EXTRA_RICHIEDI_PROMOZIONE, evidenza)
                    if (evidenza && r != null) putString(EXTRA_TESTO_BREVE, if (r.ritardo > 0) "+${r.ritardo}′" else treno.sigla)
                },
            )
        if (concluso) {
            costruttore.setTimeoutAfter(30 * 60_000L)
        } else {
            costruttore.addAction(0, Testi.t(Chiave.AGGIORNA), aggiorna).addAction(0, Testi.t(Chiave.APRI_PAROLA), apri).addAction(0, Testi.t(Chiave.INTERROMPI), ferma)
        }
        return costruttore.build()
    }

    /** La linea del viaggio con il treno che avanza (tavola M3-LiveUpdate): da dove sali a dove scendi, un punto sulla prossima fermata. */
    private fun barra(fermate: Pair<Int, Int>): NotificationCompat.ProgressStyle {
        val (fatte, totali) = fermate
        val verde = 0xFF00703E.toInt()
        val stile = NotificationCompat.ProgressStyle()
            .addProgressSegment(NotificationCompat.ProgressStyle.Segment(totali * PASSO).setColor(verde))
            .setProgress(fatte * PASSO)
            .setProgressTrackerIcon(IconCompat.createWithResource(this, R.drawable.ic_notifica))
        if (fatte + 1 < totali) stile.addProgressPoint(NotificationCompat.ProgressStyle.Point((fatte + 1) * PASSO).setColor(verde))
        return stile
    }

    companion object {
        /** Quanto è lunga una fermata nella barra del viaggio. */
        private const val PASSO = 10

        private const val CANALE = "treno_seguito"
        private const val ID_NOTIFICA = 9518
        private const val AZIONE_FERMA = "it.miotreno.app.SMETTI_DI_SEGUIRE"
        private const val AZIONE_AGGIORNA = "it.miotreno.app.AGGIORNA_SEGUITO"

        private const val CANALE_AVVISI = "avvisi_treno"
        private const val ID_AVVISO = 9600
        private const val EXTRA_RICHIEDI_PROMOZIONE = "android.requestPromotedOngoing"
        private const val EXTRA_TESTO_BREVE = "android.shortCriticalText"

        fun creaCanale(context: Context) {
            val gestore = context.getSystemService(NotificationManager::class.java) ?: return
            // Notifica fissa: senza suono (si aggiorna ogni minuto).
            val canale = NotificationChannel(CANALE, Testi.t(Chiave.TRENO_SEGUITO), NotificationManager.IMPORTANCE_LOW)
            canale.setShowBadge(false)
            gestore.createNotificationChannel(canale)
            // Avvisi: suonano, una volta per ogni cambiamento.
            val avvisi = NotificationChannel(CANALE_AVVISI, Testi.t(Chiave.AVVISI_TRENO), NotificationManager.IMPORTANCE_HIGH)
            gestore.createNotificationChannel(avvisi)
        }

        fun avvia(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ServizioSegui::class.java))
        }

        /** Quanto prima della partenza compare la notifica. */
        private const val PRIMA_MS = 30 * 60_000L

        /**
         * Inizia a seguire: subito se manca poco alla partenza, altrimenti una sveglia esatta fa partire il servizio
         * 30 minuti prima (più il tempo a piedi se c'è «Quando devo uscire»). Senza sveglie esatte parte subito.
         */
        fun programma(context: Context, treno: TrenoSeguito) {
            val am = context.getSystemService(AlarmManager::class.java)
            val intento = PendingIntent.getBroadcast(
                context, 20, Intent(context, RicevitoreSegui::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            am?.cancel(intento)
            val partenza = treno.partenzaMs
            val piedi = if (treno.opzioni.uscire) (treno.minutiAPiedi ?: 0) + ControlloAvvisi.MARGINE_USCITA else 0
            val inizio = partenza?.let { it - PRIMA_MS - piedi * 60_000L }
            val esatte = am != null && (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms())
            if (inizio == null || inizio <= adessoMs() + 60_000L || !esatte) {
                avvia(context)
                return
            }
            runCatching { am?.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, inizio, intento) }.onFailure { avvia(context) }
        }

        /**
         * Come [programma], ma con l'app chiusa (il treno arriva dall'orologio): Android non lascia partire subito il
         * servizio, una sveglia esatta sì. Se non si può, il treno parte quando apri l'app.
         */
        fun programmaDaLontano(context: Context, treno: TrenoSeguito) {
            runCatching { programma(context, treno) }.onFailure {
                val am = context.getSystemService(AlarmManager::class.java) ?: return
                val intento = PendingIntent.getBroadcast(
                    context, 20, Intent(context, RicevitoreSegui::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, adessoMs() + 5_000L, intento) }
            }
        }

        fun ferma(context: Context) {
            context.getSystemService(AlarmManager::class.java)?.cancel(
                PendingIntent.getBroadcast(
                    context, 20, Intent(context, RicevitoreSegui::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            runCatching { context.startService(Intent(context, ServizioSegui::class.java).setAction(AZIONE_FERMA)) }
        }
    }
}

/** La sveglia esatta di [ServizioSegui.programma]: fa partire il servizio 30 minuti prima della partenza. */
class RicevitoreSegui : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MioTrenoApp
        if (app.dati.trenoSeguito(adessoMs()) != null) ServizioSegui.avvia(context)
    }
}
