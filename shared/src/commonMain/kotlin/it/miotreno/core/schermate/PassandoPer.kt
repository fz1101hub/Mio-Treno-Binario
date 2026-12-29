package it.miotreno.core.schermate

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.risultati.Coincidenza
import it.miotreno.core.risultati.SoluzioneViva
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.risultati.TempoCambio
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi

/** Dove ci si ferma lungo il viaggio, e per quanti minuti; zero = solo di passaggio. */
data class SostaViaggio(val dove: Stazione, val minuti: Int = PREDEFINITI) {
    companion object {
        const val PREDEFINITI = 60
    }
}

/** La pillola di Pianifica: che viaggio si cerca. */
enum class TipoViaggio(private val chiave: Chiave) {
    SOLO_ANDATA(Chiave.SOLO_ANDATA), ANDATA_RITORNO(Chiave.ANDATA_RITORNO), CON_TAPPA(Chiave.CON_TAPPA);

    val nome: String get() = Testi.t(chiave)
}

/** «Passando per»: un viaggio con una tappa scelta. Nessuna fonte li cerca così: sono due viaggi messi insieme. */
object PassandoPer {
    /** Quanto ci si può fermare; zero = solo di passaggio. */
    val SOSTE: List<Int> = listOf(0, 60, 120, 180, 300)

    private const val MINUTO = 60_000L

    /** Più di tanto oltre la sosta chiesta è un altro viaggio: di solito vuol dire che si riparte il giorno dopo. */
    private const val ATTESA_MASSIMA = 3 * 60

    /** Uno stesso treno sta fermo in una stazione al massimo così. */
    private const val FERMATA_MASSIMA = 40

    /** «Solo di passaggio», «1h», «3h». */
    fun testoSosta(minuti: Int): String = if (minuti == 0) Testi.t(Chiave.SOLO_PASSAGGIO) else Formati.durataCorta(minuti)

    /** «Oggi 8:30 · tappa a Bologna», sotto il titolo dei risultati: la stazione è scritta nelle schede. */
    fun sotto(giorno: Int, ora: Int?, minuto: Int?, dove: Stazione, adessoMs: Long): String =
        SchedaPianifica.testoGiorno(giorno, adessoMs) + (if (ora == null) "" else " " + SchedaPianifica.testoOra(ora, minuto)) + " · " + Testi.t(Chiave.TAPPA_A, NomiStazioni.citta(dove.nomeBello))

    /**
     * Ogni viaggio fino alla tappa con il primo che da lì arriva a destinazione, dopo la sosta. Se più treni portano allo stesso, vale
     * l'ultimo a partire: chi si ferma un'ora non vuole aspettarne tre.
     */
    fun combina(prime: List<Soluzione>, seconde: List<Soluzione>, minuti: Int): List<Soluzione> {
        val pausa = if (minuti > 0) minuti else TempoCambio.scelto()
        val dopo = seconde.filter { it.tratte.isNotEmpty() }
        val coppie = prime.filter { it.tratte.isNotEmpty() }.mapNotNull { x ->
            val stesso = if (minuti == 0) dopo.firstOrNull { prosegue(x, it) } else null
            val altro = dopo.filter { it.partenzaMs >= x.arrivoMs + pausa * MINUTO }.minWithOrNull(compareBy({ it.arrivoMs }, { -it.partenzaMs }))
            listOfNotNull(stesso, altro).minByOrNull { it.arrivoMs }?.let { x to it }
        }
        val vicine = coppie.filter { (x, y) -> y.partenzaMs - x.arrivoMs <= (pausa + ATTESA_MASSIMA) * MINUTO }.ifEmpty { coppie }
        return vicine.groupBy { chiaveSoluzione(it.second) }.values
            .map { stessi -> stessi.maxWith(compareBy({ it.first.partenzaMs }, { -it.first.tratte.size })) }
            .map { (x, y) -> unisci(x, y, minuti) }.sortedBy { it.partenzaMs }.let(ArrivoEntro::utili)
    }

