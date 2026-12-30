package it.miotreno.core.schermate

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.linee.CosaVista
import it.miotreno.core.linee.FermataLinea
import it.miotreno.core.linee.Finestrino
import it.miotreno.core.linee.GenereLuogo
import it.miotreno.core.linee.LatoVista
import it.miotreno.core.linee.Linee
import it.miotreno.core.linee.LuogoVisto
import it.miotreno.core.linee.Uscita
import it.miotreno.core.linee.Uscite
import it.miotreno.core.linee.ViaggioVisto
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.orario.CorsaOrario
import it.miotreno.core.orario.Orario
import it.miotreno.core.seguito.AvvisiProgrammati
import it.miotreno.core.seguito.AvvisoProgrammato
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TipoAvvisoSeguito
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// «Dal finestrino»: dove sedersi, che cosa si vede e quando arriva la prossima galleria. Uguale su Android e iPhone.

enum class TipoRigaFinestrino { ACQUA, MONTE, LUOGO, GALLERIA, INVERSIONE }

/** «10:51 · Lago Trasimeno · a destra, per 12 min». */
data class RigaFinestrino(
    val ora: String,
    val titolo: String,
    val sotto: String,
    val tipo: TipoRigaFinestrino,
    /** I posti più belli del viaggio: si vedono più grandi. */
    val spicca: Boolean,
    val inizioMs: Long,
    val fineMs: Long,
)

/** Il consiglio in cima: [destra] null se un lato vale l'altro. */
data class ConsiglioPosto(val destra: Boolean?, val titolo: String, val sotto: String, val ombra: String)

data class PaginaFinestrino(
    val treno: String,
    val tratta: String,
    val posto: ConsiglioPosto,
    val righe: List<RigaFinestrino>,
    val note: List<String>,
    /** «Per l'uscita»: dove salire, se la stazione di arrivo la conosci già. */
    val uscita: ConsiglioUscita? = null,
)

/** «Sali in testa · A Firenze ti trovi davanti all'uscita, come hai segnato tu». */
data class ConsiglioUscita(val titolo: String, val sotto: String)

/** Quello che succede adesso fuori, per «In viaggio». */
data class AdessoFinestrino(
    /** «Fra 3 min a destra: Lago Trasimeno»; null se per un po' non c'è niente. */
    val vista: String?,
    /** «Prossima galleria fra 14 min»; null se la linea non è conosciuta. */
    val galleria: String?,
)

/** Un viaggio già messo sulla linea: si calcola una volta e si legge più volte. */
class FinestrinoPronto internal constructor(internal val visto: ViaggioVisto, internal val arrivo: String, internal val nomeArrivo: String, internal val partenzaMs: Long)

/** «Fra 3 min a destra: Lago Trasimeno», quando dirlo e che cosa dire. */
internal class AvvisoPanorama(val quandoMs: Long, val inizioMs: Long, private val destra: Boolean, private val nome: String, val sotto: String) {
    val id = "vista-$nome-$destra"

    fun titolo(adessoMs: Long): String {
        val minuti = ((inizioMs - adessoMs + 30_000L) / 60_000L).toInt()
        return if (minuti < 1) Testi.t(if (destra) Chiave.ADESSO_DESTRA else Chiave.ADESSO_SINISTRA, nome)
        else Testi.t(if (destra) Chiave.FRA_DESTRA else Chiave.FRA_SINISTRA, Formati.durataCorta(minuti), nome)
    }
}

object SchedaFinestrino {
    private const val MINUTO = 60_000L

    /** Le linee dentro l'app; null se mancano. */
    suspend fun linee(): Linee? = withContext(Dispatchers.Default) { ProssimiTreni.calcolo?.linee }

    // --- Le fermate ---------------------------------------------------------------------------------------------

