package it.miotreno.core.schermate

import it.miotreno.core.citta.Punto
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.gita.Gite
import it.miotreno.core.gita.Incontro
import it.miotreno.core.gita.Insieme
import it.miotreno.core.gita.Meta
import it.miotreno.core.gita.SceltaGita
import it.miotreno.core.gita.TrenoInsieme
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// «Dove vado in giornata», uguale su Android e iPhone.

/** Una scelta fra le pillole: il valore e come si scrive. */
data class SceltaPillola(val valore: Int, val nome: String)

/** «Latina», «32 min · primo treno 7:06», «21:00», «arrivi 21:34». */
data class RigaMeta(val meta: Meta, val nome: String, val sotto: String, val ritorno: String, val arrivo: String, val voce: String)

data class GruppoMete(val titolo: String, val mete: List<RigaMeta>)

data class PaginaGite(
    /** «77 mete con treno diretto». */
    val quante: String,
    val gruppi: List<GruppoMete>,
    /** Perché non c'è niente, o che cosa manca. */
    val messaggio: String?,
    val nota: String?,
    /** L'orario si sta ancora aprendo: si riprova fra poco. */
    val riprova: Boolean = false,
    /** Che cos'è il numero a destra: «ultimo ritorno», o «insieme» quando ci si incontra in due. */
    val colonna: String = Testi.t(Chiave.GITA_ULTIMO_RITORNO),
)

/** Un treno su cui viaggiare insieme: chi sale dove, quando si arriva, quanto si sta insieme. */
data class RigaInsieme(val treno: TrenoInsieme, val nome: String, val mia: String, val altra: String, val arrivo: String, val insieme: String, val voce: String)

/** «Stesso treno»: con [scegli] manca ancora dove andare. */
data class PaginaInsieme(val quanti: String, val colonna: String, val righe: List<RigaInsieme>, val messaggio: String?, val nota: String?, val riprova: Boolean = false)

/** Che cosa chiedere a Pianifica: da dove, per dove, il giorno, l'ora dell'andata e il ritorno. */
data class ApriGita(val da: Stazione, val a: Stazione, val giorno: Int, val ora: Int, val minuto: Int, val ritorno: QuandoTorno)

object SchedaGite {
    const val DURATA = 90
    const val ENTRO = 22

    /** Le mete da vedere prima di «Altre 12»: sei, o tutte se ne resterebbero fuori due o meno. */
    fun visibili(g: GruppoMete): List<RigaMeta> = if (g.mete.size <= VISIBILI + 2) g.mete else g.mete.take(VISIBILI)

    private const val VISIBILI = 6

    /** Da dove si parte: la prima tratta, o una stazione preferita. */
    fun partenza(dati: DatiUtente): Stazione? = dati.tratte().firstOrNull()?.da ?: dati.stazioniPreferite().firstOrNull()

    /** «Oggi», «Domani», «mar 29»: una settimana. Dopo le tre del pomeriggio non si comincia da oggi. */
    fun giorni(adessoMs: Long): List<SceltaPillola> = (primoGiorno(adessoMs)..7).map { g ->
        val d = OraRoma.daEpoch(OraRoma.mezzanotte(adessoMs) + g * 86_400_000L + 12 * 3_600_000L)
        SceltaPillola(
            g,
            when (g) {
                0 -> Testi.t(Chiave.OGGI)
                1 -> Testi.t(Chiave.DOMANI)
                else -> Formati.nomeGiorno(OraRoma.giornoSettimana(OraRoma.giorniDaData(d.anno, d.mese, d.giorno))).take(3) + " " + d.giorno
            },
        )
    }

    private fun primoGiorno(adessoMs: Long): Int = if (OraRoma.daEpoch(adessoMs).ora < 15) 0 else 1

    /** Il giorno proposto: il primo dell'elenco. */
    fun giornoProposto(adessoMs: Long): Int = primoGiorno(adessoMs)

    fun durate(): List<SceltaPillola> = listOf(60, 90, 120, 180).map { SceltaPillola(it, Formati.durataCorta(it)) }

    fun rientri(): List<SceltaPillola> = listOf(18, 20, 22, 24).map { SceltaPillola(it, it.toString()) }

    /** Le mete da [da] nel [giorno] (da oggi), con al massimo [durata] minuti di treno e il ritorno entro le [entro]. */
    @Throws(Exception::class)
    suspend fun pagina(da: Stazione, giorno: Int, durata: Int, entro: Int, preferenze: PreferenzeViaggio, adessoMs: Long): PaginaGite =
        pagina(da, null, giorno, durata, entro, preferenze, adessoMs)

