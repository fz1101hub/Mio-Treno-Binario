package it.miotreno.core.fonti

import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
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

    /** Vero se almeno una delle due fonti dei treni ha risposto: se no quello che si vede è solo l'orario sul telefono. */
    val dalVivo: Boolean get() = risponde(VIAGGIATRENO) != false || risponde(LEFRECCE) != false

    /** «Tempo reale · aggiornati alle 8:12», o «Senza tempo reale · solo orario, 8:12» quando manca la rete. */
    fun aggiornati(quandoMs: Long, breve: Boolean): String = Testi.t(
        if (!dalVivo) Chiave.SOLO_ORARIO_ALLE else if (breve) Chiave.TEMPO_REALE_BREVE else Chiave.TEMPO_REALE_ALLE, OraRoma.oraMinuti(quandoMs),
    )

    private const val VALIDITA_MS = 30 * 60_000L
}
