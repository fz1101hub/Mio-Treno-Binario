package it.miotreno.core.seguito

import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.serialization.Serializable

/** Le scelte di «Segui il treno» (tavola M3-Avvisami). */
@Serializable
data class OpzioniSegui(
    val primaDellaPartenza: Boolean = true,
    val arrivoA: Boolean = false,
    /** Minuti prima di «Quando sta arrivando a»: 5, 10 o 15. */
    val anticipoArrivo: Int = 10,
    val uscire: Boolean = true,
    val binario: Boolean = true,
    val ritardo: Boolean = true,
    val coincidenza: Boolean = false,
    val sveglia: Boolean = true,
    val inEvidenza: Boolean = true,
    /** «Stima dalla tua posizione» nella schermata In viaggio. */
    val stima: Boolean = false,
)

/** Un treno dopo quello seguito, nei viaggi con cambio. */
@Serializable
data class TrattoSeguente(
    val numero: Int,
    /** Es. "REG 2027". */
    val sigla: String,
    /** Partenza programmata dalla stazione del cambio. */
    val partenzaMs: Long,
    /** Codici ViaggiaTreno di dove sali e scendi, se noti. */
    val sali: String?,
    val scendi: String?,
)

/** Il treno che l'utente sta seguendo (uno alla volta). Si sincronizza con gli altri dispositivi. */
@Serializable
data class TrenoSeguito(
    val codiceOrigine: String,
    val numero: Int,
    val dataPartenzaMs: Long,
    /** Es. "FR 9518". */
    val sigla: String,
    val destinazione: String,
    /** Dopo questo istante si smette di seguirlo anche se ViaggiaTreno non dice che è arrivato. */
    val fineMs: Long,
    /** Codici ViaggiaTreno di dove sali e scendi (null: capolinea). */
    val sali: String? = null,
    val scendi: String? = null,
    /** «Quando sta arrivando a»: codice della stazione. */
    val attesoA: String? = null,
    /** Minuti a piedi fino a dove sali, per «Quando devo uscire». */
    val minutiAPiedi: Int? = null,
    /** Partenza programmata da dove sali: la notifica compare da 30 minuti prima. */
    val partenzaMs: Long? = null,
    /** I treni dopo questo, nei viaggi con cambio: si passa al seguente quando scendi. */
    val seguenti: List<TrattoSeguente> = emptyList(),
    val opzioni: OpzioniSegui = OpzioniSegui(),
)

/** Quello che mostrano notifica, Live Activity e Live Update. */
data class Riassunto(
    val sigla: String,
    val destinazione: String,
    val ritardo: Int,
    val soppresso: Boolean,
    val arrivato: Boolean,
    /** Prossima fermata e orario previsto (con il ritardo), se il treno è in viaggio. */
    val prossima: String?,
    val orarioProssima: String?,
    /** Orario di arrivo previsto al capolinea, con il ritardo. */
    val arrivo: String,
    val binarioArrivo: String?,
    /** Fermate che mancano al capolinea, compresa questa. */
    val fermateMancanti: Int,
    /** Binario della prossima fermata (prima della partenza: quello da cui parte). */
    val binarioProssima: String? = null,
) {
    /** Il seguito è finito: arrivato o soppresso. */
    val concluso: Boolean get() = arrivato || soppresso
}

object Seguito {
    /** Quanto a lungo seguire al massimo un treno dopo l'arrivo previsto. */
    const val MARGINE_MS = 2 * 3_600_000L

