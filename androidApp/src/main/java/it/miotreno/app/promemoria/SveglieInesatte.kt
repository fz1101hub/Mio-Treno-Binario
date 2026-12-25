package it.miotreno.app.promemoria

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import it.miotreno.core.tempo.adessoMs

/**
 * Le sveglie di sistema dei promemoria. Da Android 12, senza il permesso delle sveglie esatte, possono arrivare fino a
 * un'ora dopo (prima di Android 12 l'attesa non ha un limite, ma l'esatta non chiede permessi e si usa sempre). Intanto
 * l'app può ripartire (la apri, si aggiorna un widget) e programmare la volta dopo: quella in ritardo andrebbe persa.
 * Qui si ricorda l'ora di ognuna, e quella scaduta e non ancora arrivata parte subito.
 */
object SveglieInesatte {
    private const val PREFERENZE = "sveglie"

    /** Oltre, il promemoria non serve più (il telefono è rimasto spento a lungo). */
    private const val MASSIMO_RITARDO = 3 * 3_600_000L

    private fun preferenze(context: Context) = context.getSharedPreferences(PREFERENZE, Context.MODE_PRIVATE)

    /** Mette [intento] a [quandoMs]: all'ora giusta, se Android lo permette. */
    fun metti(context: Context, nome: String, quandoMs: Long, intento: PendingIntent) {
        val allarmi = context.getSystemService(AlarmManager::class.java) ?: return
        val adesso = adessoMs()
        val scaduta = scaduta(context, nome, adesso)
        if (!scaduta) preferenze(context).edit().putLong(nome, quandoMs).apply()
        // Mezzo minuto: se il processo è ripartito proprio per quella sveglia, chi la riceve ha il tempo di finire.
        val quando = if (scaduta) adesso + 30_000L else quandoMs
        val puo = (Build.VERSION.SDK_INT < 31 || allarmi.canScheduleExactAlarms())
        val messa = puo && runCatching { allarmi.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, intento) }.isSuccess
        if (!messa) allarmi.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, intento)
    }

    /** C'è già una sveglia [nome] più vicina di [quandoMs] (un secondo tentativo): ripartendo il processo non va spostata. */
    fun primaDi(context: Context, nome: String, quandoMs: Long): Long? =
        preferenze(context).getLong(nome, 0L).takeIf { it > adessoMs() && it < quandoMs }

    private fun scaduta(context: Context, nome: String, adesso: Long): Boolean =
        preferenze(context).getLong(nome, 0L) in (adesso - MASSIMO_RITARDO)..adesso

    /**
     * Non c'è una prossima volta: si toglie [intento], ma se una sveglia è scaduta e non ancora arrivata la si lascia
     * arrivare (chi la riceve controlla da sé se serve ancora).
     */
    fun nessuna(context: Context, nome: String, intento: PendingIntent) {
        if (scaduta(context, nome, adessoMs())) metti(context, nome, adessoMs(), intento) else togli(context, nome, intento)
    }

    /** La sveglia [nome] è arrivata: la prossima si può programmare. */
    fun arrivata(context: Context, nome: String) = preferenze(context).edit().remove(nome).apply()

    fun togli(context: Context, nome: String, intento: PendingIntent) {
        arrivata(context, nome)
        context.getSystemService(AlarmManager::class.java)?.cancel(intento)
    }
}
