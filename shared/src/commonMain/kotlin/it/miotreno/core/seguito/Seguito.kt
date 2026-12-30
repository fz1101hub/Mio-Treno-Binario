package it.miotreno.core.seguito

import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Binari
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.risultati.TempoCambio
import it.miotreno.core.schermate.SchedaFinestrino
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import it.miotreno.core.tratte.AltroTreno
import it.miotreno.core.tratte.Biglietto
import it.miotreno.core.tratte.Tariffa
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
    /** «I posti più belli»: un avviso poco prima, con il lato da cui guardare. */
    val finestrino: Boolean = false,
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
    /** Il nome della [it.miotreno.core.tratte.Tariffa] scelta in «Il tuo biglietto»; null se non si è detto. */
    val tariffa: String? = null,
)

object Seguito {
    /** Quanto a lungo seguire al massimo un treno dopo l'arrivo previsto. */
    const val MARGINE_MS = 2 * 3_600_000L

    /** Com'è adesso il treno seguito; finché non si sale, con binario e ritardo di dove si sale confermati dal monitor della stazione. */
    @Throws(Exception::class)
    suspend fun andamento(viaggiaTreno: ViaggiaTreno, treno: TrenoSeguito): Andamento =
        viaggiaTreno.confermato(viaggiaTreno.andamento(treno.codiceOrigine, treno.numero, treno.dataPartenzaMs), treno.sali)

    fun fermata(a: Andamento, codice: String?): Fermata? = codice?.let { c -> a.fermate.firstOrNull { it.codice == c } }

    /** Il ritardo da contare a una fermata: quello registrato se è passata, quello di adesso se deve ancora arrivare. */
    private fun ritardoA(a: Andamento, f: Fermata): Int = if (f.passata) f.ritardo else a.ritardo

    /** Partenza stimata (programmata più ritardo) da [codice], o dalla prima fermata. */
    fun partenzaStimata(a: Andamento, codice: String?): Long? {
        val f = fermata(a, codice) ?: a.fermate.firstOrNull() ?: return null
        val programmata = f.partenzaProgrammataMs ?: return null
        // Già al binario: riparte all'ora dell'orario, o appena può se è arrivato dopo.
        val arrivato = f.arrivoRealeMs
        if (arrivato != null && f.partenzaRealeMs == null) return maxOf(programmata, arrivato + 60_000L)
        return partenzaPrevista(programmata, ritardoA(a, f))
    }

    /** Dove sali: la fermata scelta, o la prima. */
    fun doveSali(a: Andamento, treno: TrenoSeguito): Fermata? = fermata(a, treno.sali) ?: a.fermate.firstOrNull()

    /**
     * Dove scendi davvero: la fermata scelta, o il capolinea. Se il treno non ci ferma più, l'ultima prima di quella in
     * cui ferma (con un treno limitato è lì che finisce la corsa).
     */
    fun doveScendi(a: Andamento, codice: String?): Fermata? {
        val scelta = fermata(a, codice) ?: return a.fermate.lastOrNull { !it.soppressa }
        if (!scelta.soppressa) return scelta
        return a.fermate.take(a.fermate.indexOf(scelta)).lastOrNull { !it.soppressa } ?: a.fermate.lastOrNull { !it.soppressa }
    }

    /** Arrivo stimato a [codice], o al capolinea. */
    fun arrivoStimato(a: Andamento, codice: String?): Long? {
        val f = doveScendi(a, codice) ?: return null
        val programmato = f.arrivoProgrammatoMs ?: f.orarioProgrammatoMs ?: return null
        return programmato + ritardoA(a, f) * 60_000L
    }