    /** Di passaggio, un viaggio che si vende intero ([interi]: la ricerca senza tappa) ha il suo prezzo, non la somma dei due pezzi. */
    fun conPrezzi(viaggi: List<Soluzione>, interi: List<Soluzione>): List<Soluzione> {
        fun treni(s: Soluzione) = s.tratte.map { it.numero } to s.partenzaMs
        val venduti = interi.filter { it.prezzoCentesimi != null }.associateBy(::treni)
        return viaggi.map { v -> venduti[treni(v)]?.let { v.copy(prezzoCentesimi = it.prezzoCentesimi, stato = it.stato) } ?: v }
    }

    /** Il treno che passa dalla tappa e va avanti: non si scende neanche. */
    private fun prosegue(x: Soluzione, y: Soluzione): Boolean {
        val arriva = x.tratte.last()
        val riparte = y.tratte.first()
        return arriva.numero != null && arriva.numero == riparte.numero && arriva.sigla == riparte.sigla && riparte.partenzaMs - arriva.arrivoMs in 0..FERMATA_MASSIMA * MINUTO
    }

    private fun unisci(x: Soluzione, y: Soluzione, minuti: Int): Soluzione {
        val unTreno = minuti == 0 && prosegue(x, y)
        val y0 = y.tratte.first()
        val tratte = if (!unTreno) x.tratte + y.tratte
        else x.tratte.dropLast(1) + x.tratte.last().copy(destinazione = y0.destinazione, arrivoMs = y0.arrivoMs, arrivo = y0.arrivo, piediDopoMinuti = y0.piediDopoMinuti) + y.tratte.drop(1)
        return Soluzione(
            origine = x.origine, destinazione = y.destinazione, partenzaMs = x.partenzaMs, arrivoMs = y.arrivoMs, partenza = x.partenza, arrivo = y.arrivo,
            durata = Formati.durata(((y.arrivoMs - x.partenzaMs) / MINUTO).toInt()), tratte = tratte,
            // Con un treno solo il biglietto è uno, e quanto costa non lo dice la somma di due.
            prezzoCentesimi = if (unTreno) null else x.prezzoCentesimi?.let { p -> y.prezzoCentesimi?.let { p + it } },
            stato = listOf(x.stato, y.stato).firstOrNull { it != IN_VENDITA } ?: IN_VENDITA,
            prima = x.prima, dopo = y.dopo, sosta = if (minuti > 0) x.tratte.size else null,
        )
    }

    private const val IN_VENDITA = "SALEABLE"

    /** «1 tappa», «1 tappa · 1 cambio»; senza tappa resta [cambi]. */
    internal fun cambi(s: Soluzione, cambi: String): String = when {
        s.sosta == null -> cambi
        s.cambi == 0 -> Testi.t(Chiave.UNA_TAPPA)
        else -> Testi.t(Chiave.UNA_TAPPA) + " · " + cambi
    }

    internal fun fascia(c: Coincidenza, stazione: String): FasciaCambio = FasciaCambio(
        c.stato, Testi.t(Chiave.TAPPA_TITOLO, stazione, Formati.durataCorta(c.restano)), Testi.t(Chiave.TAPPA_SOTTO, c.arriviAlle ?: "", c.parteAlle), null,
    )

    /** «3h 10m a Bologna», dove la scheda è una sola riga; la stazione intera se la città è la stessa da cui si parte o si arriva. */
    internal fun nota(v: SoluzioneViva): String? {
        val c = v.coincidenze.firstOrNull { it.sosta && it.stato != StatoCoincidenza.PERSA } ?: return null
        fun citta(nome: String) = NomiStazioni.citta(NomiStazioni.bello(nome))
        val dove = citta(c.stazione).takeIf { it != citta(v.soluzione.origine) && it != citta(v.soluzione.destinazione) } ?: NomiStazioni.bello(c.stazione)
        return Testi.t(Chiave.TAPPA_NOTA, Formati.durataCorta(c.restano), dove)
    }
}
