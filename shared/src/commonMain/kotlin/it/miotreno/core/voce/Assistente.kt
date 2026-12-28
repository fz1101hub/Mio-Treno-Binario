package it.miotreno.core.voce

import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.primoultimo.Estremo
import it.miotreno.core.primoultimo.PrimoUltimo
import it.miotreno.core.seguito.ControlloAvvisi
import it.miotreno.core.stima.Posizione
import it.miotreno.core.stima.Stima
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import it.miotreno.core.tratte.PianoB
import it.miotreno.core.tratte.OrarioTratta
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

/** Da che parte: secondo l'ora (la mattina l'andata, dalle 13 il ritorno), oppure detto a voce. */
enum class Verso {
    ADESSO, LAVORO, CASA;

    /** Casa è la partenza della tratta salvata, il lavoro l'arrivo. */
    fun applica(tratta: Tratta, adessoMs: Long, girare: Boolean): Tratta = when (this) {
        ADESSO -> tratta.versoDelMomento(adessoMs, girare)
        LAVORO -> tratta
        CASA -> tratta.ritorno()
    }
}

/** Una risposta dell'assistente: la frase da dire e, quando c'è un treno, quello che serve alla scheda. */
data class RispostaVoce(
    val frase: String,
    /** "Regionale 3214 delle 8:12"; null = la risposta non riguarda un treno preciso. */
    val titolo: String? = null,
    /** null = non si sa ancora. */
    val ritardo: Int? = null,
    val soppresso: Boolean = false,
    val binario: String? = null,
    val binarioPrima: String? = null,
    /** L'ora di partenza con il ritardo, "8:15". */
    val parteAlle: String? = null,
    /** "Esci alle 8:07, tra 15 minuti." */
    val uscita: String? = null,
    /** "Casa → Lavoro" con i nomi delle stazioni. */
    val tratta: String? = null,
) {
    /** «8:15 · bin. 7 · +3′»: per i riquadri piccoli (Impostazioni rapide, Centro di Controllo). */
    val breve: String
        get() = when {
            titolo == null -> frase
            soppresso -> Testi.t(Chiave.SOPPRESSO)
            else -> listOfNotNull(
                parteAlle,
                binario?.let { Testi.t(Chiave.BINARIO, it) },
                ritardo?.takeIf { it != 0 }?.let(TestoRitardo::numero),
            ).joinToString(" · ")
        }
}

/** Le frasi, senza rete: si provano nei test. */
object FrasiVoce {
    private const val MINUTO = 60_000L

    fun prossimo(tratta: Tratta, treni: List<ProssimoTreno>, adessoMs: Long, piedi: Int?): RispostaVoce {
        val primo = treni.firstOrNull() ?: return RispostaVoce(Testi.t(Chiave.NESSUN_TRENO) + ".", tratta = tratta.nomeBreve)
        val frasi = mutableListOf(
            bella(Testi.t(Chiave.VOCE_TRENO_PER, tratta.a.nomeBello, nomeTreno(primo.soluzione), primo.soluzione.partenza) + "."),
        )
        if (primo.soppresso) {
            frasi[0] = soppresso(primo)
            PianoB.cerca(treni)?.let { frasi += it.messaggio }
        } else {
            frasi += ritardo(primo)
            binario(primo)?.let { frasi += it }
            uscita(primo, adessoMs, piedi)?.let { frasi += it }
        }
        return scheda(tratta, primo, frasi, adessoMs, piedi)
    }

    /** «Il mio treno è in ritardo?» */
    fun ritardo(tratta: Tratta, treni: List<ProssimoTreno>, adessoMs: Long, piedi: Int?): RispostaVoce {
        val primo = treni.firstOrNull() ?: return prossimo(tratta, treni, adessoMs, piedi)
        val frasi = if (primo.soppresso) {
            listOfNotNull(soppresso(primo), PianoB.cerca(treni)?.messaggio)
        } else {
            listOf(titolo(primo) + ".", ritardo(primo))
        }
        return scheda(tratta, primo, frasi, adessoMs, piedi)
    }

