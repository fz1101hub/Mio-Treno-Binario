package it.miotreno.core.schermate

import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.seguito.Seguito
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import it.miotreno.core.tratte.AltroTreno
import it.miotreno.core.tratte.Biglietto
import it.miotreno.core.tratte.Tariffa
import it.miotreno.core.tratte.PianoB
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta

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
    /** Metro e bus: invece di «Segui» si apre il percorso nelle mappe. */
    val inCitta: Boolean = false,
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
    /** Che cosa fare del biglietto prima di salire su un altro treno; null se non serve. */
    val nota: String? = null,
    /** «I tuoi diritti»: rimborso, altro treno, indennizzo. Vuoto sotto l'ora di ritardo. */
    val diritti: List<String> = emptyList(),
)

/** Il Piano B aperto da una notifica: la tratta e il treno che seguivi. */
data class ApriPianoB(val tratta: Tratta, val numero: Int?)

object SchedaPianoB {
    private const val MINUTO = 60_000L
    const val QUANTE = 3

    /**
     * Dove porta l'avviso di un treno seguito soppresso o molto in ritardo ([PianoB.serve]): «codice|nome|codice|nome|numero»,
     * da dove sali a dove scendi; già a bordo («…|b») da dove il treno finisce la corsa. null se il Piano B non serve: anche a bordo di un treno che
     * arriva dove deve, o quando si è già scesi.
     */
    fun indirizzo(treno: TrenoSeguito, a: Andamento): String? {
        val sali = Seguito.fermata(a, treno.sali) ?: a.fermate.firstOrNull() ?: return null
        val fine = Seguito.fermata(a, treno.scendi) ?: a.fermate.lastOrNull() ?: return null
        val aBordo = Seguito.salito(a, treno)
        if (!a.soppresso && !fine.soppressa && (aBordo || Seguito.sceso(a, treno))) return null
        val da = if (aBordo) Seguito.doveScendi(a, treno.scendi)?.takeIf { it.codice != fine.codice } ?: return null else sali
        val soglia = AltroTreno.soglia(
            listOf(AltroTreno.tappa(a.categoria.ifBlank { treno.sigla })), PianoB.SOGLIA_MINUTI, Tariffa.da(treno.tariffa), da.partenzaProgrammataMs ?: 0L, adessoMs(),
        )
        if (!a.soppresso && !da.soppressa && !fine.soppressa && a.ritardo < soglia) return null
        return (listOf(da.codice, da.nome, fine.codice, fine.nome, treno.numero.toString()) + if (aBordo) listOf("b") else emptyList()).joinToString("|")
    }

    /** L'invito in «In viaggio» per il treno che segui: «Regionale 3214 soppresso»; null se non serve. */
    fun invito(treno: TrenoSeguito, a: Andamento): String? {
        if (indirizzo(treno, a) == null) return null
        val nome = "${NomiTreni.lungo(a.categoria)} ${a.numero}".trim()
        val saltata = listOf(treno.sali, treno.scendi).firstNotNullOfOrNull { c -> Seguito.fermata(a, c)?.takeIf { it.soppressa } }
        return when {
            a.soppresso -> Testi.t(Chiave.PIANO_SOPPRESSO, nome)
            saltata != null -> Testi.t(Chiave.AVVISO_NON_FERMA, nome, saltata.nomeBello)
            else -> Testi.t(Chiave.PIANO_RITARDO, nome, a.ritardo.toString())
        }
    }

    fun daIndirizzo(testo: String): ApriPianoB? {
        val c = testo.split('|')
        if (c.size !in 5..6 || c[0].isEmpty() || c[2].isEmpty()) return null
        return ApriPianoB(Tratta(if (c.getOrNull(5) == "b") A_BORDO else "seguito", Stazione(c[0], c[1]), Stazione(c[2], c[3])), c[4].toIntOrNull())
    }

    /** La tratta di chi è già sul treno che si ferma prima: per i diritti è un viaggio interrotto, non uno mai cominciato. */
    private const val A_BORDO = "aBordo"
    private const val CAMBIO_A_BORDO = 5

    private fun nome(t: ProssimoTreno): String {
        val tappa = t.soluzione.tratte.firstOrNull() ?: return ""
        return "${tappa.categoria.ifBlank { NomiTreni.lungo(tappa.sigla) }} ${tappa.numero ?: ""}".trim()
    }

    private fun arrivo(t: ProssimoTreno) = t.soluzione.arrivoMs + (t.ritardo ?: 0) * MINUTO