    /** Dalle fermate di ViaggiaTreno, fra dove si sale e dove si scende, con il ritardo di adesso. */
    internal fun fermate(a: Andamento, sali: String?, scendi: String?): List<FermataLinea> {
        val tutte = a.fermate.filter { !it.soppressa }
        val da = tutte.indexOfFirst { it.codice == sali }.coerceAtLeast(0)
        val fine = tutte.indexOfLast { it.codice == scendi }.let { if (it > da) it else tutte.lastIndex }
        if (fine <= da) return emptyList()
        // Il ritardo di ogni fermata: quello vero dove è stato rilevato, in mezzo a due rilevate il più piccolo dei due, dopo l'ultima quello di adesso. Con
        // il ritardo di adesso anche a una fermata passata e non rilevata, il treno ci arriverebbe dopo quella che viene dopo.
        fun vero(f: Fermata): Long? = (f.partenzaRealeMs?.let { r -> (f.partenzaProgrammataMs ?: f.orarioProgrammatoMs)?.let { r - it } })
            ?: f.arrivoRealeMs?.let { r -> (f.arrivoProgrammatoMs ?: f.orarioProgrammatoMs)?.let { r - it } }
        val veri = tutte.map(::vero)
        val ultima = veri.indexOfLast { it != null }
        fun ritardo(i: Int): Long {
            if (i > ultima) return a.ritardo * MINUTO
            return veri[i] ?: listOfNotNull(veri.subList(0, i).lastOrNull { it != null }, veri.subList(i + 1, veri.size).firstOrNull { it != null }).min()
        }
        val fuori = ArrayList<FermataLinea>()
        for (i in da..fine) {
            val f = tutte[i]
            val previstoArrivo = f.arrivoProgrammatoMs ?: f.orarioProgrammatoMs ?: f.partenzaProgrammataMs
            val previstaPartenza = f.partenzaProgrammataMs ?: f.orarioProgrammatoMs ?: f.arrivoProgrammatoMs
            var arriva = f.arrivoRealeMs ?: previstoArrivo?.plus(ritardo(i)) ?: f.partenzaRealeMs ?: continue
            // Prima di dove era un attimo fa non può arrivare.
            fuori.lastOrNull()?.let { arriva = maxOf(arriva, it.partenzaMs + MINUTO / 2) }
            val parte = f.partenzaRealeMs ?: previstaPartenza?.plus(ritardo(i).coerceAtLeast(0)) ?: arriva
            val sosta = if (previstoArrivo != null && previstaPartenza != null) previstaPartenza - previstoArrivo else parte - arriva
            fuori += FermataLinea(f.codice, f.nomeBello, arriva, maxOf(arriva, parte), sosta)
        }
        return fuori
    }

    /** Dall'orario sul telefono: la corsa con quel numero che parte e arriva alle ore della tappa. */
    internal fun fermate(o: Orario, t: Tappa): List<FermataLinea> {
        val (c, da, fine) = corsa(o, t) ?: return emptyList()
        return c.fermate.subList(da, fine + 1).map { f ->
            FermataLinea(f.codice, NomiStazioni.bello(f.nome), f.arrivoMs ?: f.partenzaMs ?: 0L, f.partenzaMs ?: f.arrivoMs ?: 0L)
        }
    }

    /**
     * La corsa di una tappa, con le due fermate. Imprese diverse usano lo stesso numero, e due fermate vicine sono a un minuto l'una dall'altra: fra tutte
     * le corse vince quella con le stazioni giuste, poi quella con le ore più vicine; partenza e arrivo devono tornare tutti e due.
     */
    private fun corsa(o: Orario, t: Tappa): Triple<CorsaOrario, Int, Int>? {
        val numero = t.numero ?: return null
        val d = OraRoma.daEpoch(t.partenzaMs)
        val oggi = OraRoma.giorniDaData(d.anno, d.mese, d.giorno).toInt()
        val nomi = NomiStazioni.bello(t.origine) to NomiStazioni.bello(t.destinazione)
        fun scarto(ms: Long?, giusto: Long, nome: String, voluto: String): Long? = ms?.let { kotlin.math.abs(it - giusto) }?.takeIf { it <= MINUTO }?.plus(if (NomiStazioni.bello(nome) == voluto) 0 else 10 * MINUTO)
        var meglio: Triple<CorsaOrario, Int, Int>? = null
        var minimo = Long.MAX_VALUE
        // Dopo mezzanotte il treno è quello partito ieri.
        for (g in listOf(oggi, oggi - 1)) for (k in 0 until o.corse) {
            if (o.numero(k) != numero || o.bus(k) || !o.attiva(k, g)) continue
            val c = o.corsaIntera(k, g)
            val da = c.fermate.indices.minByOrNull { i -> scarto(c.fermate[i].partenzaMs, t.partenzaMs, c.fermate[i].nome, nomi.first) ?: Long.MAX_VALUE } ?: continue
            val a = c.fermate.indices.minByOrNull { i -> scarto(c.fermate[i].arrivoMs, t.arrivoMs, c.fermate[i].nome, nomi.second) ?: Long.MAX_VALUE } ?: continue
            if (a <= da) continue
            val quanto = (scarto(c.fermate[da].partenzaMs, t.partenzaMs, c.fermate[da].nome, nomi.first) ?: continue) + (scarto(c.fermate[a].arrivoMs, t.arrivoMs, c.fermate[a].nome, nomi.second) ?: continue)
            if (quanto < minimo) { minimo = quanto; meglio = Triple(c, da, a) }
        }
        return meglio
    }

