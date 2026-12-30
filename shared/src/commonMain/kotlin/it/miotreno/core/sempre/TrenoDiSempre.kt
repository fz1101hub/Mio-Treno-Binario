package it.miotreno.core.sempre

import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.Francia
import it.miotreno.core.fonti.Italo
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.schermate.Preferiti
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import it.miotreno.core.tratte.AltroTreno
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Quali treni preferiti guardare prima che partano, e in quali giorni (1 lunedì … 7 domenica). Resta sul telefono. */
@Serializable
data class SceltaSempre(val treni: Set<Int> = emptySet(), val giorni: Set<Int> = setOf(1, 2, 3, 4, 5)) {
    val attiva: Boolean get() = treni.isNotEmpty() && giorni.isNotEmpty()

    fun conTreno(numero: Int, acceso: Boolean): SceltaSempre = copy(treni = if (acceso) treni + numero else treni - numero)
    fun commutaGiorno(giorno: Int): SceltaSempre = copy(giorni = if (giorno in giorni) giorni - giorno else giorni + giorno)
    fun ha(numero: Int): Boolean = numero in treni
    fun giorno(n: Int): Boolean = n in giorni

    fun testo(): String = Json.encodeToString(this)

    companion object {
        /** Niente è acceso finché non lo si sceglie. */
        fun da(testo: String?): SceltaSempre = testo?.let { runCatching { Json { ignoreUnknownKeys = true }.decodeFromString<SceltaSempre>(it) }.getOrNull() } ?: SceltaSempre()
    }
}

/** Un avviso sul treno di sempre: [numero] serve per aprirlo. */
data class AvvisoSempre(val numero: Int, val titolo: String, val testo: String)

/** Un treno preferito con il suo interruttore. */
data class RigaSempre(val numero: Int, val titolo: String, val sotto: String, val acceso: Boolean)

/** Gli avvisi da mostrare e quello che si è già detto, da ridare la volta dopo. */
data class EsitoSempre(val avvisi: List<AvvisoSempre>, val detti: String)

/**
 * «Il treno di sempre»: prima che parta un treno preferito, nei giorni scelti, si guarda com'è e si scrive solo se c'è un problema: è
 * in ritardo, è soppresso, non ferma, oggi non circola. Mezz'ora prima, e di nuovo dodici minuti prima: un treno che comincia lì vicino mezz'ora
 * prima non è ancora partito e non può essere in ritardo.
 */
object TrenoDiSempre {
    private val ANTICIPI = listOf(30, 12)
    private const val MINUTO = 60_000L

    /** Sotto questi minuti non si disturba nessuno. */
    private const val SOGLIA = 5

    /** Un ritardo già detto si ripete solo se cresce di tanto. */
    private const val CRESCE = 10

    /** I treni che nessuna fonte segue non si possono guardare. */
    fun siPuo(t: TrenoPreferito): Boolean = t.partenza.isNotEmpty() && t.sigla !in ViaggiaTreno.SENZA_VIAGGIATRENO

    /** Il prossimo controllo da fare, o null se non c'è niente da guardare. */
    fun prossimoMs(preferiti: List<TrenoPreferito>, scelta: SceltaSempre, adessoMs: Long): Long? =
        scelti(preferiti, scelta).flatMap { t -> (0..8).mapNotNull { g -> partenza(t, scelta, adessoMs, g) } }
            .flatMap { p -> ANTICIPI.map { p - it * MINUTO } }.filter { it > adessoMs + 20_000L }.minOrNull()

    /** I treni che partono adesso o entro poco più di mezz'ora. */
    fun daGuardare(preferiti: List<TrenoPreferito>, scelta: SceltaSempre, adessoMs: Long): List<TrenoPreferito> =
        scelti(preferiti, scelta).filter { t -> partenza(t, scelta, adessoMs, 0)?.let { it in adessoMs - 2 * MINUTO..adessoMs + (ANTICIPI[0] + 6) * MINUTO } == true }

    private fun scelti(preferiti: List<TrenoPreferito>, scelta: SceltaSempre) = if (scelta.attiva) preferiti.filter { scelta.ha(it.numero) && siPuo(it) } else emptyList()

    /** Quando parte [t] fra [giorni] giorni; null se quel giorno non è fra quelli scelti. Le feste valgono come la domenica. */
    private fun partenza(t: TrenoPreferito, scelta: SceltaSempre, adessoMs: Long, giorni: Int): Long? {
        val (h, m) = t.partenza.split(':').map { it.toIntOrNull() }.let { (it.getOrNull(0) ?: return null) to (it.getOrNull(1) ?: return null) }
        val d = OraRoma.daEpoch(OraRoma.mezzanotte(adessoMs) + giorni * 86_400_000L + 12 * 3_600_000L)
        val ms = OraRoma.aEpoch(d.anno, d.mese, d.giorno, h, m)
        return ms.takeIf { scelta.giorno(if (OraRoma.festivo(ms)) 7 else d.giornoSettimana) }
    }

