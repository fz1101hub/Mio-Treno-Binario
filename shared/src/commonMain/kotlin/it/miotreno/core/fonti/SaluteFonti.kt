package it.miotreno.core.fonti

import it.miotreno.core.tempo.adessoMs
import kotlin.concurrent.Volatile

/** Com'è andata l'ultima richiesta a ogni fonte, da quando l'app è aperta: lo dice la schermata Fonti dei dati. */
object SaluteFonti {
    const val VIAGGIATRENO = "ViaggiaTreno"
    const val LEFRECCE = "lefrecce.it"
    const val ITALO = "Italo in Viaggio"
    const val RFI = "RFI Infomobilità"
    const val MINISTERO = "Ministero dei Trasporti"

    private class Esito(val riuscita: Boolean, val quandoMs: Long)

    @Volatile
    private var esiti: Map<String, Esito> = emptyMap()

    fun segna(fonte: String, riuscita: Boolean) {
        esiti = esiti + (fonte to Esito(riuscita, adessoMs()))
    }

    /** Vero o falso com'è andata l'ultima volta; null se non si è ancora chiesto niente, o è passato troppo tempo per dirlo. */
    fun risponde(fonte: String): Boolean? = esiti[fonte]?.takeIf { adessoMs() - it.quandoMs < VALIDITA_MS }?.riuscita

    private const val VALIDITA_MS = 30 * 60_000L
}
