package it.miotreno.core.orario

/**
 * L'orario ufficiale sul telefono, come in Binario: i pack GTFS (Italo, Trenitalia…) convertiti in CI da
 * tools/orari/costruisci_orari.py in un indice binario compatto, letto da questo stesso codice su Android e iPhone.
 *
 * Formato «MTO1», little endian:
 * - intestazione: "MTO1", i32 primo giorno (giorni dal 1970-01-01), u16 numero di giorni;
 * - stringhe: u32 quante, poi per ognuna u16 lunghezza e UTF-8;
 * - pack: u16 quanti, poi id, nome, attribuzione (indici di stringa u32) e i32 ultimo giorno con corse;
 * - nodi (stazioni): u32 quanti, poi codice ViaggiaTreno (stringa, vuota se la fermata non è nel catalogo), nome,
 *   i32 latitudine e longitudine in milionesimi di grado;
 * - servizi: u32 quanti, u16 byte per servizio, poi un bit per giorno;
 * - corse: u32 quante, poi u32 servizio, u8 pack, u8 modo (0 treno, 1 bus di linea), i32 numero (-1 se manca),
 *   u32 sigla, u32 destinazione, u32 prima fermata, u16 fermate;
 * - fermate: u32 quante, poi i nodi (u16), gli arrivi e le partenze (u16, minuti dalla mezzanotte del giorno
 *   di servizio, anche oltre 24:00) e i vincoli (u8: 1 non si sale, 2 non si scende).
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
) {
    private val perCodice: Map<String, Int> = nodi.withIndex().filter { it.value.codice.isNotEmpty() }
        .associate { it.value.codice to it.index }

    val corse: Int get() = corsaServizio.size

    fun stringa(i: Int): String = stringhe[i]

    /** Il nodo della stazione ViaggiaTreno [codice] ("S08409"), o null se l'orario non la conosce. */
    fun nodo(codice: String): Int? = perCodice[codice]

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

    /** L'ultimo giorno con corse di tutti i pack: oltre, l'orario non vale più. */
    val ultimoGiorno: Int get() = pack.minOfOrNull { it.ultimoGiorno } ?: primoGiorno

    companion object {
        /** Legge l'indice; null se non è un orario di Mio Treno o è rovinato. */
        fun leggi(dati: ByteArray): Orario? = runCatching { Lettore(dati).orario() }.getOrNull()
    }

    private class Lettore(private val b: ByteArray) {
        private var p = 0

        private fun u8(): Int = b[p++].toInt() and 0xFF
        private fun u16(): Int = u8() or (u8() shl 8)
        private fun i32(): Int = u8() or (u8() shl 8) or (u8() shl 16) or (u8() shl 24)

        private fun u16Array(n: Int): IntArray = IntArray(n) { u16() }

        fun orario(): Orario {
            require(b.size > 10 && b[0] == 'M'.code.toByte() && b[1] == 'T'.code.toByte() && b[2] == 'O'.code.toByte() && b[3] == '1'.code.toByte())
            p = 4
            val primo = i32()
            val giorni = u16()
            val stringhe = Array(i32()) {
                val n = u16()
                val s = b.decodeToString(p, p + n)
                p += n
                s
            }
            val pack = List(u16()) { PackOrario(stringhe[i32()], stringhe[i32()], stringhe[i32()], i32()) }
            val nodi = List(i32()) { NodoOrario(stringhe[i32()], stringhe[i32()], i32() / 1e6, i32() / 1e6) }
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
            return Orario(
                primo, giorni, stringhe, pack, nodi, larghezza, servizi, servizio, packCorsa, modo, numero, sigla, verso,
                prima, fermate, nodo, arrivo, partenza, vincoli,
            )
        }
    }
}

data class PackOrario(val id: String, val nome: String, val attribuzione: String, val ultimoGiorno: Int)

/** Una stazione dell'orario: [codice] è il codice ViaggiaTreno, vuoto per le fermate fuori dal catalogo. */
data class NodoOrario(val codice: String, val nome: String, val latitudine: Double, val longitudine: Double)
