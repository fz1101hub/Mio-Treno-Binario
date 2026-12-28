package it.miotreno.core.schermate

import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.regole.Indennizzo
import it.miotreno.core.regole.IndennizzoTreno
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import it.miotreno.core.viaggi.Viaggio

// «Indennizzo» e «Riepilogo del ritardo», uguali su Android e iPhone.

/** Una riga di «Quanto spetta»: «60–119 min · 25% del biglietto · il tuo caso». */
data class FasciaIndennizzo(val minuti: String, val testo: String, val tua: Boolean)

/** Il treno arrivato in ritardo, in cima alla schermata Indennizzo. */
data class TrenoInRitardo(
    /** «Ieri, lunedì 30 novembre». */
    val quando: String,
    val treno: String,
    val tratta: String,
    val previsto: String?,
    val arrivato: String?,
    /** «+68′». */
    val ritardo: String,
)

data class PaginaIndennizzo(
    val treno: TrenoInRitardo?,
    /** «Ti spetta il 25% del biglietto»; null se non c'è un treno da rimborsare. */
    val titolo: String?,
    val condizione: String?,
    val fasce: List<FasciaIndennizzo>,
    val pulsante: String,
    val link: String,
    /** Titolo e testo del promemoria di stasera. */
    val promemoria: String,
)

/** La scheda da mostrare al lavoro o a scuola. */
data class RiepilogoRitardo(
    val treno: String,
    /** «Venerdì 27 novembre 2026». */
    val giorno: String,
    /** «Roma Ostiense 7:57». */
    val partenza: String,
    /** «Roma Tiburtina 8:14». */
    val previsto: String,
    /** «8:37», null se il treno non è arrivato. */
    val reale: String?,
    /** «+23 min» o «Soppresso». */
    val ritardo: String,
    val soppresso: Boolean,
    val fonte: String,
    /** Le stesse righe in testo semplice, per i messaggi. */
    val testo: String,
)

/** Quando arriva un promemoria e come dirlo. */
data class QuandoRicordare(val quandoMs: Long, val testo: String)