    // --- I calcoli ----------------------------------------------------------------------------------------------

    private fun pronto(l: Linee, sigla: String, fermate: List<FermataLinea>): FinestrinoPronto? {
        if (fermate.size < 2) return null
        val v = Finestrino.calcola(l, sigla, fermate) ?: return null
        return FinestrinoPronto(v, fermate.last().codice, fermate.last().nome, fermate.first().partenzaMs)
    }

    /** Per un treno di un viaggio: con ViaggiaTreno se c'è l'andamento, se no con l'orario. null se non si sa dove passa. */
    @Throws(Exception::class)
    suspend fun perTappa(t: Tappa, a: Andamento?): FinestrinoPronto? = withContext(Dispatchers.Default) {
        val calcolo = ProssimiTreni.calcolo ?: return@withContext null
        val l = calcolo.linee ?: return@withContext null
        // La corsa di un altro giorno avrebbe la luce e i ritardi di quel giorno: allora vale l'orario.
        val vive = a?.takeIf { ViaggiaTreno.diQuestaCorsa(it, t) }?.let { x ->
            fermate(x, x.fermate.getOrNull(trovaFermata(x.fermate, t.origine))?.codice, x.fermate.getOrNull(trovaFermata(x.fermate, t.destinazione))?.codice)
        }.orEmpty()
        pronto(l, t.sigla, vive) ?: calcolo.orario?.let { pronto(l, t.sigla, fermate(it, t)) }
    }

    /** Per il treno che segui, con il ritardo di adesso. */
    @Throws(Exception::class)
    suspend fun perSeguito(treno: TrenoSeguito, a: Andamento): FinestrinoPronto? = withContext(Dispatchers.Default) {
        ProssimiTreni.calcolo?.linee?.let { calcola(it, treno, a) }
    }

    internal fun calcola(l: Linee, treno: TrenoSeguito, a: Andamento): FinestrinoPronto? =
        pronto(l, a.categoria.ifBlank { treno.sigla.substringBefore(' ') }, fermate(a, treno.sali, treno.scendi))

    // --- Le scritte ---------------------------------------------------------------------------------------------

    private fun nome(l: LuogoVisto): String = if (l.genere == GenereLuogo.MARE) Testi.t(Chiave.IL_MARE) else l.nome(Testi.lingua)

    private fun lato(destra: Boolean) = Testi.t(if (destra) Chiave.A_DESTRA else Chiave.A_SINISTRA)

    private fun durata(ms: Long): String = if (ms < 40_000L) Testi.t(Chiave.PER_POCO_TEMPO) else Testi.t(Chiave.PER_MINUTI, Formati.durataCorta((ms.toDouble() / MINUTO).roundToInt().coerceAtLeast(1)))

    private fun genere(g: GenereLuogo): Chiave? = when (g) {
        GenereLuogo.MARE, GenereLuogo.LAGO, GenereLuogo.LAGUNA -> null
        GenereLuogo.MONTAGNA -> Chiave.GENERE_MONTAGNA
        GenereLuogo.CASTELLO -> Chiave.GENERE_CASTELLO
        GenereLuogo.ABBAZIA -> Chiave.GENERE_ABBAZIA
        GenereLuogo.SANTUARIO -> Chiave.GENERE_SANTUARIO
        GenereLuogo.ARCHEOLOGIA -> Chiave.GENERE_ARCHEOLOGIA
        GenereLuogo.VILLA -> Chiave.GENERE_VILLA
        GenereLuogo.FARO -> Chiave.GENERE_FARO
        GenereLuogo.TORRE -> Chiave.GENERE_TORRE
        GenereLuogo.PONTE -> Chiave.GENERE_PONTE
        GenereLuogo.ISOLA -> Chiave.GENERE_ISOLA
        GenereLuogo.BORGO -> Chiave.GENERE_BORGO
    }

