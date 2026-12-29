package it.miotreno.core.schermate

import it.miotreno.core.citta.Luogo
import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.citta.Punto
import it.miotreno.core.citta.TipoTratto
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.SaluteFonti
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.UnisciSoluzioni
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.puntualita.StatistichePuntualita
import it.miotreno.core.risultati.Coincidenza
import it.miotreno.core.risultati.FiltroSoluzioni
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.risultati.SoluzioneViva
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.risultati.TrattoVivo
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

// Quello che si vede nei risultati, uguale su Android e iPhone: ogni piattaforma lo disegna con il suo stile.

/** Il binario: confermato, cambiato (col vecchio) o solo previsto dall'orario. */
enum class StatoBinario { CONFERMATO, CAMBIATO, PREVISTO }

/** La fascia del cambio sopra un tratto (coincidenza che regge, a rischio, persa, in orario). */
data class FasciaCambio(val stato: StatoCoincidenza, val titolo: String, val sotto: String, val storico: String?)

/** Un treno dentro una scheda dei risultati. */
data class TrattoScheda(
    val treno: String,
    val parte: String,
    val da: String,
    val binarioDa: String?,
    val statoBinarioDa: StatoBinario,
    val binarioDaPrima: String?,
    val arriva: String,
    val a: String,
    val binarioA: String?,
    val ritardo: Int?,
    val storico: Boolean,
    val soppresso: Boolean,
    val nota: String?,
    val cambio: FasciaCambio? = null,
    /** Preferenza «Viaggio con la bici»: sui regionali la bici sale (con la regola del treno). */
    val bici: Boolean = false,
    /** Bus o metro fra due stazioni: niente ritardo né binario. */
    val inCitta: Boolean = false,
)

/** Una scheda dei risultati: i treni, durata e cambi, prezzo. */
data class SchedaRisultato(
    val chiave: String,
    val tratti: List<TrattoScheda>,
    val durata: String,
    val cambi: String,
    val statoCambi: StatoCoincidenza?,
    val prezzo: String?,
    val preferita: Boolean = false,
    /** «Porta a porta»: la strada in città; senza treni è tutto il viaggio. */
    val urbano: StradaUrbana? = null,
    /** «Arrivo entro»: «L'ultimo comodo · arrivi 12 min prima». */
    val entro: EtichettaEntro? = null,
)

internal fun nomeLungo(t: TrattoVivo): String {
    if (t.tappa.inCitta) return Testi.t(Chiave.MEZZI_URBANI)
    val numero = t.tappa.numero
    val nome = t.tappa.categoria.ifBlank { t.tappa.sigla }
    return if (numero != null) "$nome $numero" else nome
}

private fun fascia(c: Coincidenza): FasciaCambio {
    val stazione = NomiStazioni.bello(c.stazione)
    // Se il primo treno fa perdere il secondo si dice come per un cambio.
    if (c.sosta && c.stato != StatoCoincidenza.PERSA) return PassandoPer.fascia(c, stazione)
    val storico = c.riesce?.let { (volte, campioni) -> Testi.t(Chiave.RIESCE_VOLTE, volte.toString(), campioni.toString()) }
    return when (c.stato) {
        StatoCoincidenza.REGGE -> FasciaCambio(
            c.stato, Testi.t(Chiave.COINCIDENZA_REGGE, stazione),
            Testi.t(Chiave.COINCIDENZA_REGGE_SOTTO, c.arriviAlle ?: "", c.restano.toString()), storico,
        )
        StatoCoincidenza.RISCHIO -> FasciaCambio(
            c.stato, Testi.t(Chiave.COINCIDENZA_RISCHIO, stazione),
            Testi.t(Chiave.COINCIDENZA_RISCHIO_SOTTO, c.arriviAlle ?: "", c.restano.toString(), c.servono.toString()), storico,
        )
        StatoCoincidenza.PERSA -> FasciaCambio(
            c.stato, Testi.t(Chiave.COINCIDENZA_PERSA, stazione),
            c.arriviAlle?.let { Testi.t(Chiave.COINCIDENZA_PERSA_SOTTO, it, c.parteAlle) } ?: Testi.t(Chiave.COINCIDENZA_SOPPRESSA),
            null,
        )
        StatoCoincidenza.ORARIO -> FasciaCambio(
            c.stato, Testi.t(Chiave.CAMBIO_A, stazione), Testi.t(Chiave.COINCIDENZA_MINUTI, c.restano.toString()), storico,
        )
    }
}

