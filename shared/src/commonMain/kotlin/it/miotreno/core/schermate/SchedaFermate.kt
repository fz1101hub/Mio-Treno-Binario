package it.miotreno.core.schermate

import it.miotreno.core.citta.Diretta
import it.miotreno.core.citta.Fermata
import it.miotreno.core.citta.FermataSalvata
import it.miotreno.core.citta.Fermate
import it.miotreno.core.citta.Luogo
import it.miotreno.core.citta.ModoUrbano
import it.miotreno.core.citta.Passaggio
import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.citta.Punto
import it.miotreno.core.citta.ReteUrbana
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// «Bus e metro» in Partenze: le fermate vicine e chi ci passa, uguale su Android e iPhone.

/** VIVO: il mezzo dice dov'è ed è in orario; RITARDO: lo dice ed è in ritardo; ORARIO: si sa solo l'orario. */
enum class TonoPassaggio { VIVO, RITARDO, ORARIO }

/** Un mezzo che arriva: «23 · Clodio · 3 min · +3′». */
data class RigaPassaggio(
    /** Il numero o la lettera sulla targhetta; vuoto se la linea ha solo un nome (la funicolare): allora vale l'icona. */
    val targa: String,
    val modo: ModoUrbano,
    /** Il colore della linea, RGB, per i mezzi su ferro; null: quello dei bus. */
    val colore: Int?,
    val verso: String,
    /** «2 min», «ora», o l'ora se manca più di un'ora. */
    val fra: String,
    /** «poi 8:30 · 8:51». */
    val poi: String?,
    /** L'ora a cui passa davvero. */
    val ora: String,
    /** «In orario», «+3′», «orario». */
    val stato: String,
    val tono: TonoPassaggio,
    val soppresso: Boolean,
    /** Tutta la riga, per chi ascolta lo schermo. */
    val voce: String,
)

/** Una fermata con i primi mezzi. */
data class SezioneFermata(val fermata: FermataSalvata, val nome: String, val sotto: String, val righe: List<RigaPassaggio>, val preferita: Boolean)

/** «Bus e metro»: le fermate, o [messaggio] se non ce ne sono. */
data class PaginaFermate(
    /** «Fermate vicino a te · aggiornato alle 8:12». */
    val titolo: String,
    val sezioni: List<SezioneFermata>,
    val nota: String?,
    val messaggio: String?,
    /** Il messaggio è che manca la rete: ha senso riprovare. */
    val riprova: Boolean = false,
)

/** La pagina di una fermata. */
data class PaginaFermata(
    val nome: String,
    /** «Bus · 1 min a piedi · aggiornato alle 8:12». */
    val sotto: String,
    /** Le linee, per filtrare; vuoto se è una sola. */
    val linee: List<String>,
    val righe: List<RigaPassaggio>,
    val nota: String?,
    val messaggio: String?,
    val riprova: Boolean = false,
)

/** Una fermata trovata per nome: «Ostiense-Piramide», «Bus · 1,2 km». */
data class FermataTrovata(val fermata: FermataSalvata, val nome: String, val sotto: String)

object SchedaFermate {
    /**
     * Le fermate intorno a [punto] (dove si è, o un luogo cercato: allora [luogo] è il suo nome), con quelle preferite per prime.
     */
    @Throws(Exception::class)
    suspend fun vicine(punto: Punto?, luogo: String?, preferite: List<FermataSalvata>, adessoMs: Long): PaginaFermate = withContext(Dispatchers.Default) {
        val reti = PortaAPorta.reti
        reti?.nonScaricate = emptySet()
        val sezioni = ArrayList<SezioneFermata>()
        val fonti = LinkedHashSet<String>()
        suspend fun aggiungi(f: Fermata, elenco: Fermate, viva: Diretta?, preferita: Boolean) {
            if (sezioni.any { it.fermata.chiave == f.salvata.chiave }) return
            val righe = raggruppa(elenco.prossimi(f, adessoMs, viva), adessoMs).take(RIGHE)
            if (righe.isEmpty() && !preferita) return
            viva?.fonti?.let(fonti::addAll)
            sezioni += SezioneFermata(f.salvata, f.nome, sotto(f), righe, preferita)
        }
        // Quelle preferite di un'altra città si vedono solo cercandole: qui contano quelle dove si è.
        for (p in preferite.map { it to (punto?.let { x -> ReteUrbana.metri(x, it.punto) } ?: 0.0) }.filter { it.second <= PREFERITE_METRI }.sortedBy { it.second }.map { it.first }) {
            val citta = reti?.per(p.punto) ?: continue
            val f = citta.fermate.trova(p, punto) ?: continue
            aggiungi(f, citta.fermate, reti.diretta.per(citta), true)
        }
        val citta = punto?.let { reti?.per(it) }
        val vicine = if (punto == null || citta == null) emptyList() else citta.fermate.vicine(punto)
        // L'ora in cui si sono letti i ritardi, che di giorno può essere di un minuto o due fa.
        var letti = adessoMs
        if (vicine.isNotEmpty()) {
            val viva = reti?.diretta?.per(citta!!)
            viva?.let { letti = minOf(letti, it.quandoMs) }
            for (f in vicine) aggiungi(f, citta!!.fermate, viva, false)
        }
        val senzaRete = reti?.nonScaricate?.isNotEmpty() == true
        PaginaFermate(
            titolo = (if (luogo == null) Testi.t(Chiave.FERMATE_VICINE) else Testi.t(Chiave.FERMATE_VICINE_A, luogo)) + " · " + aggiornato(letti),
            sezioni = sezioni,
            nota = if (sezioni.isEmpty()) null else nota(fonti.toList()),
            messaggio = when {
                sezioni.isNotEmpty() || punto == null -> null
                senzaRete -> Testi.t(Chiave.FERMATE_SENZA_RETE)
                vicine.isNotEmpty() -> Testi.t(Chiave.FERMATE_NESSUN_PASSAGGIO)
                else -> Testi.t(Chiave.FERMATE_NESSUNA)
            },
            riprova = sezioni.isEmpty() && senzaRete,
        )
    }

