package it.miotreno.core.schermate

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.orario.UnisciSoluzioni
import it.miotreno.core.preferenze.Ordine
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
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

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
)

internal fun nomeLungo(t: TrattoVivo): String {
    val numero = t.tappa.numero
    val nome = t.tappa.categoria.ifBlank { t.tappa.sigla }
    return if (numero != null) "$nome $numero" else nome
}

private fun fascia(c: Coincidenza): FasciaCambio {
    val stazione = NomiStazioni.bello(c.stazione)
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
                    vivo != null -> Testi.t(Chiave.PARTE_ALLE, OraRoma.oraMinuti(t.tappa.partenzaMs + vivo * 60_000L))
                    inOrario != null -> Testi.t(Chiave.IN_ORARIO_VOLTE, inOrario.first.toString(), inOrario.second.toString())
                    else -> null
                },
                t.tappa.piediDopoMinuti?.let { m -> Testi.t(Chiave.A_PIEDI_FINO, m.toString(), NomiStazioni.bello(s.destinazione)) },
            ).joinToString(" · ").ifEmpty { null },
            cambio = if (i > 0) v.coincidenze.getOrNull(i - 1)?.let { fascia(it) } else null,
            bici = bici && PreferenzeViaggio.tipoDi(t.tappa) == TipoPreferenza.REGIONALI,
        )
    }
    val peggiore = v.coincidenzaPeggiore
    val cambi = when {
        peggiore?.stato == StatoCoincidenza.PERSA -> Formati.cambi(s.cambi) + " · " + Testi.t(Chiave.COINCIDENZA_PERSA_BREVE)
        peggiore?.stato == StatoCoincidenza.RISCHIO && s.cambi == 1 -> Testi.t(Chiave.UN_CAMBIO_RISCHIO)
        peggiore?.stato == StatoCoincidenza.RISCHIO -> Testi.t(Chiave.CAMBI_UNO_RISCHIO, s.cambi.toString())
        else -> Formati.cambi(s.cambi)
    }
    return SchedaRisultato(
        chiave = chiaveSoluzione(s),
        tratti = tratti,
        durata = Formati.durata(s.durataMinuti),
        cambi = cambi,
        statoCambi = peggiore?.stato,
        prezzo = s.prezzoCentesimi?.let { Testi.t(Chiave.PREZZO_DA, Formati.euro(it)) },
        preferita = preferita,
    )
}

fun chiaveSoluzione(s: Soluzione): String = "${s.partenzaMs}-${s.arrivoMs}-${s.tratte.joinToString("+") { (it.numero ?: 0).toString() }}"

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
)

fun rigaDa(v: SoluzioneViva, preferita: Boolean): RigaRisultato {
    val scheda = schedaDa(v, preferita)
    val primo = scheda.tratti.first()
    val s = v.soluzione
    val note = listOfNotNull(
        primo.nota,
        scheda.tratti.drop(1).lastOrNull()?.nota?.takeIf { s.tratte.last().piediDopoMinuti != null },
        Testi.t(Chiave.ARRIVO_DOMANI).takeIf { !OraRoma.stessoGiorno(s.partenzaMs, s.arrivoMs) },
    )
    val avviso = scheda.tratti.mapNotNull { it.cambio }
        .filter { it.stato == StatoCoincidenza.PERSA || it.stato == StatoCoincidenza.RISCHIO }
        .maxByOrNull { if (it.stato == StatoCoincidenza.PERSA) 1 else 0 }
    return RigaRisultato(
        chiave = scheda.chiave,
        parte = s.partenza,
        arriva = s.arrivo,
        treni = scheda.tratti.joinToString(" + ") { it.treno },
        binario = primo.binarioDa,
        statoBinario = primo.statoBinarioDa,
        binarioPrima = primo.binarioDaPrima,
        ritardo = primo.ritardo,
        storico = primo.storico,
        soppresso = scheda.tratti.any { it.soppresso },
        durata = scheda.durata,
        cambi = scheda.cambi,
        statoCambi = scheda.statoCambi,
        nota = note.joinToString(" · ").ifEmpty { null },
        prezzo = scheda.prezzo,
        preferita = preferita,
        avviso = avviso,
    )
}

