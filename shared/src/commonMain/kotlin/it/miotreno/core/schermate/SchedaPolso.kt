package it.miotreno.core.schermate

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException

// Widget, orologi, complicazioni e tile: gli stessi treni con le stesse parole.

/** Quanto è grave un ritardo: verde, arancione fino a 9 minuti, rosso da 10 o se il treno è soppresso. */
enum class GravitaRitardo { IN_ORARIO, POCO, MOLTO, NON_SI_SA }

/** Una corsa in poco spazio: «17:40 +5′ · FR 9518 · bin. 12». */
data class CorsaBreve(
    val chiave: String,
    val ora: String,
    /** «Frecciarossa 9518», «FR 9518 + RV 2027» con un cambio. */
    val treno: String,
    /** «FR 9518». */
    val sigla: String,
    /** «Torino P. Nuova». */
    val luogo: String,
    val binario: String?,
    val binarioPrima: String?,
    val binarioConfermato: Boolean,
    val ritardo: Int?,
    val soppresso: Boolean,
    /** Quando parte davvero, ritardo compreso. */
    val quandoMs: Long,
) {
    val gravita: GravitaRitardo
        get() = when {
            soppresso -> GravitaRitardo.MOLTO
            ritardo == null -> GravitaRitardo.NON_SI_SA
            ritardo <= 0 -> GravitaRitardo.IN_ORARIO
            ritardo < 10 -> GravitaRitardo.POCO
            else -> GravitaRitardo.MOLTO
        }

    /** «+5′», «0′», «Soppresso», vuoto se non si sa ancora. */
    val ritardoTesto: String
        get() = when {
            soppresso -> Testi.t(Chiave.SOPPRESSO)
            ritardo == null -> ""
            ritardo > 0 -> "+$ritardo′"
            else -> "0′"
        }

    /** «FR 9518 · bin. 12». */
    val sotto: String get() = listOfNotNull(sigla.ifEmpty { null }, binario?.let { Testi.t(Chiave.BINARIO, it) }).joinToString(" · ")

    /** «Torino P. Nuova · bin. 12». */
    val dove: String get() = listOfNotNull(luogo.ifEmpty { null }, binario?.let { Testi.t(Chiave.BINARIO, it) }).joinToString(" · ")

    /** «tra 9 min»; null oltre un'ora e mezza, o se è già partito. */
    fun tra(adessoMs: Long): String? {
        val minuti = ((quandoMs - adessoMs) / 60_000L).toInt()
        return if (soppresso || minuti !in 0..90) null else Testi.t(Chiave.TRA_MINUTI, minuti.toString())
    }
}

/** I prossimi treni della tua tratta (o della tua stazione): [titolo] è null se non hai ancora salvato niente. */
data class PaginaPolso(val titolo: String?, val corse: List<CorsaBreve>, val errore: Boolean)

/** Il treno seguito in poco spazio: «FR 9518 +6′ · Arrivo 22:11 · Torino P. Nuova · bin. 17». */
data class SeguitoBreve(
    val sigla: String,
    val destinazione: String,
    /** «Scendi tra 4 fermate», «Parte alle 17:45». */
    val titolo: String,
    val ritardo: Int,
    val soppresso: Boolean,
    /** «22:11», vuoto se non si sa. */
    val arrivo: String,
    val binario: String?,
) {
    val gravita: GravitaRitardo
        get() = if (soppresso || ritardo >= 10) GravitaRitardo.MOLTO else if (ritardo > 0) GravitaRitardo.POCO else GravitaRitardo.IN_ORARIO
    val ritardoTesto: String get() = if (soppresso) Testi.t(Chiave.SOPPRESSO) else if (ritardo > 0) "+$ritardo′" else "0′"
}

object Polso {
    fun corsa(p: ProssimoTreno): CorsaBreve {
        val s = p.soluzione
        val prima = s.tratte.firstOrNull()
        val lungo = prima?.let { "${it.categoria.ifBlank { NomiTreni.lungo(it.sigla) }} ${it.numero ?: ""}".trim() }.orEmpty()
        return CorsaBreve(
            chiave = "${s.partenzaMs}-${prima?.numero ?: 0}",
            ora = s.partenza,
            treno = if (s.tratte.size > 1) s.tratte.joinToString(" + ") { it.nomeTreno } else lungo,
            sigla = prima?.nomeTreno.orEmpty(),
            luogo = NomiStazioni.corto(NomiStazioni.bello(s.tratte.lastOrNull()?.destinazione.orEmpty())),
            binario = p.binario, binarioPrima = p.binarioPrima, binarioConfermato = p.binarioConfermato,
            ritardo = p.ritardo, soppresso = p.soppresso,
            quandoMs = s.partenzaMs + (p.ritardo ?: 0) * 60_000L,
        )
    }