    /** «Il mare per 48 min, Loreto»: le due o tre cose che fanno scegliere un lato. */
    private fun perche(l: LatoVista): String {
        val acqua = l.cose.firstOrNull()?.takeIf { it.luogo.genere == GenereLuogo.MARE && l.minutiMare >= 1 }
        return l.cose.take(3).joinToString(", ") { c ->
            if (c === acqua) nome(c.luogo) + " " + durata(l.minutiMare * MINUTO) else nome(c.luogo)
        }
    }

    fun posto(f: FinestrinoPronto): ConsiglioPosto {
        val v = f.visto
        val ombra = when {
            v.minutiBuio * 10 >= v.minuti * 9 -> ""
            v.latoOmbra == true -> Testi.t(Chiave.OMBRA_DESTRA, Formati.durataCorta(v.soleSinistra))
            v.latoOmbra == false -> Testi.t(Chiave.OMBRA_SINISTRA, Formati.durataCorta(v.soleDestra))
            maxOf(v.soleSinistra, v.soleDestra) >= SOLE_CHE_CONTA -> Testi.t(Chiave.OMBRA_UGUALE)
            else -> Testi.t(Chiave.OMBRA_NIENTE)
        }
        if (v.minutiBuio * 10 >= v.minuti * 9) return ConsiglioPosto(null, Testi.t(Chiave.SIEDI_BUIO), Testi.t(Chiave.SIEDI_BUIO_SOTTO), "")
        val lato = v.latoVista
        val motivo = if (lato == null) {
            val belle = (v.sinistra.cose.take(2) + v.destra.cose.take(2)).filter { it.luogo.importanza >= BELLO }.distinctBy { it.luogo }.take(3)
            if (belle.isEmpty()) Testi.t(Chiave.SIEDI_POCO_DA_VEDERE) else belle.joinToString(", ") { "${nome(it.luogo)} ${lato(it.destraAllaPartenza)}" }
        } else {
            perche(if (lato) v.destra else v.sinistra)
        }
        // Il lato bello è quello con il sole in faccia: si dice.
        val conSole = lato != null && v.latoOmbra != null && v.latoOmbra != lato
        return ConsiglioPosto(
            lato, Testi.t(if (lato == null) Chiave.SIEDI_UGUALE else if (lato) Chiave.SIEDI_DESTRA else Chiave.SIEDI_SINISTRA),
            if (conSole) "$motivo. ${Testi.t(Chiave.VISTA_CON_SOLE)}" else motivo, ombra,
        )
    }

    /** I pezzi di mare o di lago vicini nel tempo, dallo stesso lato, sono una riga sola: «a tratti». */
    private class Gruppo(var inizio: Long, var fine: Long, var minuti: Long, val c: CosaVista, var pezzi: Int = 1, var tuttiEDue: Boolean = false)

    private fun gruppi(v: ViaggioVisto): List<Gruppo> {
        val fuori = ArrayList<Gruppo>()
        for (sue in v.cose.filter { !it.alBuio }.groupBy { it.luogo to it.destra }.values) {
            val acqua = sue.first().luogo.genere.let { it == GenereLuogo.MARE || it == GenereLuogo.LAGO || it == GenereLuogo.LAGUNA }
            var ultimo: Gruppo? = null
            for (c in sue.sortedBy { it.inizioMs }) {
                val u = ultimo
                if (u != null && u.c.destraAllaPartenza == c.destraAllaPartenza && c.inizioMs - u.fine < (if (acqua) 9 else 4) * MINUTO) {
                    u.fine = maxOf(u.fine, c.fineMs)
                    u.minuti += c.fineMs - c.inizioMs
                    u.pezzi++
                } else {
                    ultimo = Gruppo(c.inizioMs, c.fineMs, c.fineMs - c.inizioMs, c).also { fuori += it }
                }
            }
        }
        // La laguna di Venezia si vede da tutte e due le parti: una riga.
        return fuori.sortedBy { it.inizio }.fold(ArrayList()) { l, g ->
            val stesso = l.lastOrNull { it.c.luogo === g.c.luogo && it.c.destra != g.c.destra && g.inizio < it.fine && it.minuti < 2 * g.minuti && g.minuti < 2 * it.minuti }
            if (stesso != null && !stesso.tuttiEDue) { stesso.tuttiEDue = true; stesso.fine = maxOf(stesso.fine, g.fine) } else l += g
            l
        }
    }