    fun riassunto(a: Andamento, sigla: String): Riassunto {
        val fermate = a.fermate.filter { !it.soppressa }
        val prossima = a.prossimaFermata
        val ultima = fermate.lastOrNull()
        val arrivoMs = ultima?.arrivoProgrammatoMs ?: ultima?.orarioProgrammatoMs
        val arrivo = arrivoMs?.let { OraRoma.oraMinuti(it + a.ritardo * 60_000L) } ?: ""
        val prossimaMs = prossima?.arrivoProgrammatoMs ?: prossima?.orarioProgrammatoMs
        val mancanti = if (prossima == null) 0 else fermate.size - fermate.indexOf(prossima)
        return Riassunto(
            sigla = sigla,
            destinazione = NomiStazioni.bello(a.destinazione),
            ritardo = a.ritardo,
            soppresso = a.soppresso,
            arrivato = a.arrivato || (prossima == null && fermate.isNotEmpty() && fermate.last().passata),
            prossima = prossima?.nomeBello,
            orarioProssima = prossimaMs?.let { OraRoma.oraMinuti(it + a.ritardo * 60_000L) },
            arrivo = arrivo,
            binarioArrivo = ultima?.binario,
            fermateMancanti = mancanti,
            binarioProssima = prossima?.binario,
        )
    }

    fun fermata(a: Andamento, codice: String?): Fermata? = codice?.let { c -> a.fermate.firstOrNull { it.codice == c } }

    /** Il ritardo da contare a una fermata: quello registrato se è passata, quello di adesso se deve ancora arrivare. */
    private fun ritardoA(a: Andamento, f: Fermata): Int = if (f.passata) f.ritardo else a.ritardo

    /** Partenza stimata (programmata più ritardo) da [codice], o dalla prima fermata. */
    fun partenzaStimata(a: Andamento, codice: String?): Long? {
        val f = fermata(a, codice) ?: a.fermate.firstOrNull() ?: return null
        val programmata = f.partenzaProgrammataMs ?: return null
        return programmata + ritardoA(a, f) * 60_000L
    }

    /** Arrivo stimato a [codice], o al capolinea. */
    fun arrivoStimato(a: Andamento, codice: String?): Long? {
        val f = fermata(a, codice) ?: a.fermate.lastOrNull { !it.soppressa } ?: return null
        val programmato = f.arrivoProgrammatoMs ?: f.orarioProgrammatoMs ?: return null
        return programmato + ritardoA(a, f) * 60_000L
    }

    /** Sei sceso (o il treno è finito): nei viaggi con cambio si passa al treno seguente. */
    fun trenoDopo(treno: TrenoSeguito, a: Andamento): TrattoSeguente? {
        val prossimo = treno.seguenti.firstOrNull() ?: return null
        val sceso = fermata(a, treno.scendi)?.passata ?: (a.arrivato || a.soppresso)
        return if (sceso || a.arrivato || a.soppresso) prossimo else null
    }

    /** Il treno seguente, da seguire con le stesse scelte. */
    fun seguente(treno: TrenoSeguito, prossimo: TrattoSeguente, a: Andamento): TrenoSeguito =
        daAndamento(a).copy(
            sali = prossimo.sali,
            scendi = prossimo.scendi,
            seguenti = treno.seguenti.drop(1),
            opzioni = treno.opzioni,
        )

