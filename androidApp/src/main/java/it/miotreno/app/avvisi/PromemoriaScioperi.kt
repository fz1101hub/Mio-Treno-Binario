package it.miotreno.app.avvisi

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
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.schermate.Avvisi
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
    const val NOME = "scioperi"
    private const val CANALE = "scioperi"
    private const val ID_NOTIFICA = 734

    fun aggiorna(context: Context) {
        val app = context.applicationContext as MioTrenoApp
        if (app.dati.promemoriaScioperi) programma(context) else cancella(context)
    }

    fun programma(context: Context) {
        val prossimo = prossimo(adessoMs())
        // Se il processo riparte mentre si aspetta un secondo tentativo, quello resta.
        SveglieInesatte.metti(context, NOME, SveglieInesatte.primaDi(context, NOME, prossimo) ?: prossimo, intento(context))
    }

    fun cancella(context: Context) {
        SveglieInesatte.togli(context, NOME, intento(context))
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

    /** Fra mezz'ora, se il Ministero non ha risposto: fino alle 22, poi lo sciopero di domani non si può più dire. */
    fun riprova(context: Context): Boolean {
        val quando = adessoMs() + 30 * 60_000L
        if (OraRoma.daEpoch(quando).ora !in 18..21) return false
        SveglieInesatte.metti(context, NOME, quando, intento(context))
        return true
    }

    /** False se il calendario non si è potuto leggere e non se ne ha uno di prima. */
    suspend fun controlla(context: Context): Boolean {
        Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
        val app = context.applicationContext as MioTrenoApp
        if (!app.dati.promemoriaScioperi) return true
        val letto = withTimeoutOrNull(9_000) { app.aggiornaScioperi(forza = true) } == true
        if (!letto && !app.scioperiLetti) return false
        val tratte = app.dati.tratte()
        val domani = Scioperi.domani(app.scioperi.value, adessoMs()).filter { Avvisi.toccaLeTratte(it, tratte) }
        if (domani.isEmpty() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return true
        val gestore = context.getSystemService(NotificationManager::class.java) ?: return true
        gestore.createNotificationChannel(
            NotificationChannel(CANALE, Testi.t(Chiave.CANALE_SCIOPERI), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val primo = domani.first()
        val testo = listOfNotNull(Scioperi.periodo(primo), primo.titolo).joinToString(" · ")
        val apri = PendingIntent.getActivity(
            context, 8, Intent(context, MainActivity::class.java).putExtra(MainActivity.APRI, "avvisi").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(Testi.t(Chiave.SCIOPERO_DOMANI))
            .setContentText(testo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(testo))
            .setSilent(app.locali.inSilenzio(adessoMs()))
            .setAutoCancel(true)
            .setContentIntent(apri)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID_NOTIFICA, n) }
        return true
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
        SveglieInesatte.arrivata(context, PromemoriaScioperi.NOME)
        val inAttesa = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            var fatto = false
            try {
                fatto = PromemoriaScioperi.controlla(context)
            } finally {
                if (fatto || !PromemoriaScioperi.riprova(context)) PromemoriaScioperi.programma(context)
                inAttesa.finish()
            }
        }
    }
}