    private fun valore(g: Gruppo): Double = g.c.luogo.importanza * (0.6 + minOf(g.minuti.toDouble() / MINUTO, 6.0) / 6)

    private fun tipo(g: GenereLuogo) = when (g) {
        GenereLuogo.MARE, GenereLuogo.LAGUNA, GenereLuogo.LAGO -> TipoRigaFinestrino.ACQUA
        GenereLuogo.MONTAGNA -> TipoRigaFinestrino.MONTE
        else -> TipoRigaFinestrino.LUOGO
    }

    private fun riga(g: Gruppo, spicca: Boolean): RigaFinestrino {
        val dove = if (g.tuttiEDue) Testi.t(Chiave.DAI_DUE_LATI) else lato(g.c.destra)
        val quanto = if (g.pezzi > 2 && g.fine - g.inizio > g.minuti * 3 / 2) Testi.t(Chiave.A_TRATTI) else durata(g.minuti)
        return RigaFinestrino(
            OraRoma.oraMinuti(g.inizio), nome(g.c.luogo), listOfNotNull(genere(g.c.luogo.genere)?.let(Testi::t), "$dove, $quanto").joinToString(" · "),
            tipo(g.c.luogo.genere), spicca, g.inizio, g.fine,
        )
    }

    /** Le cose da mostrare, le più belle e non troppe: circa una ogni otto minuti, mai più di sedici. */
    private fun scelte(v: ViaggioVisto): List<Gruppo> {
        val quante = (v.minuti / 8).coerceIn(5, MASSIMO_RIGHE)
        val tenute = ArrayList<Gruppo>()
        for (g in gruppi(v).filter { it.minuti >= 12_000L }.sortedByDescending(::valore)) {
            if (tenute.size >= quante) break
            // Lo stesso posto due volte (prima e dopo una curva) si dice una volta, a meno che sia passato un quarto d'ora.
            if (tenute.any { it.c.luogo === g.c.luogo && kotlin.math.abs(it.inizio - g.inizio) < 15 * MINUTO }) continue
            if (valore(g) < BELLO * 0.62) continue
            tenute += g
        }
        return tenute.sortedBy { it.inizio }
    }

    private fun metri(m: Int): String = if (m >= 1000) Formati.decimi(m / 100) + " km" else "${m / 10 * 10} m"

    /** La pagina di un treno di un viaggio. */
    fun pagina(f: FinestrinoPronto, t: Tappa, dati: DatiUtente): PaginaFinestrino = pagina(
        f, "${t.categoria.ifBlank { t.sigla }} ${t.numero ?: ""}".trim(), NomiStazioni.tratta(NomiStazioni.bello(t.origine), NomiStazioni.bello(t.destinazione)), Uscite(dati),
    )

    /** La pagina del treno che segui. */
    fun pagina(f: FinestrinoPronto, treno: TrenoSeguito, a: Andamento, dati: DatiUtente): PaginaFinestrino = pagina(
        f, "${NomiTreni.lungo(a.categoria)} ${a.numero}".trim(), NomiStazioni.tratta(Seguito.doveSali(a, treno)?.nomeBello ?: "", f.nomeArrivo), Uscite(dati),
    )

