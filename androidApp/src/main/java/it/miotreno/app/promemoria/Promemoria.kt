package it.miotreno.app.promemoria

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.R
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import org.json.JSONObject
import java.util.Locale

/**
 * Un promemoria semplice: una notifica a un'ora data (esatta se Android lo permette, senza chiederlo). Android cancella le
 * sveglie quando il telefono si riavvia: ogni promemoria resta scritto in un file di preferenze e si rimette.
 */
object Promemoria {
    private const val CANALE = "promemoria"
    private const val PREFERENZE = "promemoria"
    private const val TITOLO = "titolo"
    private const val TESTO = "testo"
    private const val ID = "id"
    private const val DOVE = "dove"
    private const val QUANDO = "quando"
    const val ID_CAMBIO = 60

    private fun preferenze(context: Context) = context.getSharedPreferences(PREFERENZE, Context.MODE_PRIVATE)

    private fun intento(context: Context, id: Int): PendingIntent = PendingIntent.getBroadcast(
        context, 1000 + id, Intent(context, RicevitorePromemoria::class.java).putExtra(ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** [apri]: la schermata che si apre toccando la notifica (MainActivity.APRI). */
    fun programma(context: Context, istanteMs: Long, id: Int, titolo: String, testo: String, apri: String? = null) {
        val scritto = JSONObject().put(QUANDO, istanteMs).put(TITOLO, titolo).put(TESTO, testo).put(DOVE, apri.orEmpty()).toString()
        preferenze(context).edit().putString(id.toString(), scritto).apply()
        context.getSystemService(AlarmManager::class.java)?.let { metti(it, istanteMs, intento(context, id)) }
    }

    private fun metti(allarmi: AlarmManager, quando: Long, intento: PendingIntent) {
        val esatta = (Build.VERSION.SDK_INT < 31 || allarmi.canScheduleExactAlarms()) &&
            runCatching { allarmi.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, intento) }.isSuccess
        if (!esatta) allarmi.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, intento)
    }

    fun annulla(context: Context, id: Int) {
        preferenze(context).edit().remove(id.toString()).apply()
        context.getSystemService(AlarmManager::class.java)?.cancel(intento(context, id))
    }

    fun annullaTutti(context: Context) = preferenze(context).all.keys.mapNotNull { it.toIntOrNull() }.forEach { annulla(context, it) }

    /** Rimette le sveglie dopo un riavvio o un arresto dell'app; quelle scadute intanto partono subito. */
    fun ripristina(context: Context) {
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        for ((chiave, valore) in preferenze(context).all) {
            val id = chiave.toIntOrNull() ?: continue
            val quando = runCatching { JSONObject(valore as String).getLong(QUANDO) }.getOrNull() ?: continue
            // Subito, prima che chi lo ha programmato passi alla volta dopo e ne cambi il testo.
            if (quando <= adessoMs()) arrivato(context, id) else metti(allarmi, quando, intento(context, id))
        }
    }

    /** Con [silenziosa] arriva senza suono (ore di silenzio). */
    fun mostra(context: Context, id: Int, titolo: String, testo: String, dove: String? = null, silenziosa: Boolean = false) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val gestore = context.getSystemService(NotificationManager::class.java) ?: return
        gestore.createNotificationChannel(
            NotificationChannel(CANALE, Testi.t(Chiave.PROMEMORIA_CANALE), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val apri = PendingIntent.getActivity(
            context, 2000 + id, Intent(context, MainActivity::class.java).putExtra(MainActivity.APRI, dove).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CANALE)
            .setSmallIcon(R.drawable.ic_notifica)
            .setContentTitle(titolo)
            .setContentText(testo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(testo))
            .setSilent(silenziosa)
            .setAutoCancel(true)
            .setContentIntent(apri)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(2000 + id, n) }
    }

    internal fun arrivato(context: Context, id: Int) {
        val scritto = preferenze(context).getString(id.toString(), null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        preferenze(context).edit().remove(id.toString()).apply()
        val silenzio = (context.applicationContext as MioTrenoApp).locali.inSilenzio(adessoMs())
        mostra(context, id, scritto.optString(TITOLO), scritto.optString(TESTO), scritto.optString(DOVE).ifEmpty { null }, silenziosa = silenzio)
    }

    const val CHIAVE_ID = ID
}

/** La sveglia di un promemoria, o il riavvio del telefono (che le cancella tutte). */
class RicevitorePromemoria : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.hasExtra(Promemoria.CHIAVE_ID)) {
            Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
            Promemoria.arrivato(context, intent.getIntExtra(Promemoria.CHIAVE_ID, 0))
        } else {
            Promemoria.ripristina(context)
        }
    }
}
