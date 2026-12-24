package it.miotreno.app.scorciatoie

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import it.miotreno.app.MainActivity
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.R
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import java.util.Locale

/** Una scorciatoia dell'icona: nome mostrato e schermata da aprire. */
data class Scorciatoia(val id: String, val nome: String, val apri: String)

/**
 * Le scorciatoie che compaiono tenendo premuta l'icona (tavola M3-Assistente): la prima tratta nel verso del momento,
 * il ritorno, i treni seguiti e le partenze dalla stazione aperta per ultima.
 */
object Scorciatoie {
    fun elenco(tratta: Tratta?, stazione: Stazione?, adessoMs: Long, girare: Boolean): List<Scorciatoia> = buildList {
        if (tratta != null) {
            val prima = tratta.versoDelMomento(adessoMs, girare)
            val ritornoPrima = prima.id != tratta.id
            val andata = Scorciatoia("andata", tratta.nomeBreve, MainActivity.APRI_TRATTA + tratta.id)
            val ritorno = Scorciatoia("ritorno", tratta.ritorno().nomeBreve, MainActivity.APRI_RITORNO + tratta.id)
            addAll(if (ritornoPrima) listOf(ritorno, andata) else listOf(andata, ritorno))
        }
        add(Scorciatoia("seguiti", Testi.t(Chiave.TRENI_SEGUITI), MainActivity.APRI_IN_VIAGGIO))
        val s = stazione ?: tratta?.da
        if (s != null) add(Scorciatoia("partenze", Testi.t(Chiave.SCORCIATOIA_PARTENZE, s.nomeBello), MainActivity.APRI_STAZIONE + s.codice + "|" + s.nome))
    }

    fun aggiorna(app: MioTrenoApp) {
        runCatching {
            Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
            val dati = app.dati
            val massimo = ShortcutManagerCompat.getMaxShortcutCountPerActivity(app).coerceAtMost(4)
            val elenco = elenco(dati.tratte().firstOrNull(), dati.ultimaStazione, adessoMs(), dati.ritornoDalle13).take(massimo)
            ShortcutManagerCompat.setDynamicShortcuts(
                app,
                elenco.mapIndexed { i, s ->
                    ShortcutInfoCompat.Builder(app, s.id)
                        .setShortLabel(s.nome)
                        .setLongLabel(s.nome)
                        .setRank(i)
                        .setIcon(IconCompat.createWithResource(app, R.drawable.ic_scorciatoia))
                        .setIntent(
                            Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                                .putExtra(MainActivity.APRI, s.apri)
                                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        )
                        .build()
                },
            )
        }
    }

    /** Alle 13 (e la notte alle 4) l'ordine cambia: due sveglie leggere, che non accendono il telefono. */
    fun programma(context: Context) {
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        val d = OraRoma.daEpoch(adessoMs())
        for (ora in listOf(4, Tratta.ORA_RITORNO)) {
            var quando = OraRoma.aEpoch(d.anno, d.mese, d.giorno, ora, 1)
            if (quando <= adessoMs()) quando += AlarmManager.INTERVAL_DAY
            val intento = PendingIntent.getBroadcast(
                context, 40 + ora, Intent(context, RicevitoreScorciatoie::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            allarmi.setInexactRepeating(AlarmManager.RTC, quando, AlarmManager.INTERVAL_DAY, intento)
        }
    }
}

class RicevitoreScorciatoie : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MioTrenoApp
        Scorciatoie.aggiorna(app)
        if (intent.action != null) Scorciatoie.programma(app)
    }
}