    /** Lo stato del viaggio per la schermata In viaggio e la notifica. */
    fun statoViaggio(treno: TrenoSeguito, a: Andamento): StatoViaggio {
        val fermate = a.fermate.filter { !it.soppressa }
        val scendi = fermata(a, treno.scendi)?.takeIf { !it.soppressa } ?: fermate.lastOrNull()
        val iScendi = scendi?.let { fermate.indexOf(it) } ?: fermate.lastIndex
        val prossima = a.prossimaFermata
        val iProssima = prossima?.let { fermate.indexOf(it) } ?: -1
        val arrivato = a.arrivato || (scendi?.passata == true)
        val concluso = a.soppresso || arrivato
        val mancanti = if (iProssima in 0..iScendi) iScendi - iProssima + 1 else 0
        val sali = fermata(a, treno.sali) ?: fermate.firstOrNull()
        val partito = sali?.passata ?: !a.nonPartito
        val nomeTreno = "${NomiTreni.lungo(a.categoria)} ${a.numero}".trim()
        val nomeScendi = scendi?.nomeBello ?: NomiStazioni.bello(a.destinazione)
        val arrivoMs = arrivoStimato(a, treno.scendi)
        val ora = arrivoMs?.let { OraRoma.oraMinuti(it) }
        val titolo = when {
            a.soppresso -> Testi.t(Chiave.SOPPRESSO)
            arrivato -> Testi.t(Chiave.ARRIVATO_A, nomeScendi)
            !partito -> partenzaStimata(a, treno.sali)?.let { Testi.t(Chiave.PARTE_ALLE_ORA, OraRoma.oraMinuti(it)) } ?: nomeTreno
            mancanti <= 1 -> Testi.t(Chiave.SCENDI_ALLA_PROSSIMA)
            else -> Testi.t(Chiave.SCENDI_TRA_FERMATE, mancanti.toString())
        }
        val arrivo = ora?.let { o ->
            Testi.t(Chiave.ARRIVO_PREVISTO_ORA, o) + (scendi?.binario?.let { " · " + Testi.t(Chiave.BINARIO_NUMERO, it) } ?: "")
        }
        val programmataProssima = prossima?.let { it.arrivoProgrammatoMs ?: it.orarioProgrammatoMs }
        val prevista = programmataProssima?.let { OraRoma.oraMinuti(it + a.ritardo * 60_000L) }
        val elenco = mutableListOf<FermataViaggio>()
        val inizio = if (iProssima > 0) iProssima - 1 else maxOf(0, fermate.indexOf(sali))
        if (!concluso) {
            for (i in inizio..iScendi) {
                val f = fermate.getOrNull(i) ?: continue
                val tipo = when {
                    i == iScendi -> TipoFermataViaggio.TUA
                    f.passata -> TipoFermataViaggio.PASSATA
                    i == iProssima -> TipoFermataViaggio.PROSSIMA
                    else -> TipoFermataViaggio.DOPO
                }
                elenco += FermataViaggio(f.orarioProgrammatoMs?.let { OraRoma.oraMinuti(it) } ?: "", f.nomeBello, tipo)
            }
        }
        val ritardo = when {
            a.soppresso -> Testi.t(Chiave.SOPPRESSO)
            a.ritardo > 0 -> Testi.t(Chiave.RITARDO_MIN, a.ritardo.toString())
            else -> Testi.t(Chiave.IN_ORARIO)
        }
        val notificaTitolo = listOf(treno.sigla, ritardo, titolo.replaceFirstChar { it.lowercaseChar() })
            .distinct().joinToString(" · ")
        val notificaTesto = listOfNotNull(
            if (prossima != null && !concluso) Testi.t(Chiave.PROSSIMA_FERMATA, NomiStazioni.corto(prossima.nomeBello), prevista ?: "") else null,
            ora?.let { Testi.t(Chiave.ARRIVO_MINUSCOLO, it) + (scendi?.binario?.let { b -> ", " + Testi.t(Chiave.BINARIO, b) } ?: "") },
        ).joinToString(" · ")
        return StatoViaggio(
            treno = Testi.t(Chiave.PER_DESTINAZIONE, nomeTreno, NomiStazioni.corto(nomeScendi)),
            titolo = titolo,
            arrivo = arrivo,
            prossima = if (concluso) null else prossima?.nomeBello,
            prossimaPrevista = prevista,
            prossimaProgrammata = programmataProssima?.let { OraRoma.oraMinuti(it) },
            ritardo = a.ritardo,
            soppresso = a.soppresso,
            concluso = concluso,
            scendi = nomeScendi,
            fermate = elenco,
            notificaTitolo = notificaTitolo,
            notificaTesto = notificaTesto,
        )
    }

