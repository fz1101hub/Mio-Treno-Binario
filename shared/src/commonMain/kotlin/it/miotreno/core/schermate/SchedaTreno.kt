package it.miotreno.core.schermate

import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

// La schermata di un treno (tutte le fermate), uguale su Android e iPhone.

data class FermataTreno(
    val ora: String,
    /** Ora prevista col ritardo, per le fermate non ancora passate. */
    val prevista: String?,
    val nome: String,
    val nota: String,
    val passata: Boolean,
    val soppressa: Boolean,
    val binario: String?,
    val binarioConfermato: Boolean,
)

data class DatiTreno(
    val titolo: String,
    val sotto: String,
    /** «Roma Tiburtina alle 8:05», o lo stato del treno se non è partito o è arrivato. */
    val ultimo: String?,
    val prossimaNome: String?,
    val prossimaPrevista: String?,
    val prossimaOrario: String?,
    val ritardo: Int?,
    val soppresso: Boolean,
    val dati: String,
    val fermate: List<FermataTreno>,
    val preferito: Boolean,
    val seguito: Boolean,
)

/** Dall'andamento di ViaggiaTreno ai dati della tavola. */
fun datiTreno(a: Andamento, quandoMs: Long, preferito: Boolean, seguito: Boolean): DatiTreno {
    val prossima = a.prossimaFermata
    val ritardo = if (a.ritardoNoto) a.ritardo else null
    val luogo = a.ultimoRilevamentoLuogo
    val ora = a.ultimoRilevamentoMs
    val ultimaPassata = a.fermate.lastOrNull { it.passata }
    val ultimo = when {
        a.arrivato -> ultimaPassata?.let { f -> (f.arrivoRealeMs ?: f.partenzaRealeMs)?.let { Testi.t(Chiave.ARRIVATO_ALLE, OraRoma.oraMinuti(it)) } }
            ?: Testi.t(Chiave.ARRIVATO)
        a.nonPartito -> Testi.t(Chiave.NON_PARTITO)
        luogo != null && ora != null && ora > 0 -> Testi.t(Chiave.LUOGO_ALLE, NomiStazioni.bello(luogo), OraRoma.oraMinuti(ora))
        else -> null
    }
    val primo = a.fermate.firstOrNull()
    // L'ora scritta è quella di partenza, e in anticipo non si parte; al capolinea è l'arrivo.
    fun prevista(f: Fermata, ms: Long) = if (f.partenzaProgrammataMs != null) partenzaPrevista(ms, ritardo) else ms + (ritardo ?: 0) * 60_000L
    val fermate = a.fermate.map { f ->
        val programmato = f.orarioProgrammatoMs
        val reale = f.partenzaRealeMs ?: f.arrivoRealeMs
        val prevista = if (!f.passata && programmato != null) OraRoma.oraMinuti(prevista(f, programmato)) else null
        FermataTreno(
            ora = programmato?.let { OraRoma.oraMinuti(it) } ?: "–",
            prevista = prevista,
            nome = f.nomeBello,
            nota = when {
                f.soppressa -> Testi.t(Chiave.FERMATA_SOPPRESSA_BREVE)
                f.passata && reale != null -> Testi.t(if (f == primo) Chiave.PARTITO_ALLE else Chiave.PASSATO_ALLE, OraRoma.oraMinuti(reale))
                prevista != null && (ritardo ?: 0) > 0 -> Testi.t(Chiave.STIMATO_ALLE, prevista)
                else -> ""
            },
            passata = f.passata,
            soppressa = f.soppressa,
            binario = if (f.passata) null else f.binario,
            binarioConfermato = f.binarioEffettivo != null,
        )
    }
    return DatiTreno(
        titolo = "${NomiTreni.lungo(a.categoria)} ${a.numero}".trim(),
        sotto = "${a.origineBella} → ${a.destinazioneBella}",
        ultimo = ultimo,
        prossimaNome = prossima?.nomeBello,
        prossimaPrevista = prossima?.orarioProgrammatoMs?.let { OraRoma.oraMinuti(prevista(prossima, it)) },
        prossimaOrario = prossima?.orarioProgrammatoMs?.let { OraRoma.oraMinuti(it) },
        ritardo = ritardo,
        soppresso = a.soppresso,
        dati = Testi.t(Chiave.DATI_ORA, OraRoma.oraMinuti(quandoMs)),
        fermate = fermate,
        preferito = preferito,
        seguito = seguito,
    )
}

/** Il treno da salvare tra i preferiti, da capolinea a capolinea. */
fun trenoPreferitoDa(a: Andamento): TrenoPreferito {
    val primo = a.fermate.firstOrNull()
    val ultimo = a.fermate.lastOrNull()
    return TrenoPreferito(
        numero = a.numero,
        nome = "${a.categoria} ${a.numero}".trim(),
        partenza = primo?.orarioProgrammatoMs?.let { OraRoma.oraMinuti(it) } ?: "",
        da = primo?.let { Stazione(it.codice, it.nome) },
        a = ultimo?.let { Stazione(it.codice, it.nome) },
    )
}