/** Da una soluzione con i dati di adesso alla scheda della tavola. */
fun schedaDa(v: SoluzioneViva, preferita: Boolean, bici: Boolean = false): SchedaRisultato {
    val s = v.soluzione
    val tratti = v.tratti.mapIndexed { i, t ->
        val vivo = t.ritardoPartenza
        val solito = t.statistichePartenza?.ritardoSolito
        val inOrario = t.volteInOrarioArrivo()
        TrattoScheda(
            treno = nomeLungo(t),
            parte = t.tappa.partenza,
            da = NomiStazioni.bello(t.tappa.origine),
            binarioDa = t.binarioPartenza,
            statoBinarioDa = when {
                t.binarioPartenzaPrima != null -> StatoBinario.CAMBIATO
                t.binarioPartenzaConfermato -> StatoBinario.CONFERMATO
                else -> StatoBinario.PREVISTO
            },
            binarioDaPrima = t.binarioPartenzaPrima,
            arriva = t.tappa.arrivo,
            a = NomiStazioni.bello(t.tappa.destinazione),
            binarioA = t.binarioArrivo,
            ritardo = vivo ?: solito,
            storico = vivo == null && solito != null,
            soppresso = t.soppresso,
            nota = listOfNotNull(
                // Il tratto a piedi verso la stazione accanto (la ferrovia del posto), dall'orario sul telefono.
                t.tappa.piediPrimaMinuti?.let { m ->
                    val daDove = if (i == 0) s.origine else v.tratti[i - 1].tappa.destinazione
                    Testi.t(Chiave.A_PIEDI_DA, m.toString(), NomiStazioni.bello(daDove))
                },
                when {
                    vivo != null -> Testi.t(Chiave.PARTE_ALLE, OraRoma.oraMinuti(partenzaPrevista(t.tappa.partenzaMs, vivo)))
                    inOrario != null -> Testi.t(Chiave.IN_ORARIO_VOLTE, inOrario.first.toString(), inOrario.second.toString())
                    else -> null
                },
                t.tappa.piediDopoMinuti?.let { m -> Testi.t(Chiave.A_PIEDI_FINO, m.toString(), NomiStazioni.bello(if (i + 1 == s.sosta) s.tratte[i + 1].origine else s.destinazione)) },
                if (t.tappa.indicativo) Testi.t(Chiave.ORARIO_INDICATIVO) else null,
                if (t.tappa.inCitta) Testi.t(Chiave.BIGLIETTO_SEPARATO) else null,
            ).joinToString(" · ").ifEmpty { null },
            cambio = if (i > 0) v.coincidenze.getOrNull(i - 1)?.let { fascia(it) } else null,
            bici = bici && PreferenzeViaggio.tipoDi(t.tappa) == TipoPreferenza.REGIONALI,
            inCitta = t.tappa.inCitta,
        )
    }
    val peggiore = v.coincidenzaPeggiore
    val cambi = when {
        s.tratte.isEmpty() -> cambiInCitta(s)
        peggiore?.stato == StatoCoincidenza.PERSA -> PassandoPer.cambi(s, Formati.cambi(s.cambi)) + " · " + Testi.t(Chiave.COINCIDENZA_PERSA_BREVE)
        peggiore?.stato == StatoCoincidenza.RISCHIO && s.cambi == 1 -> PassandoPer.cambi(s, Testi.t(Chiave.UN_CAMBIO_RISCHIO))
        peggiore?.stato == StatoCoincidenza.RISCHIO -> PassandoPer.cambi(s, Testi.t(Chiave.CAMBI_UNO_RISCHIO, s.cambi.toString()))
        else -> PassandoPer.cambi(s, Formati.cambi(s.cambi))
    }
    return SchedaRisultato(
        chiave = chiaveSoluzione(s),
        tratti = tratti,
        durata = Formati.durata(s.durataMinuti).let { if (s.conMappe) Testi.t(Chiave.DURATA_PIU_STRADA, it) else it },
        cambi = cambi,
        statoCambi = peggiore?.stato,
        prezzo = s.prezzoCentesimi?.let { Testi.t(Chiave.PREZZO_DA, Formati.euro(it)) },
        preferita = preferita,
        urbano = SchedaUrbana.strada(s),
    )
}

/** Un viaggio senza treni: «Diretto», «1 cambio», o «A piedi». */
internal fun cambiInCitta(s: Soluzione): String {
    val mezzi = s.prima.count { it.tipo == TipoTratto.MEZZO }
    return if (mezzi == 0) Testi.t(Chiave.URBANO_SOLO_PIEDI) else Formati.cambi(mezzi - 1)
}

/** Una sola per ogni viaggio, e la stessa quando arriva un ritardo: gli elenchi si rompono con due chiavi uguali. */
fun chiaveSoluzione(s: Soluzione): String {
    val treni = s.tratte.joinToString("+") { (it.numero ?: 0).toString() }
    return if (s.tratte.isEmpty()) "${s.partenzaMs}-${s.arrivoMs}-" + s.prima.filter { it.tipo == TipoTratto.MEZZO }.joinToString("+") { "${it.linea}@${it.partenzaMs / 60_000L}" }
    else if (s.prima.isEmpty() && s.dopo.isEmpty()) "${s.partenzaMs}-${s.arrivoMs}-$treni"
    else "${s.partenzaMs}-${s.tratte.last().arrivoMs}-$treni-${s.tratte.first().origine}"
}

/** Una soluzione in una scheda sola, come nella tavola iOS-Risultati: orari, treni, binario, ritardo e un avviso. */
data class RigaRisultato(
    val chiave: String,
    val parte: String,
    val arriva: String,
    /** «Frecciarossa 9542 + Regionale veloce 2013». */
    val treni: String,
    val binario: String?,
    val statoBinario: StatoBinario,
    val binarioPrima: String?,
    val ritardo: Int?,
    val storico: Boolean,
    val soppresso: Boolean,
    val durata: String,
    val cambi: String,
    val statoCambi: StatoCoincidenza?,
    /** «parte alle 17:45», «27/30 in orario», «arrivo domani», minuti a piedi. */
    val nota: String?,
    val prezzo: String?,
    val preferita: Boolean,
    /** La coincidenza a rischio o persa. */
    val avviso: FasciaCambio?,
    /** «Porta a porta»: «Esci alle 7:52 · Metro B» e «Poi Bus 64 · sei lì alle 9:10»; null senza. */
    val prima: String? = null,
    val dopo: String? = null,
) {
    /** C'è almeno un treno: un viaggio solo di metro e bus non si mette fra i preferiti. */
    var conTreno: Boolean = true
        internal set

    /** «Arrivo entro»: «L'ultimo comodo · arrivi 12 min prima». */
    var entro: EtichettaEntro? = null
}