    /** Quante fermate sono passate e quante sono in tutto, da dove sali a dove scendi (per la barra del viaggio). */
    fun avanzamento(treno: TrenoSeguito, a: Andamento): Pair<Int, Int> {
        val fermate = a.fermate.filter { !it.soppressa }
        val inizio = fermata(a, treno.sali)?.let { fermate.indexOf(it) }?.takeIf { it >= 0 } ?: 0
        val fine = fermata(a, treno.scendi)?.let { fermate.indexOf(it) }?.takeIf { it > inizio } ?: fermate.lastIndex
        if (fine <= inizio) return 0 to 1
        val passate = fermate.subList(inizio, fine + 1).count { it.passata }
        return (passate - 1).coerceIn(0, fine - inizio) to (fine - inizio)
    }

    /** Il treno da seguire a partire da un andamento: fino a due ore dopo l'arrivo previsto. */
    fun daAndamento(a: Andamento): TrenoSeguito {
        val ultima = a.fermate.lastOrNull { !it.soppressa }
        val arrivoMs = ultima?.arrivoProgrammatoMs ?: ultima?.orarioProgrammatoMs ?: (a.dataPartenzaMs + 24 * 3_600_000L)
        return TrenoSeguito(
            codiceOrigine = a.codiceOrigine,
            numero = a.numero,
            dataPartenzaMs = a.dataPartenzaMs,
            sigla = "${a.categoria} ${a.numero}".trim(),
            destinazione = NomiStazioni.bello(a.destinazione),
            fineMs = arrivoMs + a.ritardo * 60_000L + MARGINE_MS,
        )
    }
}

enum class TipoFermataViaggio { PASSATA, PROSSIMA, DOPO, TUA }

data class FermataViaggio(val ora: String, val nome: String, val tipo: TipoFermataViaggio)

/** Quello che mostrano la schermata In viaggio e la notifica (tavola M3-InViaggio). */
data class StatoViaggio(
    /** "Frecciarossa 9518 · per Torino P. Nuova". */
    val treno: String,
    /** "Scendi tra 4 fermate", "Parte alle 17:45", "Arrivato a Torino Porta Nuova". */
    val titolo: String,
    /** "Arrivo previsto 22:11 · binario 17". */
    val arrivo: String?,
    val prossima: String?,
    /** Orari della prossima fermata: previsto (con il ritardo) e programmato. */
    val prossimaPrevista: String?,
    val prossimaProgrammata: String?,
    val ritardo: Int,
    val soppresso: Boolean,
    val concluso: Boolean,
    /** Dove scendi, per «Sveglia prima di». */
    val scendi: String,
    val fermate: List<FermataViaggio>,
    /** "FR 9518 · +6 min · scendi tra 4 fermate". */
    val notificaTitolo: String,
    /** "Prossima: Bologna C. 19:55 · arrivo 22:11, bin. 17". */
    val notificaTesto: String,
)

enum class TipoAvvisoSeguito { SOPPRESSO, BINARIO, RITARDO, PARTENZA, USCIRE, ARRIVO, COINCIDENZA, SVEGLIA }

/** Un avviso da far suonare una volta sola (cambio di binario, ritardo che cresce, soppressione). */
data class AvvisoSeguito(
    val titolo: String,
    val testo: String,
    val tipo: TipoAvvisoSeguito = TipoAvvisoSeguito.RITARDO,
)

/**
 * Confronta un riassunto con i precedenti e decide quando avvisare, una volta sola:
 * - binario della prossima fermata cambiato (per la stessa fermata);
 * - ritardo cresciuto di almeno 5 minuti rispetto all'ultimo avviso;
 * - treno soppresso.
 * Il primo riassunto fa da base: chi inizia a seguire un treno vede già com'è.
 */
class ControlloAvvisi {
    private var primo = true
    private var fermata: String? = null
    private var binario: String? = null
    private var ritardoAvvisato = 0
    private var soppressoAvvisato = false

