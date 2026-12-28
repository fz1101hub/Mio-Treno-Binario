package it.miotreno.core.orario

import it.miotreno.core.citta.Punto
import it.miotreno.core.citta.ReteUrbana
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Tappa
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tratte.CalcoloSalvato

/**
 * L'orario ufficiale sul telefono, come in Binario: i pack GTFS (Italo, Trenitalia, le ferrovie regionali) convertiti
 * in CI da tools/orari/costruisci_orari.py in un indice binario compatto, letto da questo stesso codice su Android e
 * iPhone.
 *
 * Formato «MTO2», little endian:
 * - intestazione: "MTO2", i32 primo giorno (giorni dal 1970-01-01), u16 numero di giorni;
 * - stringhe: u32 quante, poi per ognuna u16 lunghezza e UTF-8;
 * - pack: u16 quanti, poi id, nome, attribuzione (indici di stringa u32), i32 ultimo giorno pubblicato e u8 locale
 *   (1: ferrovia del posto, che vince quando lo stesso treno è anche in un pack nazionale);
 * - nodi (stazioni): u32 quanti, poi codice (stringa: il codice ViaggiaTreno o del catalogo di Binario, oppure
 *   "pack:fermata" per una fermata fuori catalogo), nome, i32 latitudine e longitudine in milionesimi di grado, u8
 *   minuti per cambiare treno (0: stazione di un'impresa che non pubblica l'orario, senza corse);
 * - servizi: u32 quanti, u16 byte per servizio, poi un bit per giorno;
 * - corse: u32 quante, poi u32 servizio, u8 pack, u8 modo (0 treno, 1 bus di linea), i32 numero (-1 se manca),
 *   u32 sigla, u32 destinazione, u32 prima fermata, u16 fermate;
 * - fermate: u32 quante, poi i nodi (u16), gli arrivi e le partenze (u16, minuti dalla mezzanotte del giorno
 *   di servizio, anche oltre 24:00) e i vincoli (u8: 1 non si sale, 2 non si scende);
 * - percorsi a piedi: u32 quanti, ordinati per partenza, poi i nodi di partenza (u16), quelli di arrivo (u16) e i
 *   minuti (u8).
 */