    /** Chi passa da una fermata nelle prossime ore. */
    @Throws(Exception::class)
    suspend fun fermata(f: FermataSalvata, punto: Punto?, adessoMs: Long): PaginaFermata = withContext(Dispatchers.Default) {
        val reti = PortaAPorta.reti
        reti?.nonScaricate = emptySet()
        val citta = reti?.per(f.punto)
        val trovata = citta?.fermate?.trova(f, punto)
        if (citta == null || trovata == null) {
            val senzaRete = reti?.nonScaricate?.isNotEmpty() == true
            return@withContext PaginaFermata(f.nome, "", emptyList(), emptyList(), null, Testi.t(if (senzaRete) Chiave.FERMATE_SENZA_RETE else Chiave.FERMATA_NON_PIU), senzaRete)
        }
        val viva = reti.diretta.per(citta)
        val passaggi = citta.fermate.prossimi(trovata, adessoMs, viva)
        val righe = passaggi.take(MASSIMO).map { riga(it, emptyList(), adessoMs) }
        PaginaFermata(
            nome = trovata.nome, sotto = listOf(sotto(trovata), aggiornato(minOf(adessoMs, viva?.quandoMs ?: adessoMs))).joinToString(" · "),
            linee = righe.map { it.targa }.filter { it.isNotEmpty() }.distinct().sortedWith(NUMERI).takeIf { it.size > 1 }.orEmpty(),
            righe = righe,
            nota = nota(viva?.fonti.orEmpty()),
            messaggio = if (righe.isEmpty()) Testi.t(Chiave.FERMATE_NESSUN_PASSAGGIO) else null,
        )
    }

    /** «Riprova»: si chiede subito a GitHub, anche se un attimo fa non ha risposto. */
    fun riprova() {
        PortaAPorta.reti?.riprova()
    }

    /** I mezzi da vedere con il filtro [linea]: otto, o tutti se ne resterebbero fuori due o meno; gli altri con «Altre 24». */
    fun visibili(p: PaginaFermata, linea: String?, tutte: Boolean): List<RigaPassaggio> =
        p.righe.filter { linea == null || it.targa == linea }.let { if (tutte || it.size <= VISIBILI + 2) it else it.take(VISIBILI) }

    /** Quanti restano fuori da [visibili]. */
    fun altre(p: PaginaFermata, linea: String?, tutte: Boolean): Int = p.righe.count { linea == null || it.targa == linea } - visibili(p, linea, tutte).size

    /** Le fermate che si chiamano come [testo], nella città dove si è o in quelle già usate. */
    @Throws(Exception::class)
    suspend fun cerca(testo: String, punto: Punto?): List<FermataTrovata> = withContext(Dispatchers.Default) {
        val reti = PortaAPorta.reti ?: return@withContext emptyList()
        if (testo.trim().length < 2) return@withContext emptyList()
        val citta = (listOfNotNull(punto?.let { reti.per(it) }) + reti.aperteOUsate()).distinct()
        citta.flatMap { c -> c.fermate.cerca(testo, punto, QUANTE_TROVATE) }.distinctBy { it.salvata.chiave }.sortedBy { it.metri ?: 0.0 }
            .sortedByDescending { Fermate.chiave(it.nome).startsWith(Fermate.chiave(testo)) }.take(QUANTE_TROVATE)
            .map { FermataTrovata(it.salvata, it.nome, sotto(it)) }
    }