    fun controlla(r: Riassunto): List<AvvisoSeguito> {
        if (primo) {
            primo = false
            fermata = r.prossima
            binario = r.binarioProssima
            ritardoAvvisato = r.ritardo
            soppressoAvvisato = r.soppresso
            return emptyList()
        }
        val avvisi = mutableListOf<AvvisoSeguito>()
        if (r.soppresso && !soppressoAvvisato) {
            soppressoAvvisato = true
            avvisi += AvvisoSeguito(
                "${r.sigla} · ${Testi.t(Chiave.SOPPRESSO)}",
                Testi.t(Chiave.AVVISO_SOPPRESSO, r.sigla),
                TipoAvvisoSeguito.SOPPRESSO,
            )
        }
        val nuovoBinario = r.binarioProssima
        if (r.prossima == fermata && nuovoBinario != null && binario != null && nuovoBinario != binario) {
            avvisi += AvvisoSeguito(
                "${r.sigla} · ${Testi.t(Chiave.BINARIO_CAMBIATO)}",
                Testi.t(Chiave.AVVISO_BINARIO_PRIMA, r.prossima ?: "", nuovoBinario, binario ?: ""),
                TipoAvvisoSeguito.BINARIO,
            )
        }
        if (r.prossima != fermata) fermata = r.prossima
        if (nuovoBinario != null) binario = nuovoBinario
        if (r.ritardo >= ritardoAvvisato + 5) {
            ritardoAvvisato = r.ritardo
            avvisi += AvvisoSeguito(
                "${r.sigla} · ${Testi.t(Chiave.RITARDO_MINUTI, r.ritardo.toString())}",
                Testi.t(Chiave.RITARDO_LUNGO, r.ritardo.toString()) + " · " + Testi.t(Chiave.ARRIVO_PREVISTO, r.arrivo),
            )
        } else if (r.ritardo < ritardoAvvisato) {
            ritardoAvvisato = r.ritardo
        }
        return avvisi
    }

    private val fatti = mutableSetOf<String>()