    /** Con [altra], la stazione di un'altra persona, i posti a metà strada fra i due. */
    @Throws(Exception::class)
    suspend fun pagina(da: Stazione, altra: Stazione?, giorno: Int, durata: Int, entro: Int, preferenze: PreferenzeViaggio, adessoMs: Long): PaginaGite = withContext(Dispatchers.Default) {
        val o = ProssimiTreni.calcolo?.orario
        val nodo = o?.nodo(da.codice)
        if (o == null || nodo == null || altra != null && o.nodo(altra.codice) == null) {
            return@withContext PaginaGite("", emptyList(), Testi.t(if (o == null) Chiave.GITA_SENZA_ORARIO else Chiave.GITA_STAZIONE_IGNOTA), null, riprova = o == null)
        }
        val oggi = OraRoma.daEpoch(adessoMs)
        val dalle = if (giorno == 0) maxOf(INIZIO, oggi.ora * 60 + oggi.minuto + PRIMA_DI_PARTIRE) else INIZIO
        val evitati = TipoPreferenza.entries.filterTo(HashSet()) { preferenze.stato(it) == PreferenzeViaggio.EVITATO }
        val scelta = SceltaGita(da, OraRoma.giorniDaData(oggi.anno, oggi.mese, oggi.giorno).toInt() + giorno, dalle, entro * 60, durata, evitati)
        if (altra != null) return@withContext insieme(Gite.aMetaStrada(o, scelta, altra), altra, evitati.isNotEmpty())
        val mete = Gite.cerca(o, scelta)
        val limiti = SOGLIE.filter { it < durata } + durata
        val gruppi = limiti.mapIndexedNotNull { i, massimo ->
            val sue = mete.filter { it.minuti in (limiti.getOrNull(i - 1)?.plus(1) ?: 0)..massimo }
            if (sue.isEmpty()) null else GruppoMete(Testi.t(Chiave.GITA_FINO_A, Formati.durataCorta(massimo)), sue.map(::riga))
        }
        val incompleto = o.incompletoVicino(Punto(o.nodi[nodo].latitudine, o.nodi[nodo].longitudine))
        PaginaGite(
            quante = Testi.t(if (mete.size == 1) Chiave.GITA_UNA_META else Chiave.GITA_METE, mete.size.toString()), gruppi = gruppi,
            messaggio = if (mete.isEmpty()) Testi.t(Chiave.GITA_NESSUNA) else null, nota = listOfNotNull(Chiave.GITA_NOTA, Chiave.GITA_SENZA_EVITATI.takeIf { evitati.isNotEmpty() }, Chiave.GITA_INCOMPLETA.takeIf { incompleto }).joinToString(" ", transform = Testi::t),
        )
    }

    /** I posti a metà strada: quanto ci mette ognuno, e quanto tempo restano insieme. */
    private fun insieme(incontri: List<Incontro>, altra: Stazione, evitati: Boolean): PaginaGite {
        val righe = incontri.map { i ->
            val nome = i.mia.stazione.nomeBello
            val sotto = Testi.t(Chiave.META_TU, Formati.durataCorta(i.mia.minutiAndata), OraRoma.oraMinuti(i.mia.andata.parteMs)) + "\n" +
                Testi.t(Chiave.META_ALTRA, NomiStazioni.citta(altra.nomeBello), Formati.durataCorta(i.altra.minutiAndata), OraRoma.oraMinuti(i.altra.andata.parteMs))
            val tempo = Formati.durataCorta(i.insieme)
            RigaMeta(i.mia, nome, sotto, tempo, Testi.t(Chiave.META_INSIEME), listOf(nome, sotto.replace("\n", ", "), tempo + " " + Testi.t(Chiave.META_INSIEME)).joinToString(", "))
        }
        return PaginaGite(
            quante = Testi.t(if (righe.size == 1) Chiave.META_UN_POSTO else Chiave.META_POSTI, righe.size.toString()),
            gruppi = if (righe.isEmpty()) emptyList() else listOf(GruppoMete(Testi.t(Chiave.META_TITOLO), righe)),
            messaggio = if (righe.isEmpty()) Testi.t(Chiave.META_NESSUNA) else null,
            nota = listOfNotNull(Chiave.META_NOTA, Chiave.GITA_SENZA_EVITATI.takeIf { evitati }).joinToString(" ", transform = Testi::t),
            colonna = Testi.t(Chiave.META_COLONNA),
        )
    }

    /** «A metà strada» o «Stesso treno», quando si è in due. */
    fun modi(): List<SceltaPillola> = listOf(SceltaPillola(META_STRADA, Testi.t(Chiave.META_TITOLO)), SceltaPillola(STESSO_TRENO, Testi.t(Chiave.INSIEME_STESSO)))

    const val META_STRADA = 0
    const val STESSO_TRENO = 1