    internal fun pagina(f: FinestrinoPronto, treno: String, tratta: String, uscite: Uscite?): PaginaFinestrino {
        val v = f.visto
        val cose = scelte(v)
        val belle = cose.sortedByDescending(::valore).take(3).filter { it.c.luogo.importanza >= SPICCA }
        val gallerie = v.gallerie.filter { it.fineMs - it.inizioMs >= MINUTO }.sortedByDescending { it.fineMs - it.inizioMs }.take(MASSIMO_GALLERIE).map { g ->
            RigaFinestrino(
                OraRoma.oraMinuti(g.inizioMs), if (g.quante > 1) Testi.t(Chiave.GALLERIE_DI_SEGUITO, g.quante.toString(), metri(g.metri)) else Testi.t(Chiave.GALLERIA_DI, metri(g.metri)), Testi.t(Chiave.GALLERIA_DURA, Formati.durataCorta(((g.fineMs - g.inizioMs).toDouble() / MINUTO).roundToInt())),
                TipoRigaFinestrino.GALLERIA, false, g.inizioMs, g.fineMs,
            )
        }
        val inversioni = v.inversioni.map { i ->
            RigaFinestrino(OraRoma.oraMinuti(i.quandoMs), Testi.t(Chiave.RIPART_AL_CONTRARIO), Testi.t(Chiave.RIPART_AL_CONTRARIO_SOTTO, i.stazione), TipoRigaFinestrino.INVERSIONE, false, i.quandoMs, i.quandoMs)
        }
        return PaginaFinestrino(
            treno, tratta, posto(f), (cose.map { riga(it, it in belle) } + gallerie + inversioni).sortedBy { it.inizioMs },
            listOfNotNull(
                buioDalle(f)?.let { Testi.t(Chiave.FINESTRINO_BUIO_DALLE, OraRoma.oraMinuti(it)) },
                v.finoA?.let { Testi.t(Chiave.FINESTRINO_FINO_A, it) } ?: Testi.t(Chiave.FINESTRINO_PARZIALE).takeIf { !v.completo },
                Testi.t(Chiave.VERSO_DI_MARCIA), Testi.t(Chiave.FINESTRINO_FONTI),
            ),
            uscite?.let { consiglio(f, it) },
        )
    }

    /** Quando fa buio, se succede durante il viaggio. */
    private fun buioDalle(f: FinestrinoPronto): Long? {
        val v = f.visto
        if (v.minutiBuio < 5 || v.minutiBuio * 10 >= v.minuti * 9) return null
        val buie = v.cose.filter { it.alBuio }
        val chiare = v.cose.filter { !it.alBuio }
        // Un viaggio che comincia prima dell'alba non è «dalle»: si dice solo se il buio viene dopo.
        val prima = buie.minOfOrNull { it.inizioMs } ?: return null
        return prima.takeIf { chiare.all { c -> c.inizioMs <= it } }
    }

    // --- Durante il viaggio -------------------------------------------------------------------------------------

    /** Quello che sta per arrivare, per «In viaggio». */
    fun adesso(f: FinestrinoPronto, adessoMs: Long): AdessoFinestrino {
        val v = f.visto
        val cose = scelte(v)
        val qui = cose.filter { adessoMs in it.inizio..it.fine }.maxByOrNull(::valore)
        val dopo = cose.firstOrNull { it.inizio > adessoMs && it.inizio - adessoMs <= PRESTO }
        fun minuti(ms: Long) = Formati.durataCorta(((ms - adessoMs + MINUTO - 1) / MINUTO).toInt().coerceAtLeast(1))
        val vista = when {
            qui != null -> Testi.t(if (qui.c.destra) Chiave.ADESSO_DESTRA else Chiave.ADESSO_SINISTRA, nome(qui.c.luogo))
            dopo != null -> Testi.t(if (dopo.c.destra) Chiave.FRA_DESTRA else Chiave.FRA_SINISTRA, minuti(dopo.inizio), nome(dopo.c.luogo))
            else -> null
        }
        val dentro = v.gallerie.firstOrNull { adessoMs in it.inizioMs..it.fineMs && it.fineMs - it.inizioMs >= GALLERIA_BREVE }
        val prossima = v.gallerie.firstOrNull { it.inizioMs > adessoMs && it.fineMs - it.inizioMs >= GALLERIA_BREVE }
        val galleria = when {
            adessoMs < f.partenzaMs || !v.completo -> null
            dentro != null -> Testi.t(Chiave.IN_GALLERIA, minuti(dentro.fineMs))
            prossima != null -> Testi.t(Chiave.PROSSIMA_GALLERIA, minuti(prossima.inizioMs))
            else -> Testi.t(Chiave.NIENTE_GALLERIE, NomiStazioni.corto(f.nomeArrivo))
        }
        return AdessoFinestrino(vista, galleria)
    }

