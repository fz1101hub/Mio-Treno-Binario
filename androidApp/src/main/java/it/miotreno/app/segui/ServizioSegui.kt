package it.miotreno.app.segui

import it.miotreno.app.LinguaApp
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.R
import it.miotreno.core.seguito.AvvisiProgrammati
import it.miotreno.core.seguito.AvvisoSeguito
import it.miotreno.core.seguito.ControlloAvvisi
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
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Segue un treno: una notifica fissa con ritardo, prossima fermata e arrivo, aggiornata ogni minuto dal telefono (nessun
 * server). Fra un giro e l'altro il telefono può dormire: una sveglia di sistema lo riaccende per il giro dopo, o prima se
 * c'è un avviso a orario. Finisce quando scendi, se il treno è soppresso o se l'utente la ferma.
 */
class ServizioSegui : Service() {
    private val ambito = MainScope()
    private var lavoro: Job? = null
    private val memoria by lazy { getSharedPreferences("segui", Context.MODE_PRIVATE) }

    /** L'ultimo dato avuto: senza rete (in galleria) gli avvisi a orario si contano da qui. */
    private var ultimo: Andamento? = null
    private var ultimaNotifica: Notification? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        attivo = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        LinguaApp.applica(this)
        val app = application as MioTrenoApp
        if (intent?.action == AZIONE_FERMA) {
            app.dati.smettiDiSeguire()
            memoria.edit().remove(MEMORIA).apply()
            fermati()
            return START_NOT_STICKY
        }
        // Il telefono può essere stato svegliato solo per questo: resta acceso finché il primo giro non è finito.
        tieniAcceso(this)
        creaCanale(this)
        val treno = app.dati.trenoSeguito(adessoMs())
        val partito = runCatching {
            ServiceCompat.startForeground(
                this,
                ID_NOTIFICA,
                ultimaNotifica ?: treno?.let { notifica(it, null, null) } ?: NotificationCompat.Builder(this, CANALE).setSmallIcon(R.drawable.ic_notifica).build(),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        }.isSuccess
        if (treno == null || !partito) {
            // Riavviato da solo in background, Android 12 e successivi non lo lasciano partire: una sveglia esatta sì. Dopo tre tentativi si chiede.
            if (treno != null && !riprova()) invita(this, treno)
            fermati()
            return START_NOT_STICKY
        }
        NotificationManagerCompat.from(this).cancel(ID_INVITO)
        if (memoria.contains(RIPROVE)) memoria.edit().remove(RIPROVE).apply()
        // Già al lavoro: si anticipa il giro, senza dimenticare gli avvisi già dati.
        if (lavoro?.isActive == true) giro.trySend(Unit) else lavoro = ambito.launch { segui(app) }
        return START_STICKY
    }

