package it.miotreno.core.schermate

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.puntualita.BinarioSolito
import it.miotreno.core.puntualita.StatistichePuntualita
import it.miotreno.core.stima.Stima
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

// Quello che si vede nel Dettaglio corsa, uguale su Android e iPhone.

/** Una fermata nella linea del Dettaglio. */
data class TappaDettaglio(
    val ora: String,
    val nome: String,
    val nota: String,
    val avviso: Boolean,
    /** Partenza o arrivo del tuo viaggio: pallino pieno. */
    val estremo: Boolean,
)

/** I servizi a bordo noti per categoria (Frecce di Trenitalia): per gli altri treni non sono pubblicati. */
enum class Servizio(val testo: Chiave) {
    WIFI(Chiave.SERVIZIO_WIFI),
    BAR(Chiave.SERVIZIO_BAR),
    SEDIA(Chiave.SERVIZIO_SEDIA),
    PRESE(Chiave.SERVIZIO_PRESE),
    BICI(Chiave.SERVIZIO_BICI_PIEGHEVOLE),
    ;

    companion object {
        fun per(sigla: String): List<Servizio> = when (sigla.trim().uppercase()) {
            "FR", "FA", "FB" -> entries.toList()
            else -> emptyList()
        }
    }
}

data class DatiDettaglio(
    val ritardo: Int?,
    val soppresso: Boolean,
    /** «parte alle 17:45 · dati delle 17:28». */
    val sottoRitardo: String?,
    val treno: String,
    val tratta: String,
    val panoramica: List<TappaDettaglio>,
    val fermate: List<TappaDettaglio>,
    val durata: String,
    val binario: String?,
    val servizi: List<Servizio>,
    val affidabilita: String?,
    val co2: String?,
    val stazionePartenza: String,
    val seguito: Boolean,
    /** «di solito bin. 8, 28 volte su 30», finché il binario vero non si sa. */
    val binarioSolito: String? = null,
)

fun trovaFermata(fermate: List<Fermata>, nome: String): Int =
    fermate.indices.maxByOrNull { LeFrecce.somiglianza(fermate[it].nome, nome) }
        ?.takeIf { LeFrecce.somiglianza(fermate[it].nome, nome) > 0.85 } ?: -1

/** Costruisce il dettaglio di un treno della soluzione con l'andamento di ViaggiaTreno (se c'è). */
fun datiDettaglio(
    tappa: Tappa,
    andamento: Andamento?,
    quandoMs: Long,
    affidabilita: String?,
    co2: String?,
    seguito: Boolean,
    solito: BinarioSolito?,
): DatiDettaglio {
    val fermate = andamento?.fermate.orEmpty()
    val iDa = trovaFermata(fermate, tappa.origine)
    val iA = trovaFermata(fermate, tappa.destinazione)
    // La corsa di un altro giorno dà il percorso e i binari previsti: ritardi, soppressioni e binari di oggi non riguardano questo viaggio.
    val diQuesta = andamento != null && ViaggiaTreno.diQuestaCorsa(andamento, tappa)
    val vivo = diQuesta && andamento?.ritardoNoto == true
    val soppresso = diQuesta && andamento != null && (andamento.soppresso || ViaggiaTreno.salta(andamento, tappa))
    val ritardo = if (vivo) andamento?.ritardo else null
    val parte = ritardo?.takeIf { it > 0 }?.let { OraRoma.oraMinuti(tappa.partenzaMs + it * 60_000L) }
    val arriva = ritardo?.takeIf { it > 0 }?.let { OraRoma.oraMinuti(tappa.arrivoMs + it * 60_000L) }
    val binario = if (iDa < 0) null else if (diQuesta) fermate[iDa].binario else fermate[iDa].binarioProgrammato
    val da = NomiStazioni.bello(tappa.origine)
    val a = NomiStazioni.bello(tappa.destinazione)

    val tutte = if (iDa >= 0 && iA > iDa) {
        fermate.subList(iDa, iA + 1).mapIndexed { i, f ->
            val primo = i == 0
            val ultimo = i == iA - iDa
            val ora = f.orarioProgrammatoMs?.let { OraRoma.oraMinuti(it) } ?: ""
            TappaDettaglio(
                ora = ora,
                nome = f.nomeBello,
                nota = when {
                    diQuesta && f.soppressa -> Testi.t(Chiave.FERMATA_SOPPRESSA_BREVE)
                    primo -> binario?.let { Testi.t(Chiave.NOTA_SALI, it) } ?: Testi.t(Chiave.NOTA_SALI_SENZA_BINARIO)
                    ultimo -> arriva?.let { Testi.t(Chiave.NOTA_SCENDI_PREVISTO, it) } ?: Testi.t(Chiave.NOTA_SCENDI)
                    else -> ""
                },
                avviso = ultimo && arriva != null || diQuesta && f.soppressa,
                estremo = primo || ultimo,
            )
        }
    } else {
        listOf(
            TappaDettaglio(tappa.partenza, da, Testi.t(Chiave.NOTA_SALI_SENZA_BINARIO), false, true),
            TappaDettaglio(tappa.arrivo, a, Testi.t(Chiave.NOTA_SCENDI), false, true),
        )
    }
    // Panoramica: partenza, una fermata in mezzo (la prossima se il treno viaggia), arrivo.
    val mezzo = if (tutte.size > 2) {
        val prossima = andamento?.prossimaFermata?.takeIf { diQuesta }?.let { f -> tutte.drop(1).dropLast(1).firstOrNull { it.nome == f.nomeBello } }
        prossima ?: tutte[tutte.size / 2]
    } else {
        null
    }
    val panoramica = listOfNotNull(
        TappaDettaglio(tappa.partenza, da, parte?.let { Testi.t(Chiave.NOTA_PARTENZA_RITARDO, it) } ?: Testi.t(Chiave.NOTA_PARTENZA), parte != null, true),
        mezzo?.copy(nota = Testi.t(Chiave.NOTA_INTERMEDIA), avviso = false, estremo = false),
        if (diQuesta && iA >= 0 && fermate[iA].soppressa) TappaDettaglio(tappa.arrivo, a, Testi.t(Chiave.FERMATA_SOPPRESSA_BREVE), true, true)
        else TappaDettaglio(tappa.arrivo, a, arriva?.let { Testi.t(Chiave.NOTA_ARRIVO_PREVISTO, it) } ?: Testi.t(Chiave.NOTA_ARRIVO), arriva != null, true),
    )
    val numero = tappa.numero
    return DatiDettaglio(
        ritardo = ritardo,
        soppresso = soppresso,
        sottoRitardo = when {
            parte != null -> Testi.t(Chiave.PARTE_ALLE_DATI, parte, OraRoma.oraMinuti(quandoMs))
            vivo -> Testi.t(Chiave.DATI_DELLE, OraRoma.oraMinuti(quandoMs))
            else -> null
        },
        treno = if (numero != null) "${tappa.categoria.ifBlank { tappa.sigla }} $numero" else tappa.categoria.ifBlank { tappa.sigla },
        tratta = NomiStazioni.tratta(da, a),
        panoramica = panoramica,
        fermate = tutte,
        durata = Formati.durata(((tappa.arrivoMs - tappa.partenzaMs) / 60_000L).toInt()),
        binario = binario,
        servizi = Servizio.per(tappa.sigla),
        affidabilita = affidabilita,
        co2 = co2,
        stazionePartenza = da,
        seguito = seguito,
        binarioSolito = solito?.takeIf { binario == null }?.let { it.breve + ", " + it.conteggio },
    )
}