    /** «Da che binario parte?» */
    fun binario(tratta: Tratta, treni: List<ProssimoTreno>, adessoMs: Long, piedi: Int?): RispostaVoce {
        val primo = treni.firstOrNull() ?: return prossimo(tratta, treni, adessoMs, piedi)
        val frasi = if (primo.soppresso) {
            listOf(soppresso(primo))
        } else {
            listOf(titolo(primo) + ".", binario(primo) ?: Testi.t(Chiave.VOCE_BINARIO_IGNOTO))
        }
        return scheda(tratta, primo, frasi, adessoMs, piedi)
    }

    /** «Quando devo uscire?»: serve la posizione, per contare i minuti a piedi. */
    fun quandoUscire(tratta: Tratta, treni: List<ProssimoTreno>, adessoMs: Long, piedi: Int?): RispostaVoce {
        val primo = treni.firstOrNull() ?: return prossimo(tratta, treni, adessoMs, piedi)
        if (primo.soppresso) return ritardo(tratta, treni, adessoMs, piedi)
        // Se il primo non si prende più, si parla del primo che si fa in tempo a prendere.
        val utile = if (piedi == null) primo else {
            treni.firstOrNull { !it.soppresso && partenzaMs(it) - piedi * MINUTO >= adessoMs } ?: primo
        }
        val frasi = listOf(titolo(utile) + ".", uscita(utile, adessoMs, piedi) ?: Testi.t(Chiave.VOCE_ESCI_POSIZIONE))
        return scheda(tratta, utile, frasi, adessoMs, piedi)
    }

    /** «Primo treno di domani» */
    fun primoDomani(tratta: Tratta, estremo: Estremo?): RispostaVoce {
        val primo = estremo?.soluzione ?: return RispostaVoce(Testi.t(Chiave.NESSUN_TRENO_DOMANI), tratta = tratta.nomeBreve)
        val frasi = mutableListOf(
            bella(Testi.t(Chiave.VOCE_PRIMO_DOMANI, tratta.a.nomeBello, primo.partenza, nomeTreno(primo))),
        )
        estremo.vicino?.let { frasi += bella(Testi.t(Chiave.VOCE_SECONDO, it.partenza)) }
        return RispostaVoce(
            frase = frasi.joinToString(" "),
            titolo = bella(Testi.t(Chiave.VOCE_TRENO, nomeTreno(primo), primo.partenza)),
            parteAlle = primo.partenza,
            tratta = tratta.nomeBreve,
        )
    }

    /** «Ci sono scioperi questa settimana?»: solo quelli con una data nei prossimi sette giorni. */
    fun scioperi(elenco: List<Sciopero>, adessoMs: Long): RispostaVoce {
        val fine = OraRoma.mezzanotte(adessoMs) + 8 * 24 * 60 * MINUTO
        val vicini = Scioperi.prossimi(elenco, adessoMs).filter { it.tocca(adessoMs, fine) }
        if (vicini.isEmpty()) return RispostaVoce(Testi.t(Chiave.VOCE_SCIOPERI_NESSUNO))
        val quando = vicini.take(3).map { s ->
            val giorno = Formati.giornoEsteso(s.inizioMs ?: adessoMs, conAnno = false)
            if (s.nazionale) Testi.t(Chiave.VOCE_SCIOPERO_DEL, giorno) else giorno
        }.distinct()
        return RispostaVoce(Testi.t(Chiave.VOCE_SCIOPERI, quando.joinToString(", ")))
    }

    /** «Segui il Frecciarossa 9518» */
    fun seguo(numero: Int, a: Andamento?): RispostaVoce {
        if (a == null) return RispostaVoce(Testi.t(Chiave.VOCE_TRENO_NON_TROVATO, numero.toString()))
        val nome = "${a.categoria} ${a.numero}".trim()
        if (a.soppresso) return RispostaVoce("$nome: ${Testi.t(Chiave.SOPPRESSO)}.", titolo = nome, soppresso = true)
        if (a.arrivato) return RispostaVoce(Testi.t(Chiave.VOCE_GIA_ARRIVATO, nome), titolo = nome, ritardo = a.ritardo)
        val stato = when {
            !a.ritardoNoto -> null
            a.ritardo == 0 -> Testi.t(Chiave.VOCE_IN_ORARIO)
            a.ritardo < 0 -> TestoRitardo.aParole(a.ritardo).replaceFirstChar { it.uppercase() } + "."
            else -> Testi.t(Chiave.RITARDO_MIN_PILL, a.ritardo.toString()) + "."
        }
        return RispostaVoce(
            listOfNotNull(Testi.t(Chiave.VOCE_SEGUO, nome, a.destinazioneBella), stato).joinToString(" "),
            titolo = nome,
            ritardo = if (a.ritardoNoto) a.ritardo else null,
        )
    }