    /** Il punto di un indirizzo o di una stazione scelti nella ricerca. */
    fun punto(s: Stazione): Punto? = Luogo.punto(s.codice) ?: ProssimiTreni.calcolo?.orario?.let { o -> o.nodo(s.codice)?.let { Punto(o.nodi[it].latitudine, o.nodi[it].longitudine) } }

    /** Per ogni linea e direzione il primo mezzo, con quelli dopo accanto. */
    private fun raggruppa(passaggi: List<Passaggio>, adessoMs: Long): List<RigaPassaggio> =
        passaggi.filter { !it.soppresso }.groupBy { Triple(it.linea.modo, it.linea.nome + it.linea.intero, it.verso) }.values.map { l -> riga(l.first(), l.drop(1).filter { it.ms - l.first().ms <= POI_MS }.take(2), adessoMs) }

    private fun riga(p: Passaggio, dopo: List<Passaggio>, adessoMs: Long): RigaPassaggio {
        val minuti = ((p.ms - (adessoMs - adessoMs % 60_000L)) / 60_000L).toInt()
        val ora = OraRoma.oraMinuti(p.ms)
        val fra = if (minuti <= 0) Testi.t(Chiave.PASSA_ORA) else if (minuti < 60) Testi.t(Chiave.DURATA_MINUTI, minuti.toString()) else ora
        val r = p.ritardo
        val stato = when {
            p.soppresso -> Testi.t(Chiave.SOPPRESSA)
            r == null -> Testi.t(Chiave.PASSA_ORARIO)
            r == 0 -> Testi.t(Chiave.PASSA_IN_ORARIO)
            else -> (if (r > 0) "+" else "−") + kotlin.math.abs(r) + "′"
        }
        // Senza le sigle in fondo: «(Mb - Rl)».
        val dove = Fermate.pulito(p.verso)
        val verso = listOf(p.linea.intero, dove).filter { it.isNotEmpty() }.distinct().joinToString(" · ")
        val nome = p.linea.intero.ifEmpty { SchedaUrbana.nome(p.linea.modo, p.linea.nome) }
        return RigaPassaggio(
            targa = p.linea.nome.takeIf { p.linea.intero.isEmpty() }.orEmpty(), modo = p.linea.modo, colore = if (p.linea.modo == ModoUrbano.BUS) null else p.linea.colore,
            verso = verso, fra = fra, poi = dopo.takeIf { it.isNotEmpty() }?.let { l -> Testi.t(Chiave.PASSA_POI, l.joinToString(" · ") { OraRoma.oraMinuti(it.ms) }) },
            ora = ora, stato = stato,
            tono = if (r == null) TonoPassaggio.ORARIO else if (r > 0) TonoPassaggio.RITARDO else TonoPassaggio.VIVO, soppresso = p.soppresso,
            voce = listOfNotNull(
                Testi.t(Chiave.URBANO_VERSO, nome, dove), if (p.soppresso) ora else fra,
                if (r != null && r > 0) Testi.t(Chiave.RITARDO_MIN_PILL, r.toString()) else stato,
            ).joinToString(", "),
        )
    }

    /** «Metro, bus · 1 min a piedi»; quando è lontana, i chilometri. */
    private fun sotto(f: Fermata): String {
        val modi = f.modi.joinToString(", ") { SchedaUrbana.nome(it, "") }.let { m -> m.take(1) + m.drop(1).lowercase() }
        val metri = f.metri ?: return modi
        val strada = ReteUrbana.strada(metri)
        val minuti = Fermate.minutiAPiedi(metri, PortaAPorta.cammino().metriMinuto)
        return modi + " · " + if (minuti <= 30) Testi.t(Chiave.PIANO_PIEDI, minuti.toString()) else (strada / 100).let { "${it / 10},${it % 10} km" }
    }

    private fun aggiornato(adessoMs: Long): String = Testi.t(Chiave.AGGIORNATO_ALLE, OraRoma.oraMinuti(adessoMs))

    private fun nota(fonti: List<String>): String = if (fonti.isEmpty()) Testi.t(Chiave.URBANO_PREVISTI) else Testi.t(Chiave.PASSA_NOTA, fonti.joinToString(", "))

    /** «8», «23», «96», «716», «A», «N1»: prima i numeri in ordine, poi le lettere. */
    private val NUMERI = compareBy<String>({ it.takeWhile(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE }, { it })

    private const val RIGHE = 3
    /** «poi 8:30 · 8:51»: quelli dopo si dicono se passano nelle tre ore dopo il primo. */
    private const val POI_MS = 3 * 3_600_000L
    private const val MASSIMO = 40
    private const val VISIBILI = 8
    private const val QUANTE_TROVATE = 20
    private const val PREFERITE_METRI = 25_000.0
}