fun rigaDa(v: SoluzioneViva, preferita: Boolean): RigaRisultato {
    val scheda = schedaDa(v, preferita)
    val primo = scheda.tratti.firstOrNull()
    val s = v.soluzione
    val note = listOfNotNull(
        primo?.nota,
        scheda.tratti.drop(1).lastOrNull()?.nota?.takeIf { s.tratte.lastOrNull()?.piediDopoMinuti != null },
        PassandoPer.nota(v),
        Testi.t(Chiave.ARRIVO_DOMANI).takeIf { !OraRoma.stessoGiorno(s.partenzaMs, s.arrivoMs) },
    )
    val avviso = scheda.tratti.mapNotNull { it.cambio }
        .filter { it.stato == StatoCoincidenza.PERSA || it.stato == StatoCoincidenza.RISCHIO }
        .maxByOrNull { if (it.stato == StatoCoincidenza.PERSA) 1 else 0 }
    return RigaRisultato(
        chiave = scheda.chiave,
        parte = s.partenza,
        arriva = s.arrivo,
        // Senza treni: «Metro B + Bus 64».
        treni = if (primo == null) SchedaUrbana.mezzi(s.prima) else scheda.tratti.joinToString(" + ") { it.treno },
        binario = primo?.binarioDa,
        statoBinario = primo?.statoBinarioDa ?: StatoBinario.PREVISTO,
        binarioPrima = primo?.binarioDaPrima,
        ritardo = primo?.ritardo,
        storico = primo?.storico == true,
        soppresso = scheda.tratti.any { it.soppresso },
        durata = scheda.durata,
        cambi = scheda.cambi,
        statoCambi = scheda.statoCambi,
        nota = note.joinToString(" · ").ifEmpty { null },
        prezzo = scheda.prezzo,
        preferita = preferita,
        avviso = avviso,
        prima = scheda.urbano?.brevePrima?.takeIf { primo != null },
        dopo = scheda.urbano?.breveDopo,
    ).also { it.conTreno = primo != null }
}

/** Le soluzioni di un orario salvato, senza ritardi né statistiche. */
fun righeSalvate(soluzioni: List<Soluzione>): List<RigaRisultato> = soluzioni.map { s ->
    val tratti = s.tratte.map { Risultati.tratto(it, null, false, null) }
    rigaDa(SoluzioneViva(s, tratti, Risultati.coincidenze(s, tratti)), preferita = false)
}

/** La ricerca collegata alle fonti: lefrecce.it per orari e prezzi, l'orario sul telefono, ViaggiaTreno per i ritardi. */
class RicercaSoluzioni(private val leFrecce: LeFrecce, private val viaggiaTreno: ViaggiaTreno) {
    private val trovate = mutableListOf<SoluzioneViva>()
    private var ids: Pair<Long, Long>? = null
    private var pagine = 0

    val soluzioni: List<SoluzioneViva> get() = trovate.toList()

    /** Quando sono arrivati i dati; null prima della prima ricerca riuscita. */
    var quandoMs: Long? = null
        private set

    /** «Tempo reale · aggiornati alle 8:12», com'era quando sono arrivati; null se non ci sono treni. */
    var aggiornati: String? = null
        private set

    /** I ritardi sono arrivati insieme agli orari (o non c'è niente da dire). */
    var vivi: Boolean = true
        private set

    /** Che cosa manca in questi risultati e perché, sotto l'elenco; null se c'è tutto. */
    var manca: String? = null
        private set

    private fun arrivati(da: Stazione, a: Stazione) {
        val ora = adessoMs()
        quandoMs = ora
        // Metro e bus hanno solo l'orario previsto: «tempo reale» si dice dei treni.
        vivi = SaluteFonti.vivi(ora)
        aggiornati = if (trovate.any { it.tratti.isNotEmpty() }) SaluteFonti.aggiornati(ora, breve = true) else null
        val citta = PortaAPorta.reti?.nonScaricate.orEmpty().takeIf { (porta != null || via != null && (Luogo.vale(da.codice) || Luogo.vale(a.codice))) && it.isNotEmpty() }?.sorted()?.joinToString(", ")
        manca = listOfNotNull(
            citta?.let { Testi.t(Chiave.MEZZI_DA_SCARICARE, it) },
            Testi.t(Chiave.ORARIO_SENZA_TPER).takeIf { !SaluteFonti.dalVivo && mancanoTreni(da, a) },
        ).joinToString("\n").ifEmpty { null }
    }

    /** Fra [da] e [a] ci sono dei treni che l'orario sul telefono non ha: senza rete si deve sapere. */
    private fun mancanoTreni(da: Stazione, a: Stazione): Boolean {
        val o = ProssimiTreni.calcolo?.orario ?: return false
        return listOf(da, a).any { s -> (Luogo.punto(s.codice) ?: o.nodo(s.codice)?.let { Punto(o.nodi[it].latitudine, o.nodi[it].longitudine) })?.let(o::incompletoVicino) == true }
    }

