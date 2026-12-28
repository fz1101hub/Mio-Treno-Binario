package it.miotreno.core.schermate

import it.miotreno.core.fonti.Francia
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.orario.TrenoFrancia
import it.miotreno.core.orario.TreniFrancia
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

// «Francia e Riviera» in «Treni all'estero», uguale su Android e iPhone.

/** Una scheda della tavola: «TER 86014 · bin. 2 / Ventimiglia 17:41 → Monaco 18:07 / Lavori… / 0′ in orario». */
data class RigaFrancia(
    val chiave: String,
    val treno: String,
    val binario: String?,
    val tragitto: String,
    /** «Trenitalia France · prima fermata in Francia: Modane», o le fermate dopo: «Nice Ville 18:31 · Grasse 19:26». */
    val nota: String,
    /** L'avviso di SNCF sul treno. */
    val avviso: String?,
    /** null = non si sa. */
    val ritardo: Int?,
    val soppresso: Boolean,
    /** Per aprire il dettaglio del treno. */
    val soluzione: Soluzione,
)

object SchedaFrancia {
    private const val LUNGHI = 2
    private const val RIVIERA = 3

    /** Quante schede si vedono subito; «Successivi» ne aggiunge altrettante. */
    const val PER_VOLTA = LUNGHI + RIVIERA

    /** Le fermate della Riviera da dire dopo quella mostrata: Nizza e Cannes, più il capolinea. */
    private val NOTE = setOf("NC000556", "fr:87757625")

    /**
     * Le schede con il solo orario, da mostrare subito; [quante] volte l'elenco di base. Quelle già in [prima] restano
     * com'erano, con il loro ritardo. Vuoto se l'orario non ha questi treni.
     */
    @Throws(Exception::class)
    suspend fun programmate(versoItalia: Boolean, quante: Int, prima: List<RigaFrancia>, adessoMs: Long): List<RigaFrancia> = withContext(Dispatchers.Default) {
        treni(versoItalia, quante, adessoMs).filter { it.lungo || it.parteMs >= adessoMs }.take(massimo(quante)).map { riga(it, null, false, null, adessoMs) }
            .map { nuova -> prima.firstOrNull { it.chiave == nuova.chiave } ?: nuova }
    }

    /** Le schede con ritardi, binari e avvisi di adesso; una fonte che non risponde lascia il solo orario. */
    @Throws(Exception::class)
    suspend fun carica(viaggiaTreno: ViaggiaTreno, versoItalia: Boolean, quante: Int, adessoMs: Long): List<RigaFrancia> = coroutineScope {
        val treni = withContext(Dispatchers.Default) { treni(versoItalia, quante, adessoMs) }
        val francia = viaggiaTreno.francia
        val avvisi = async { if (treni.isEmpty()) emptyMap() else francia?.avvisi().orEmpty() }
        val righe = treni.map { t ->
            async {
                if (t.corsa.pack == Francia.PACK) {
                    val stato = francia?.stato(t.corsa, adessoMs)
                    t to riga(t, stato?.andamento, stato?.vivo == true, avvisi.await()[t.corsa.numero]?.testo(Testi.lingua.codice), adessoMs)
                } else {
                    val a = daViaggiaTreno(viaggiaTreno, t)
                    // Prima della partenza ViaggiaTreno dice zero anche quando non lo sa.
                    t to riga(t, a, a?.ritardoNoto == true, null, adessoMs)
                }
            }
        }.awaitAll()
        // I TER già partiti si tolgono; quelli in ritardo si possono ancora prendere.
        righe.filter { (t, r) -> t.lungo || partenzaPrevista(t.parteMs, r.ritardo) >= adessoMs - 60_000L && (r.ritardo != null || t.parteMs >= adessoMs) }
            .map { it.second }.take(massimo(quante))
    }

    private fun massimo(quante: Int) = quante * PER_VOLTA

    private fun treni(versoItalia: Boolean, quante: Int, adessoMs: Long): List<TrenoFrancia> {
        val o = ProssimiTreni.calcolo?.orario ?: return emptyList()
        return TreniFrancia.prossimi(o, versoItalia, adessoMs, quante * LUNGHI, quante * RIVIERA + 2)
    }