    /** Gli avvisi dei posti più belli ancora da vedere: tre minuti prima, uno per posto. */
    internal fun avvisi(f: FinestrinoPronto, adessoMs: Long): List<AvvisoPanorama> =
        scelte(f.visto).filter { it.c.luogo.importanza >= SPICCA && it.minuti >= 20_000L && it.fine > adessoMs }.sortedByDescending(::valore).take(MASSIMO_AVVISI).sortedBy { it.inizio }
            .map { g -> AvvisoPanorama(maxOf(g.inizio - ANTICIPO, f.partenzaMs), g.inizio, g.c.destra, nome(g.c.luogo), riga(g, false).sotto) }

    /** Gli avvisi da programmare su iPhone, dove l'app non gira ogni minuto: si spostano a ogni aggiornamento del ritardo. */
    @Throws(Exception::class)
    suspend fun programmati(treno: TrenoSeguito, a: Andamento, adessoMs: Long): List<AvvisoProgrammato> {
        if (!treno.opzioni.finestrino || a.soppresso || Seguito.sceso(a, treno)) return emptyList()
        val f = perSeguito(treno, a) ?: return emptyList()
        return avvisi(f, adessoMs).filter { it.quandoMs > adessoMs }.mapIndexed { i, v ->
            AvvisoProgrammato(AvvisiProgrammati.VISTE[i], v.quandoMs, v.titolo(v.quandoMs), v.sotto, TipoAvvisoSeguito.FINESTRINO)
        }
    }

    // --- L'uscita -----------------------------------------------------------------------------------------------

    /** Dove salire per trovarsi all'uscita, se la stazione di arrivo è già segnata. */
    fun consiglio(f: FinestrinoPronto, uscite: Uscite): ConsiglioUscita? {
        val dove = uscite.doveSalire(f.arrivo, f.visto.rottaArrivo, f.visto.girato) ?: return null
        return consiglio(dove, f.nomeArrivo)
    }

    internal fun consiglio(dove: Uscita, stazione: String): ConsiglioUscita = ConsiglioUscita(
        Testi.t(when (dove) { Uscita.TESTA -> Chiave.USCITA_SALI_TESTA; Uscita.CENTRO -> Chiave.USCITA_SALI_CENTRO; Uscita.CODA -> Chiave.USCITA_SALI_CODA }),
        Testi.t(Chiave.USCITA_PERCHE, stazione),
    )

    /** Prima di salire: dove salire per l'uscita, anche se la linea non si conosce. */
    fun consiglio(f: FinestrinoPronto?, treno: TrenoSeguito, a: Andamento, dati: DatiUtente): ConsiglioUscita? {
        val fine = Seguito.doveScendi(a, treno.scendi) ?: return null
        if (f != null) return consiglio(f, Uscite(dati))
        return Uscite(dati).doveSalire(fine.codice, null, false)?.let { consiglio(it, fine.nomeBello) }
    }

    /** La stazione di cui chiedere l'uscita: dove si è appena scesi, se non si sa già. Null se non è il momento. */
    fun chiediUscita(f: FinestrinoPronto?, treno: TrenoSeguito, a: Andamento, dati: DatiUtente): String? =
        if (a.soppresso || !Seguito.sceso(a, treno)) null
        else Seguito.doveScendi(a, treno.scendi)?.takeIf { Uscite(dati).daChiedere(it.codice, f?.visto?.rottaArrivo) }?.nomeBello

    /** Arrivati: si segna dov'era l'uscita, guardando il treno com'è arrivato. */
    fun segnaUscita(f: FinestrinoPronto?, treno: TrenoSeguito, a: Andamento, dati: DatiUtente, dove: Uscita) {
        Seguito.doveScendi(a, treno.scendi)?.let { Uscite(dati).segna(it.codice, dove, f?.visto?.rottaArrivo) }
    }

    private const val BELLO = 70
    private const val SPICCA = 120
    private const val SOLE_CHE_CONTA = 10
    private const val MASSIMO_RIGHE = 16
    private const val MASSIMO_GALLERIE = 5
    private const val MASSIMO_AVVISI = 6
    private const val PRESTO = 20 * MINUTO
    private const val ANTICIPO = 3 * MINUTO
    /** Le gallerie di pochi secondi non fermano una telefonata. */
    private const val GALLERIA_BREVE = 12_000L
}