    /**
     * I treni per il Piano B: prima quello con il problema, poi gli altri. [numero] è il treno che seguivi (dalla
     * notifica): se lefrecce non lo elenca più perché è soppresso, si ricostruisce da ViaggiaTreno.
     */
    @Throws(Exception::class)
    suspend fun carica(leFrecce: LeFrecce, viaggiaTreno: ViaggiaTreno, tratta: Tratta, numero: Int?): List<ProssimoTreno> {
        if (numero != null && tratta.id == A_BORDO) {
            // Si è ancora sul treno: valgono solo quelli che partono dopo che si è arrivati dove si ferma, con il tempo per cambiare.
            val a = ViaggiaTreno.scegli(viaggiaTreno.andamentiDiOggi(numero), tratta.da, null)
            val problema = a?.let { daAndamento(it, tratta) }
            val arrivo = a?.let { Seguito.arrivoStimato(it, tratta.da.codice) }
            if (problema != null && arrivo != null) {
                val dalle = maxOf(adessoMs(), arrivo + CAMBIO_A_BORDO * MINUTO)
                return listOf(problema) + ProssimiTreni.cercaDalle(leFrecce, viaggiaTreno, tratta, 6, dalle)
                    .filter { it.soluzione.tratte.firstOrNull()?.numero != numero && it.soluzione.partenzaMs + maxOf(it.ritardo ?: 0, 0) * MINUTO >= dalle }
            }
        }
        val treni = ProssimiTreni.cerca(leFrecce, viaggiaTreno, tratta, 6)
        if (numero == null) return treni
        val problema = treni.firstOrNull { it.soluzione.tratte.firstOrNull()?.numero == numero }
            ?: ViaggiaTreno.scegli(viaggiaTreno.andamentiDiOggi(numero), tratta.da, null)?.let { daAndamento(it, tratta) } ?: return treni
        return listOf(problema) + treni.filter { it !== problema && it.soluzione.partenzaMs >= problema.soluzione.partenzaMs - 30 * MINUTO }
    }

    private fun daAndamento(a: Andamento, tratta: Tratta): ProssimoTreno? {
        val da = a.fermate.firstOrNull { it.codice == tratta.da.codice } ?: a.fermate.firstOrNull() ?: return null
        val fine = a.fermate.firstOrNull { it.codice == tratta.a.codice } ?: a.fermate.lastOrNull() ?: return null
        return ProssimiTreni.fra(a, da, fine)
    }

    /** Serve un Piano B: il primo treno è soppresso, o così in ritardo che si può prenderne un altro. */
    fun serve(treni: List<ProssimoTreno>): Boolean = treni.firstOrNull()?.let(PianoB::serve) == true

    /** «Il treno delle 8:12 è soppresso», per la scheda in Partenze; null se non serve. */
    fun invito(treni: List<ProssimoTreno>): String? = invito(treni, null)

    private fun serve(treni: List<ProssimoTreno>, tariffa: Tariffa?): Boolean = serve(treni) || tariffa != null && treni.firstOrNull()?.let { p ->
        (p.ritardo ?: 0) >= AltroTreno.soglia(p.soluzione.tratte, PianoB.SOGLIA_MINUTI, tariffa, p.soluzione.partenzaMs, adessoMs())
    } == true

    private fun invito(treni: List<ProssimoTreno>, tariffa: Tariffa?): String? {
        val primo = treni.firstOrNull()?.takeIf { serve(treni, tariffa) } ?: return null
        return if (primo.soppresso) Testi.t(Chiave.PIANO_SOPPRESSO, nome(primo)) else Testi.t(Chiave.PIANO_RITARDO, nome(primo), (primo.ritardo ?: 0).toString())
    }

    /** Le alternative utili: su cui si può salire, regolari e, se il primo treno prima o poi parte, solo quelle che arrivano prima di lui. */
    fun alternative(treni: List<ProssimoTreno>): List<ProssimoTreno> {
        val primo = treni.firstOrNull() ?: return emptyList()
        return treni.drop(1).filter { !it.soppresso && PianoB.vale(primo, it) && (primo.soppresso || arrivo(it) < arrivo(primo)) }.take(QUANTE)
    }

    /**
     * Con «Porta a porta» accesa: la stessa tratta con metro e bus, dal treno che salta (o da adesso) in poi. Vuota se il Piano
     * B non serve o fra le due stazioni non ci sono mezzi di città.
     */
    @Throws(Exception::class)
    suspend fun inCitta(treni: List<ProssimoTreno>, tratta: Tratta, dati: DatiUtente, adessoMs: Long): List<Soluzione> {
        val primo = treni.firstOrNull()?.takeIf { serve(treni) && dati.attiva(Funzione.PORTA) } ?: return emptyList()
        val parte = primo.soluzione.partenzaMs + if (tratta.id == A_BORDO) maxOf(primo.ritardo ?: 0, 0) * MINUTO else 0L
        return PortaAPorta.inCitta(tratta.da, tratta.a, maxOf(adessoMs, parte), 1)
            .filter { primo.soppresso || it.arrivoMs < arrivo(primo) }
    }

