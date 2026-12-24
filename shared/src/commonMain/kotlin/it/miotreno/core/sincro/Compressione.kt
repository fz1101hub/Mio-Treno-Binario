package it.miotreno.core.sincro

/**
 * Compressione per il codice QR di «Allinea»: DEFLATE con codici di Huffman fissi (RFC 1951, blocco di tipo 1) e
 * Base45 (RFC 9285), che nei QR occupa molto meno di Base64. In Kotlin comune: gli stessi byte su ogni telefono.
 */
internal object Compressione {
    private val BASI_LUNGHEZZE = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
    private val EXTRA_LUNGHEZZE = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
    private val BASI_DISTANZE = intArrayOf(
        1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577,
    )
    private val EXTRA_DISTANZE = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
    private const val FINESTRA = 32_768

    private class Scrittore {
        private val fuori = ArrayList<Byte>()
        private var buffer = 0
        private var quanti = 0

        /** I bit, dal meno significativo. */
        fun bit(valore: Int, numero: Int) {
            for (i in 0 until numero) {
                buffer = buffer or (((valore shr i) and 1) shl quanti)
                if (++quanti == 8) svuota()
            }
        }

        /** Un codice di Huffman: dal bit più significativo. */
        fun codice(valore: Int, numero: Int) {
            for (i in numero - 1 downTo 0) bit((valore shr i) and 1, 1)
        }

        fun simbolo(s: Int) = when {
            s < 144 -> codice(0x30 + s, 8)
            s < 256 -> codice(0x190 + s - 144, 9)
            s < 280 -> codice(s - 256, 7)
            else -> codice(0xC0 + s - 280, 8)
        }

        private fun svuota() {
            fuori += buffer.toByte()
            buffer = 0
            quanti = 0
        }

        fun fine(): ByteArray {
            if (quanti > 0) svuota()
            return fuori.toByteArray()
        }
    }

    fun comprimi(dati: ByteArray): ByteArray {
        val s = Scrittore()
        s.bit(1, 1)
        s.bit(1, 2)
        // Per ogni terna di byte, le posizioni in cui è già comparsa.
        val viste = HashMap<Int, MutableList<Int>>()
        fun terna(i: Int) = (dati[i].toInt() and 255) or ((dati[i + 1].toInt() and 255) shl 8) or ((dati[i + 2].toInt() and 255) shl 16)
        fun segna(i: Int) {
            if (i + 2 < dati.size) viste.getOrPut(terna(i)) { mutableListOf() } += i
        }
        var i = 0
        while (i < dati.size) {
            var lunga = 0
            var distanza = 0
            if (i + 2 < dati.size) {
                val posti = viste[terna(i)].orEmpty()
                for (k in posti.indices.reversed()) {
                    val j = posti[k]
                    if (i - j > FINESTRA || posti.size - k > 128) break
                    var n = 3
                    while (n < 258 && i + n < dati.size && dati[j + n] == dati[i + n]) n++
                    if (n > lunga) {
                        lunga = n
                        distanza = i - j
                    }
                }
            }
            if (lunga >= 3) {
                val l = BASI_LUNGHEZZE.indexOfLast { it <= lunga }
                s.simbolo(257 + l)
                s.bit(lunga - BASI_LUNGHEZZE[l], EXTRA_LUNGHEZZE[l])
                val d = BASI_DISTANZE.indexOfLast { it <= distanza }
                s.codice(d, 5)
                s.bit(distanza - BASI_DISTANZE[d], EXTRA_DISTANZE[d])
                for (n in 0 until lunga) segna(i + n)
                i += lunga
            } else {
                s.simbolo(dati[i].toInt() and 255)
                segna(i)
                i++
            }
        }
        s.simbolo(256)
        return s.fine()
    }

    /** null se i dati non sono quelli di [comprimi] o se da aperti passano [massimo] byte. */
    fun espandi(dati: ByteArray, massimo: Int): ByteArray? {
        var posto = 0
        fun bit(): Int {
            if (posto >= dati.size * 8) throw IndexOutOfBoundsException()
            val b = (dati[posto shr 3].toInt() shr (posto and 7)) and 1
            posto++
            return b
        }
        fun numero(n: Int): Int {
            var v = 0
            for (i in 0 until n) v = v or (bit() shl i)
            return v
        }
        fun codice(n: Int): Int {
            var v = 0
            repeat(n) { v = (v shl 1) or bit() }
            return v
        }
        fun simbolo(): Int {
            var v = codice(7)
            if (v < 24) return 256 + v
            v = (v shl 1) or bit()
            if (v in 0x30..0xBF) return v - 0x30
            if (v in 0xC0..0xC7) return 280 + v - 0xC0
            return 144 + ((v shl 1) or bit()) - 0x190
        }
        return try {
            if (bit() != 1 || numero(2) != 1) return null
            var fuori = ByteArray(4_096)
            var quanti = 0
            fun aggiungi(b: Byte): Boolean {
                if (quanti >= massimo) return false
                if (quanti == fuori.size) fuori = fuori.copyOf(fuori.size * 2)
                fuori[quanti++] = b
                return true
            }
            while (true) {
                val s = simbolo()
                if (s == 256) break
                if (s < 256) {
                    if (!aggiungi(s.toByte())) return null
                    continue
                }
                val l = s - 257
                if (l >= BASI_LUNGHEZZE.size) return null
                val lunga = BASI_LUNGHEZZE[l] + numero(EXTRA_LUNGHEZZE[l])
                val d = codice(5)
                if (d >= BASI_DISTANZE.size) return null
                val distanza = BASI_DISTANZE[d] + numero(EXTRA_DISTANZE[d])
                if (distanza > quanti) return null
                repeat(lunga) { if (!aggiungi(fuori[quanti - distanza])) return null }
            }
            fuori.copyOf(quanti)
        } catch (e: IndexOutOfBoundsException) {
            null
        }
    }

    private const val ALFABETO = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"

    fun base45(dati: ByteArray): String = buildString {
        for (i in dati.indices step 2) {
            val primo = dati[i].toInt() and 255
            if (i + 1 < dati.size) {
                val n = primo * 256 + (dati[i + 1].toInt() and 255)
                append(ALFABETO[n % 45]).append(ALFABETO[n / 45 % 45]).append(ALFABETO[n / 2025])
            } else {
                append(ALFABETO[primo % 45]).append(ALFABETO[primo / 45])
            }
        }
    }

    fun daBase45(testo: String): ByteArray? {
        if (testo.length % 3 == 1) return null
        val fuori = ArrayList<Byte>(testo.length)
        for (i in testo.indices step 3) {
            val c = (i until minOf(i + 3, testo.length)).map { ALFABETO.indexOf(testo[it]) }
            if (c.any { it < 0 }) return null
            if (c.size == 3) {
                val n = c[0] + c[1] * 45 + c[2] * 2025
                if (n > 65_535) return null
                fuori += (n shr 8).toByte()
                fuori += n.toByte()
            } else {
                val n = c[0] + c[1] * 45
                if (n > 255) return null
                fuori += n.toByte()
            }
        }
        return fuori.toByteArray()
    }
}
