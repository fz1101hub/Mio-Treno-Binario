package it.miotreno.core.modello

import it.miotreno.core.citta.Luogo
import it.miotreno.core.fonti.Francia
import it.miotreno.core.tempo.partenzaPrevista
import kotlinx.serialization.Serializable

/** Una stazione di ViaggiaTreno, es. codice "S08409", nome "ROMA TERMINI". */
@Serializable
data class Stazione(
    val codice: String,
    val nome: String,
) {
    /** "ROMA TERMINI" → "Roma Termini"; "S. MARIA" → "S. Maria". */
    val nomeBello: String get() = if (Luogo.vale(codice)) nome else NomiStazioni.bello(nome)
}

@Serializable
enum class TipoTabellone { PARTENZE, ARRIVI }

/** Una riga del tabellone partenze o arrivi. */
@Serializable
data class RigaTabellone(
    val numero: Int,
    /** Sigla della categoria, es. "REG", "FR", "IC". */
    val categoria: String,
    /** Come lo scrive ViaggiaTreno, es. "REG 3214". */
    val sigla: String,
    /** Destinazione per le partenze, origine per gli arrivi. */
    val luogo: String,
    /** Orario programmato, millisecondi UTC. */
    val orarioMs: Long,
    /** Orario programmato già scritto da ViaggiaTreno, es. "17:40". */
    val orario: String,
    /** Minuti di ritardo (0 se in orario o non ancora partito). */
    val ritardo: Int,
    val binarioProgrammato: String?,
    val binarioEffettivo: String?,
    val soppresso: Boolean,
    /** Il treno è fermo in stazione adesso. */
    val inStazione: Boolean,
    /** Per chiedere l'andamento: codice della stazione di origine e mezzanotte del giorno di partenza. */
    val codiceOrigine: String,
    val dataPartenzaMs: Long,
    /** L'impresa, per i treni presi dal monitor di RFI (es. "ARENAWAYS"); null per ViaggiaTreno e Italo. */
    val impresa: String? = null,
    /** Le fermate successive dal monitor di RFI: «FERMA A: MANTA (09:38) - VERZUOLO (09:42)». */
    val fermate: String? = null,
    /** ViaggiaTreno dice che il treno non è ancora partito dalla sua origine: il ritardo zero non vuol dire «in orario». */
    val nonPartito: Boolean = false,
) {
    val luogoBello: String get() = NomiStazioni.bello(luogo)

    /** Il binario da mostrare: quello effettivo se c'è, altrimenti il programmato. */
    val binario: String? get() = binarioEffettivo ?: binarioProgrammato

    /** Il binario è cambiato rispetto all'orario. */
    val binarioCambiato: Boolean
        get() = binarioEffettivo != null && binarioProgrammato != null && binarioEffettivo != binarioProgrammato

    /** Orario previsto tenendo conto del ritardo; un treno in anticipo resta sul tabellone fino alla sua ora. */
    val previstoMs: Long get() = partenzaPrevista(orarioMs, ritardo)
}

/** Una fermata nell'andamento di un treno. */
@Serializable
data class Fermata(
    val codice: String,
    val nome: String,
    /** "P" partenza, "F" fermata intermedia, "A" arrivo. */
    val tipo: String,
    val arrivoProgrammatoMs: Long?,
    val partenzaProgrammataMs: Long?,
    val arrivoRealeMs: Long?,
    val partenzaRealeMs: Long?,
    val ritardo: Int,
    val binarioProgrammato: String?,
    val binarioEffettivo: String?,
    /** La fermata è stata soppressa (il treno non ferma qui). */
    val soppressa: Boolean,
) {
    val nomeBello: String get() = NomiStazioni.bello(nome)
    val binario: String? get() = binarioEffettivo ?: binarioProgrammato

    /** Il treno è già arrivato qui (o è già ripartito): per chi sale conta [Andamento.ripartito]. */
    val passata: Boolean get() = arrivoRealeMs != null || partenzaRealeMs != null

    /** Orario da mostrare: partenza, o arrivo per il capolinea. */
    val orarioProgrammatoMs: Long? get() = partenzaProgrammataMs ?: arrivoProgrammatoMs
}

