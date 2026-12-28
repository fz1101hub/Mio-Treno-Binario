package it.miotreno.core.schermate

import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta

// «Vista semplice», uguale su Android e iPhone: testo grande e una cosa sola.

enum class TonoSemplice { OK, AVVISO, ERRORE }

data class VistaSempliceDati(
    /** «Per tornare a casa» o «Per andare al lavoro». */
    val titolo: String,
    /** «Da Roma Tiburtina a Roma Ostiense». */
    val tratta: String,
    val ora: String?,
    val binario: String?,
    /** «È in orario», «Ha 3 minuti di ritardo», «Oggi non parte…». */
    val stato: String?,
    val tono: TonoSemplice,
    /** «Esci tra 10 minuti: arrivi con calma», «Attenzione: oggi parte dal binario 7, non dal 5». */
    val consiglio: String?,
    /** «Voglio andare al lavoro» o «Voglio tornare a casa». */
    val altroViaggio: String,
    /** Il testo di «Avvisa che sto arrivando», null senza un treno da prendere. */
    val messaggio: String?,
)

object Semplice {
    /**
     * [tratta] com'è salvata (casa → lavoro); [ritorno] se si guarda il viaggio verso casa. [piedi]: i minuti a piedi
     * fino alla stazione di partenza, se si conoscono.
     */
    fun vista(tratta: Tratta, ritorno: Boolean, treni: List<ProssimoTreno>, piedi: Int?, adessoMs: Long): VistaSempliceDati {
        // Il primo che parte davvero; se il treno di prima è soppresso si dice, senza mandare a cercarne un altro.
        val treno = treni.firstOrNull { !it.soppresso } ?: treni.firstOrNull()
        val saltato = treni.firstOrNull()?.takeIf { it.soppresso && it !== treno }
        val t = if (ritorno) tratta.ritorno() else tratta
        val ritardo = treno?.ritardo ?: 0
        val soppresso = treno?.soppresso == true
        val prima = treno?.binarioPrima
        val binario = treno?.binario
        val partenza = treno?.let { partenzaPrevista(it.soluzione.partenzaMs, ritardo) }
        val uscita = if (partenza != null && piedi != null) ((partenza - piedi * MINUTO - adessoMs) / MINUTO).toInt() else null
        val tappa = treno?.soluzione?.tratte?.firstOrNull()
        return VistaSempliceDati(
            titolo = Testi.t(if (ritorno) Chiave.VS_CASA else Chiave.VS_LAVORO),
            tratta = Testi.t(Chiave.VS_TRATTA, t.da.nomeBello, t.a.nomeBello),
            ora = if (ritardo >= RITARDO_VERO && partenza != null) OraRoma.oraMinuti(partenza) else treno?.soluzione?.partenza,
            binario = binario?.let { Testi.t(Chiave.VS_BINARIO, it) },
            stato = when {
                treno == null -> null
                soppresso -> Testi.t(Chiave.VS_SOPPRESSO)
                saltato != null -> Testi.t(Chiave.VS_SALTATO, saltato.soluzione.partenza)
                ritardo >= RITARDO_VERO -> Testi.t(Chiave.VS_RITARDO_ORA, ritardo.toString(), treno.soluzione.partenza)
                ritardo == 1 -> Testi.t(Chiave.VS_RITARDO_UNO)
                ritardo > 0 -> Testi.t(Chiave.VS_RITARDO, ritardo.toString())
                // Non è ancora partito, o non si sa: «in orario» sarebbe una promessa.
                treno.ritardo == null -> Testi.t(Chiave.VS_NESSUN_RITARDO)
                ritardo == -1 -> Testi.t(Chiave.VS_ANTICIPO_UNO)
                ritardo < 0 -> Testi.t(Chiave.VS_ANTICIPO, (-ritardo).toString())
                else -> Testi.t(Chiave.VS_IN_ORARIO)
            },
            tono = when {
                soppresso -> TonoSemplice.ERRORE
                ritardo > 0 || saltato != null -> TonoSemplice.AVVISO
                else -> TonoSemplice.OK
            },
            consiglio = when {
                treno == null || soppresso -> null
                prima != null && binario != null -> Testi.t(Chiave.VS_BINARIO_CAMBIATO, binario, prima)
                uscita == null || piedi == null -> null
                uscita < -1 -> Testi.t(Chiave.VS_TARDI, piedi.toString())
                uscita <= 1 -> Testi.t(Chiave.VS_ESCI_SUBITO)
                else -> Testi.t(Chiave.VS_ESCI_TRA, uscita.toString())
            },
            altroViaggio = Testi.t(if (ritorno) Chiave.VS_VOGLIO_LAVORO else Chiave.VS_VOGLIO_CASA),
            messaggio = if (treno == null || soppresso || tappa == null) null else Testi.t(
                Chiave.VS_MESSAGGIO,
                "${tappa.categoria.ifBlank { NomiTreni.lungo(tappa.sigla) }} ${tappa.numero ?: ""}".trim(),
                t.a.nomeBello,
                OraRoma.oraMinuti(treno.soluzione.arrivoMs + ritardo * MINUTO),
            ),
        )
    }

    private const val MINUTO = 60_000L

    /** Da questi minuti si scrive in grande l'ora vera e non quella dell'orario. */
    private const val RITARDO_VERO = 5
}