    /** Non ce ne sono altre da caricare. */
    var fine: Boolean = false
        private set

    /** Da quando cercare le prossime (serve per chiedere all'orario sul telefono). */
    val prossimaPartenzaMs: Long? get() =
        if (porta != null) trovate.maxOfOrNull { it.soluzione.partenzaMs }?.let { it + 60_000L }
        else trovate.lastOrNull { it.tratti.isNotEmpty() }?.let { it.soluzione.partenzaMs + 60_000L }

    /**
     * Come Binario: le soluzioni di lefrecce (Trenitalia, con il prezzo) più quelle calcolate sul telefono
     * ([dalTelefono]: Italo, regionali, cambi fra imprese); senza rete restano quelle del telefono.
     * Restituisce false se non risponde nessuno.
     */
    @Throws(Exception::class)
    suspend fun cerca(
        da: Stazione, a: Stazione, partenzaMs: Long, dalTelefono: List<Soluzione>, statistiche: StatistichePuntualita?,
    ): Boolean {
        entroMs = null
        via = null
        ids = null
        pagine = 0
        porta = (da to a).takeIf { Luogo.vale(da.codice) || Luogo.vale(a.codice) }
        if (porta != null) return primePorta(da, a, partenzaMs, statistiche)
        val dalSito = protetta { daLeFrecce(da, a, partenzaMs) { ids = it } }
        val unite = UnisciSoluzioni.unisci(dalSito.orEmpty(), dalTelefono)
        if (unite.isEmpty() && dalSito == null) return false
        val vive = protetta { Risultati.arricchisci(viaggiaTreno, statistiche, unite) } ?: return false
        trovate.clear()
        trovate += vive
        arrivati(da, a)
        fine = unite.isEmpty()
        return true
    }

    /** Le soluzioni di lefrecce.it; null se una stazione non la vende. */
    private suspend fun daLeFrecce(da: Stazione, a: Stazione, partenzaMs: Long, conId: (Pair<Long, Long>) -> Unit = {}): List<Soluzione>? {
        // Le ferrovie regionali lefrecce non le vende: solo il telefono.
        val vendute = ProssimiTreni.venduta(da.codice) && ProssimiTreni.venduta(a.codice)
        val idDa = (if (vendute) leFrecce.idDi(da) else null) ?: return null
        val idA = leFrecce.idDi(a) ?: return null
        conId(idDa to idA)
        return leFrecce.soluzioni(idDa, idA, partenzaMs)
    }

    /** «Arrivo entro»: l'ora a cui bisogna essere là; null se si cerca per ora di partenza. */
    var entroMs: Long? = null
        private set

    /**
     * «Devo essere a Milano entro le 9:30»: le ultime soluzioni che arrivano in tempo, dalla più comoda. Nessuna fonte cerca per ora
     * di arrivo: si chiede da un po' prima, quanto lo dice l'orario sul telefono ([ArrivoEntro.ultime]). I treni di lefrecce.it
     * restano quelli che dà lei; il telefono aggiunge Italo e le ferrovie regionali. Falso se non risponde nessuno.
     */
    @Throws(Exception::class)
    suspend fun cercaEntro(da: Stazione, a: Stazione, entroMs: Long, statistiche: StatistichePuntualita?): Boolean {
        this.entroMs = entroMs
        via = null
        val adesso = adessoMs()
        if (Luogo.vale(da.codice) || Luogo.vale(a.codice)) return cercaEntroPorta(da, a, entroMs, adesso, statistiche)
        porta = null
        ids = null
        val calcolo = ProssimiTreni.calcolo
        fun telefono(ms: Long) = calcolo?.soluzioni(da.codice, a.codice, ms).orEmpty()
        val (durata, dalTelefono) = withContext(Dispatchers.Default) {
            val saggio = telefono(maxOf(adesso, entroMs - 3 * ORA_MS)).ifEmpty { telefono(maxOf(adesso, entroMs - 12 * ORA_MS)) }
            val durata = saggio.minOfOrNull { it.arrivoMs - it.partenzaMs }
            durata to if (durata == null) emptyList() else ArrivoEntro.ultime(adesso, entroMs, durata) { telefono(it) }
        }
        // La terza dal fondo dice da quando chiedere: su una linea fitta basta una pagina.
        val stretta = dalTelefono.getOrNull(dalTelefono.size - 3)?.let { entroMs - it.partenzaMs - 74 * 60_000L } ?: durata
        val dalSito = protetta {
            var primaRisposta: List<Soluzione>? = null
            ArrivoEntro.ultime(adesso, entroMs, stretta, dalTelefono.size.coerceIn(1, 3)) { ms ->
                val coppia = ids
                val pagina = if (coppia != null) leFrecce.soluzioni(coppia.first, coppia.second, ms) else daLeFrecce(da, a, ms) { ids = it }
                if (primaRisposta == null) primaRisposta = pagina
                pagina.orEmpty()
            }.takeIf { primaRisposta != null }
        }
        val unite = ArrivoEntro.utili(UnisciSoluzioni.unisci(dalSito.orEmpty(), dalTelefono, Long.MAX_VALUE))
        if (unite.isEmpty() && dalSito == null && durata == null) return false
        return mostraEntro(da, a, unite, protetta { Risultati.arricchisci(viaggiaTreno, statistiche, unite.takeLast(ArrivoEntro.QUANTE)) })
    }

