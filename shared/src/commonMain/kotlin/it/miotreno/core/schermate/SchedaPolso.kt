package it.miotreno.core.schermate

import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.tratte.CalcoloSalvato
import it.miotreno.core.fonti.Francia
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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

    /** Per chi ascolta lo schermo: «17:40, Frecciarossa 9518, Torino P. Nuova, 5 minuti di ritardo, Binario 12». */
    val voce: String
        get() = listOfNotNull(
            ora, treno.ifEmpty { null }, luogo.ifEmpty { null }, Polso.ritardoAVoce(ritardo, soppresso), binario?.let { Polso.binarioAVoce(it, binarioPrima, binarioConfermato) },
        ).joinToString(", ")

    /** «tra 9 min»; null oltre un'ora e mezza, o se è già partito. */
    fun tra(adessoMs: Long): String? {
        val minuti = ((quandoMs - adessoMs) / 60_000L).toInt()
        return if (soppresso || minuti !in 0..90) null else Testi.t(Chiave.TRA_MINUTI, minuti.toString())
    }
}

/** I prossimi treni della tua tratta (o della tua stazione): [titolo] è null se non hai ancora salvato niente. */
data class PaginaPolso(val titolo: String?, val corse: List<CorsaBreve>, val errore: Boolean) {
    /** Che cosa dire quando non ci sono treni ([Polso.vuoto]). */
    var vuoto: String = Testi.t(Chiave.NESSUN_TRENO)
        internal set

    internal fun per(tratta: Tratta?): PaginaPolso = apply { vuoto = Polso.vuoto(tratta) }

    /** La stessa pagina com'è a [ms]: senza i treni già partiti. I widget la preparano prima, una per ogni partenza. */
    fun alle(ms: Long): PaginaPolso = copy(corse = corse.filter { it.quandoMs > ms - 60_000L }).also { it.vuoto = vuoto }