/** I dati del dettaglio scaricati: andamento, affidabilità dalle statistiche di Binario e stima della CO₂. */
data class DettaglioScaricato(
    val andamento: Andamento?,
    val quandoMs: Long,
    val affidabilita: String?,
    val co2: String?,
    val binarioSolito: BinarioSolito? = null,
    /** La corsa da seguire: [andamento], ma solo se è quella di quel giorno. */
    val daSeguire: Andamento? = null,
)

object DettaglioCorsa {
    /** Il percorso in treno è più lungo della linea d'aria: una stima. */
    private const val FATTORE_PERCORSO = 1.2

    /** kg di CO₂ per km a persona: treno e auto (stime, come nella tavola: ~20 kg contro ~107 su Roma–Torino). */
    private const val CO2_TRENO_KM = 0.03
    private const val CO2_AUTO_KM = 0.16

    /** Senza ViaggiaTreno il dettaglio mostra l'orario: l'andamento resta null. */
    @Throws(Exception::class)
    suspend fun scarica(viaggiaTreno: ViaggiaTreno, statistiche: StatistichePuntualita?, tappa: Tappa): DettaglioScaricato {
        val numero = tappa.numero ?: return DettaglioScaricato(null, adessoMs(), null, null)
        val a = provaONull { viaggiaTreno.andamentoDellaTappa(tappa) }
        val quando = adessoMs()
        val fermate = a?.fermate.orEmpty()
        val da = fermate.getOrNull(trovaFermata(fermate, tappa.origine))
        val arrivo = fermate.getOrNull(trovaFermata(fermate, tappa.destinazione))
        val affidabilita = arrivo?.let { f -> statistiche?.fermata(numero, f.codice) }?.let { (treno, f) ->
            Testi.t(Chiave.AFFIDABILITA_TESTO, f.volteInOrario(treno.categoria).toString(), f.campioni.toString(), f.ritardoSolito.toString())
        }
        val co2 = if (da == null || arrivo == null) null else provaONull {
            val pa = viaggiaTreno.posizioneStazione(da.codice)
            val pb = viaggiaTreno.posizioneStazione(arrivo.codice)
            if (pa == null || pb == null) null else {
                val km = Stima.distanzaKm(pa, pb) * FATTORE_PERCORSO
                Testi.t(Chiave.CO2_TESTO, (km * CO2_TRENO_KM).roundToInt().toString(), (km * CO2_AUTO_KM).roundToInt().toString())
            }
        }
        return DettaglioScaricato(a, quando, affidabilita, co2, da?.let { statistiche?.fermata(numero, it.codice) }?.second?.diSolitoAlBinario, a?.takeIf { ViaggiaTreno.diQuestaCorsa(it, tappa) })
    }

    /** «FR 9524 arriva alle 20:15 a Torino…»: solo testo, senza link. */
    fun testoCondivisione(tappa: Tappa, andamento: Andamento?): String {
        val arrivo = andamento?.takeIf { ViaggiaTreno.diQuestaCorsa(it, tappa) }?.ritardo?.takeIf { it > 0 }?.let { OraRoma.oraMinuti(tappa.arrivoMs + it * 60_000L) } ?: tappa.arrivo
        return Testi.t(Chiave.TESTO_CONDIVISIONE, tappa.nomeTreno, arrivo, NomiStazioni.bello(tappa.destinazione), (tappa.numero ?: 0).toString())
    }

    /** Il titolo dell'evento nel calendario. */
    fun titoloEvento(tappa: Tappa): String =
        "${tappa.nomeTreno} · ${NomiStazioni.tratta(NomiStazioni.bello(tappa.origine), NomiStazioni.bello(tappa.destinazione))}"

    private suspend fun <T> provaONull(blocco: suspend () -> T?): T? = try {
        blocco()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
