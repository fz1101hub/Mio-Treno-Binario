package it.miotreno.core.seguito

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.viaggi.DiarioViaggi
import kotlinx.coroutines.CancellationException

/**
 * Il treno seguito fino in fondo senza che l'app girasse più (iOS non l'ha svegliata, Android ha chiuso il servizio): alla
 * riapertura è già scaduto, ma il viaggio va scritto lo stesso nel diario.
 */
object SeguitoScaduto {
    /** Dopo, ViaggiaTreno non ricorda più quella corsa. */
    private const val MASSIMO_MS = 3 * 86_400_000L

    /** Vero se il treno scaduto non c'è più (scritto nel diario, o troppo vecchio); falso se senza rete si riproverà. */
    @Throws(Exception::class)
    suspend fun registra(viaggiaTreno: ViaggiaTreno, dati: DatiUtente, diario: DiarioViaggi, adessoMs: Long): Boolean {
        val treno = dati.seguitoScaduto(adessoMs) ?: return true
        if (adessoMs - treno.dataPartenzaMs < MASSIMO_MS) {
            val a = try {
                viaggiaTreno.andamento(treno.codiceOrigine, treno.numero, treno.dataPartenzaMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return false
            }
            // Mentre si aspettava se ne può essere seguito un altro.
            if (dati.seguitoScaduto(adessoMs) != treno) return true
            diario.registra(a, treno.sigla, treno.sali, treno.scendi)
        }
        dati.smettiDiSeguire()
        return true
    }
}