    /**
     * «Il mio treno (FR 9518) ha 12 min di ritardo: arrivo a Torino Porta Nuova verso le 22:17.»: da mandare a chi aspetta. Con un cambio
     * davanti l'arrivo finale non si sa ancora, e si dice solo il ritardo. Null sotto i cinque minuti.
     */
    fun messaggio(treno: TrenoSeguito, a: Andamento): String? {
        if (a.soppresso) return Testi.t(Chiave.AVVISA_SOPPRESSO, treno.sigla)
        if (a.ritardo < SOGLIA_MESSAGGIO || sceso(a, treno)) return null
        val dove = doveScendi(a, treno.scendi)
        val quando = arrivoStimato(a, treno.scendi)
        return if (treno.seguenti.isNotEmpty() || dove == null || quando == null) Testi.t(Chiave.AVVISA_RITARDO, treno.sigla, a.ritardo.toString())
        else Testi.t(Chiave.AVVISA_ARRIVO, treno.sigla, a.ritardo.toString(), dove.nomeBello, OraRoma.oraMinuti(quando))
    }

    private const val SOGLIA_MESSAGGIO = 5

    /** Sei già sul treno (o il treno è ripartito senza di te): fermo dove sali, si può ancora prendere. */
    fun salito(a: Andamento, treno: TrenoSeguito, adessoMs: Long): Boolean = doveSali(a, treno)?.let { a.ripartito(it, adessoMs) } ?: !a.nonPartito

    fun salito(a: Andamento, treno: TrenoSeguito): Boolean = salito(a, treno, adessoMs())

    /** Sei sceso: il treno ha raggiunto la tua fermata, o ha finito la corsa. */
    fun sceso(a: Andamento, treno: TrenoSeguito): Boolean = corsaFinita(a) || doveScendi(a, treno.scendi)?.let { a.superata(it) } == true

    /**
     * Non c'è più niente da seguire: sceso, o il treno è finito o soppresso, senza altri treni da prendere. Con un cambio si
     * aspetta di trovare il treno dopo (la rete può mancare un momento), fino a mezz'ora dopo la sua partenza.
     */
    fun finito(treno: TrenoSeguito, a: Andamento, adessoMs: Long): Boolean {
        if (!a.soppresso && !sceso(a, treno)) return false
        val dopo = treno.seguenti.firstOrNull() ?: return true
        return adessoMs > dopo.partenzaMs + 30 * 60_000L
    }

    /** Il treno è arrivato al capolinea, anche se ViaggiaTreno non lo dice apertamente. */
    private fun corsaFinita(a: Andamento): Boolean = a.arrivato || (a.prossimaFermata == null && a.fermate.any { it.passata })

    /** La tua fermata (di salita, o di discesa) che il treno salta mentre continua a circolare; null se ferma. */
    fun saltata(treno: TrenoSeguito, a: Andamento): Fermata? {
        if (a.soppresso) return null
        val sali = fermata(a, treno.sali)?.takeIf { it.soppressa && !a.superata(it) }
        return sali ?: fermata(a, treno.scendi)?.takeIf { it.soppressa && !a.superata(it) }
    }

    /**
     * Il treno da continuare a seguire più a lungo perché il ritardo è cresciuto: null se [TrenoSeguito.fineMs] va già
     * bene. Senza, un treno con più di due ore di ritardo si perderebbe a metà viaggio.
     */
    fun prolunga(treno: TrenoSeguito, a: Andamento): TrenoSeguito? {
        val fine = daAndamento(a).fineMs
        return if (fine > treno.fineMs + 10 * 60_000L) treno.copy(fineMs = fine) else null
    }

    /** Sei sceso (o il treno è finito): nei viaggi con cambio si passa al treno seguente. */
    fun trenoDopo(treno: TrenoSeguito, a: Andamento): TrattoSeguente? =
        treno.seguenti.firstOrNull()?.takeIf { a.soppresso || sceso(a, treno) }