object Ritardi {
    /** Alle 20 di stasera; se è già tardi, domani mattina alle 9 (l'indennizzo si può chiedere per un anno). */
    fun quandoRicordare(adessoMs: Long): QuandoRicordare {
        val d = OraRoma.daEpoch(adessoMs)
        val stasera = OraRoma.aEpoch(d.anno, d.mese, d.giorno, 20, 0)
        if (stasera > adessoMs + 5 * 60_000L) return QuandoRicordare(stasera, Testi.t(Chiave.INDENNIZZO_RICORDATO_ALLE, OraRoma.oraMinuti(stasera)))
        val domani = OraRoma.daEpoch(stasera + 86_400_000L)
        return QuandoRicordare(OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, 9, 0), Testi.t(Chiave.INDENNIZZO_RICORDATO_DOMANI))
    }

    private const val GIORNO = 86_400_000L

    /** «Oggi, giovedì 24 dicembre», «Ieri, …», «Lunedì 30 novembre». */
    private fun quando(ms: Long, adessoMs: Long): String {
        val giorno = Formati.giornoEsteso(ms, conAnno = false)
        val prima = when {
            OraRoma.stessoGiorno(ms, adessoMs) -> Testi.t(Chiave.OGGI)
            OraRoma.stessoGiorno(ms, OraRoma.mezzanotte(adessoMs) - 3 * 3_600_000L) -> Testi.t(Chiave.IERI)
            else -> return giorno.replaceFirstChar { it.uppercase() }
        }
        return "$prima, $giorno"
    }

    private fun nome(categoria: String, sigla: String): String = "${NomiTreni.lungo(categoria)} ${sigla.substringAfterLast(' ')}".trim()

    private fun pagina(treno: TrenoInRitardo?, percentuale: Int, minuti: Int, categoria: String, destinazione: String): PaginaIndennizzo {
        val tua = if (percentuale == 0) -1 else if (minuti >= 120) 2 else if (minuti >= 60) 1 else 0
        val titolo = if (percentuale > 0) Testi.t(Chiave.INDENNIZZO_SPETTA, percentuale.toString()) else null
        val condizione = if (percentuale > 0) Testi.t(Chiave.INDENNIZZO_SE, destinazione) else null
        return PaginaIndennizzo(
            treno = treno, titolo = titolo, condizione = condizione,
            fasce = IndennizzoTreno.fasce().mapIndexed { i, (m, testo) ->
                FasciaIndennizzo(m, if (i == tua) testo + " · " + Testi.t(Chiave.INDENNIZZO_TUO_CASO) else testo, i == tua)
            },
            pulsante = Testi.t(
                when {
                    IndennizzoTreno.italo(categoria) -> Chiave.INDENNIZZO_VERIFICA_ITALO
                    IndennizzoTreno.trenord(categoria) -> Chiave.INDENNIZZO_TRENORD
                    else -> Chiave.INDENNIZZO_CHIEDI_TRENITALIA
                },
            ),
            link = IndennizzoTreno.link(categoria),
            promemoria = listOfNotNull(titolo, condizione).joinToString(" "),
        )
    }

    /** Senza un treno: solo la regola e dove chiederlo. */
    fun regola(): PaginaIndennizzo = pagina(null, 0, 0, "", "")

    /** Per un treno aperto nell'app, se è arrivato con abbastanza ritardo. */
    fun indennizzo(a: Andamento, adessoMs: Long): PaginaIndennizzo? {
        val e = IndennizzoTreno.esito(a) ?: return null
        val ultima = a.fermate.lastOrNull { !it.soppressa }
        val treno = TrenoInRitardo(
            quando = quando(a.fermate.firstOrNull()?.partenzaProgrammataMs ?: a.dataPartenzaMs, adessoMs),
            treno = nome(a.categoria, a.numero.toString()), tratta = "${a.origineBella} → ${a.destinazioneBella}",
            previsto = ultima?.arrivoProgrammatoMs?.let { OraRoma.oraMinuti(it) }, arrivato = ultima?.arrivoRealeMs?.let { OraRoma.oraMinuti(it) },
            ritardo = "+${a.ritardo}′",
        )
        return pagina(treno, e.percentuale, a.ritardo, a.categoria, a.destinazioneBella)
    }

    /** Conta il ritardo all'arrivo: senza l'ora d'arrivo (seguito solo per un pezzo) non si promette niente. */
    fun conIndennizzo(v: Viaggio): Boolean =
        !v.soppresso && (v.arrivoRealeMs != null || v.arrivoMs == null) && Indennizzo.percentuale(v.ritardo, v.categoria) > 0

    /** Per l'ultimo viaggio del diario che dà diritto a un indennizzo, negli ultimi [giorni]; null se non ce ne sono. */
    fun indennizzo(viaggi: List<Viaggio>, adessoMs: Long, giorni: Int = 90): PaginaIndennizzo? =
        viaggi.firstOrNull { v -> v.partenzaMs > adessoMs - giorni * GIORNO && conIndennizzo(v) }?.let { indennizzo(it, adessoMs) }

    fun indennizzo(v: Viaggio, adessoMs: Long): PaginaIndennizzo = pagina(
        TrenoInRitardo(
            quando = quando(v.partenzaMs, adessoMs), treno = nome(v.categoria, v.sigla), tratta = "${v.da} → ${v.a}",
            previsto = v.arrivoMs?.let { OraRoma.oraMinuti(it) }, arrivato = v.arrivoRealeMs?.let { OraRoma.oraMinuti(it) }, ritardo = "+${v.ritardo}′",
        ),
        Indennizzo.percentuale(v.ritardo, v.categoria), v.ritardo, v.categoria, v.a,
    )

    // --- Riepilogo del ritardo ---------------------------------------------------------------------------

    /** Da un viaggio del diario; null se non ha gli orari (registrato da una versione vecchia). */
    fun riepilogo(v: Viaggio): RiepilogoRitardo? {
        val previsto = v.arrivoMs ?: return null
        return scheda(nome(v.categoria, v.sigla), v.partenzaMs, v.da, previsto, v.a, v.arrivoRealeMs, v.ritardo, v.soppresso, v.categoria)
    }

    /**
     * Da un treno aperto nell'app, tra dove sali e dove scendi (null = tutto il treno); null se non è ancora arrivato lì
     * e non è soppresso.
     */
    fun riepilogo(a: Andamento, sali: String?, scendi: String?): RiepilogoRitardo? {
        val da = a.fermate.firstOrNull { it.codice == sali } ?: a.fermate.firstOrNull() ?: return null
        val a1: Fermata = a.fermate.firstOrNull { it.codice == scendi } ?: a.fermate.lastOrNull { !it.soppressa } ?: a.fermate.last()
        val soppresso = a.soppresso || a1.soppressa || da.soppressa
        if (!soppresso && a1.arrivoRealeMs == null) return null
        val previsto = a1.arrivoProgrammatoMs ?: a1.orarioProgrammatoMs ?: return null
        val partenza = da.partenzaProgrammataMs ?: a.dataPartenzaMs
        val ritardo = a1.arrivoRealeMs?.let { ((it - previsto) / 60_000L).toInt() } ?: a.ritardo
        return scheda(nome(a.categoria, a.numero.toString()), partenza, da.nomeBello, previsto, a1.nomeBello, a1.arrivoRealeMs, ritardo, soppresso, a.categoria)
    }

    private fun scheda(
        treno: String, partenzaMs: Long, da: String, previstoMs: Long, a: String, realeMs: Long?, ritardo: Int, soppresso: Boolean, categoria: String,
    ): RiepilogoRitardo {
        val reale = if (soppresso) null else realeMs?.let { OraRoma.oraMinuti(it) }
        val giorno = Formati.giornoEsteso(partenzaMs, conAnno = true).replaceFirstChar { it.uppercase() }
        val partenza = "$da ${OraRoma.oraMinuti(partenzaMs)}"
        val previsto = "$a ${OraRoma.oraMinuti(previstoMs)}"
        val testoRitardo = if (soppresso) Testi.t(Chiave.SOPPRESSO) else TestoRitardo.inMinuti(ritardo)
        val nomeFonte = if (categoria.uppercase() == "ITALO") "Italo in Viaggio" else "ViaggiaTreno"
        val fonte = if (reale != null) Testi.t(Chiave.RITARDO_FONTE, nomeFonte, reale, a) else Testi.t(Chiave.RITARDO_FONTE_SENZA_ORA, nomeFonte)
        return RiepilogoRitardo(
            treno = treno, giorno = giorno, partenza = partenza, previsto = previsto, reale = reale, ritardo = testoRitardo, soppresso = soppresso, fonte = fonte,
            testo = listOfNotNull(
                "$treno · $giorno", "${Testi.t(Chiave.RITARDO_PARTENZA)}: $partenza", "${Testi.t(Chiave.RITARDO_PREVISTO)}: $previsto",
                reale?.let { "${Testi.t(Chiave.RITARDO_REALE)}: $it" }, testoRitardo, fonte,
            ).joinToString("\n"),
        )
    }
}