    private fun mostraEntro(da: Stazione, a: Stazione, unite: List<Soluzione>, vive: List<SoluzioneViva>?): Boolean {
        trovate.clear()
        trovate += (vive ?: return false).sortedByDescending { it.soluzione.partenzaMs }
        arrivati(da, a)
        fine = true
        return unite.isEmpty() || trovate.isNotEmpty()
    }

    /** Con un indirizzo la strada in città cambia a ogni ora: si cerca avanti come al solito e si tiene quello che arriva in tempo. */
    private suspend fun cercaEntroPorta(da: Stazione, a: Stazione, entroMs: Long, adesso: Long, statistiche: StatistichePuntualita?): Boolean {
        porta = da to a
        var risposta = false
        for (ore in listOf(3L, 7L)) {
            pagine = 0
            fine = false
            trovate.clear()
            val inizio = maxOf(adesso, entroMs - ore * ORA_MS)
            if (!primePorta(da, a, inizio, statistiche)) continue
            risposta = true
            while (!fine && (trovate.minOfOrNull { it.soluzione.arrivoMs - it.soluzione.partenzaMs } ?: 0L) + (prossimaPartenzaMs ?: entroMs) <= entroMs) altre(emptyList(), statistiche)
            if (trovate.any { it.soluzione.arrivoMs <= entroMs } || inizio == adesso) break
        }
        if (!risposta) return false
        val utili = trovate.filter { it.soluzione.arrivoMs <= entroMs }.sortedBy { it.soluzione.partenzaMs }.takeLast(ArrivoEntro.QUANTE)
        return mostraEntro(da, a, utili.map { it.soluzione }, utili)
    }

    /** La tappa di «Passando per», con la partenza e l'arrivo del viaggio. */
    private var via: Triple<Stazione, SostaViaggio, Stazione>? = null

    /** Roma–Milano fermandosi tre ore a Bologna: i treni fino alla tappa e quelli da lì in poi, messi insieme. Falso se non risponde nessuno. */
    @Throws(Exception::class)
    suspend fun cercaVia(da: Stazione, sosta: SostaViaggio, a: Stazione, partenzaMs: Long, statistiche: StatistichePuntualita?): Boolean {
        entroMs = null
        ids = null
        porta = null
        pagine = 0
        via = Triple(da, sosta, a)
        PortaAPorta.reti?.nonScaricate = emptySet()
        val (viaggi, risposta) = conTappa(da, sosta, a, partenzaMs)
        if (viaggi.isEmpty() && !risposta) return false
        val vive = protetta { arricchisciPorta(viaggi, statistiche) } ?: return false
        trovate.clear()
        trovate += vive
        arrivati(da, a)
        fine = viaggi.isEmpty()
        return true
    }

    private suspend fun conTappa(da: Stazione, sosta: SostaViaggio, a: Stazione, partenzaMs: Long): Pair<List<Soluzione>, Boolean> = coroutineScope {
        // Di passaggio serve anche il viaggio intero, per il prezzo; in ogni caso intanto si trova il codice dell'arrivo.
        val interi = async { if (sosta.minuti == 0) pezzo(da, a, partenzaMs).first else emptyList<Soluzione>().also { protetta { if (!Luogo.vale(a.codice)) leFrecce.idDi(a) } } }
        // Da quando servono i treni dopo la tappa lo dice intanto l'orario sul telefono: così si chiedono insieme ai primi.
        val chieste = mutableListOf<Pair<Long, Deferred<Pair<List<Soluzione>, Boolean>>>>()
        fun chiedi(ms: Long) = async { pezzo(sosta.dove, a, ms) }.also { chieste += ms to it }
        fun arrivi(s: List<Soluzione>) = (s.minOf { it.arrivoMs } + sosta.minuti * 60_000L)..(s.maxOf { it.arrivoMs } + sosta.minuti * 60_000L)
        suspend fun telefono(x: Stazione, y: Stazione, ms: Long) =
            if (Luogo.vale(x.codice) || Luogo.vale(y.codice)) null else withContext(Dispatchers.Default) { ProssimiTreni.calcolo?.soluzioni(x.codice, y.codice, ms) }

        /**
         * Su una linea fitta (Bologna–Milano) una pagina di lefrecce.it è mezz'ora di viaggi, su una con pochi treni mezza giornata: quanto
         * è fitta lo dice l'orario sul telefono, e le pagine si chiedono insieme. Una per volta, ognuna aspetterebbe due secondi.
         */
        suspend fun chiediFra(quando: LongRange) {
            val otto = telefono(sosta.dove, a, quando.first)?.maxOfOrNull { it.partenzaMs }?.let { it - quando.first } ?: (3 * ORA_MS)
            val passo = if (otto < 3 * ORA_MS) maxOf(otto / 4, ORA_MS / 2) else otto / 2
            for (i in 0 until PAGINE_DOPO_TAPPA) (quando.first + i * passo).takeIf { i == 0 || it <= quando.last }?.let { chiedi(it) }
        }
        val previste = telefono(da, sosta.dove, partenzaMs)
        if (!previste.isNullOrEmpty()) chiediFra(arrivi(ArrivoEntro.utili(previste)))
        // Un regionale con due cambi che arriva cinque ore dopo gli altri allungherebbe la ricerca fino a sera, per niente.
        val (prime, risposta) = pezzo(da, sosta.dove, partenzaMs).let { (s, letta) -> ArrivoEntro.utili(s) to letta }
        if (prime.isEmpty()) {
            chieste.forEach { it.second.cancel() }
            return@coroutineScope emptyList<Soluzione>() to risposta
        }
        val servono = arrivi(prime)
        if (chieste.isEmpty()) chiediFra(servono)
        val seconde = mutableListOf<Soluzione>()
        var dopo = false
        var dal = servono.first
        var inPiu = 0
        while (dal <= servono.last) {
            // La prima pagina non ancora letta che comincia prima di [dal]; se non c'è si chiede, senza esagerare.
            val pagina = chieste.filter { it.first <= dal }.minByOrNull { it.first } ?: if (inPiu++ == 2) break else dal to chiedi(dal)
            chieste.removeAll { it.second === pagina.second }
            val (treni, letta) = pagina.second.await()
            dopo = dopo || letta
            seconde += treni
            val fine = treni.maxOfOrNull { it.partenzaMs } ?: if (pagina.first == dal) break else continue
            // Una pagina chiesta molto prima può finire prima di [dal].
            if (fine >= dal) dal = fine + 60_000L
        }
        chieste.forEach { it.second.cancel() }
        val viaggi = PassandoPer.combina(prime, seconde.distinctBy(::chiaveSoluzione), sosta.minuti)
        PassandoPer.conPrezzi(viaggi, interi.await()) to dopo
    }

