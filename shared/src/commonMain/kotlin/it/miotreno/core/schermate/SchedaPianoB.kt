package it.miotreno.core.schermate

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.PianoB
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException

// «Piano B» quando il treno salta, uguale su Android e iPhone.

/** Un'alternativa: «8:27 → 8:44 · +15 min sul previsto · Regionale 3216 · binario 5 · in orario». */
data class OpzionePianoB(
    val chiave: String,
    val orari: String,
    /** «+15 min sul previsto», «arrivi come previsto». */
    val sulPrevisto: String,
    val mezzo: String,
    /** «Vale il tuo abbonamento», null se non hai un abbonamento su questa tratta. */
    val valido: String?,
    val vale: Boolean,
    val ritardo: Int?,
)

data class PaginaPianoB(
    /** «Regionale 3214 soppresso», «Regionale 3214 con 35 minuti di ritardo». */
    val titolo: String,
    /** «Partenza delle 8:12 · giovedì 10 dicembre». */
    val sotto: String,
    val soppresso: Boolean,
    /** «Per arrivare a Roma Tiburtina». */
    val verso: String,
    val opzioni: List<OpzionePianoB>,
    /** Il testo di «Avvisa che tardi», con la prima alternativa. */
    val messaggio: String,
)

/** Il Piano B aperto da una notifica: la tratta e il treno che seguivi. */
data class ApriPianoB(val tratta: Tratta, val numero: Int?)

object SchedaPianoB {
    private const val MINUTO = 60_000L
    const val QUANTE = 3

    /**
     * Dove porta l'avviso di un treno seguito soppresso o con almeno mezz'ora di ritardo: «codice|nome|codice|nome|numero»,
     * da dove sali a dove scendi. null se il Piano B non serve.
     */
    fun indirizzo(treno: TrenoSeguito, a: Andamento): String? {
        val da = Seguito.fermata(a, treno.sali) ?: a.fermate.firstOrNull() ?: return null
        val fine = Seguito.fermata(a, treno.scendi) ?: a.fermate.lastOrNull() ?: return null
        if (!a.soppresso && !da.soppressa && !fine.soppressa && a.ritardo < PianoB.SOGLIA_MINUTI) return null
        return listOf(da.codice, da.nome, fine.codice, fine.nome, treno.numero.toString()).joinToString("|")
    }

    /** L'invito in «In viaggio» per il treno che segui: «Regionale 3214 soppresso»; null se non serve. */
    fun invito(treno: TrenoSeguito, a: Andamento): String? {
        if (indirizzo(treno, a) == null) return null
        val nome = "${NomiTreni.lungo(a.categoria)} ${a.numero}".trim()
        return if (a.ritardo >= PianoB.SOGLIA_MINUTI && !a.soppresso) Testi.t(Chiave.PIANO_RITARDO, nome, a.ritardo.toString()) else Testi.t(Chiave.PIANO_SOPPRESSO, nome)
    }

    fun daIndirizzo(testo: String): ApriPianoB? {
        val c = testo.split('|')
        if (c.size != 5 || c[0].isEmpty() || c[2].isEmpty()) return null
        return ApriPianoB(Tratta("seguito", Stazione(c[0], c[1]), Stazione(c[2], c[3])), c[4].toIntOrNull())
    }

    private fun nome(t: ProssimoTreno): String {
        val tappa = t.soluzione.tratte.firstOrNull() ?: return ""
        return "${tappa.categoria.ifBlank { NomiTreni.lungo(tappa.sigla) }} ${tappa.numero ?: ""}".trim()
    }

    private fun arrivo(t: ProssimoTreno) = t.soluzione.arrivoMs + (t.ritardo ?: 0) * MINUTO

    /**
     * I treni per il Piano B: prima quello con il problema, poi gli altri. [numero] è il treno che seguivi (dalla
     * notifica): se lefrecce non lo elenca più perché è soppresso, si ricostruisce da ViaggiaTreno.
     */
    @Throws(it.miotreno.core.fonti.ErroreFonte::class, CancellationException::class)
    suspend fun carica(leFrecce: LeFrecce, viaggiaTreno: ViaggiaTreno, tratta: Tratta, numero: Int?): List<ProssimoTreno> {
        val treni = ProssimiTreni.cerca(leFrecce, viaggiaTreno, tratta, 6)
        if (numero == null) return treni
        val problema = treni.firstOrNull { it.soluzione.tratte.firstOrNull()?.numero == numero }
            ?: viaggiaTreno.andamentoDiOggi(numero)?.let { daAndamento(it, tratta) } ?: return treni
        return listOf(problema) + treni.filter { it !== problema && it.soluzione.partenzaMs >= problema.soluzione.partenzaMs - 30 * MINUTO }
    }