/** Stato di un treno, da ViaggiaTreno. */
@Serializable
data class Andamento(
    val numero: Int,
    val categoria: String,
    val origine: String,
    val destinazione: String,
    val ritardo: Int,
    val soppresso: Boolean,
    /** Parzialmente soppresso, deviato o con fermate in più. */
    val variato: Boolean,
    val arrivato: Boolean,
    val nonPartito: Boolean,
    val ultimoRilevamentoLuogo: String?,
    val ultimoRilevamentoMs: Long?,
    val fermate: List<Fermata>,
    /** Per richiedere di nuovo l'andamento (e per seguire il treno). */
    val codiceOrigine: String = "",
    val dataPartenzaMs: Long = 0L,
) {
    /** Il ritardo è quello di adesso: prima della partenza ViaggiaTreno dice zero anche quando non lo sa, SNCF invece lo sa già. */
    val ritardoNoto: Boolean get() = !nonPartito || ritardo != 0 || codiceOrigine == Francia.ORIGINE && ultimoRilevamentoMs != null

    val origineBella: String get() = NomiStazioni.bello(origine)
    val destinazioneBella: String get() = NomiStazioni.bello(destinazione)

    /** La prossima fermata: la prima dopo l'ultima rilevata (ViaggiaTreno a volte ne salta una e non la segna più). */
    val prossimaFermata: Fermata? get() = fermate.drop(fermate.indexOfLast { it.passata } + 1).firstOrNull { !it.soppressa }

    /** Il treno ha già superato [f]: è segnata, o lo è una fermata dopo. */
    fun superata(f: Fermata): Boolean = fermate.indexOf(f).let { i -> i >= 0 && i <= fermate.indexOfLast { it.passata } }

    /**
     * Il treno è già ripartito da [f]: fermo al binario si può ancora prendere, e in una grande stazione la sosta può durare
     * un quarto d'ora. ViaggiaTreno a volte segna l'arrivo e non la partenza: qualche minuto dopo l'ora vale come partito.
     */
    fun ripartito(f: Fermata, adessoMs: Long): Boolean {
        if (f.partenzaRealeMs != null || fermate.indexOf(f).let { i -> i >= 0 && i < fermate.indexOfLast { it.passata } }) return true
        val arrivato = f.arrivoRealeMs ?: return false
        return adessoMs > maxOf(f.partenzaProgrammataMs ?: arrivato, arrivato + 60_000L) + 3 * 60_000L
    }
}

/** Una corsa trovata cercando un numero di treno. */
data class CorsaTrovata(
    val numero: Int,
    val descrizione: String,
    val codiceOrigine: String,
    val dataPartenzaMs: Long,
)

/** Nomi di stazione in maiuscolo da ViaggiaTreno → forma leggibile. */
object NomiStazioni {
    private val MINUSCOLE = setOf("di", "del", "della", "dei", "delle", "da", "in", "al", "alla", "e", "sul", "sulla", "de", "des", "du", "les", "sur", "en")
    private val SIGLE = setOf("FS", "FF", "SS", "AV", "FN", "RFI", "FL", "FM", "FR", "IC", "TGV")

    fun bello(nome: String): String {
        val parole = nome.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return parole.mapIndexed { i, parola ->
            val maiuscola = parola.uppercase()
            when {
                maiuscola in SIGLE -> maiuscola
                i > 0 && parola in MINUSCOLE -> parola
                else -> capitalizza(accento(parola))
            }
        }.joinToString(" ")
    }

    /** Prime parole che da sole non fanno una città: "Reggio Emilia", "La Spezia", "San Remo". */
    private val CITTA_DI_DUE_PAROLE = setOf(
        "la", "le", "lo", "il", "san", "santa", "santo", "sant'", "s.", "reggio", "porto", "castel", "castello",
        "villa", "borgo", "monte", "torre", "ponte", "marina", "lido", "capo", "bagni", "lamezia", "gioia",
        "rocca", "colle", "pieve", "sesto", "civita", "ciampino", "nuova",
    )

