package it.miotreno.app.abbonamento

import it.miotreno.app.MioTrenoApp
import it.miotreno.app.promemoria.Promemoria
import it.miotreno.core.schermate.Abbonamenti
import it.miotreno.core.tempo.adessoMs

/** I promemoria dell'indennizzo e del 730: seguono gli abbonamenti e gli interruttori, anche senza aprire le schermate. */
object PromemoriaAbbonamenti {
    private const val BONUS = 10
    private const val SPESE_730 = 11

    fun aggiorna(app: MioTrenoApp) {
        for (p in Abbonamenti.promemoria(app.dati, app.dati.abbonamenti(), adessoMs())) {
            val id = if (p.nome == "bonus") BONUS else SPESE_730
            val quando = p.quandoMs
            if (quando == null) Promemoria.annulla(app, id) else Promemoria.programma(app, quando, id, p.titolo, p.testo, p.apri)
        }
    }
}