    /** Un pezzo del viaggio con la tappa: lefrecce.it e l'orario sul telefono; da un indirizzo, con la strada fino alla stazione. */
    private suspend fun pezzo(da: Stazione, a: Stazione, partenzaMs: Long): Pair<List<Soluzione>, Boolean> {
        if (Luogo.vale(da.codice) || Luogo.vale(a.codice)) return treniPorta(da, a, partenzaMs)
        val dalSito = protetta { daLeFrecce(da, a, partenzaMs) }
        val dalTelefono = withContext(Dispatchers.Default) { ProssimiTreni.calcolo?.soluzioni(da.codice, a.codice, partenzaMs) }
        return UnisciSoluzioni.unisci(dalSito.orEmpty(), dalTelefono.orEmpty()) to (dalSito != null || !dalTelefono.isNullOrEmpty())
    }

    /** Gli indirizzi di «Porta a porta», o null se si cerca fra due stazioni. */
    private var porta: Pair<Stazione, Stazione>? = null

    private suspend fun primePorta(da: Stazione, a: Stazione, partenzaMs: Long, statistiche: StatistichePuntualita?): Boolean {
        PortaAPorta.reti?.nonScaricate = emptySet()
        val inCitta = protetta { PortaAPorta.inCitta(da, a, partenzaMs, MASSIMO_IN_CITTA) }.orEmpty()
        val (treni, risposta) = treniPorta(da, a, partenzaMs)
        if (treni.isEmpty() && inCitta.isEmpty() && !risposta) return false
        veloceInCitta = inCitta.minOfOrNull { it.durataMinuti }
        val tutte = inCitta + utili(treni, inCitta)
        val vive = protetta { arricchisciPorta(tutte, statistiche) } ?: return false
        trovate.clear()
        trovate += vive
        arrivati(da, a)
        fine = tutte.isEmpty()
        return true
    }

    /** Quanto ci mette la metro (o il bus) fra i due indirizzi; null se non sono nella stessa città. */
    private var veloceInCitta: Int? = null

    /** Dentro una città il treno si propone solo se è un regionale e ci mette più o meno quanto la metro, o se arriva prima. */
    private fun utili(treni: List<Soluzione>, inCitta: List<Soluzione>): List<Soluzione> {
        val veloce = veloceInCitta ?: return treni
        val prima = inCitta.minOfOrNull { it.arrivoMs } ?: Long.MIN_VALUE
        return treni.filter { s ->
            (s.durataStimata <= veloce + 5 || s.arrivoMs < prima) &&
                s.tratte.all { t -> PreferenzeViaggio.tipoDi(t).let { it == TipoPreferenza.REGIONALI || it == TipoPreferenza.BUS } }
        }
    }

    private suspend fun arricchisciPorta(soluzioni: List<Soluzione>, statistiche: StatistichePuntualita?): List<SoluzioneViva> =
        Risultati.arricchisci(viaggiaTreno, statistiche, soluzioni.distinctBy(::chiaveSoluzione).sortedBy { it.partenzaMs }).map { Risultati.conRitardo(it) }

    /** I viaggi con i treni, dalla porta alla porta; falso se nessuna fonte ha risposto. */
    private suspend fun treniPorta(da: Stazione, a: Stazione, partenzaMs: Long): Pair<List<Soluzione>, Boolean> {
        val coppie = protetta { PortaAPorta.coppie(da, a, partenzaMs) }.orEmpty()
        val dalSito = coroutineScope { coppie.map { c -> async { protetta { daLeFrecce(c.da, c.a, c.partenzaMs) } } }.awaitAll() }
        val treni = coppie.zip(dalSito) { c, sito -> UnisciSoluzioni.unisci(sito.orEmpty(), c.soluzioni).map { c to it } }.flatten()
        return protetta { PortaAPorta.completa(da, a, partenzaMs, treni) }.orEmpty() to (coppie.any { it.soluzioni.isNotEmpty() } || dalSito.any { it != null })
    }