class Orario private constructor(
    val primoGiorno: Int,
    val giorni: Int,
    private val stringhe: Array<String>,
    val pack: List<PackOrario>,
    val nodi: List<NodoOrario>,
    private val larghezzaServizio: Int,
    private val servizi: ByteArray,
    internal val corsaServizio: IntArray,
    internal val corsaPack: ByteArray,
    internal val corsaModo: ByteArray,
    internal val corsaNumero: IntArray,
    internal val corsaSigla: IntArray,
    internal val corsaVerso: IntArray,
    internal val corsaPrima: IntArray,
    internal val corsaFermate: IntArray,
    internal val fermataNodo: IntArray,
    internal val fermataArrivo: IntArray,
    internal val fermataPartenza: IntArray,
    internal val fermataVincoli: ByteArray,
    /** Per il nodo n, i percorsi a piedi sono da [piediInizio][n] a [piediInizio][n + 1] escluso. */
    internal val piediInizio: IntArray,
    internal val piediVerso: IntArray,
    internal val piediMinuti: IntArray,
) {
    private val perCodice: Map<String, Int> = nodi.withIndex().filter { it.value.codice.isNotEmpty() }
        .associate { it.value.codice to it.index }

    val corse: Int get() = corsaServizio.size

    fun stringa(i: Int): String = stringhe[i]

    /** Il nodo della stazione [codice] ("S08409", "NC001084", "eav:123"), o null se l'orario non la conosce. */
    fun nodo(codice: String): Int? = perCodice[codice]

    private val senzaTreni: List<NodoOrario> = nodi.filter { !it.conTreni }

    /** Un'impresa non pubblica il suo orario: qui mancano dei treni che ci sono. */
    val incompleto: Boolean get() = senzaTreni.isNotEmpty()

    /** Vero dove mancano dei treni: a meno di quindici chilometri c'è una stazione di quell'impresa. */
    fun incompletoVicino(p: Punto): Boolean = senzaTreni.any { ReteUrbana.metri(p, Punto(it.latitudine, it.longitudine)) < INCOMPLETO_METRI }

    /** La corsa [corsa] viaggia nel giorno [giorno] (giorni dal 1970-01-01)? */
    fun attiva(corsa: Int, giorno: Int): Boolean {
        val i = giorno - primoGiorno
        if (i < 0 || i >= giorni) return false
        val base = corsaServizio[corsa] * larghezzaServizio
        return (servizi[base + i / 8].toInt() shr (i % 8)) and 1 == 1
    }

    fun sigla(corsa: Int): String = stringhe[corsaSigla[corsa]]
    fun verso(corsa: Int): String = stringhe[corsaVerso[corsa]]
    fun numero(corsa: Int): Int? = corsaNumero[corsa].takeIf { it >= 0 }
    fun bus(corsa: Int): Boolean = corsaModo[corsa].toInt() == 1
    fun packDi(corsa: Int): PackOrario = pack[corsaPack[corsa].toInt() and 0xFF]

    /** Nel giorno [giorno] l'orario di questa ferrovia non è ancora pubblicato: la corsa è quella di un giorno uguale. */
    fun indicativa(corsa: Int, giorno: Int): Boolean = packDi(corsa).let { it.locale && giorno > it.ultimoGiorno }

    /** La corsa numero [numero] del pack [pack] che parte nel giorno [giorno] (giorni dal 1970-01-01), o null. */
    fun corsa(pack: String, numero: Int, giorno: Int): CorsaOrario? {
        for (k in 0 until corse) if (corsaNumero[k] == numero && attiva(k, giorno) && packDi(k).id == pack) return corsaIntera(k, giorno)
        return null
    }

    /**
     * I treni diretti da [da] ad [a] (codici dei nodi) che partono fra [daMs] e [aMs], in ordine: un solo passaggio
     * dell'orario, senza calcolare i cambi. Lo stesso treno in due pack è quello della ferrovia del posto.
     */
    fun diretti(da: String, a: String, daMs: Long, aMs: Long): List<Soluzione> {
        val origine = nodo(da) ?: return emptyList()
        val arrivo = nodo(a) ?: return emptyList()
        fun giorno(ms: Long) = OraRoma.daEpoch(ms).let { OraRoma.giorniDaData(it.anno, it.mese, it.giorno) }.toInt()
        // Dopo mezzanotte girano ancora i treni di ieri.
        val giorni = giorno(daMs) - 1..giorno(aMs)
        val trovati = HashMap<Pair<Int, Long>, Pair<Boolean, Soluzione>>()
        for (k in 0 until corse) {
            var sale = -1
            var scende = -1
            for (i in corsaPrima[k] until corsaPrima[k] + corsaFermate[k]) {
                val n = fermataNodo[i]
                if (n == origine && fermataVincoli[i].toInt() and 1 == 0) sale = i
                else if (n == arrivo && sale >= 0 && fermataVincoli[i].toInt() and 2 == 0) { scende = i; break }
            }
            if (scende < 0) continue
            val locale = packDi(k).locale
            for (g in giorni) {
                if (!attiva(k, g)) continue
                val parte = istante(g, fermataPartenza[sale])
                if (parte !in daMs..aMs) continue
                val chiave = (corsaNumero[k].takeIf { it >= 0 } ?: -scende) to parte
                if (trovati[chiave]?.first == true || trovati.containsKey(chiave) && !locale) continue
                val arriva = istante(g, fermataArrivo[scende])
                val tappa = Tappa(
                    nodi[origine].nome, nodi[arrivo].nome, parte, arriva, OraRoma.oraMinuti(parte), OraRoma.oraMinuti(arriva), sigla(k), NomiTreni.lungo(sigla(k)), numero(k),
                    indicativo = indicativa(k, g), suLefrecce = packDi(k).suLefrecce,
                )
                trovati[chiave] = locale to CalcoloSalvato.viaggio(tappa.origine, tappa.destinazione, parte, arriva, listOf(tappa))
            }
        }
        return trovati.values.map { it.second }.sortedWith(compareBy({ it.partenzaMs }, { it.arrivoMs }))
    }

    private val nodiSuLefrecce: BooleanArray by lazy {
        BooleanArray(nodi.size).also { si ->
            for (k in 0 until corse) if (packDi(k).suLefrecce) for (i in corsaPrima[k] until corsaPrima[k] + corsaFermate[k]) si[fermataNodo[i]] = true
        }
    }

    /** Alla stazione [codice] fermano treni che lefrecce.it conosce. */
    fun suLefrecce(codice: String): Boolean = nodo(codice)?.let { nodiSuLefrecce[it] } == true

    /** Tutte le fermate della corsa [corsa] che parte nel giorno [giorno]. */
    internal fun corsaIntera(corsa: Int, giorno: Int): CorsaOrario {
        val prima = corsaPrima[corsa]
        val quante = corsaFermate[corsa]
        return CorsaOrario(
            sigla = sigla(corsa), numero = corsaNumero[corsa], pack = packDi(corsa).id, giornoMs = istante(giorno, 0),
            fermate = List(quante) { n ->
                val i = prima + n
                val nodo = nodi[fermataNodo[i]]
                FermataOrario(
                    codice = nodo.codice, nome = nodo.nome,
                    arrivoMs = if (n == 0) null else istante(giorno, fermataArrivo[i]),
                    partenzaMs = if (n == quante - 1) null else istante(giorno, fermataPartenza[i]),
                )
            },
        )
    }

    /** I minuti a piedi da [da] ad [a], o null se non sono vicini. */
    fun minutiAPiedi(da: Int, a: Int): Int? {
        for (i in piediInizio[da] until piediInizio[da + 1]) if (piediVerso[i] == a) return piediMinuti[i]
        return null
    }

    /**
     * Le stazioni dell'orario che il nome [testo] indica (ogni parola scritta è l'inizio di una parola del nome),
     * prima quelle il cui nome comincia con il testo; al massimo [quante]. «Nizza» trova anche «Nice Ville».
     */
    fun cercaStazioni(testo: String, quante: Int): List<NodoOrario> {
        // Ogni parola con i nomi francesi delle città che in Italia si chiamano così.
        val parole = parole(testo).map { p -> listOf(p) + if (p.length < 4) emptyList() else IN_ITALIANO.filterKeys { it.startsWith(p) }.values }
        if (parole.isEmpty()) return emptyList()
        fun comincia(sua: String, cercate: List<String>) = cercate.any { sua.startsWith(it) }
        return nodi.asSequence()
            .filter { n -> val sue = parole(n.nome); parole.all { p -> sue.any { comincia(it, p) } } }
            .sortedWith(compareBy<NodoOrario> { if (parole(it.nome).firstOrNull()?.let { s -> comincia(s, parole[0]) } == true) 0 else 1 }.thenBy { it.nome.length })
            .take(quante)
            .toList()
    }

    companion object {
        /** Il formato che questo codice legge (la CI controlla che l'indice che mette nell'app sia questo). */
        const val FORMATO = "MTO2"
        private const val INCOMPLETO_METRI = 15_000.0

        /**
         * L'orario dai byte del file, o null se non è un orario [FORMATO] integro: ogni riferimento (nodi, servizi,
         * pack, stringhe, fermate delle corse, percorsi a piedi) deve stare nei limiti, perché il file può arrivare
         * da fuori (l'aggiornamento settimanale) e il calcolo non deve mai uscire dagli array.
         */
        fun leggi(dati: ByteArray): Orario? = runCatching { Lettore(dati).orario() }.getOrNull()

        /** Minuti dalla mezzanotte di [giorno] (anche oltre 24:00 o negativi) in millisecondi, con l'ora legale giusta. */
        internal fun istante(giorno: Int, minuti: Int): Long {
            val (anno, mese, giornoMese) = OraRoma.daGiorni((giorno + minuti.floorDiv(1440)).toLong())
            val m = minuti.mod(1440)
            return OraRoma.aEpoch(anno, mese, giornoMese, m / 60, m % 60)
        }

        private val SEPARATORI = Regex("[^\\p{L}\\p{N}]+")

        /** Le città della Francia come si chiamano in Italia, e Ventimiglia come si chiama in Francia. */
        private val IN_ITALIANO = mapOf(
            "nizza" to "nice", "mentone" to "menton", "parigi" to "paris", "marsiglia" to "marseille", "lione" to "lyon", "tolone" to "toulon", "antibo" to "antibes",
            "montecarlo" to "monaco", "avignone" to "avignon", "vintimille" to "ventimiglia",
        )

        private fun parole(testo: String): List<String> =
            testo.lowercase().map { SENZA_ACCENTI[it] ?: it }.joinToString("").split(SEPARATORI).filter { it.isNotEmpty() }

        private val SENZA_ACCENTI: Map<Char, Char> = buildMap {
            "àáâäã".forEach { put(it, 'a') }
            "èéêë".forEach { put(it, 'e') }
            "ìíîï".forEach { put(it, 'i') }
            "òóôöõ".forEach { put(it, 'o') }
            "ùúûü".forEach { put(it, 'u') }
        }
    }

    private class Lettore(private val b: ByteArray) {
        private var p = 0

        private fun u8(): Int = b[p++].toInt() and 0xFF
        private fun u16(): Int = u8() or (u8() shl 8)
        private fun i32(): Int = u8() or (u8() shl 8) or (u8() shl 16) or (u8() shl 24)

        private fun u16Array(n: Int): IntArray = IntArray(n) { u16() }

        fun orario(): Orario {
            val magia = b.decodeToString(0, 4)
            require(magia == FORMATO)
            p = 4
            val primo = i32()
            val giorni = u16()
            val stringhe = Array(i32()) {
                val n = u16()
                val s = b.decodeToString(p, p + n)
                p += n
                s
            }
            val pack = List(u16()) { PackOrario(stringhe[i32()], stringhe[i32()], stringhe[i32()], i32(), u8() == 1) }
            val nodi = List(i32()) { NodoOrario(stringhe[i32()], stringhe[i32()], i32() / 1e6, i32() / 1e6, u8()) }
            val quantiServizi = i32()
            val larghezza = u16()
            val servizi = b.copyOfRange(p, p + quantiServizi * larghezza)
            p += quantiServizi * larghezza
            val n = i32()
            val servizio = IntArray(n)
            val packCorsa = ByteArray(n)
            val modo = ByteArray(n)
            val numero = IntArray(n)
            val sigla = IntArray(n)
            val verso = IntArray(n)
            val prima = IntArray(n)
            val fermate = IntArray(n)
            for (i in 0 until n) {
                servizio[i] = i32()
                packCorsa[i] = u8().toByte()
                modo[i] = u8().toByte()
                numero[i] = i32()
                sigla[i] = i32()
                verso[i] = i32()
                prima[i] = i32()
                fermate[i] = u16()
            }
            val m = i32()
            val nodo = u16Array(m)
            val arrivo = u16Array(m)
            val partenza = u16Array(m)
            val vincoli = b.copyOfRange(p, p + m)
            p += m
            val k = i32()
            val piediDa = u16Array(k)
            val piediA = u16Array(k)
            val piediMinuti = IntArray(k) { u8() }
            require(p == b.size)
            // Ogni riferimento nei limiti.
            require(giorni in 1..4000 && larghezza * 8 >= giorni && pack.isNotEmpty() && nodi.size < 65535)
            for (i in 0 until n) {
                require(servizio[i] in 0 until quantiServizi && (packCorsa[i].toInt() and 0xFF) < pack.size)
                require(sigla[i] in stringhe.indices && verso[i] in stringhe.indices)
                require(fermate[i] >= 2 && prima[i] >= 0 && prima[i].toLong() + fermate[i] <= m)
            }
            for (x in nodo) require(x < nodi.size)
            for (i in 0 until k) require(piediDa[i] < nodi.size && piediA[i] < nodi.size && (i == 0 || piediDa[i - 1] <= piediDa[i]))
            val inizio = IntArray(nodi.size + 1)
            for (da in piediDa) inizio[da + 1]++
            for (i in 0 until nodi.size) inizio[i + 1] += inizio[i]
            return Orario(
                primo, giorni, stringhe, pack, nodi, larghezza, servizi, servizio, packCorsa, modo, numero, sigla, verso,
                prima, fermate, nodo, arrivo, partenza, vincoli, inizio, piediA, piediMinuti,
            )
        }
    }
}