    fun pagina(treni: List<ProssimoTreno>, tratta: Tratta, dati: DatiUtente, adessoMs: Long, inCitta: List<Soluzione> = emptyList()): PaginaPianoB? {
        val primo = treni.firstOrNull() ?: return null
        // Il biglietto detto quando si è cominciato a seguire proprio questo treno.
        val tariffa = (dati.trenoSeguito(adessoMs) ?: dati.appenaFinito(adessoMs))?.takeIf { it.numero == primo.soluzione.tratte.firstOrNull()?.numero }?.let { Tariffa.da(it.tariffa) }
        val invito = invito(treni, tariffa) ?: return null
        val prenotato = AltroTreno.prenotato(primo.soluzione.tratte)
        val diritti = Biglietto.diritti(primo.soluzione.tratte, primo.soppresso, primo.ritardo ?: 0, inViaggio = tratta.id == A_BORDO)
        val abbonamento = dati.abbonamentoAttuale(adessoMs)?.takeIf {
            setOf(it.da.codice, it.a.codice) == setOf(tratta.da.codice, tratta.a.codice)
        }
        val mezzi = inCitta.mapNotNull { s -> SchedaUrbana.opzione(s)?.let { s to it } }.take(1)
        val alternative = alternative(treni).take(QUANTE - mezzi.size)
        // Senza altri treni si arriva con la metro.
        val arrivoScelta = alternative.firstOrNull()?.let { arrivo(it) } ?: mezzi.firstOrNull()?.first?.arrivoMs
        fun sulPrevisto(arrivoMs: Long): String {
            val dopo = ((arrivoMs - primo.soluzione.arrivoMs) / MINUTO).toInt()
            return if (dopo <= 0) Testi.t(Chiave.PIANO_COME_PREVISTO) else Testi.t(Chiave.PIANO_SUL_PREVISTO, dopo.toString())
        }
        return PaginaPianoB(
            titolo = invito,
            sotto = Testi.t(Chiave.PIANO_SOTTO, primo.soluzione.partenza, Formati.giornoEsteso(primo.soluzione.partenzaMs, conAnno = false)),
            soppresso = primo.soppresso,
            verso = Testi.t(Chiave.PIANO_VERSO, tratta.a.nomeBello),
            opzioni = alternative.map { t ->
                val ritardo = t.ritardo
                val veloce = abbonamento?.veloce != true &&
                    t.soluzione.tratte.any { PreferenzeViaggio.tipoDi(it) == TipoPreferenza.FRECCE || PreferenzeViaggio.tipoDi(it) == TipoPreferenza.ITALO }
                OpzionePianoB(
                    chiave = chiaveSoluzione(t.soluzione),
                    orari = "${OraRoma.oraMinuti(t.soluzione.partenzaMs)} → ${OraRoma.oraMinuti(t.soluzione.arrivoMs)}",
                    sulPrevisto = sulPrevisto(arrivo(t)),
                    mezzo = listOfNotNull(
                        nome(t), t.binario?.let { Testi.t(Chiave.BINARIO_NUMERO, it) },
                        ritardo?.let(TestoRitardo::breve),
                    ).joinToString(" · "),
                    valido = if (abbonamento == null) null else Testi.t(if (veloce) Chiave.PIANO_NON_VALE else Chiave.PIANO_VALE),
                    vale = !veloce,
                    ritardo = ritardo,
                )
            }.toMutableList().apply {
                // Come nella tavola: dopo il primo treno.
                for ((s, testi) in mezzi) add(
                    minOf(1, size),
                    OpzionePianoB(chiaveSoluzione(s), "${s.partenza} → ${s.arrivo}", sulPrevisto(s.arrivoMs), testi.first, testi.second, vale = false, ritardo = null, inCitta = true),
                )
            },
            messaggio = if (arrivoScelta == null) Testi.t(Chiave.PIANO_MESSAGGIO_SOLO, invito) else {
                Testi.t(Chiave.PIANO_MESSAGGIO, invito, OraRoma.oraMinuti(arrivoScelta))
            },
            // Con l'abbonamento regionale si sale e basta.
            nota = when {
                abbonamento != null && !prenotato || tariffa == Tariffa.ABBONAMENTO || tariffa == Tariffa.CARTA -> null
                // I diritti dicono già a chi chiedere.
                prenotato && diritti.isNotEmpty() -> null
                tariffa != null && prenotato -> Biglietto.regola(tariffa, primo.soluzione.partenzaMs)
                alternative.isEmpty() -> null
                else -> AltroTreno.nota(primo.soluzione.tratte, primo.soluzione.partenzaMs, adessoMs)
            },
            diritti = diritti,
        )
    }
}