    /** Aggiunge le soluzioni dopo l'ultima (al massimo [MASSIMO_PAGINE] volte). */
    @Throws(Exception::class)
    suspend fun altre(dalTelefono: List<Soluzione>, statistiche: StatistichePuntualita?) {
        val dopo = prossimaPartenzaMs
        if (fine || dopo == null || pagine >= MASSIMO_PAGINE) return
        pagine++
        val viste = trovate.map { chiaveSoluzione(it.soluzione) }.toSet()
        val vive = via?.let { (da, sosta, a) ->
            protetta { arricchisciPorta(conTappa(da, sosta, a, dopo).first.filter { chiaveSoluzione(it) !in viste }, statistiche) }
        } ?: if (via != null) null else porta?.let { (da, a) ->
            val inCitta = if (veloceInCitta == null) emptyList() else protetta { PortaAPorta.inCitta(da, a, dopo, MASSIMO_IN_CITTA) }.orEmpty()
                // A piedi si può sempre: basta dirlo una volta.
                .filter { s -> s.prima.any { it.tipo == TipoTratto.MEZZO } || trovate.none { v -> v.soluzione.tratte.isEmpty() && v.soluzione.prima.none { it.tipo == TipoTratto.MEZZO } } }
            // Lo stesso treno può tornare da un'altra stazione o con un'altra strada: vale quello già mostrato.
            val treni = trovate.mapNotNull { PortaAPorta.ultimoTreno(it.soluzione) }.toSet()
            val nuovi = utili(treniPorta(da, a, dopo).first, inCitta).filter { PortaAPorta.ultimoTreno(it) !in treni }
            protetta { arricchisciPorta((inCitta + nuovi).filter { chiaveSoluzione(it) !in viste }, statistiche) }
        } ?: run {
            val dalSito = ids?.let { (idDa, idA) -> protetta { leFrecce.soluzioni(idDa, idA, dopo) } }
            val nuove = UnisciSoluzioni.unisci(dalSito.orEmpty(), dalTelefono).filter { chiaveSoluzione(it) !in viste }
            protetta { Risultati.arricchisci(viaggiaTreno, statistiche, nuove) }
        }
        if (vive.isNullOrEmpty()) fine = true else trovate += vive
        if (pagine >= MASSIMO_PAGINE) fine = true
    }

    private suspend fun <T> protetta(blocco: suspend () -> T): T? = try {
        blocco()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        /** I treni dopo la tappa: al massimo cinque pagine insieme. */
        private const val PAGINE_DOPO_TAPPA = 5

        /** Quante volte al massimo si caricano altre soluzioni scorrendo. */
        const val MASSIMO_PAGINE = 4

        private const val ORA_MS = 3_600_000L

        /** Quanti viaggi solo con i mezzi della città. */
        private const val MASSIMO_IN_CITTA = 3
    }
}

/** Preferenze, abbonamento, filtri e preferiti applicati ai risultati. */
object SceltaSoluzioni {
    /** I filtri dei risultati, nell'ordine delle tavole. */
    val FILTRI: List<Pair<FiltroSoluzioni, Chiave>> = listOf(
        FiltroSoluzioni.TUTTI to Chiave.FILTRO_TUTTI,
        FiltroSoluzioni.DIRETTI to Chiave.FILTRO_DIRETTI,
        FiltroSoluzioni.PIU_VELOCI to Chiave.FILTRO_VELOCI,
        FiltroSoluzioni.MENO_CAMBI to Chiave.FILTRO_CAMBI,
        FiltroSoluzioni.PIU_AFFIDABILI to Chiave.FILTRO_AFFIDABILI,
    )

    /**
     * Le soluzioni da mostrare: tipi evitati via, preferiti prima, in «Tutti» l'ordine scelto («Metti prima»); con
     * «Solo i treni validi», sulla tratta dell'abbonamento niente Frecce e Italo.
     */
    fun mostrate(soluzioni: List<SoluzioneViva>, dati: DatiUtente, da: Stazione?, a: Stazione?, filtro: FiltroSoluzioni): List<SoluzioneViva> =
        mostrate(soluzioni, dati, da, a, filtro, tutti = false)

    /** [tutti]: anche i treni su cui l'abbonamento non vale («Mostra tutti»). */
    fun mostrate(soluzioni: List<SoluzioneViva>, dati: DatiUtente, da: Stazione?, a: Stazione?, filtro: FiltroSoluzioni, tutti: Boolean): List<SoluzioneViva> =
        mostrate(soluzioni, dati, da, a, filtro, tutti, entro = false)