    private fun daAndamento(a: Andamento, tratta: Tratta): ProssimoTreno? {
        val da = a.fermate.firstOrNull { it.codice == tratta.da.codice } ?: a.fermate.firstOrNull() ?: return null
        val fine = a.fermate.firstOrNull { it.codice == tratta.a.codice } ?: a.fermate.lastOrNull() ?: return null
        val parte = da.partenzaProgrammataMs ?: return null
        val arriva = fine.arrivoProgrammatoMs ?: return null
        val tappa = Tappa(
            origine = da.nome, destinazione = fine.nome, partenzaMs = parte, arrivoMs = arriva, partenza = OraRoma.oraMinuti(parte), arrivo = OraRoma.oraMinuti(arriva),
            sigla = a.categoria, categoria = NomiTreni.lungo(a.categoria), numero = a.numero,
        )
        return ProssimoTreno(
            soluzione = Soluzione(da.nome, fine.nome, parte, arriva, tappa.partenza, tappa.arrivo, "", listOf(tappa), null, ""),
            ritardo = a.ritardo, soppresso = a.soppresso || da.soppressa || fine.soppressa, binario = da.binario, codiceStazione = da.codice,
        )
    }

    /** Serve un Piano B: il primo treno è soppresso o ha almeno mezz'ora di ritardo. */
    fun serve(treni: List<ProssimoTreno>): Boolean = treni.firstOrNull()?.let { it.soppresso || (it.ritardo ?: 0) >= PianoB.SOGLIA_MINUTI } == true

    /** «Il treno delle 8:12 è soppresso», per la scheda in Partenze; null se non serve. */
    fun invito(treni: List<ProssimoTreno>): String? {
        val primo = treni.firstOrNull()?.takeIf { serve(treni) } ?: return null
        return if (primo.soppresso) Testi.t(Chiave.PIANO_SOPPRESSO, nome(primo)) else Testi.t(Chiave.PIANO_RITARDO, nome(primo), (primo.ritardo ?: 0).toString())
    }

    /** Le alternative utili: regolari e, se il primo treno prima o poi parte, solo quelle che arrivano prima di lui. */
    fun alternative(treni: List<ProssimoTreno>): List<ProssimoTreno> {
        val primo = treni.firstOrNull() ?: return emptyList()
        return treni.drop(1).filter { !it.soppresso && (primo.soppresso || arrivo(it) < arrivo(primo)) }.take(QUANTE)
    }

    fun pagina(treni: List<ProssimoTreno>, tratta: Tratta, dati: DatiUtente, adessoMs: Long): PaginaPianoB? {
        val invito = invito(treni) ?: return null
        val primo = treni.first()
        val abbonamento = dati.abbonamentoAttuale(adessoMs)?.takeIf {
            setOf(it.da.codice, it.a.codice) == setOf(tratta.da.codice, tratta.a.codice)
        }
        val alternative = alternative(treni)
        val scelta = alternative.firstOrNull()
        return PaginaPianoB(
            titolo = invito,
            sotto = Testi.t(Chiave.PIANO_SOTTO, primo.soluzione.partenza, Formati.giornoEsteso(primo.soluzione.partenzaMs, conAnno = false)),
            soppresso = primo.soppresso,
            verso = Testi.t(Chiave.PIANO_VERSO, tratta.a.nomeBello),
            opzioni = alternative.map { t ->
                val dopo = ((arrivo(t) - primo.soluzione.arrivoMs) / MINUTO).toInt()
                val ritardo = t.ritardo
                val veloce = t.soluzione.tratte.any { PreferenzeViaggio.tipoDi(it) == TipoPreferenza.FRECCE || PreferenzeViaggio.tipoDi(it) == TipoPreferenza.ITALO }
                OpzionePianoB(
                    chiave = chiaveSoluzione(t.soluzione),
                    orari = "${OraRoma.oraMinuti(t.soluzione.partenzaMs)} → ${OraRoma.oraMinuti(t.soluzione.arrivoMs)}",
                    sulPrevisto = if (dopo <= 0) Testi.t(Chiave.PIANO_COME_PREVISTO) else Testi.t(Chiave.PIANO_SUL_PREVISTO, dopo.toString()),
                    mezzo = listOfNotNull(
                        nome(t), t.binario?.let { Testi.t(Chiave.BINARIO_NUMERO, it) },
                        when {
                            ritardo == null -> null
                            ritardo <= 0 -> Testi.t(Chiave.IN_ORARIO)
                            else -> "+$ritardo′"
                        },
                    ).joinToString(" · "),
                    valido = if (abbonamento == null) null else Testi.t(if (veloce) Chiave.PIANO_NON_VALE else Chiave.PIANO_VALE),
                    vale = !veloce,
                    ritardo = ritardo,
                )
            },
            messaggio = if (scelta == null) Testi.t(Chiave.PIANO_MESSAGGIO_SOLO, invito) else {
                Testi.t(Chiave.PIANO_MESSAGGIO, invito, OraRoma.oraMinuti(arrivo(scelta)))
            },
        )
    }
}
