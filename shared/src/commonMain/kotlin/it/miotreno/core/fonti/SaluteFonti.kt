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
    const val MONITOR = "RFI Monitor Arrivi e Partenze"
    const val MINISTERO = "Ministero dei Trasporti"

    private class Esito(val riuscita: Boolean, val quandoMs: Long)

    @Volatile
    private var esiti: Map<String, Esito> = emptyMap()

    /** L'ultima volta che una fonte ha risposto, anche se dopo una richiesta non è andata. */
    @Volatile
    private var riuscite: Map<String, Long> = emptyMap()

    fun segna(fonte: String, riuscita: Boolean) {
        val ora = adessoMs()
        esiti = esiti + (fonte to Esito(riuscita, ora))
        if (riuscita) riuscite = riuscite + (fonte to ora)
    }

    /** Vero o falso com'è andata l'ultima volta; null se non si è ancora chiesto niente, o è passato troppo tempo per dirlo. */
    fun risponde(fonte: String): Boolean? = esiti[fonte]?.takeIf { adessoMs() - it.quandoMs < VALIDITA_MS }?.riuscita

    /** Vero se almeno una delle due fonti dei treni ha risposto: se no quello che si vede è solo l'orario sul telefono. */
    val dalVivo: Boolean get() = risponde(VIAGGIATRENO) != false || risponde(LEFRECCE) != false

    /**
     * Falso se per i dati arrivati alle [quandoMs] non hanno risposto né ViaggiaTreno né il monitor di RFI: gli orari sono di oggi
     * (lefrecce.it), ma i ritardi non si sanno. Basta una risposta: su venti treni chiesti insieme uno che non arriva non vuol dire niente.
     */
    fun conRitardi(quandoMs: Long): Boolean =
        risponde(VIAGGIATRENO) != false || listOf(VIAGGIATRENO, MONITOR).any { f -> riuscite[f].let { it != null && it >= quandoMs - POCO_MS } }

    /** I dati arrivati alle [quandoMs] sono tutti dal vivo. */
    fun vivi(quandoMs: Long): Boolean = dalVivo && conRitardi(quandoMs)

    /**
     * «Tempo reale · aggiornati alle 8:12»; «Ritardi non disponibili · orari delle 8:12» se nessuno sa i ritardi; «Senza tempo reale · solo
     * orario, 8:12» quando manca la rete.
     */
    fun aggiornati(quandoMs: Long, breve: Boolean): String = Testi.t(
        if (!dalVivo) Chiave.SOLO_ORARIO_ALLE else if (!conRitardi(quandoMs)) Chiave.SENZA_RITARDI_ALLE else if (breve) Chiave.TEMPO_REALE_BREVE else Chiave.TEMPO_REALE_ALLE,
        OraRoma.oraMinuti(quandoMs),
    )

    /** Come appena aperta l'app; per i test. */
    internal fun azzera() {
        esiti = emptyMap()
        riuscite = emptyMap()
    }

    private const val POCO_MS = 30_000L
    private const val VALIDITA_MS = 30 * 60_000L
}