    /**
     * Tutti gli avvisi di «Segui il treno», secondo le scelte: quelli di [controlla] più quelli che dipendono
     * dall'ora (partenza, uscita, arrivo, coincidenza, sveglia prima di scendere). Ognuno suona una volta.
     */
    fun controllaTutto(r: Riassunto, a: Andamento, treno: TrenoSeguito, adessoMs: Long): List<AvvisoSeguito> {
        val o = treno.opzioni
        val avvisi = controlla(r).filter {
            when (it.tipo) {
                TipoAvvisoSeguito.BINARIO -> o.binario
                TipoAvvisoSeguito.RITARDO -> o.ritardo
                else -> true
            }
        }.toMutableList()
        if (r.concluso) return avvisi
        val minuto = 60_000L
        val sali = Seguito.fermata(a, treno.sali) ?: a.fermate.firstOrNull()
        val salito = sali?.passata ?: !a.nonPartito
        val partenza = Seguito.partenzaStimata(a, treno.sali)
        val daDove = sali?.nomeBello ?: ""
        if (o.primaDellaPartenza && !salito && partenza != null &&
            adessoMs in (partenza - ANTICIPO_PARTENZA * minuto)..partenza && fatti.add("partenza")
        ) {
            val binario = sali?.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""
            avvisi += AvvisoSeguito(
                Testi.t(Chiave.AVVISO_PARTE_TRA, r.sigla, ((partenza - adessoMs + minuto - 1) / minuto).coerceAtLeast(1).toString()),
                Testi.t(Chiave.AVVISO_PARTE_TESTO, OraRoma.oraMinuti(partenza), daDove) + binario,
                TipoAvvisoSeguito.PARTENZA,
            )
        }
        val piedi = treno.minutiAPiedi
        if (o.uscire && piedi != null && !salito && partenza != null &&
            adessoMs in (partenza - (piedi + MARGINE_USCITA) * minuto)..partenza && fatti.add("uscire")
        ) {
            avvisi += AvvisoSeguito(
                Testi.t(Chiave.AVVISO_USCIRE),
                Testi.t(Chiave.AVVISO_USCIRE_TESTO, r.sigla, OraRoma.oraMinuti(partenza), daDove, piedi.toString()),
                TipoAvvisoSeguito.USCIRE,
            )
        }
        val atteso = Seguito.fermata(a, treno.attesoA)?.takeIf { !it.soppressa }
        val arrivoAtteso = Seguito.arrivoStimato(a, treno.attesoA)
        if (o.arrivoA && atteso != null && !atteso.passata && arrivoAtteso != null &&
            adessoMs >= arrivoAtteso - o.anticipoArrivo * minuto && fatti.add("arrivo")
        ) {
            avvisi += AvvisoSeguito(
                Testi.t(Chiave.AVVISO_ARRIVA_A, r.sigla, atteso.nomeBello),
                Testi.t(Chiave.ARRIVO_PREVISTO, OraRoma.oraMinuti(arrivoAtteso)) + (atteso.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""),
                TipoAvvisoSeguito.ARRIVO,
            )
        }
        val scendi = Seguito.fermata(a, treno.scendi) ?: a.fermate.lastOrNull { !it.soppressa }
        val arrivo = Seguito.arrivoStimato(a, treno.scendi)
        val prossimo = treno.seguenti.firstOrNull()
        if (o.coincidenza && prossimo != null && scendi != null && !scendi.passata && arrivo != null) {
            val programmato = scendi.arrivoProgrammatoMs ?: scendi.orarioProgrammatoMs ?: arrivo
            val previsti = ((prossimo.partenzaMs - programmato) / minuto).toInt()
            val restano = ((prossimo.partenzaMs - arrivo) / minuto).toInt()
            if (restano < minOf(TEMPO_CAMBIO, previsti) && fatti.add("coincidenza")) {
                avvisi += AvvisoSeguito(
                    Testi.t(Chiave.COINCIDENZA_RISCHIO, scendi.nomeBello),
                    Testi.t(Chiave.AVVISO_COINCIDENZA, OraRoma.oraMinuti(arrivo), restano.coerceAtLeast(0).toString(), prossimo.sigla),
                    TipoAvvisoSeguito.COINCIDENZA,
                )
            }
        }
        // «5 minuti prima o alla fermata precedente» (se la precedente non è quella dove sei salito).
        val validi = a.fermate.filter { !it.soppressa }
        val precedente = scendi?.let { validi.getOrNull(validi.indexOf(it) - 1) }?.takeIf { it != sali }
        if (o.sveglia && salito && scendi != null && !scendi.passata && arrivo != null &&
            (adessoMs >= arrivo - ANTICIPO_SVEGLIA * minuto || precedente?.passata == true) && fatti.add("sveglia")
        ) {
            avvisi += AvvisoSeguito(
                Testi.t(Chiave.AVVISO_SCENDI, scendi.nomeBello),
                Testi.t(Chiave.ARRIVO_PREVISTO, OraRoma.oraMinuti(arrivo)) + (scendi.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""),
                TipoAvvisoSeguito.SVEGLIA,
            )
        }
        return avvisi
    }

    companion object {
        const val ANTICIPO_PARTENZA = 10
        const val ANTICIPO_SVEGLIA = 5

        /** Minuti in più per uscire di casa (porta, scale, biglietto). */
        const val MARGINE_USCITA = 2

        /** Minuti che servono per cambiare treno (come nei risultati). */
        const val TEMPO_CAMBIO = 10
    }
}

/** Un avviso da far suonare a un'ora precisa. */
data class AvvisoProgrammato(val id: String, val quandoMs: Long, val titolo: String, val testo: String, val tipo: TipoAvvisoSeguito)