    /** Il nome corto per notifiche e sottotitoli: "Bologna Centrale" → "Bologna C.", "Torino Porta Nuova" → "Torino P. Nuova". */
    fun corto(nomeBello: String): String {
        var n = nomeBello
        if (n.endsWith(" Centrale")) n = n.removeSuffix(" Centrale") + " C."
        n = n.replace(" Porta ", " P. ").replace(" Santa Maria ", " S. M. ")
        return n
    }

    /** La città di una stazione, dal nome: "Roma Termini" → "Roma", "Reggio Emilia AV" → "Reggio Emilia". */
    fun citta(nomeBello: String): String {
        val parole = nomeBello.split(' ').filter { it.isNotEmpty() }
        if (parole.size >= 2 && parole[0].lowercase() in CITTA_DI_DUE_PAROLE) return parole[0] + " " + parole[1]
        return parole.firstOrNull() ?: nomeBello
    }

    /**
     * Il nome corto di una tratta, come nelle tavole: fra città diverse le città ("Roma → Torino"),
     * nella stessa città le stazioni senza la città ("Ostiense → Trastevere").
     */
    fun tratta(da: String, a: String): String {
        val cittaDa = citta(da)
        val cittaA = citta(a)
        if (!cittaDa.equals(cittaA, ignoreCase = true)) return "$cittaDa → $cittaA"
        val restoDa = da.removePrefix(cittaDa).trim().ifEmpty { da }
        val restoA = a.removePrefix(cittaA).trim().ifEmpty { a }
        return "$restoDa → $restoA"
    }

    /** "forli'" → "forlì", "citta'" → "città"; "ca'" (Ca' Foscari) e "sant'" restano così. */
    private fun accento(parola: String): String {
        if (parola.length < 4 || parola.last() != '\'') return parola
        val vocale = ACCENTATE[parola[parola.length - 2]] ?: return parola
        return parola.dropLast(2) + vocale
    }

    private val ACCENTATE = mapOf('a' to 'à', 'e' to 'è', 'i' to 'ì', 'o' to 'ò', 'u' to 'ù')

    // "porta-nuova" → "Porta-Nuova", "s.maria" → "S.Maria", "d'arco" → "D'Arco"
    private fun capitalizza(parola: String): String {
        val sb = StringBuilder()
        var inizio = true
        for (c in parola) {
            sb.append(if (inizio) c.uppercaseChar() else c)
            inizio = c == '-' || c == '.' || c == '\'' || c == '/' || c == '('
        }
        return sb.toString()
    }
}

/** I nomi per esteso delle categorie di ViaggiaTreno: «REG» → «Regionale», «FR» → «Frecciarossa». */
object NomiTreni {
    private val NOMI = mapOf(
        "REG" to "Regionale", "R" to "Regionale", "RV" to "Regionale veloce", "IREG" to "Interregionale",
        "FR" to "Frecciarossa", "FA" to "Frecciargento", "FB" to "Frecciabianca", "IC" to "Intercity",
        "ICN" to "Intercity Notte", "EC" to "Eurocity", "EN" to "Euronight", "ES" to "Eurostar", "ITA" to "Italo",
        "IT" to "Italo", "S" to "Suburbano", "SFM" to "Metropolitano", "MET" to "Metropolitano", "BUS" to "Bus", "UB" to "Mezzi urbani",
        "RE" to "RegioExpress", "REX" to "RegioExpress", "RJ" to "Railjet", "RJX" to "Railjet Xpress",
        "AV" to "Alta velocità", "MXP" to "Malpensa Express",
        // Le ferrovie regionali dell'orario sul telefono, con il nome dell'impresa.
        "EAV" to "EAV", "FAL" to "Ferrovie Appulo Lucane", "FDG" to "Ferrovie del Gargano", "FNB" to "Ferrotramviaria",
        "FUC" to "Mi.Co.Tra.", "FTM" to "Trento-Malè", "TFT" to "TFT", "ARST" to "ARST", "FGC" to "Genova-Casella",
        "COTRAL" to "Cotral",
        // I treni francesi.
        "TER" to "TER", "TGV" to "TGV INOUI", "OUIGO" to "Ouigo", "INT" to "Intercités",
    )

    fun lungo(categoria: String): String = NOMI[categoria.trim().uppercase()] ?: categoria.trim()
}