    /** I treni da prendere insieme: tu da [da], l'altra persona da [altra], tutti e due fino a [dove] (null: non ancora scelto). */
    @Throws(Exception::class)
    suspend fun stessoTreno(da: Stazione, altra: Stazione, dove: Stazione?, giorno: Int, preferenze: PreferenzeViaggio, adessoMs: Long): PaginaInsieme = withContext(Dispatchers.Default) {
        fun vuota(messaggio: Chiave, riprova: Boolean = false) = PaginaInsieme("", "", emptyList(), Testi.t(messaggio), null, riprova)
        if (dove == null) return@withContext vuota(Chiave.INSIEME_SCEGLI)
        val o = ProssimiTreni.calcolo?.orario ?: return@withContext vuota(Chiave.GITA_SENZA_ORARIO, riprova = true)
        if (listOf(da, altra, dove).any { o.nodo(it.codice) == null }) return@withContext vuota(Chiave.GITA_STAZIONE_IGNOTA)
        val oggi = OraRoma.daEpoch(adessoMs)
        val dalle = if (giorno == 0) oggi.ora * 60 + oggi.minuto + PRIMA_DI_PARTIRE else 0
        val evitati = TipoPreferenza.entries.filterTo(HashSet()) { preferenze.stato(it) == PreferenzeViaggio.EVITATO }
        val treni = Insieme.cerca(o, OraRoma.giorniDaData(oggi.anno, oggi.mese, oggi.giorno).toInt() + giorno, dalle, da, altra, dove, evitati)
        if (treni.isEmpty()) return@withContext vuota(Chiave.INSIEME_NIENTE)
        val sua = NomiStazioni.citta(altra.nomeBello)
        PaginaInsieme(
            if (treni.size == 1) Testi.t(Chiave.INSIEME_UN_TRENO) else Testi.t(Chiave.INSIEME_TRENO, treni.size.toString()), Testi.t(Chiave.INSIEME_COLONNA),
            treni.map { t ->
                val io = t.ioRaggiungo
                val lei = t.altraRaggiunge
                val mia = if (io == null) Testi.t(Chiave.INSIEME_TU, OraRoma.oraMinuti(t.mio.partenzaMs), da.nomeBello)
                else Testi.t(Chiave.INSIEME_TU_CAMBIO, io.treno.nome, OraRoma.oraMinuti(io.treno.parteMs), NomiStazioni.bello(io.dove))
                val altraRiga = if (lei == null) Testi.t(Chiave.INSIEME_ALTRA, sua, OraRoma.oraMinuti(t.suo.partenzaMs))
                else Testi.t(Chiave.INSIEME_ALTRA_CAMBIO, sua, lei.treno.nome, OraRoma.oraMinuti(lei.treno.parteMs), NomiStazioni.bello(lei.dove))
                val arrivo = OraRoma.oraMinuti(t.arrivaMs)
                val insieme = Testi.t(Chiave.INSIEME_PER, Formati.durataCorta(t.minutiInsieme))
                RigaInsieme(t, t.nome, mia, altraRiga, arrivo, insieme, listOf(t.nome, mia, altraRiga, Testi.t(Chiave.INSIEME_COLONNA) + " " + arrivo, insieme).joinToString(", "))
            },
            null, Testi.t(Chiave.INSIEME_NOTA),
        )
    }

    /** Con due persone si cerca più lontano. */
    const val DURATA_INSIEME = 180

    private fun riga(m: Meta): RigaMeta {
        val nome = m.stazione.nomeBello
        val sotto = Formati.durataCorta(m.minuti) + " · " + Testi.t(Chiave.GITA_PRIMO_TRENO, OraRoma.oraMinuti(m.andata.parteMs))
        val ritorno = OraRoma.oraMinuti(m.ritorno.parteMs)
        val arrivo = Testi.t(Chiave.GITA_ARRIVI, OraRoma.oraMinuti(m.ritorno.arrivaMs))
        return RigaMeta(m, nome, sotto, ritorno, arrivo, listOf(nome, sotto, Testi.t(Chiave.GITA_ULTIMO_RITORNO) + " " + ritorno, arrivo).joinToString(", "))
    }

    /** Pianifica con l'andata dal primo treno, e il ritorno da un'ora prima dell'ultimo. */
    fun apri(da: Stazione, giorno: Int, m: Meta): ApriGita {
        val andata = OraRoma.daEpoch(m.andata.parteMs)
        val torna = OraRoma.daEpoch(m.ritorno.parteMs - 3_600_000L)
        return ApriGita(da, m.stazione, giorno, andata.ora, andata.minuto, QuandoTorno(giorno, torna.ora, torna.minuto))
    }

    private val SOGLIE = listOf(30, 60, 90, 120)
    private const val INIZIO = 7 * 60
    private const val PRIMA_DI_PARTIRE = 20
}