    fun senzaTratta() = RispostaVoce(Testi.t(Chiave.VOCE_NESSUNA_TRATTA))
    fun senzaRete() = RispostaVoce(Testi.t(Chiave.ERRORE_RETE))

    private fun scheda(tratta: Tratta, p: ProssimoTreno, frasi: List<String>, adessoMs: Long, piedi: Int?) = RispostaVoce(
        frase = frasi.joinToString(" "),
        titolo = titolo(p),
        ritardo = p.ritardo,
        soppresso = p.soppresso,
        binario = p.binario,
        binarioPrima = p.binarioPrima,
        parteAlle = if (p.soppresso) null else OraRoma.oraMinuti(partenzaMs(p)),
        uscita = if (p.soppresso) null else uscita(p, adessoMs, piedi),
        tratta = tratta.nomeBreve,
    )

    private fun partenzaMs(p: ProssimoTreno): Long = partenzaPrevista(p.soluzione.partenzaMs, p.ritardo)

    private fun nomeTreno(s: Soluzione): String {
        val t = s.tratte.firstOrNull() ?: return ""
        val nome = t.categoria.ifBlank { t.sigla }
        return if (t.numero != null) "$nome ${t.numero}" else nome
    }

    private fun titolo(p: ProssimoTreno): String =
        bella(Testi.t(Chiave.VOCE_TRENO, nomeTreno(p.soluzione), p.soluzione.partenza))

    private fun soppresso(p: ProssimoTreno): String =
        bella(Testi.t(Chiave.VOCE_SOPPRESSO, nomeTreno(p.soluzione), p.soluzione.partenza))

    private fun ritardo(p: ProssimoTreno): String {
        val r = p.ritardo ?: return Testi.t(Chiave.VOCE_SENZA_NOTIZIE)
        val parte = OraRoma.oraMinuti(partenzaMs(p))
        return when {
            r == 0 -> Testi.t(Chiave.VOCE_IN_ORARIO)
            r == -1 -> bella(Testi.t(Chiave.VOCE_ANTICIPO_UNO, parte))
            r < 0 -> bella(Testi.t(Chiave.VOCE_ANTICIPO_PIU, (-r).toString(), parte))
            r == 1 -> bella(Testi.t(Chiave.VOCE_RITARDO_UNO, parte))
            else -> bella(Testi.t(Chiave.VOCE_RITARDO_PIU, r.toString(), parte))
        }
    }

    private fun binario(p: ProssimoTreno): String? {
        val b = p.binario ?: return null
        val prima = p.binarioPrima
        return if (prima != null) Testi.t(Chiave.VOCE_BINARIO_CAMBIATO, b, prima) else Testi.t(Chiave.VOCE_BINARIO, b)
    }

    private fun uscita(p: ProssimoTreno, adessoMs: Long, piedi: Int?): String? {
        if (piedi == null || piedi > PIEDI_MASSIMI) return null
        val esci = partenzaMs(p) - (piedi + ControlloAvvisi.MARGINE_USCITA) * MINUTO
        val tra = ((esci - adessoMs) / MINUTO).toInt()
        return when {
            tra >= 2 -> bella(Testi.t(Chiave.VOCE_ESCI, OraRoma.oraMinuti(esci), tra.toString()))
            partenzaMs(p) - piedi * MINUTO >= adessoMs -> Testi.t(Chiave.VOCE_ESCI_SUBITO, piedi.toString())
            else -> Testi.t(Chiave.VOCE_ESCI_TARDI, piedi.toString())
        }
    }

    /** Oltre un'ora e mezza a piedi la stazione è in un'altra città: «quando uscire» non vuol dire niente. */
    private const val PIEDI_MASSIMI = 90