    private fun corsa(r: RigaTabellone) = CorsaBreve(
        chiave = "${r.codiceOrigine}/${r.numero}/${r.dataPartenzaMs}",
        ora = r.orario, treno = "${NomiTreni.lungo(r.categoria)} ${r.numero}".trim(), sigla = r.sigla, luogo = NomiStazioni.corto(r.luogoBello),
        binario = r.binario, binarioPrima = r.binarioProgrammato?.takeIf { r.binarioCambiato }, binarioConfermato = r.binarioEffettivo != null,
        ritardo = r.ritardo, soppresso = r.soppresso, quandoMs = r.previstoMs,
    )

    /** I prossimi treni di [tratta], già nel verso giusto; [nascosti]: i tipi da non mostrare. */
    @Throws(it.miotreno.core.fonti.ErroreFonte::class, CancellationException::class)
    suspend fun treni(
        leFrecce: LeFrecce, viaggiaTreno: ViaggiaTreno, tratta: Tratta, quanti: Int, nascosti: Set<TipoPreferenza> = emptySet(),
    ): List<ProssimoTreno> = ProssimiTreni.cerca(leFrecce, viaggiaTreno, tratta, if (nascosti.isEmpty()) quanti else quanti * 2)
        .filter { p -> p.soluzione.tratte.none { PreferenzeViaggio.tipoDi(it) in nascosti } }.take(quanti)

    /** I prossimi treni della tratta o, senza tratte, le prossime partenze della stazione. Non lancia errori di rete. */
    @Throws(CancellationException::class)
    suspend fun carica(leFrecce: LeFrecce, viaggiaTreno: ViaggiaTreno, tratta: Tratta?, stazione: Stazione?, quanti: Int): PaginaPolso {
        val titolo = tratta?.nomeBreve ?: stazione?.nomeBello ?: return PaginaPolso(null, emptyList(), false)
        return try {
            val corse = when {
                tratta != null -> ProssimiTreni.cerca(leFrecce, viaggiaTreno, tratta, quanti).map(::corsa)
                stazione != null -> {
                    val adesso = adessoMs()
                    viaggiaTreno.tabelloneConRitardatari(TipoTabellone.PARTENZE, stazione.codice)
                        .filter { it.previstoMs >= adesso - 60_000L || it.soppresso }.take(quanti).map(::corsa)
                }
                else -> emptyList()
            }
            PaginaPolso(titolo, corse, false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PaginaPolso(titolo, emptyList(), true)
        }
    }

    /** Com'è adesso il treno seguito, per i widget; null se il viaggio è finito. */
    @Throws(it.miotreno.core.fonti.ErroreFonte::class, CancellationException::class)
    suspend fun seguito(viaggiaTreno: ViaggiaTreno, treno: TrenoSeguito): SeguitoBreve? {
        val a = viaggiaTreno.andamento(treno.codiceOrigine, treno.numero, treno.dataPartenzaMs)
        val v = Seguito.statoViaggio(treno, a)
        if (v.concluso && !a.soppresso) return null
        val scendi = Seguito.fermata(a, treno.scendi) ?: a.fermate.lastOrNull { !it.soppressa }
        val sali = Seguito.fermata(a, treno.sali) ?: a.fermate.firstOrNull()
        val partito = sali?.passata ?: !a.nonPartito
        return SeguitoBreve(
            sigla = treno.sigla, destinazione = NomiStazioni.corto(scendi?.nomeBello ?: treno.destinazione), titolo = v.titolo,
            ritardo = a.ritardo, soppresso = a.soppresso, arrivo = Seguito.arrivoStimato(a, treno.scendi)?.let { OraRoma.oraMinuti(it) }.orEmpty(),
            binario = if (partito) scendi?.binario else sali?.binario,
        )
    }

    /** «Segui» dall'orologio: il treno con le scelte di partenza, pronto da mandare al telefono; null se non si trova. */
    @Throws(it.miotreno.core.fonti.ErroreFonte::class, CancellationException::class)
    suspend fun daSeguire(viaggiaTreno: ViaggiaTreno, p: ProssimoTreno, tratta: Tratta?): TrenoSeguito? {
        val numero = p.soluzione.tratte.firstOrNull()?.numero ?: return null
        val a = viaggiaTreno.andamentoDiOggi(numero) ?: return null
        val r = Mattino.richiesta(p, tratta, a)
        return r.treno(r.opzioniIniziali(), 10, null)
    }
}