    /** I Frecciarossa di Parigi: da ViaggiaTreno (o da Trenitalia France finché sono in Francia), se è proprio quel giorno. */
    private suspend fun daViaggiaTreno(viaggiaTreno: ViaggiaTreno, t: TrenoFrancia): Andamento? = try {
        viaggiaTreno.andamentoDellaTappa(tappa(t))?.takeIf { OraRoma.stessoGiorno(it.dataPartenzaMs, t.corsa.giornoMs) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** [vivo]: il ritardo di [a] è quello di adesso, non solo l'orario. */
    internal fun riga(t: TrenoFrancia, a: Andamento?, vivo: Boolean, avviso: String?, adessoMs: Long): RigaFrancia {
        val da = NomiStazioni.bello(t.da.nome)
        val dove = NomiStazioni.bello(t.a.nome)
        val parte = OraRoma.oraMinuti(t.parteMs)
        val arriva = t.a.arrivoMs?.let(OraRoma::oraMinuti).orEmpty()
        val chiaveConfine = if (Francia.oltreconfine(t.da.codice)) Chiave.ESTERO_PRIMA_ITALIA else Chiave.ESTERO_PRIMA_FRANCIA
        val nota = if (t.lungo) {
            Testi.t(chiaveConfine, if (t.corsa.pack == Francia.PACK) "SNCF" else "Trenitalia France", NomiStazioni.bello(t.primaOltre.nome))
        } else {
            t.corsa.fermate.drop(t.scende + 1).filterIndexed { i, f -> f.codice in NOTE || i == t.corsa.fermate.size - t.scende - 2 }
                .joinToString(" · ") { f -> NomiStazioni.bello(f.nome) + f.arrivoMs?.let { " " + OraRoma.oraMinuti(it) }.orEmpty() }
        }
        return RigaFrancia(
            chiave = "${t.corsa.numero}-${t.parteMs}", treno = "${NomiTreni.lungo(t.corsa.sigla)} ${t.corsa.numero}", binario = a?.fermate?.firstOrNull { it.codice == t.da.codice }?.binario,
            tragitto = "$da $parte → $dove $arriva", nota = listOfNotNull(quando(t.parteMs, adessoMs), nota.ifEmpty { null }).joinToString(" · "),
            avviso = avviso?.let { Testi.t(Chiave.ESTERO_AVVISO, it) }, ritardo = if (vivo) a?.ritardo?.let { maxOf(0, it) } else null, soppresso = a?.soppresso == true, soluzione = soluzione(t),
        )
    }

    /** «Domani» o il giorno, se il treno non è di oggi. */
    private fun quando(parteMs: Long, adessoMs: Long): String? {
        fun giorno(ms: Long) = OraRoma.daEpoch(ms).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno) }
        return when (val dopo = giorno(parteMs) - giorno(adessoMs)) {
            0L -> null
            1L -> Testi.t(Chiave.DOMANI)
            else -> if (dopo < 0) null else Formati.nomeGiorno(OraRoma.giornoSettimana(giorno(parteMs))).replaceFirstChar { it.uppercase() }
        }
    }

    private fun tappa(t: TrenoFrancia): Tappa {
        val arrivo = t.a.arrivoMs ?: t.parteMs
        return Tappa(
            origine = t.da.nome, destinazione = t.a.nome, partenzaMs = t.parteMs, arrivoMs = arrivo, partenza = OraRoma.oraMinuti(t.parteMs), arrivo = OraRoma.oraMinuti(arrivo),
            sigla = t.corsa.sigla, categoria = NomiTreni.lungo(t.corsa.sigla), numero = t.corsa.numero,
        )
    }

    private fun soluzione(t: TrenoFrancia): Soluzione = tappa(t).let {
        Soluzione(it.origine, it.destinazione, it.partenzaMs, it.arrivoMs, it.partenza, it.arrivo, "", listOf(it), null, Pianificatore.STATO)
    }
}