/** Le soluzioni di un orario salvato, senza ritardi né statistiche. */
fun righeSalvate(soluzioni: List<Soluzione>): List<RigaRisultato> = soluzioni.map { s ->
    val tratti = s.tratte.map { Risultati.tratto(it, null, false, null) }
    rigaDa(SoluzioneViva(s, tratti, tratti.zipWithNext { x, y -> Risultati.coincidenza(x, y) }), preferita = false)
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

    /** Non ce ne sono altre da caricare. */
    var fine: Boolean = false
        private set

    /** Da quando cercare le prossime (serve per chiedere all'orario sul telefono). */
    val prossimaPartenzaMs: Long? get() = trovate.lastOrNull()?.let { it.soluzione.partenzaMs + 60_000L }

    /**
     * Come Binario: le soluzioni di lefrecce (Trenitalia, con il prezzo) più quelle calcolate sul telefono
     * ([dalTelefono]: Italo, regionali, cambi fra imprese); senza rete restano quelle del telefono.
     * Restituisce false se non risponde nessuno.
     */
    @Throws(Exception::class)
    suspend fun cerca(
        da: Stazione, a: Stazione, partenzaMs: Long, dalTelefono: List<Soluzione>, statistiche: StatistichePuntualita?,
    ): Boolean {
        ids = null
        pagine = 0
        val dalSito = protetta {
            // Le stazioni che ViaggiaTreno non conosce (ferrovie regionali) lefrecce non le vende: solo il telefono.
            val vendute = ViaggiaTreno.conosce(da.codice) && ViaggiaTreno.conosce(a.codice)
            val idDa = if (vendute) leFrecce.idDi(da) else null
            val idA = if (vendute) leFrecce.idDi(a) else null
            if (idDa == null || idA == null) null else {
                ids = idDa to idA
                leFrecce.soluzioni(idDa, idA, partenzaMs)
            }
        }
        val unite = UnisciSoluzioni.unisci(dalSito.orEmpty(), dalTelefono)
        if (unite.isEmpty() && dalSito == null) return false
        val vive = protetta { Risultati.arricchisci(viaggiaTreno, statistiche, unite) } ?: return false
        trovate.clear()
        trovate += vive
        quandoMs = adessoMs()
        fine = unite.isEmpty()
        return true
    }

    /** Aggiunge le soluzioni dopo l'ultima (al massimo [MASSIMO_PAGINE] volte). */
    @Throws(Exception::class)
    suspend fun altre(dalTelefono: List<Soluzione>, statistiche: StatistichePuntualita?) {
        val dopo = prossimaPartenzaMs
        if (fine || dopo == null || pagine >= MASSIMO_PAGINE) return
        pagine++
        val dalSito = ids?.let { (idDa, idA) -> protetta { leFrecce.soluzioni(idDa, idA, dopo) } }
        val viste = trovate.map { chiaveSoluzione(it.soluzione) }.toSet()
        val nuove = UnisciSoluzioni.unisci(dalSito.orEmpty(), dalTelefono).filter { chiaveSoluzione(it) !in viste }
        val vive = protetta { Risultati.arricchisci(viaggiaTreno, statistiche, nuove) }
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
        /** Quante volte al massimo si caricano altre soluzioni scorrendo. */
        const val MASSIMO_PAGINE = 4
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
    fun mostrate(soluzioni: List<SoluzioneViva>, dati: DatiUtente, da: Stazione?, a: Stazione?, filtro: FiltroSoluzioni): List<SoluzioneViva> {
        val preferenze = dati.preferenzeViaggio
        val conPreferenze = PreferenzeViaggio.applica(soluzioni.map { it.soluzione }, preferenze)
            .mapNotNull { s -> soluzioni.firstOrNull { it.soluzione === s } }
        val abbonamento = dati.abbonamentoAttuale(adessoMs())
        val soloValidi = dati.soloTreniValidi && abbonamento != null &&
            setOf(da?.codice, a?.codice) == setOf(abbonamento.da.codice, abbonamento.a.codice)
        val valide = if (!soloValidi) conPreferenze else conPreferenze.filter { s ->
            s.soluzione.tratte.none { PreferenzeViaggio.tipoDi(it) == TipoPreferenza.FRECCE || PreferenzeViaggio.tipoDi(it) == TipoPreferenza.ITALO }
        }
        val ordinate = if (filtro != FiltroSoluzioni.TUTTI) valide else when (preferenze.ordine) {
            Ordine.VELOCI -> valide.sortedBy { it.soluzione.durataMinuti }
            Ordine.CAMBI -> valide.sortedBy { it.soluzione.cambi }
            Ordine.PIEDI -> valide
        }
        return Risultati.filtra(ordinate, filtro)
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
            val sale = if (t === s.tratte.first()) da else dove(t.origine)
            val scende = if (t === s.tratte.last()) a else dove(t.destinazione)
            if (!dati.aggiungiTrenoPreferito(TrenoPreferito(numero, t.nomeTreno, t.partenza, sale, scende))) return false
        }
        return true
    }
}
