package it.miotreno.core.seguito

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.Francia
import it.miotreno.core.fonti.Italo
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.tempo.OraRoma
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
        dati.dimenticaFinito(adessoMs)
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
            // Italo e SNCF rispondono sempre con il treno di oggi: quello di ieri non si sa più com'è andato, e non si scrive.
            val diOggi = treno.codiceOrigine == Italo.ORIGINE || treno.codiceOrigine == Francia.ORIGINE
            if (!diOggi || OraRoma.stessoGiorno(a.dataPartenzaMs, treno.dataPartenzaMs)) diario.registra(a, treno.sigla, treno.sali, treno.scendi)
            if (iSeguenti(viaggiaTreno, dati, diario, treno)) return true
        }
        dati.smettiDiSeguire()
        return true
    }

    /** I treni presi dopo un cambio: quelli finiti vanno nel diario anche loro; se uno è ancora in viaggio si segue quello, e la risposta è vero. */
    private suspend fun iSeguenti(viaggiaTreno: ViaggiaTreno, dati: DatiUtente, diario: DiarioViaggi, primo: TrenoSeguito): Boolean {
        var treno = primo
        while (true) {
            val dopo = treno.seguenti.firstOrNull() ?: return false
            val b = try {
                viaggiaTreno.andamentoDelTratto(dopo)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: return false
            treno = Seguito.seguente(treno, dopo, b)
            if (!b.soppresso && !Seguito.sceso(b, treno)) {
                dati.segui(treno)
                return true
            }
            diario.registra(b, treno.sigla, treno.sali, treno.scendi)
        }
    }
}
