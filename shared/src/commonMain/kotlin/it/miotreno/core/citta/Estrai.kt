package it.miotreno.core.citta

/**
 * Estrae un flusso «deflate» (RFC 1951) senza librerie: i pacchetti delle città sono compressi e il core gira uguale su
 * Android e iPhone. Un flusso rovinato dà un'eccezione, mai una lettura fuori dai limiti.
 */
internal object Estrai {
    private val LUNGHEZZA = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
    private val LUNGHEZZA_BIT = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
    private val DISTANZA = intArrayOf(
        1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577,
    )
    private val DISTANZA_BIT = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
    private val ORDINE = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

    /** Un codice di Huffman: quanti simboli per lunghezza e i simboli in ordine. */
    private class Codice(lunghezze: IntArray, da: Int, quanti: Int) {
        val conta = IntArray(16)
        val simboli = IntArray(quanti)

        init {
            for (i in 0 until quanti) conta[lunghezze[da + i]]++
            conta[0] = 0
            val inizio = IntArray(17)
            for (l in 1..15) inizio[l + 1] = inizio[l] + conta[l]
            for (i in 0 until quanti) lunghezze[da + i].let { if (it != 0) simboli[inizio[it]++] = i }
        }
    }

    /** I [lunghezza] byte estratti da [dati], a partire da [da]. */
    fun deflate(dati: ByteArray, da: Int, lunghezza: Int): ByteArray {
        val fuori = ByteArray(lunghezza)
        var scritti = 0
        var p = da
        var tenuti = 0
        var quanti = 0

        fun bit(n: Int): Int {
            while (quanti < n) {
                require(p < dati.size)
                tenuti = tenuti or ((dati[p++].toInt() and 0xFF) shl quanti)
                quanti += 8
            }
            val v = tenuti and ((1 shl n) - 1)
            tenuti = tenuti ushr n
            quanti -= n
            return v
        }

        fun simbolo(c: Codice): Int {
            var codice = 0
            var primo = 0
            var posto = 0
            for (l in 1..15) {
                codice = codice or bit(1)
                val n = c.conta[l]
                if (codice - n < primo) return c.simboli[posto + codice - primo]
                posto += n
                primo = (primo + n) shl 1
                codice = codice shl 1
            }
            throw IllegalArgumentException("codice sbagliato")
        }

        fun blocco(simboli: Codice, distanze: Codice) {
            while (true) {
                val s = simbolo(simboli)
                if (s < 256) fuori[scritti++] = s.toByte()
                else if (s == 256) return
                else {
                    val n = LUNGHEZZA[s - 257] + bit(LUNGHEZZA_BIT[s - 257])
                    val d = simbolo(distanze).let { DISTANZA[it] + bit(DISTANZA_BIT[it]) }
                    require(d <= scritti && scritti + n <= lunghezza)
                    repeat(n) { fuori[scritti] = fuori[scritti - d]; scritti++ }
                }
            }
        }

        do {
            val ultimo = bit(1)
            when (bit(2)) {
                0 -> {
                    tenuti = 0
                    quanti = 0
                    val n = (dati[p].toInt() and 0xFF) or ((dati[p + 1].toInt() and 0xFF) shl 8)
                    p += 4
                    dati.copyInto(fuori, scritti, p, p + n)
                    p += n
                    scritti += n
                }
                1 -> blocco(FISSO, FISSO_DISTANZE)
                2 -> {
                    val nl = bit(5) + 257
                    val nd = bit(5) + 1
                    val nc = bit(4) + 4
                    val lunghezze = IntArray(320)
                    for (i in 0 until nc) lunghezze[ORDINE[i]] = bit(3)
                    val c = Codice(lunghezze, 0, 19)
                    lunghezze.fill(0)
                    var i = 0
                    while (i < nl + nd) {
                        val s = simbolo(c)
                        if (s < 16) lunghezze[i++] = s
                        else {
                            val prima = if (s == 16) lunghezze[i - 1] else 0
                            repeat(if (s == 16) 3 + bit(2) else if (s == 17) 3 + bit(3) else 11 + bit(7)) { lunghezze[i++] = prima }
                        }
                    }
                    blocco(Codice(lunghezze, 0, nl), Codice(lunghezze, nl, nd))
                }
                else -> throw IllegalArgumentException("blocco sbagliato")
            }
        } while (ultimo == 0)
        require(scritti == lunghezza)
        return fuori
    }

    private val FISSO = Codice(IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 }, 0, 288)
    private val FISSO_DISTANZE = Codice(IntArray(30) { 5 }, 0, 30)
}