    /** In italiano all'una si dice «dell'1:05» e «all'1:05». */
    fun bella(frase: String): String =
        if (Testi.lingua != Lingua.IT) frase else frase.replace(ELISIONE) { m -> m.groupValues[1] + "l'" + m.groupValues[2] }

    private val ELISIONE = Regex("\\b([Dd]el|[Aa]l)le (1:)")
}

/** Le domande a voce (Siri, Comandi rapidi, riquadri): dati di lefrecce.it e ViaggiaTreno, chiesti dal telefono. */
class Assistente(
    private val leFrecce: LeFrecce,
    private val viaggiaTreno: ViaggiaTreno,
    private val scioperi: Scioperi,
) {
    /** I minuti a piedi da [tu] alla stazione di partenza; null se non si sanno. */
    @Throws(Exception::class)
    suspend fun piedi(tratta: Tratta, tu: Posizione?, metriAlMinuto: Int): Int? {
        if (tu == null) return null
        return try {
            viaggiaTreno.posizioneStazione(tratta.da.codice)?.let { minutiAPiedi(tu, it, metriAlMinuto) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    @Throws(Exception::class)
    suspend fun prossimo(tratta: Tratta, piedi: Int?): RispostaVoce =
        conTreni(tratta) { FrasiVoce.prossimo(tratta, it, adessoMs(), piedi) }

    @Throws(Exception::class)
    suspend fun ritardo(tratta: Tratta, piedi: Int?): RispostaVoce =
        conTreni(tratta) { FrasiVoce.ritardo(tratta, it, adessoMs(), piedi) }

    @Throws(Exception::class)
    suspend fun binario(tratta: Tratta, piedi: Int?): RispostaVoce =
        conTreni(tratta) { FrasiVoce.binario(tratta, it, adessoMs(), piedi) }

    @Throws(Exception::class)
    suspend fun quandoUscire(tratta: Tratta, piedi: Int?): RispostaVoce =
        conTreni(tratta) { FrasiVoce.quandoUscire(tratta, it, adessoMs(), piedi) }

    @Throws(Exception::class)
    suspend fun primoDomani(tratta: Tratta): RispostaVoce = protetta {
        val orario = OrarioTratta.fra(leFrecce, tratta.da, tratta.a) ?: return@protetta FrasiVoce.primoDomani(tratta, null)
        val domani = OraRoma.mezzanotte(OraRoma.mezzanotte(adessoMs()) + 30 * 3_600_000L)
        FrasiVoce.primoDomani(tratta, PrimoUltimo.primo(orario, domani))
    }

    @Throws(Exception::class)
    suspend fun scioperi(): RispostaVoce = protetta { FrasiVoce.scioperi(scioperi.ferroviari(), adessoMs()) }

    /** L'andamento del treno detto, per poi seguirlo; null se non c'è. */
    @Throws(Exception::class)
    suspend fun treno(numero: Int): Andamento? = viaggiaTreno.andamentoDiOggi(numero)

    private suspend fun conTreni(tratta: Tratta, risposta: (List<ProssimoTreno>) -> RispostaVoce): RispostaVoce =
        protetta { risposta(ProssimiTreni.cerca(leFrecce, viaggiaTreno, tratta, 3)) }

    private suspend fun protetta(blocco: suspend () -> RispostaVoce): RispostaVoce = try {
        blocco()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        FrasiVoce.senzaRete()
    }

    companion object {
        /** Linea d'aria allungata del 30%, al passo delle preferenze. */
        fun minutiAPiedi(tu: Posizione, stazione: Posizione, metriAlMinuto: Int): Int =
            (Stima.distanzaKm(tu, stazione) * 1000 * 1.3 / metriAlMinuto).roundToInt().coerceAtLeast(1)

        /** Come [minutiAPiedi], ma null oltre un'ora e mezza: chi è in un'altra città non va in stazione a piedi. */
        fun minutiUtili(tu: Posizione, stazione: Posizione, metriAlMinuto: Int): Int? =
            minutiAPiedi(tu, stazione, metriAlMinuto).takeIf { it <= PIEDI_UTILI }

        private const val PIEDI_UTILI = 90
    }
}
