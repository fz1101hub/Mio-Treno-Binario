package it.miotreno.core.seguito

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.Francia
import it.miotreno.core.fonti.Italo
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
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
            when (iSeguenti(viaggiaTreno, dati, diario, treno, adessoMs)) {
                Dopo.FINITI -> Unit
                Dopo.CAMBIATO -> return true
                // Il primo è già nel diario: riscritto domani resta uno.
                Dopo.RIPROVA -> return false
            }
        }
        dati.smettiDiSeguire()
        return true
    }

    private enum class Dopo { FINITI, CAMBIATO, RIPROVA }

    /**
     * I treni presi dopo un cambio: quelli finiti vanno nel diario anche loro; se uno è ancora in viaggio si segue quello. Fra una richiesta e l'altra se ne
     * può essere seguito un altro: allora non si tocca niente.
     */
    private suspend fun iSeguenti(viaggiaTreno: ViaggiaTreno, dati: DatiUtente, diario: DiarioViaggi, primo: TrenoSeguito, adessoMs: Long): Dopo {
        var treno = primo
        while (true) {
            val dopo = treno.seguenti.firstOrNull() ?: return Dopo.FINITI
            val b = try {
                // Quello di ieri è già arrivato: si chiede proprio la corsa di quel giorno. Se era partita prima di mezzanotte la trova l'altra ricerca.
                viaggiaTreno.andamentoDelGiorno(
                    dopo.sigla.substringBeforeLast(' ', ""), dopo.numero, dopo.partenzaMs, dopo.sali?.let { Stazione(it, "") }, OraRoma.oraMinuti(dopo.partenzaMs),
                ) ?: viaggiaTreno.andamentoDelTratto(dopo)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return if (dati.seguitoScaduto(adessoMs) == primo) Dopo.RIPROVA else Dopo.CAMBIATO
            }
            if (dati.seguitoScaduto(adessoMs) != primo) return Dopo.CAMBIATO
            if (b == null) return Dopo.FINITI
            treno = Seguito.seguente(treno, dopo, b)
            if (!b.soppresso && !Seguito.sceso(b, treno)) {
                dati.segui(treno)
                return Dopo.CAMBIATO
            }
            diario.registra(b, treno.sigla, treno.sali, treno.scendi)
        }
    }
}