    /** Quando cambia da sola: un minuto dopo ogni partenza. */
    fun cambi(dopoMs: Long): List<Long> = corse.map { it.quandoMs + 60_000L }.filter { it > dopoMs }.distinct().sorted()
}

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
    /**
     * «Nessun treno»; ma per le ferrovie regionali, che stanno solo nell'orario sul telefono, orologi e widget senza
     * quell'orario dicono di aprire l'app invece di un «nessun treno» falso.
     */
    fun vuoto(tratta: Tratta?): String {
        val calcolo = ProssimiTreni.calcolo
        val senzaOrario = calcolo == null || calcolo is CalcoloSalvato
        val regionale = tratta != null && !(ViaggiaTreno.conosce(tratta.da.codice) && ViaggiaTreno.conosce(tratta.a.codice))
        return Testi.t(if (senzaOrario && regionale) Chiave.TRATTA_SUL_TELEFONO else Chiave.NESSUN_TRENO)
    }

    /** «+5′» detto a parole. */
    fun ritardoAVoce(ritardo: Int?, soppresso: Boolean): String = when {
        soppresso -> Testi.t(Chiave.SOPPRESSO)
        ritardo == null -> Testi.t(Chiave.RITARDO_SCONOSCIUTO)
        ritardo == 1 -> Testi.t(Chiave.VS_RITARDO_UNO)
        ritardo > 0 -> Testi.t(Chiave.RITARDO_LUNGO, ritardo.toString())
        else -> Testi.t(Chiave.IN_ORARIO)
    }

    /** «Binario 12», «Binario 12 previsto», «Binario 12, prima era il 9». */
    fun binarioAVoce(numero: String, prima: String?, confermato: Boolean): String = when {
        prima != null && prima != numero -> Testi.t(Chiave.BINARIO_CAMBIATO_VOCE, numero, prima)
        confermato -> Testi.t(Chiave.VS_BINARIO, numero)
        else -> Testi.t(Chiave.BINARIO_PREVISTO_FRASE, numero)
    }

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
            quandoMs = partenzaPrevista(s.partenzaMs, p.ritardo),
        )
    }

    private fun corsa(r: RigaTabellone) = CorsaBreve(
        chiave = "${r.codiceOrigine}/${r.numero}/${r.dataPartenzaMs}",
        ora = r.orario, treno = "${NomiTreni.lungo(r.categoria)} ${r.numero}".trim(), sigla = r.sigla, luogo = NomiStazioni.corto(r.luogoBello),
        binario = r.binario, binarioPrima = r.binarioProgrammato?.takeIf { r.binarioCambiato }, binarioConfermato = r.binarioEffettivo != null,
        ritardo = r.ritardo, soppresso = r.soppresso, quandoMs = r.previstoMs,
    )

    /** I prossimi treni di [tratta], già nel verso giusto; [nascosti]: i tipi da non mostrare. */
    @Throws(Exception::class)
    suspend fun treni(
        leFrecce: LeFrecce, viaggiaTreno: ViaggiaTreno, tratta: Tratta, quanti: Int, nascosti: Set<TipoPreferenza> = emptySet(),
    ): List<ProssimoTreno> = ProssimiTreni.cerca(leFrecce, viaggiaTreno, tratta, if (nascosti.isEmpty()) quanti else quanti * 2)
        .filter { p -> p.soluzione.tratte.none { PreferenzeViaggio.tipoDi(it) in nascosti } }.take(quanti)

    // --- L'orologio chiede al telefono

    /**
     * Conviene chiedere i treni di [tratta] al telefono: è una tratta che lefrecce.it non vende e il ritardo è in un flusso
     * di 200 KB (i treni francesi fra poco), o l'orologio non ha più viaggi. Per le altre ferrovie regionali, che di ritardi
     * non ne danno, bastano quelli che ha già.
     */
    fun serveIlTelefono(tratta: Tratta, adessoMs: Long): Boolean {
        if (ViaggiaTreno.conosce(tratta.da.codice) && ViaggiaTreno.conosce(tratta.a.codice)) return false
        val prossimi = ProssimiTreni.calcolo?.soluzioni(tratta.da.codice, tratta.a.codice, adessoMs).orEmpty().take(3)
        return prossimi.isEmpty() || prossimi.any { it.tratte.first().sigla in Francia.SIGLE && it.partenzaMs - adessoMs < Francia.ANTICIPO_MS }
    }

    @Serializable
    private data class Domanda(val tratta: Tratta, val quanti: Int)

    /** Il testo da mandare al telefono. */
    fun domanda(tratta: Tratta, quanti: Int): String = json.encodeToString(Domanda(tratta, quanti))

    /** Sul telefono: i treni chiesti dall'orologio, con l'orario intero e i ritardi; null se la domanda non si capisce o manca la rete. */
    @Throws(Exception::class)
    suspend fun rispondi(leFrecce: LeFrecce, viaggiaTreno: ViaggiaTreno, domanda: String): String? = try {
        val d = json.decodeFromString<Domanda>(domanda)
        json.encodeToString(ProssimiTreni.cerca(leFrecce, viaggiaTreno, d.tratta, d.quanti.coerceIn(1, 10)))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Sull'orologio: i treni della [risposta] del telefono; null se non è arrivata o non si legge. */
    fun daRisposta(risposta: String?): List<ProssimoTreno>? = risposta?.let { runCatching { json.decodeFromString<List<ProssimoTreno>>(it) }.getOrNull() }

    /** La pagina di tile e complicazioni con i treni già avuti dal telefono. */
    fun pagina(tratta: Tratta, treni: List<ProssimoTreno>): PaginaPolso = PaginaPolso(tratta.nomeBreve, treni.map(::corsa), false).per(tratta)

    private val json = Json { ignoreUnknownKeys = true }

    /** I prossimi treni della tratta o, senza tratte, le prossime partenze della stazione. Non lancia errori di rete. */
    @Throws(Exception::class)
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
            PaginaPolso(titolo, corse, false).per(tratta)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PaginaPolso(titolo, emptyList(), true)
        }
    }

    /** Com'è adesso il treno seguito, per i widget; null se il viaggio è finito. */
    @Throws(Exception::class)
    suspend fun seguito(viaggiaTreno: ViaggiaTreno, treno: TrenoSeguito): SeguitoBreve? {
        val a = Seguito.andamento(viaggiaTreno, treno)
        val v = Seguito.statoViaggio(treno, a)
        if (v.concluso && !a.soppresso) return null
        val scendi = Seguito.doveScendi(a, treno.scendi)
        val sali = Seguito.doveSali(a, treno)
        val partito = Seguito.salito(a, treno)
        return SeguitoBreve(
            sigla = treno.sigla, destinazione = NomiStazioni.corto(scendi?.nomeBello ?: treno.destinazione), titolo = v.titolo,
            ritardo = a.ritardo, soppresso = a.soppresso, arrivo = Seguito.arrivoStimato(a, treno.scendi)?.let { OraRoma.oraMinuti(it) }.orEmpty(),
            binario = if (partito) scendi?.binario else sali?.binario,
        )
    }

    /** «Segui» dall'orologio: il treno con le scelte di partenza, pronto da mandare al telefono; null se non si trova. */
    @Throws(Exception::class)
    suspend fun daSeguire(viaggiaTreno: ViaggiaTreno, p: ProssimoTreno, tratta: Tratta?): TrenoSeguito? {
        val a = p.soluzione.tratte.firstOrNull()?.let { viaggiaTreno.andamentoDellaTappa(it) }?.let { conCodici(it, tratta) } ?: return null
        val r = Mattino.richiesta(p, tratta, a)
        return r.treno(r.opzioniIniziali(), 10, null)
    }

    /** Senza l'orario intero di un treno francese si sanno solo i nomi di dove sali e scendi: i codici, per il telefono, sono quelli della tratta. */
    private fun conCodici(a: Andamento, tratta: Tratta?): Andamento {
        if (tratta == null || a.fermate.none { it.codice.isEmpty() }) return a
        return a.copy(fermate = a.fermate.map { f ->
            if (f.codice.isNotEmpty()) f else f.copy(codice = listOf(tratta.da, tratta.a).firstOrNull { it.nomeBello == f.nomeBello }?.codice.orEmpty())
        })
    }
}