/**
 * Gli avvisi di «Segui il treno» che dipendono solo dall'ora: su iPhone, dove l'app non gira ogni minuto, si
 * programmano come notifiche e si spostano a ogni aggiornamento del ritardo.
 */
object AvvisiProgrammati {
    const val PARTENZA = "partenza"
    const val USCIRE = "uscire"
    const val ARRIVO = "arrivo"
    const val SVEGLIA = "sveglia"

    /** Tutti gli id possibili, per cancellare quelli che non servono più. */
    val TUTTI = listOf(PARTENZA, USCIRE, ARRIVO, SVEGLIA)

    fun per(a: Andamento, treno: TrenoSeguito, adessoMs: Long): List<AvvisoProgrammato> {
        if (a.arrivato || a.soppresso) return emptyList()
        val o = treno.opzioni
        val minuto = 60_000L
        val avvisi = mutableListOf<AvvisoProgrammato>()
        val sali = Seguito.fermata(a, treno.sali) ?: a.fermate.firstOrNull()
        val salito = sali?.passata ?: !a.nonPartito
        val partenza = Seguito.partenzaStimata(a, treno.sali)
        val daDove = sali?.nomeBello ?: ""
        if (!salito && partenza != null) {
            if (o.primaDellaPartenza) {
                avvisi += AvvisoProgrammato(
                    PARTENZA, partenza - ControlloAvvisi.ANTICIPO_PARTENZA * minuto,
                    Testi.t(Chiave.AVVISO_PARTE_TRA, treno.sigla, ControlloAvvisi.ANTICIPO_PARTENZA.toString()),
                    Testi.t(Chiave.AVVISO_PARTE_TESTO, OraRoma.oraMinuti(partenza), daDove) +
                        (sali?.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""),
                    TipoAvvisoSeguito.PARTENZA,
                )
            }
            val piedi = treno.minutiAPiedi
            if (o.uscire && piedi != null) {
                avvisi += AvvisoProgrammato(
                    USCIRE, partenza - (piedi + ControlloAvvisi.MARGINE_USCITA) * minuto, Testi.t(Chiave.AVVISO_USCIRE),
                    Testi.t(Chiave.AVVISO_USCIRE_TESTO, treno.sigla, OraRoma.oraMinuti(partenza), daDove, piedi.toString()),
                    TipoAvvisoSeguito.USCIRE,
                )
            }
        }
        val atteso = Seguito.fermata(a, treno.attesoA)?.takeIf { !it.soppressa && !it.passata }
        val arrivoAtteso = Seguito.arrivoStimato(a, treno.attesoA)
        if (o.arrivoA && atteso != null && arrivoAtteso != null) {
            avvisi += AvvisoProgrammato(
                ARRIVO, arrivoAtteso - o.anticipoArrivo * minuto, Testi.t(Chiave.AVVISO_ARRIVA_A, treno.sigla, atteso.nomeBello),
                Testi.t(Chiave.ARRIVO_PREVISTO, OraRoma.oraMinuti(arrivoAtteso)) + (atteso.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""),
                TipoAvvisoSeguito.ARRIVO,
            )
        }
        val scendi = Seguito.fermata(a, treno.scendi) ?: a.fermate.lastOrNull { !it.soppressa }
        val arrivo = Seguito.arrivoStimato(a, treno.scendi)
        if (o.sveglia && scendi != null && !scendi.passata && arrivo != null) {
            avvisi += AvvisoProgrammato(
                SVEGLIA, arrivo - ControlloAvvisi.ANTICIPO_SVEGLIA * minuto, Testi.t(Chiave.AVVISO_SCENDI, scendi.nomeBello),
                Testi.t(Chiave.ARRIVO_PREVISTO, OraRoma.oraMinuti(arrivo)) + (scendi.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""),
                TipoAvvisoSeguito.SVEGLIA,
            )
        }
        return avvisi.filter { it.quandoMs > adessoMs }.sortedBy { it.quandoMs }
    }
}