    /** Fra cinque secondi si riparte dalla sveglia di [programmaDaLontano]; falso se non si può, o se si è già provato tre volte. */
    private fun riprova(): Boolean {
        val volte = memoria.getInt(RIPROVE, 0)
        val am = getSystemService(AlarmManager::class.java)
        if (volte >= 3 || am == null || !esatte(am)) return false
        memoria.edit().putInt(RIPROVE, volte + 1).apply()
        return runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, adessoMs() + 5_000L, intentoInizio(this)) }.isSuccess
    }

    private suspend fun segui(app: MioTrenoApp) {
        var controllo: ControlloAvvisi? = null
        while (true) {
            val treno = app.dati.trenoSeguito(adessoMs()) ?: break
            // Passati a un treno che parte fra ore: la notifica fissa non serve, ci pensa la sveglia di «programma».
            // Mai se «programma» farebbe ripartire subito il servizio: con un'ora e mezza a piedi si comincia due ore prima.
            val inizio = inizioMs(treno)
            if (inizio != null && treno.partenzaMs!! - adessoMs() > LONTANO_MS && inizio - adessoMs() > 5 * 60_000L && esatte(getSystemService(AlarmManager::class.java))) {
                programma(this, treno)
                break
            }
            val c = controllo?.takeIf { it.diTreno(treno) } ?: ControlloAvvisi.da(memoria.getString(MEMORIA, null), treno).also { ultimo = null }
            controllo = c
            // Se il telefono si addormenta mentre si aspetta la rete, la sveglia di sistema lo riaccende.
            prenota(ATTESA_RETE_MS)
            val fresco = senzaErrori { withTimeoutOrNull(25_000) { Seguito.andamento(app.viaggiaTreno, treno) } }
            // Mentre si aspettava la rete il treno può essere cambiato (o si è smesso di seguirlo).
            if (app.dati.trenoSeguito(adessoMs())?.let(c::diTreno) != true) continue
            if (fresco != null) {
                ultimo = fresco
                app.ultimoSeguito = adessoMs() to fresco
            }
            val a = ultimo
            if (a != null) {
                val avvisi = c.controllaConCambio(app.viaggiaTreno, a, treno, adessoMs())
                if (app.dati.trenoSeguito(adessoMs())?.let(c::diTreno) != true) continue
                avvisi.forEach { avvisa(it, pianoB(it, treno, a)) }
                memoria.edit().putString(MEMORIA, c.salva()).apply()
            }
            if (fresco != null) {
                // Viaggio con cambio: sceso dal primo treno, si segue il seguente con le stesse scelte.
                val dopo = Seguito.trenoDopo(treno, fresco)
                val altro = dopo?.let { senzaErrori { app.viaggiaTreno.andamentoDelTratto(it) } }
                if (dopo != null && altro != null) {
                    app.diario.registra(fresco, treno.sigla, treno.sali, treno.scendi)
                    app.dati.segui(Seguito.seguente(treno, dopo, altro))
                    continue
                }
                if (Seguito.finito(treno, fresco, adessoMs())) {
                    concludi(app, treno, fresco)
                    return
                }
                Seguito.prolunga(treno, fresco)?.let(app.dati::segui)
                mostra(notifica(treno, Seguito.statoViaggio(treno, fresco), Seguito.avanzamento(treno, fresco)))
            }
            aspetta(quantoAspettare(treno, a))
        }
        fermati()
    }

    /** L'ultima notifica resta (arrivato o soppresso) per 30 minuti, ma non è più fissa. */
    private fun concludi(app: MioTrenoApp, treno: TrenoSeguito, a: Andamento) {
        app.diario.registra(a, treno.sigla, treno.sali, treno.scendi)
        app.dati.viaggioFinito(treno, adessoMs())
        memoria.edit().remove(MEMORIA).apply()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        mostra(notifica(treno, Seguito.statoViaggio(treno, a), Seguito.avanzamento(treno, a)))
        stopSelf()
    }

    private suspend fun <T> senzaErrori(blocco: suspend () -> T): T? = try {
        blocco()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null // rete assente: si riprova al giro dopo, la notifica resta com'era
    }

    /** Un minuto; cinque se la partenza è lontana; meno se c'è un avviso a orario prima. */
    private fun quantoAspettare(treno: TrenoSeguito, a: Andamento?): Long {
        val adesso = adessoMs()
        val partenza = a?.let { Seguito.partenzaStimata(it, treno.sali) } ?: treno.partenzaMs
        val normale = if (partenza != null && partenza - adesso > 70 * 60_000L) 5 * 60_000L else 60_000L
        val avviso = a?.let { AvvisiProgrammati.per(it, treno, adesso).firstOrNull() }?.let { it.quandoMs - adesso } ?: normale
        return minOf(normale, avviso).coerceAtLeast(5_000L)
    }

    /** Aspetta [ms], o meno se arriva una richiesta; se il telefono dorme lo riaccende la sveglia di sistema. */
    private suspend fun aspetta(ms: Long) {
        val am = getSystemService(AlarmManager::class.java)
        prenota(ms)
        lasciaDormire()
        // La sveglia di sistema fa partire il giro; il timer è di riserva, un po' dopo, così il giro è uno solo.
        withTimeoutOrNull(if (esatte(am)) ms + 10_000L else ms) { giro.receive() }
        am.cancel(intentoGiro(this))
    }

    /** La sveglia di sistema del prossimo giro, fra [ms]. */
    private fun prenota(ms: Long) {
        val am = getSystemService(AlarmManager::class.java) ?: return
        val quando = adessoMs() + ms
        runCatching {
            if (esatte(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, intentoGiro(this))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, intentoGiro(this))
        }
    }

    override fun onDestroy() {
        attivo = false
        getSystemService(AlarmManager::class.java)?.cancel(intentoGiro(this))
        lasciaDormire()
        ambito.cancel()
        super.onDestroy()
    }

    private fun fermati() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Un avviso che suona una volta: cambio di binario, ritardo che cresce, soppressione. */
    private fun avvisa(avviso: AvvisoSeguito, pianoB: String?) {
        if (avviso.tipo == TipoAvvisoSeguito.SVEGLIA) {
            // «Sveglia prima di scendere»: suona come una sveglia, anche se dormi. È una scelta fatta per questo treno:
            // vale anche con gli avvisi spenti.
            SvegliaAndroid.allarme(this, avviso.titolo, avviso.testo)
            return
        }
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return
        val locali = (application as MioTrenoApp).locali
        // «Avvisi su questo dispositivo» spento: nessun avviso qui (la notifica fissa resta).
        if (!locali.avvisi) return
        val apri = PendingIntent.getActivity(
            this, if (pianoB == null) 2 else 40,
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
            // «Avvisa chi ti aspetta»: apre la scelta di chi e con quale app, con il messaggio già scritto. Da solo non parte niente.
            .apply { avviso.messaggio?.let { addAction(0, Testi.t(Chiave.AVVISA_CHI_ASPETTA), manda(it)) } }
            .build()
        runCatching { NotificationManagerCompat.from(this).notify(ID_AVVISO + avviso.tipo.ordinal, n) }
    }

    private fun manda(messaggio: String): PendingIntent = PendingIntent.getActivity(
        this, 41, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, messaggio), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Con «Piano B» acceso, l'avviso di un treno soppresso o molto in ritardo apre le alternative. */
    private fun pianoB(avviso: AvvisoSeguito, treno: TrenoSeguito, a: Andamento): String? {
        if (!(application as MioTrenoApp).dati.attiva(Funzione.PIANO_B)) return null
        if (avviso.tipo !in setOf(TipoAvvisoSeguito.SOPPRESSO, TipoAvvisoSeguito.FERMATA, TipoAvvisoSeguito.RITARDO)) return null
        return SchedaPianoB.indirizzo(treno, a)?.let { MainActivity.APRI_PIANO_B + it }
    }

    private fun mostra(n: Notification) {
        ultimaNotifica = n
        if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            runCatching { NotificationManagerCompat.from(this).notify(ID_NOTIFICA, n) }
        }
    }

    /** Come nella tavola: «FR 9518 · +6 min · scendi tra 4 fermate», «Prossima: Bologna C. 19:55 · arrivo 22:11, bin. 17». */
    private fun notifica(treno: TrenoSeguito, stato: StatoViaggio?, fermate: Pair<Int, Int>?): Notification {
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
        val concluso = stato?.concluso == true && treno.seguenti.isEmpty()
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
                    if (evidenza && stato != null) putString(EXTRA_TESTO_BREVE, if (stato.ritardo != 0) TestoRitardo.numero(stato.ritardo) else treno.sigla)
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
        private const val ID_INVITO = 9700
        private const val MEMORIA = "avvisi"

        /** Il servizio sta girando in questo processo. */
        @Volatile
        private var attivo = false

        /** Una richiesta di fare subito il giro (la sveglia di sistema, «Aggiorna» nella notifica). */
        private val giro = Channel<Unit>(Channel.CONFLATED)

        private var tieniSveglio: PowerManager.WakeLock? = null

        private fun lasciaDormire() {
            tieniSveglio?.takeIf { it.isHeld }?.let { runCatching { it.release() } }
        }

        private fun intentoGiro(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 21, Intent(context, RicevitoreSegui::class.java).setAction(AZIONE_GIRO),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        const val AZIONE_GIRO = "it.miotreno.app.GIRO_SEGUITO"

        private fun esatte(am: AlarmManager): Boolean = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()

        /** Quanto si aspetta la rete prima che la sveglia di sistema faccia ripartire il giro. */
        private const val ATTESA_RETE_MS = 60_000L

        private fun tieniAcceso(context: Context) {
            val blocco = tieniSveglio ?: context.applicationContext.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MioTreno:segui").apply { setReferenceCounted(false) }.also { tieniSveglio = it }
            blocco.acquire(40_000L)
        }

        /** La sveglia di sistema: il telefono resta acceso il tempo di un giro. */
        fun svegliato(context: Context) {
            if (!attivo && (context.applicationContext as MioTrenoApp).dati.trenoSeguito(adessoMs()) == null) return
            tieniAcceso(context)
            if (attivo) giro.trySend(Unit) else riprendi(context)
        }

        /** Riprende il treno seguito se il servizio non gira: all'apertura dell'app, dopo un riavvio o un aggiornamento. */
        fun riprendi(context: Context) {
            if (attivo) return
            val treno = (context.applicationContext as MioTrenoApp).dati.trenoSeguito(adessoMs()) ?: return
            programmaDaLontano(context, treno)
        }

        /** Android non ha lasciato partire il servizio: una notifica per farlo ripartire aprendo l'app. */
        private fun invita(context: Context, treno: TrenoSeguito) {
            creaCanale(context)
            val apri = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).putExtra(MainActivity.APRI, MainActivity.APRI_IN_VIAGGIO)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, CANALE_AVVISI)
                .setSmallIcon(R.drawable.ic_notifica)
                .setContentTitle(Testi.t(Chiave.SEGUI_TOCCA, treno.sigla))
                .setContentText(Testi.t(Chiave.SEGUI_TOCCA_SOTTO))
                .setStyle(NotificationCompat.BigTextStyle().bigText(Testi.t(Chiave.SEGUI_TOCCA_SOTTO)))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(apri)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(ID_INVITO, n) }
        }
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

        /** Quante volte di fila il servizio non è potuto ripartire da solo. */
        private const val RIPROVE = "riprove"

        /** La sveglia che fa partire il servizio. */
        private fun intentoInizio(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 20, Intent(context, RicevitoreSegui::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun avvia(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ServizioSegui::class.java))
        }

        /** Oltre, una notifica fissa fino alla partenza e una richiesta ogni cinque minuti sono troppo. */
        private const val LONTANO_MS = 2 * 3_600_000L

        /** Quanto prima della partenza compare la notifica. */
        private const val PRIMA_MS = 30 * 60_000L

        /** Quando comincia il servizio: mezz'ora prima della partenza, più il tempo a piedi. Null se non si sa quando parte. */
        private fun inizioMs(treno: TrenoSeguito): Long? {
            val piedi = if (treno.opzioni.uscire) (treno.minutiAPiedi ?: 0) + ControlloAvvisi.MARGINE_USCITA else 0
            return treno.partenzaMs?.let { it - PRIMA_MS - piedi * 60_000L }
        }

        /**
         * Inizia a seguire: subito se manca poco alla partenza, altrimenti una sveglia esatta fa partire il servizio
         * 30 minuti prima (più il tempo a piedi se c'è «Quando devo uscire»). Senza il permesso delle sveglie esatte parte
         * subito; se però mancano ore, una sveglia inesatta chiede con una notifica di farlo partire.
         */
        fun programma(context: Context, treno: TrenoSeguito) {
            val am = context.getSystemService(AlarmManager::class.java)
            val intento = intentoInizio(context)
            am?.cancel(intento)
            val inizio = inizioMs(treno)
            if (inizio == null || inizio <= adessoMs() + 60_000L || am == null) {
                avvia(context)
                return
            }
            if (!esatte(am)) {
                // Mezz'ora di margine: quella inesatta può arrivare tardi.
                val presto = inizio - 30 * 60_000L
                if (presto - adessoMs() < LONTANO_MS) avvia(context) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, presto, intento)
                return
            }
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, inizio, intento) }.onFailure { avvia(context) }
        }

        /**
         * Come [programma], ma con l'app chiusa (il treno arriva dall'orologio, o il telefono si è riavviato): Android può
         * non lasciar partire subito il servizio, una sveglia esatta sì. Se non si può nemmeno quella, lo dice una notifica.
         */
        fun programmaDaLontano(context: Context, treno: TrenoSeguito) {
            if (runCatching { programma(context, treno) }.isSuccess) return
            val am = context.getSystemService(AlarmManager::class.java)
            val intento = intentoInizio(context)
            val messa = am != null && esatte(am) && runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, adessoMs() + 5_000L, intento) }.isSuccess
            if (!messa) invita(context, treno)
        }

        fun ferma(context: Context) {
            context.getSystemService(AlarmManager::class.java)?.cancel(intentoInizio(context))
            // Arrivati, la notifica non è più del servizio: da sola resterebbe mezz'ora.
            NotificationManagerCompat.from(context).cancel(ID_NOTIFICA)
            runCatching { context.startService(Intent(context, ServizioSegui::class.java).setAction(AZIONE_FERMA)) }
        }
    }
}

/**
 * Le sveglie di [ServizioSegui] (30 minuti prima della partenza, e quella di ogni giro) e la ripresa dopo che il telefono
 * si è riavviato o l'app si è aggiornata.
 */
class RicevitoreSegui : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        LinguaApp.applica(context)
        ServizioSegui.svegliato(context)
    }
}