/** Una fermata di [CorsaOrario]: null l'arrivo alla prima e la partenza all'ultima. */
data class FermataOrario(val codice: String, val nome: String, val arrivoMs: Long?, val partenzaMs: Long?)

/** Una corsa dell'orario sul telefono in un giorno, con tutte le fermate. [giornoMs]: la mezzanotte del giorno di servizio. */
data class CorsaOrario(val sigla: String, val numero: Int, val pack: String, val giornoMs: Long, val fermate: List<FermataOrario>)

data class PackOrario(val id: String, val nome: String, val attribuzione: String, val ultimoGiorno: Int, val locale: Boolean) {
    /** Le imprese di cui lefrecce.it ha tutti i treni, con le modifiche del giorno (controllato da TempoRealeVeroTest). */
    val suLefrecce: Boolean get() = id == "trenitalia" || id == "tper"
}

/**
 * Una stazione dell'orario: [codice] è il codice ViaggiaTreno o del catalogo di Binario ("NC001084"), oppure
 * "pack:fermata" per una fermata fuori catalogo; [cambio] i minuti per cambiare treno (10 nei grandi nodi, 0 dove non si conosce nessun treno).
 */
data class NodoOrario(val codice: String, val nome: String, val latitudine: Double, val longitudine: Double, val cambio: Int) {
    /** Falso per le stazioni di un'impresa che non pubblica l'orario: i treni ci sono, ma si sanno solo da lefrecce.it e ViaggiaTreno. */
    val conTreni: Boolean get() = cambio > 0
}