    /** Il treno seguente, da seguire con le stesse scelte. */
    fun seguente(treno: TrenoSeguito, prossimo: TrattoSeguente, a: Andamento): TrenoSeguito =
        daAndamento(a).copy(
            sali = prossimo.sali,
            scendi = prossimo.scendi,
            seguenti = treno.seguenti.drop(1),
            // Senza, un treno che parte fra ore sembrerebbe già partito: notifica fissa e una richiesta ogni cinque minuti.
            partenzaMs = prossimo.partenzaMs,
            opzioni = treno.opzioni,
            // Il biglietto di prima vale per il treno dopo solo se è dello stesso tipo.
            tariffa = treno.tariffa?.takeIf { t -> Biglietto.scelte("${a.categoria} ${a.numero}").any { it.tariffa?.name == t } },
        )

    /** Lo stato del viaggio per la schermata In viaggio e la notifica. */
    fun statoViaggio(treno: TrenoSeguito, a: Andamento): StatoViaggio {
        val fermate = a.fermate.filter { !it.soppressa }
        val scendi = doveScendi(a, treno.scendi)
        val iScendi = scendi?.let { fermate.indexOf(it) } ?: fermate.lastIndex
        val prossima = a.prossimaFermata
        val iProssima = prossima?.let { fermate.indexOf(it) } ?: -1
        val arrivato = sceso(a, treno)
        val concluso = a.soppresso || arrivato
        val mancanti = if (iProssima in 0..iScendi) iScendi - iProssima + 1 else 0
        val sali = doveSali(a, treno)
        val partito = salito(a, treno)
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
                // Dove il treno deve ancora arrivare, l'ora prevista: la stessa scritta in alto.
                val programmata = if (i == iScendi) f.arrivoProgrammatoMs ?: f.orarioProgrammatoMs else f.orarioProgrammatoMs
                val ora = programmata?.let { if (f.passata) it else if (i == iScendi) it + a.ritardo * 60_000L else partenzaPrevista(it, a.ritardo) }
                elenco += FermataViaggio(ora?.let { OraRoma.oraMinuti(it) } ?: "", f.nomeBello, tipo)
            }
        }
        val ritardo = when {
            a.soppresso -> Testi.t(Chiave.SOPPRESSO)
            else -> TestoRitardo.inMinuti(a.ritardo)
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
        val fine = doveScendi(a, treno.scendi)?.let { fermate.indexOf(it) }?.takeIf { it > inizio } ?: fermate.lastIndex
        if (fine <= inizio) return 0 to 1
        val passate = fermate.subList(inizio, fine + 1).count { it.passata }
        return (passate - 1).coerceIn(0, fine - inizio) to (fine - inizio)
    }

    /** «. Non fai in tempo? Cambia il biglietto entro le 8:12.», in coda all'avviso della partenza; vuoto se il biglietto non si cambia o non si sa. */
    internal fun promemoria(treno: TrenoSeguito, a: Andamento, adessoMs: Long): String {
        val orario = doveSali(a, treno)?.partenzaProgrammataMs ?: return ""
        return Biglietto.promemoria(Tariffa.da(treno.tariffa), orario, adessoMs)?.let { ". $it" } ?: ""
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

enum class TipoAvvisoSeguito { SOPPRESSO, FERMATA, BINARIO, RITARDO, PARTENZA, USCIRE, ARRIVO, COINCIDENZA, SVEGLIA, FINESTRINO }

/** Un avviso da far suonare una volta sola (cambio di binario, ritardo che cresce, soppressione). */
data class AvvisoSeguito(
    val titolo: String,
    val testo: String,
    val tipo: TipoAvvisoSeguito = TipoAvvisoSeguito.RITARDO,
    /** «Avvisa chi ti aspetta»: il messaggio già pronto, da mandare a chi si vuole; null se non c'è niente da dire. */
    val messaggio: String? = null,
)

/** Quello che [ControlloAvvisi] ricorda fra un controllo e l'altro, anche se il telefono chiude l'app. */
@Serializable
private data class MemoriaAvvisi(
    /** Il treno a cui si riferisce: «9518-1796166000000». */
    val treno: String,
    val primo: Boolean = true,
    /** La fermata di cui si guarda il binario (dove sali, poi dove scendi) e il binario visto l'ultima volta. */
    val fermata: String? = null,
    val binario: String? = null,
    val ritardoAvvisato: Int = 0,
    val soppressoAvvisato: Boolean = false,
    /** Gli avvisi già dati: ognuno suona una volta. */
    val fatti: Set<String> = emptySet(),
)

/**
 * Decide quando avvisare mentre si segue un treno, una volta sola per ogni cosa:
 * - binario uscito o cambiato dove sali (e, a bordo, cambiato dove scendi);
 * - ritardo arrivato a 5 minuti, e poi ogni 5 in più;
 * - treno soppresso, o che non ferma più alla tua stazione;
 * - gli avvisi che dipendono dall'ora (partenza, uscita, arrivo, coincidenza, sveglia prima di scendere).
 * Il primo controllo fa da base: chi inizia a seguire un treno vede già com'è. Quello che ricorda si salva con [salva] e
 * si riprende con [da], così un avviso non suona due volte e un cambio avvenuto con l'app chiusa non si perde.
 */
class ControlloAvvisi private constructor(private var memoria: MemoriaAvvisi) {
    constructor(treno: TrenoSeguito) : this(MemoriaAvvisi(nome(treno)))

    /** Il treno di cui ricorda gli avvisi è [treno]? */
    fun diTreno(treno: TrenoSeguito): Boolean = memoria.treno == nome(treno)

    fun salva(): String = formato.encodeToString(memoria)

    private fun nuovo(avviso: String): Boolean {
        if (avviso in memoria.fatti) return false
        memoria = memoria.copy(fatti = memoria.fatti + avviso)
        return true
    }

    private fun controllaRitardo(a: Andamento, treno: TrenoSeguito): AvvisoSeguito? {
        val prima = memoria.ritardoAvvisato
        val cresciuto = a.ritardo >= SOGLIA_RITARDO && (prima < SOGLIA_RITARDO || a.ritardo >= prima + SOGLIA_RITARDO)
        // Se scende davvero si riparte da lì; un minuto in meno e uno in più non fanno un avviso nuovo.
        if (cresciuto || a.ritardo <= prima - SOGLIA_RITARDO) memoria = memoria.copy(ritardoAvvisato = a.ritardo)
        if (!cresciuto) return null
        return AvvisoSeguito(
            "${treno.sigla} · ${Testi.t(Chiave.RITARDO_MINUTI, a.ritardo.toString())}",
            listOfNotNull(
                Testi.t(Chiave.RITARDO_LUNGO, a.ritardo.toString()),
                Seguito.arrivoStimato(a, treno.scendi)?.let { Testi.t(Chiave.ARRIVO_PREVISTO, OraRoma.oraMinuti(it)) },
                // Da un'ora in su, prima di salire, c'è un diritto che scade con la partenza.
                Testi.t(Chiave.AVVISO_DIRITTI).takeIf { a.ritardo >= AltroTreno.RITARDO_PRENOTATI && !Seguito.salito(a, treno) },
            ).joinToString(" · "),
            messaggio = Seguito.messaggio(treno, a),
        )
    }

    private fun controllaBinario(sigla: String, f: Fermata?, salito: Boolean): AvvisoSeguito? {
        // Con «X» ViaggiaTreno dice che è ancora da decidere.
        fun deciso(b: String?) = b?.takeIf { it.trim().uppercase() != "X" }
        val prima = deciso(memoria.binario)
        val adesso = deciso(f?.binario)
        val stessa = f != null && f.codice == memoria.fermata
        // Alla stessa fermata un binario che sparisce per un momento non si dimentica.
        memoria = memoria.copy(fermata = f?.codice, binario = if (stessa) adesso ?: prima else adesso)
        // «IV» e «4», «1» e «1 EST»: lo stesso binario scritto in due modi.
        if (!stessa || adesso == null || prima != null && Binari.stesso(prima, adesso)) return null
        if (prima == null) {
            // Nelle grandi stazioni il binario esce all'ultimo: a chi deve salire si dice appena c'è. A bordo si dice con l'arrivo.
            if (salito) return null
            return AvvisoSeguito(
                "$sigla · ${Testi.t(Chiave.BINARIO_NUMERO, adesso)}",
                Testi.t(if (f.binarioEffettivo != null) Chiave.AVVISO_BINARIO_ESCE else Chiave.AVVISO_BINARIO_PREVISTO, f.nomeBello, adesso),
                TipoAvvisoSeguito.BINARIO,
            )
        }
        return AvvisoSeguito(
            "$sigla · ${Testi.t(Chiave.BINARIO_CAMBIATO)}",
            Testi.t(Chiave.AVVISO_BINARIO_PRIMA, f.nomeBello, adesso, prima),
            TipoAvvisoSeguito.BINARIO,
        )
    }

    /** Gli avvisi che non dipendono dall'ora: soppressione, binario, ritardo. */
    private fun cambiamenti(a: Andamento, treno: TrenoSeguito, salito: Boolean): List<AvvisoSeguito> {
        val primo = memoria.primo
        if (primo) memoria = memoria.copy(primo = false, ritardoAvvisato = a.ritardo, soppressoAvvisato = a.soppresso)
        val avvisi = mutableListOf<AvvisoSeguito>()
        if (a.soppresso && !memoria.soppressoAvvisato) {
            memoria = memoria.copy(soppressoAvvisato = true)
            avvisi += AvvisoSeguito("${treno.sigla} · ${Testi.t(Chiave.SOPPRESSO)}", Testi.t(Chiave.AVVISO_SOPPRESSO, treno.sigla) + " " + Testi.t(Chiave.AVVISO_DIRITTI), TipoAvvisoSeguito.SOPPRESSO, Seguito.messaggio(treno, a))
        }
        if (a.soppresso) return avvisi
        // Questo si dice anche al primo controllo: chi sale o scende lì deve saperlo comunque.
        val saltata = Seguito.saltata(treno, a)
        if (saltata != null && nuovo("saltata-" + saltata.codice)) {
            avvisi += AvvisoSeguito(
                Testi.t(Chiave.AVVISO_NON_FERMA, treno.sigla, saltata.nomeBello), Testi.t(Chiave.AVVISO_NON_FERMA_TESTO), TipoAvvisoSeguito.FERMATA,
            )
        }
        val binario = controllaBinario(treno.sigla, if (salito) Seguito.doveScendi(a, treno.scendi) else Seguito.doveSali(a, treno), salito)
        val ritardo = if (primo) null else controllaRitardo(a, treno)
        if (treno.opzioni.binario && !primo) binario?.let { avvisi += it }
        if (treno.opzioni.ritardo) ritardo?.let { avvisi += it }
        return avvisi
    }

    /**
     * Come [controlla], ma se la coincidenza sembra a rischio guarda prima quanto ritarda il treno dopo: se aspetta anche lui
     * non c'è niente da dire.
     */
    @Throws(Exception::class)
    suspend fun controllaConCambio(viaggiaTreno: ViaggiaTreno, a: Andamento, treno: TrenoSeguito, adessoMs: Long): List<AvvisoSeguito> {
        val prossimo = treno.seguenti.firstOrNull()
        val daChiedere = prossimo != null && treno.opzioni.coincidenza && "coincidenza-${prossimo.numero}" !in memoria.fatti &&
            minutiPerCambiare(a, treno, 0)?.let { (restano, servono) -> restano < servono } == true
        val ritardo = if (!daChiedere) 0 else withTimeoutOrNull(6_000) {
            try {
                viaggiaTreno.andamentoDelTratto(prossimo)?.takeIf { !it.soppresso }?.ritardo
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } ?: 0
        // I posti da vedere sono un di più: se qualcosa va storto gli avvisi già trovati non si perdono.
        val viste = try {
            viste(a, treno, adessoMs)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        return controlla(a, treno, adessoMs, ritardo.coerceAtLeast(0)) + viste
    }

    /** «I posti più belli»: poco prima, una volta per posto. */
    private suspend fun viste(a: Andamento, treno: TrenoSeguito, adessoMs: Long): List<AvvisoSeguito> {
        if (!treno.opzioni.finestrino || a.soppresso || Seguito.sceso(a, treno) || !Seguito.salito(a, treno, adessoMs)) return emptyList()
        val f = SchedaFinestrino.perSeguito(treno, a) ?: return emptyList()
        return SchedaFinestrino.avvisi(f, adessoMs).filter { adessoMs >= it.quandoMs && adessoMs <= it.inizioMs + 60_000L && nuovo(it.id) }
            .map { AvvisoSeguito(it.titolo(adessoMs), it.sotto, TipoAvvisoSeguito.FINESTRINO) }
    }

    /** I minuti che restano per il cambio e quelli che servono, se il treno dopo parte con [ritardoDopo] minuti di ritardo. */
    private fun minutiPerCambiare(a: Andamento, treno: TrenoSeguito, ritardoDopo: Int): Pair<Int, Int>? {
        val prossimo = treno.seguenti.firstOrNull() ?: return null
        val scendi = Seguito.doveScendi(a, treno.scendi) ?: return null
        val arrivo = Seguito.arrivoStimato(a, treno.scendi) ?: return null
        val programmato = scendi.arrivoProgrammatoMs ?: scendi.orarioProgrammatoMs ?: arrivo
        val previsti = ((prossimo.partenzaMs - programmato) / 60_000L).toInt()
        return ((prossimo.partenzaMs - arrivo) / 60_000L).toInt() + ritardoDopo to
            // Che il cambio è stretto già nell'orario si sapeva prima di partire: l'avviso è per un ritardo.
            minOf(TempoCambio.servono(previsti), previsti.coerceAtLeast(0))
    }

    fun controlla(a: Andamento, treno: TrenoSeguito, adessoMs: Long): List<AvvisoSeguito> = controlla(a, treno, adessoMs, 0)

    /** Tutti gli avvisi di «Segui il treno», secondo le scelte; [ritardoDopo] è il ritardo del treno della coincidenza. */
    fun controlla(a: Andamento, treno: TrenoSeguito, adessoMs: Long, ritardoDopo: Int): List<AvvisoSeguito> {
        val o = treno.opzioni
        // Sceso: quello che succede al treno dopo non ti riguarda più.
        if (Seguito.sceso(a, treno) && !a.soppresso) return emptyList()
        val salito = Seguito.salito(a, treno, adessoMs)
        val avvisi = cambiamenti(a, treno, salito).toMutableList()
        if (a.soppresso) return avvisi
        val minuto = 60_000L
        val sali = Seguito.doveSali(a, treno)
        val partenza = Seguito.partenzaStimata(a, treno.sali)?.takeIf { sali?.soppressa != true }
        val daDove = sali?.nomeBello ?: ""
        if (o.primaDellaPartenza && !salito && partenza != null &&
            adessoMs in (partenza - ANTICIPO_PARTENZA * minuto)..partenza && nuovo("partenza-" + sali?.codice)
        ) {
            val binario = sali?.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""
            avvisi += AvvisoSeguito(
                Testi.t(Chiave.AVVISO_PARTE_TRA, treno.sigla, ((partenza - adessoMs + minuto - 1) / minuto).coerceAtLeast(1).toString()),
                Testi.t(Chiave.AVVISO_PARTE_TESTO, OraRoma.oraMinuti(partenza), daDove) + binario + Seguito.promemoria(treno, a, adessoMs),
                TipoAvvisoSeguito.PARTENZA,
            )
        }
        val piedi = treno.minutiAPiedi
        if (o.uscire && piedi != null && !salito && partenza != null &&
            adessoMs in (partenza - (piedi + MARGINE_USCITA) * minuto)..partenza && nuovo("uscire-" + sali?.codice)
        ) {
            avvisi += AvvisoSeguito(
                Testi.t(Chiave.AVVISO_USCIRE),
                Testi.t(Chiave.AVVISO_USCIRE_TESTO, treno.sigla, OraRoma.oraMinuti(partenza), daDove, piedi.toString()),
                TipoAvvisoSeguito.USCIRE,
            )
        }
        val atteso = Seguito.fermata(a, treno.attesoA)?.takeIf { !it.soppressa }
        val arrivoAtteso = Seguito.arrivoStimato(a, treno.attesoA)
        if (o.arrivoA && atteso != null && !a.superata(atteso) && arrivoAtteso != null &&
            adessoMs >= arrivoAtteso - o.anticipoArrivo * minuto && nuovo("arrivo-" + atteso.codice)
        ) {
            avvisi += AvvisoSeguito(
                Testi.t(Chiave.AVVISO_ARRIVA_A, treno.sigla, atteso.nomeBello),
                Testi.t(Chiave.ARRIVO_PREVISTO, OraRoma.oraMinuti(arrivoAtteso)) + (atteso.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""),
                TipoAvvisoSeguito.ARRIVO,
            )
        }
        val scendi = Seguito.doveScendi(a, treno.scendi)
        val arrivo = Seguito.arrivoStimato(a, treno.scendi)
        val prossimo = treno.seguenti.firstOrNull()
        if (o.coincidenza && prossimo != null && scendi != null && arrivo != null) {
            val (restano, servono) = minutiPerCambiare(a, treno, ritardoDopo) ?: (0 to 0)
            if (restano < servono && nuovo("coincidenza-" + prossimo.numero)) {
                avvisi += AvvisoSeguito(
                    Testi.t(Chiave.COINCIDENZA_RISCHIO, scendi.nomeBello),
                    Testi.t(Chiave.AVVISO_COINCIDENZA, OraRoma.oraMinuti(arrivo), restano.coerceAtLeast(0).toString(), prossimo.sigla),
                    TipoAvvisoSeguito.COINCIDENZA,
                )
            }
        }
        // «5 minuti prima o alla fermata precedente»: alla precedente solo se da lì manca poco.
        val validi = a.fermate.filter { !it.soppressa }
        val precedente = scendi?.let { validi.getOrNull(validi.indexOf(it) - 1) }?.takeIf { it != sali }
        if (o.sveglia && salito && scendi != null && arrivo != null &&
            (adessoMs >= arrivo - ANTICIPO_SVEGLIA * minuto || (precedente?.passata == true && adessoMs >= arrivo - MASSIMO_SVEGLIA * minuto)) &&
            nuovo("sveglia-" + scendi.codice)
        ) {
            val mancano = ((arrivo - adessoMs + minuto - 1) / minuto).coerceAtLeast(1)
            avvisi += AvvisoSeguito(
                Testi.t(Chiave.AVVISO_SCENDI, scendi.nomeBello, mancano.toString()),
                Testi.t(Chiave.ARRIVO_PREVISTO, OraRoma.oraMinuti(arrivo)) + (scendi.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""),
                TipoAvvisoSeguito.SVEGLIA,
            )
        }
        return avvisi
    }

    companion object {
        const val ANTICIPO_PARTENZA = 10
        const val ANTICIPO_SVEGLIA = 5

        /** Quanto prima, al massimo, suona la sveglia quando il treno lascia la fermata precedente. */
        const val MASSIMO_SVEGLIA = 12

        /** Il ritardo da cui si avvisa, e di quanto deve crescere per avvisare ancora. */
        const val SOGLIA_RITARDO = 5

        private val formato = Json { ignoreUnknownKeys = true }

        private fun nome(treno: TrenoSeguito) = "${treno.numero}-${treno.dataPartenzaMs}"

        /** Quello salvato con [salva], se è dello stesso treno; altrimenti uno nuovo. */
        fun da(salvato: String?, treno: TrenoSeguito): ControlloAvvisi {
            val memoria = salvato?.let { runCatching { formato.decodeFromString<MemoriaAvvisi>(it) }.getOrNull() }
            return if (memoria != null && memoria.treno == nome(treno)) ControlloAvvisi(memoria) else ControlloAvvisi(treno)
        }

        /** Minuti in più per uscire di casa (porta, scale, biglietto). */
        const val MARGINE_USCITA = 2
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
    val VISTE = List(6) { "vista$it" }
    val TUTTI = listOf(PARTENZA, USCIRE, ARRIVO, SVEGLIA) + VISTE

    fun per(a: Andamento, treno: TrenoSeguito, adessoMs: Long): List<AvvisoProgrammato> {
        if (a.soppresso || Seguito.sceso(a, treno)) return emptyList()
        val o = treno.opzioni
        val minuto = 60_000L
        val avvisi = mutableListOf<AvvisoProgrammato>()
        val sali = Seguito.doveSali(a, treno)
        val salito = Seguito.salito(a, treno, adessoMs)
        val partenza = Seguito.partenzaStimata(a, treno.sali)?.takeIf { sali?.soppressa != true }
        val daDove = sali?.nomeBello ?: ""
        if (!salito && partenza != null) {
            if (o.primaDellaPartenza) {
                avvisi += AvvisoProgrammato(
                    PARTENZA, partenza - ControlloAvvisi.ANTICIPO_PARTENZA * minuto,
                    Testi.t(Chiave.AVVISO_PARTE_TRA, treno.sigla, ControlloAvvisi.ANTICIPO_PARTENZA.toString()),
                    Testi.t(Chiave.AVVISO_PARTE_TESTO, OraRoma.oraMinuti(partenza), daDove) +
                        (sali?.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: "") +
                        Seguito.promemoria(treno, a, partenza - ControlloAvvisi.ANTICIPO_PARTENZA * minuto),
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
        val atteso = Seguito.fermata(a, treno.attesoA)?.takeIf { !it.soppressa && !a.superata(it) }
        val arrivoAtteso = Seguito.arrivoStimato(a, treno.attesoA)
        if (o.arrivoA && atteso != null && arrivoAtteso != null) {
            avvisi += AvvisoProgrammato(
                ARRIVO, arrivoAtteso - o.anticipoArrivo * minuto, Testi.t(Chiave.AVVISO_ARRIVA_A, treno.sigla, atteso.nomeBello),
                Testi.t(Chiave.ARRIVO_PREVISTO, OraRoma.oraMinuti(arrivoAtteso)) + (atteso.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""),
                TipoAvvisoSeguito.ARRIVO,
            )
        }
        val scendi = Seguito.doveScendi(a, treno.scendi)
        val arrivo = Seguito.arrivoStimato(a, treno.scendi)
        if (o.sveglia && scendi != null && arrivo != null) {
            avvisi += AvvisoProgrammato(
                SVEGLIA, arrivo - ControlloAvvisi.ANTICIPO_SVEGLIA * minuto,
                Testi.t(Chiave.AVVISO_SCENDI, scendi.nomeBello, ControlloAvvisi.ANTICIPO_SVEGLIA.toString()),
                Testi.t(Chiave.ARRIVO_PREVISTO, OraRoma.oraMinuti(arrivo)) + (scendi.binario?.let { " · " + Testi.t(Chiave.BINARIO, it) } ?: ""),
                TipoAvvisoSeguito.SVEGLIA,
            )
        }
        return avvisi.filter { it.quandoMs > adessoMs }.sortedBy { it.quandoMs }
    }
}