    /** [entro]: con «Arrivo entro» il primo dell'elenco è l'ultimo che arriva in tempo. */
    fun mostrate(
        soluzioni: List<SoluzioneViva>, dati: DatiUtente, da: Stazione?, a: Stazione?, filtro: FiltroSoluzioni, tutti: Boolean, entro: Boolean,
    ): List<SoluzioneViva> {
        val preferenze = dati.preferenzeViaggio
        val conPreferenze = PreferenzeViaggio.applica(soluzioni.map { it.soluzione }, preferenze)
            .mapNotNull { s -> soluzioni.firstOrNull { it.soluzione === s } }
        val soloValidi = !tutti && soloValidi(dati, da, a)
        // Se l'abbonamento non vale su niente si mostrano tutti: «nessuna soluzione» farebbe credere che non ci siano treni.
        val valide = if (!soloValidi) conPreferenze else conPreferenze.filter { valido(it.soluzione) }.ifEmpty { conPreferenze }
        val filtrate = Risultati.filtra(valide, filtro).distinctBy { chiaveSoluzione(it.soluzione) }
        val perOra = entro && (filtro == FiltroSoluzioni.TUTTI || filtro == FiltroSoluzioni.DIRETTI)
        return if (perOra) filtrate.sortedByDescending { it.soluzione.partenzaMs } else filtrate
    }

    /** Senza Frecce e Italo: ci vale un abbonamento regionale. */
    private fun valido(s: Soluzione): Boolean =
        s.tratte.none { PreferenzeViaggio.tipoDi(it) == TipoPreferenza.FRECCE || PreferenzeViaggio.tipoDi(it) == TipoPreferenza.ITALO }

    /** «Solo i treni validi con l'abbonamento: 5 nascosti»; null se non ne nasconde. */
    fun nascoste(soluzioni: List<SoluzioneViva>, dati: DatiUtente, da: Stazione?, a: Stazione?): String? {
        if (!soloValidi(dati, da, a)) return null
        val quante = soluzioni.count { !valido(it.soluzione) }
        return if (quante == 0 || quante == soluzioni.size) null else Testi.t(Chiave.NASCOSTI_ABBONAMENTO, quante.toString())
    }

    /** Sotto i risultati di [ricerca]: che cosa manca, da dove vengono gli orari e chi vende il biglietto. */
    fun nota(soluzioni: List<SoluzioneViva>, ricerca: RicercaSoluzioni?): String = listOfNotNull(ricerca?.manca, fonte(soluzioni)).joinToString("\n")

    private fun fonte(soluzioni: List<SoluzioneViva>): String {
        val treni = soluzioni.flatMap { it.soluzione.tratte }
        if (treni.isEmpty()) return soluzioni.firstNotNullOfOrNull { SchedaUrbana.strada(it.soluzione)?.nota } ?: Testi.t(Chiave.FONTE_LE_FRECCE)
        val altri = treni.any { PreferenzeViaggio.tipoDi(it) == TipoPreferenza.ITALO || it.sigla in ViaggiaTreno.SENZA_VIAGGIATRENO }
        return Testi.t(if (altri || soluzioni.any { it.soluzione.tratte.isEmpty() }) Chiave.FONTE_MISTA else Chiave.FONTE_LE_FRECCE)
    }

    /** Sulla tratta dell'abbonamento regionale, con «Solo i treni validi». */
    private fun soloValidi(dati: DatiUtente, da: Stazione?, a: Stazione?): Boolean {
        val abbonamento = dati.abbonamentoAttuale(adessoMs()) ?: return false
        return dati.soloTreniValidi && !abbonamento.veloce && setOf(da?.codice, a?.codice) == setOf(abbonamento.da.codice, abbonamento.a.codice)
    }

    /** Il cuore è pieno se tutti i treni della soluzione sono tra i preferiti. */
    fun preferita(s: Soluzione, dati: DatiUtente): Boolean {
        val preferiti = dati.treniPreferiti().map { it.numero }.toSet()
        val numeri = s.tratte.mapNotNull { it.numero }
        return numeri.isNotEmpty() && numeri.all { it in preferiti }
    }

    /** Come [commutaPreferita], ma solo per il primo treno («Le tue partenze»). */
    fun commutaPrimo(s: Soluzione, dati: DatiUtente, da: Stazione?, a: Stazione?): Boolean =
        commutaPreferita(s.copy(tratte = s.tratte.take(1)), dati, da, if (s.tratte.size > 1) dove(s.tratte.first().destinazione) else a)

    /** Una stazione di cui si sa solo il nome: nelle fermate del treno si riconosce da quello. */
    private fun dove(nome: String) = Stazione("", nome)

    /**
     * Aggiunge o toglie i treni della soluzione dai preferiti; false se i preferiti sono pieni. Con un cambio, ogni treno
     * tiene le stazioni del suo pezzo di viaggio.
     */
    fun commutaPreferita(s: Soluzione, dati: DatiUtente, da: Stazione?, a: Stazione?): Boolean {
        val tappe = s.tratte.filter { it.numero != null }
        if (preferita(s, dati)) {
            tappe.forEach { t -> t.numero?.let { dati.togliTrenoPreferito(it) } }
            return true
        }
        for (t in tappe) {
            val numero = t.numero ?: continue
            // Mai un indirizzo: la stazione dove si sale davvero la dice il treno.
            val sale = if (t === s.tratte.first() && da != null && !Luogo.vale(da.codice)) da else dove(t.origine)
            val scende = if (t === s.tratte.last() && a != null && !Luogo.vale(a.codice)) a else dove(t.destinazione)
            if (!dati.aggiungiTrenoPreferito(TrenoPreferito(numero, t.nomeTreno, t.partenza, sale, scende))) return false
        }
        return true
    }
}