    /**
     * Guarda i treni che stanno per partire; [detti] è quello che ha restituito la volta prima. Una fonte che non risponde non è una
     * notizia. Il treno che si sta già seguendo ([seguito]) ha i suoi avvisi.
     */
    @Throws(Exception::class)
    suspend fun controlla(
        viaggiaTreno: ViaggiaTreno, leFrecce: LeFrecce, preferiti: List<TrenoPreferito>, scelta: SceltaSempre, seguito: Int?, detti: String?, adessoMs: Long,
    ): EsitoSempre {
        val oggi = OraRoma.daEpoch(adessoMs).let { "${it.anno}-${it.mese}-${it.giorno}" }
        // Quello che si è detto oggi, «3214:18» o «3214:x»: domani si ricomincia.
        val prima = detti?.takeIf { it.startsWith("$oggi ") }?.substringAfter(' ')?.split(',').orEmpty().mapNotNull { v -> v.split(':').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        val dopo = prima.toMutableMap()
        val nuovi = coroutineScope {
            daGuardare(preferiti, scelta, adessoMs).filter { it.numero != seguito }.map { t ->
                async {
                    try {
                        val a = Preferiti.andamento(viaggiaTreno, t)
                        if (a == null && !sparito(viaggiaTreno, t, adessoMs)) null else problema(a, t, adessoMs)?.let { t to it }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                }
            }.awaitAll()
        }.filterNotNull().filterNot { (t, p) ->
            val detto = prima[t.numero.toString()]
            detto == FERMO || detto != null && p.ritardo != null && p.ritardo < (detto.toIntOrNull() ?: 0) + CRESCE
        }
        nuovi.forEach { (t, p) -> dopo[t.numero.toString()] = p.ritardo?.toString() ?: FERMO }
        val avvisi = coroutineScope {
            nuovi.map { (t, p) -> async { AvvisoSempre(t.numero, p.titolo, listOfNotNull(p.testo, alternativa(viaggiaTreno, leFrecce, t, p, adessoMs)).joinToString(" ")) } }.awaitAll()
        }
        return EsitoSempre(avvisi, "$oggi " + dopo.entries.joinToString(",") { "${it.key}:${it.value}" })
    }

    /**
     * Il treno non si trova: prima di dirlo si guarda il tabellone della stazione a quell'ora. Se c'è, o se il tabellone non
     * risponde, «oggi non circola» sarebbe un falso allarme.
     */
    private suspend fun sparito(viaggiaTreno: ViaggiaTreno, t: TrenoPreferito, adessoMs: Long): Boolean {
        // Italo e i treni francesi su quel tabellone non ci sono.
        if (t.sigla == Italo.SIGLA || t.sigla in Francia.SIGLE) return false
        val da = t.da ?: return false
        val parte = partenza(t, OGNI_GIORNO, adessoMs, 0) ?: return false
        val righe = viaggiaTreno.tabellone(TipoTabellone.PARTENZE, da.codice, parte - 10 * MINUTO)
        return righe.isNotEmpty() && righe.none { it.numero == t.numero }
    }

    /** Le righe da accendere sotto i treni preferiti. */
    fun righe(preferiti: List<TrenoPreferito>, scelta: SceltaSempre): List<RigaSempre> = preferiti.filter { siPuo(it) }.sortedBy { it.partenza.padStart(5, '0') }.map { t ->
        RigaSempre(t.numero, "${t.partenza} · ${t.nome}", listOfNotNull(t.da?.nomeBello, t.a?.nomeBello).joinToString(" → "), scelta.ha(t.numero))
    }

    private const val FERMO = "x"
    private val OGNI_GIORNO = SceltaSempre(giorni = (1..7).toSet())

    /** [ritardo] null: il treno non si può prendere. */
    internal class Problema(val ritardo: Int?, val titolo: String, val testo: String, val arrivoMs: Long?)

    /** Che cosa non va nel treno [t]; null se è tutto a posto, o se è già partito. */
    internal fun problema(a: Andamento?, t: TrenoPreferito, adessoMs: Long): Problema? {
        val nome = "${NomiTreni.lungo(t.sigla)} ${t.numero}".trim()
        val da = t.da
        val dove = if (da == null) Testi.t(Chiave.SEMPRE_TRENO, t.partenza) else Testi.t(Chiave.SEMPRE_TRENO_DA, t.partenza, da.nomeBello)
        if (a == null) return Problema(null, "$nome · ${Testi.t(Chiave.OGGI_NON_CIRCOLA)}", "$dove ${Testi.t(Chiave.SEMPRE_NON_CIRCOLA)}", null)
        fun ferma(codice: String?, nomeLoro: String?): Fermata? = a.fermate.firstOrNull { codice != null && it.codice == codice }
            ?: nomeLoro?.let { n -> a.fermate.firstOrNull { LeFrecce.somiglianza(it.nome, n) > 0.85 } }
        // L'alta velocità a Bologna ferma in una stazione con un altro codice: è quella da cui il treno parte alla stessa ora. Se non si
        // trova non è il capolinea: da lì il treno è già partito, e sembrerebbe che non ci sia più niente da dire.
        val sale = ferma(da?.codice, da?.nome) ?: a.fermate.firstOrNull { f -> f.partenzaProgrammataMs?.let { OraRoma.oraMinuti(it) } == t.partenza } ?: if (da == null) a.fermate.firstOrNull() else null
        if (sale?.partenzaRealeMs != null) return null
        val scende = ferma(t.a?.codice, t.a?.nome)
        if (a.soppresso || sale?.soppressa == true || scende?.soppressa == true) {
            return Problema(null, "$nome · ${Testi.t(Chiave.SOPPRESSO)}", "$dove ${Testi.t(if (a.soppresso) Chiave.SEMPRE_SOPPRESSO else Chiave.SEMPRE_NON_FERMA)}", null)
        }
        if (!a.ritardoNoto || a.ritardo < SOGLIA) return null
        val parte = (sale?.partenzaProgrammataMs ?: partenza(t, OGNI_GIORNO, adessoMs, 0))?.let { OraRoma.oraMinuti(partenzaPrevista(it, a.ritardo)) }
        return Problema(
            a.ritardo, "$nome · ${TestoRitardo.breve(a.ritardo)}",
            if (parte == null) "$dove ${Testi.t(Chiave.RITARDO_LUNGO, a.ritardo.toString())}" else "$dove ${Testi.t(Chiave.SEMPRE_PARTE, parte)}",
            scende?.arrivoProgrammatoMs?.let { it + a.ritardo * MINUTO },
        )
    }

    /** «Puoi prendere quello delle 17:55, REG 3216»: il primo dopo se il tuo non c'è, o uno che arriva prima se il tuo è in ritardo. */
    private suspend fun alternativa(viaggiaTreno: ViaggiaTreno, leFrecce: LeFrecce, t: TrenoPreferito, p: Problema, adessoMs: Long): String? {
        val da = t.da ?: return null
        val a = t.a ?: return null
        // Su un altro treno si deve poter salire: con una Freccia o un Italo in ritardo di venti minuti no.
        val mio = listOf(AltroTreno.tappa(t.sigla))
        if (p.ritardo != null && p.ritardo < AltroTreno.soglia(mio, 0)) return null
        val parte = partenza(t, OGNI_GIORNO, adessoMs, 0) ?: adessoMs
        fun va(s: Soluzione, ritardo: Int) = AltroTreno.vale(mio, s.tratte) && s.tratte.none { it.numero == t.numero } && partenzaPrevista(s.partenzaMs, ritardo) > adessoMs + 3 * MINUTO &&
            (p.ritardo == null || p.arrivoMs != null && s.arrivoMs + ritardo * MINUTO < p.arrivoMs)
        return withTimeoutOrNull(5_000L) {
            try {
                // Che treni ci sono lo dice subito l'orario sul telefono; che ci siano davvero, ViaggiaTreno. Senza orario si cerca su lefrecce.it.
                val telefono = withContext(Dispatchers.Default) { ProssimiTreni.calcolo?.soluzioni(da.codice, a.codice, adessoMs) }.orEmpty().filter { it.cambi <= 1 && va(it, 0) }.take(5)
                if (telefono.isNotEmpty()) coroutineScope {
                    telefono.map { s -> async { s to s.tratte.map { vivo(viaggiaTreno, it) } } }.awaitAll()
                        .firstOrNull { (s, pezzi) -> pezzi.all { it != null } && va(s, pezzi.first()?.ritardo ?: 0) }?.first
                } else ProssimiTreni.cerca(leFrecce, viaggiaTreno, Tratta("sempre", da, a), 4).firstOrNull { !it.soppresso && va(it.soluzione, it.ritardo ?: 0) }?.soluzione
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }?.let { s ->
            Testi.t(if (AltroTreno.prenotato(mio)) Chiave.SEMPRE_CHIEDI else Chiave.SEMPRE_ALTERNATIVA, s.partenza, s.tratte.first().nomeTreno) + " " + AltroTreno.nota(mio, parte, adessoMs)
        }
    }

    /** Il treno di [tappa], se ViaggiaTreno lo conosce e ferma davvero dove si sale e dove si scende. */
    private suspend fun vivo(viaggiaTreno: ViaggiaTreno, tappa: Tappa): Andamento? {
        val a = try {
            ViaggiaTreno.scegli(viaggiaTreno.andamentiPerSigla(tappa.sigla, tappa.numero ?: return null), tappa)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        val saltata = a.fermate.any { f -> f.soppressa && (f.partenzaProgrammataMs == tappa.partenzaMs || f.arrivoProgrammatoMs == tappa.arrivoMs) }
        return a.takeIf { !a.soppresso && !saltata }
    }
}
