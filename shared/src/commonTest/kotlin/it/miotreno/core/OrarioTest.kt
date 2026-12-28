package it.miotreno.core

import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Pianificatore
import it.miotreno.core.tempo.OraRoma
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Un piccolo orario «MTO2» scritto a mano, come lo scrive tools/orari/costruisci_orari.py. */
private class Scrittore {
    private val b = ArrayList<Byte>()
    fun u8(x: Int) = b.add(x.toByte())
    fun u16(x: Int) { u8(x and 0xFF); u8(x shr 8 and 0xFF) }
    fun i32(x: Int) { u16(x and 0xFFFF); u16(x ushr 16 and 0xFFFF) }
    fun testo(s: String) { val e = s.encodeToByteArray(); u16(e.size); e.forEach { b.add(it) } }
    fun byte(): ByteArray = b.toByteArray()
}

private data class Corsa(val sigla: Int, val numero: Int, val pack: Int, val fermate: List<Triple<Int, Int, Int>>, val vincoli: List<Int>)

private val STRINGHE = listOf(
    "", "S1", "S2", "S3", "Alfa", "Beta", "Gamma", "REG", "ITA", "nazionale", "Nazionale", "CC BY 4.0", "S4", "Delta",
    "locale", "Locale", "EAV",
)

internal fun orarioDiProva(primoGiorno: Int, nazionale: String = "nazionale"): ByteArray {
    val corse = listOf(
        // REG 100: Alfa 8:00, Beta 8:30, Gamma 9:00
        Corsa(7, 100, 0, listOf(Triple(0, 480, 480), Triple(1, 510, 511), Triple(2, 540, 540)), listOf(0, 0, 0)),
        // ITA 200: Alfa 8:10, Gamma 8:50
        Corsa(8, 200, 0, listOf(Triple(0, 490, 490), Triple(2, 530, 530)), listOf(0, 0)),
        // REG 300: Alfa 8:05, Gamma 8:20 ma a Gamma non si scende
        Corsa(7, 300, 0, listOf(Triple(0, 485, 485), Triple(2, 500, 500)), listOf(0, 2)),
        // REG 400: Beta 9:40, Gamma 10:00 (per il cambio a Beta)
        Corsa(7, 400, 0, listOf(Triple(1, 580, 580), Triple(2, 600, 600)), listOf(0, 0)),
        // REG 500: Alfa 8:20, Beta 8:40
        Corsa(7, 500, 0, listOf(Triple(0, 500, 500), Triple(1, 520, 520)), listOf(0, 0)),
        // REG 700: Gamma 9:30, Alfa 10:00
        Corsa(7, 700, 0, listOf(Triple(2, 570, 570), Triple(0, 600, 600)), listOf(0, 0)),
        // Lo stesso treno 900 in due pack, alla stessa ora: Beta 12:00, Alfa 12:30. Vince quello del posto (EAV).
        Corsa(7, 900, 0, listOf(Triple(1, 720, 720), Triple(0, 750, 750)), listOf(0, 0)),
        Corsa(16, 900, 1, listOf(Triple(1, 720, 720), Triple(0, 750, 750)), listOf(0, 0)),
    )
    val w = Scrittore()
    "MTO2".forEach { w.u8(it.code) }
    w.i32(primoGiorno)
    w.u16(10)
    w.i32(STRINGHE.size)
    STRINGHE.forEach { w.testo(if (it == "nazionale") nazionale else it) }
    w.u16(2)
    w.i32(9); w.i32(10); w.i32(11); w.i32(primoGiorno + 9); w.u8(0)
    w.i32(14); w.i32(15); w.i32(11); w.i32(primoGiorno + 9); w.u8(1)
    w.i32(4)
    listOf(1 to 4, 2 to 5, 3 to 6, 12 to 13).forEach { (c, n) -> w.i32(c); w.i32(n); w.i32(41_000_000); w.i32(12_000_000); w.u8(5) }
    // Un servizio, tutti i giorni tranne il terzo.
    w.i32(1); w.u16(2); w.u8(0b1111_1011); w.u8(0b0000_0011)
    w.i32(corse.size)
    var prima = 0
    for (c in corse) {
        w.i32(0); w.u8(c.pack); w.u8(0); w.i32(c.numero); w.i32(c.sigla); w.i32(6); w.i32(prima); w.u16(c.fermate.size)
        prima += c.fermate.size
    }
    val tutte = corse.flatMap { it.fermate }
    w.i32(tutte.size)
    tutte.forEach { w.u16(it.first) }
    tutte.forEach { w.u16(it.second) }
    tutte.forEach { w.u16(it.third) }
    corse.flatMap { it.vincoli }.forEach { w.u8(it) }
    // A piedi fra Gamma e Delta, 6 minuti.
    w.i32(2); w.u16(2); w.u16(3); w.u16(3); w.u16(2); w.u8(6); w.u8(6)
    return w.byte()
}

class OrarioTest {
    private val giorno = OraRoma.giorniDaData(2026, 12, 9).toInt()

    private fun ms(ora: Int, minuto: Int, giornoMese: Int = 9) = OraRoma.aEpoch(2026, 12, giornoMese, ora, minuto)

    private fun pianificatore() = Pianificatore(Orario.leggi(orarioDiProva(giorno))!!)

    @Test
    fun letturaECalendario() {
        val o = Orario.leggi(orarioDiProva(giorno))
        assertNotNull(o)
        assertEquals(4, o.nodi.size)
        assertEquals("Beta", o.nodi[o.nodo("S2")!!].nome)
        assertEquals("ITA", o.sigla(1))
        assertEquals(200, o.numero(1))
        assertTrue(o.attiva(0, giorno))
        assertTrue(!o.attiva(0, giorno + 2))
        assertEquals(6, o.minutiAPiedi(2, 3))
        assertNull(o.minutiAPiedi(0, 3))
        assertTrue(o.pack[1].locale)
        assertEquals(listOf("Delta"), o.cercaStazioni("del", 5).map { it.nome })
        assertNull(Orario.leggi("non è un orario".encodeToByteArray()))
    }

    @Test
    fun treniCheLefrecceConosce() {
        val tper = assertNotNull(Orario.leggi(orarioDiProva(giorno, "tper")))
        // A Delta non ferma nessun treno; il 900 della ferrovia del posto su lefrecce non c'è.
        assertEquals(listOf(true, true, true, false, false), listOf("S1", "S2", "S3", "S4", "S9").map { tper.suLefrecce(it) })
        assertEquals(listOf(true), tper.diretti("S1", "S2", ms(7, 0), ms(8, 0)).map { it.tratte[0].suLefrecce })
        assertEquals(listOf(false), tper.diretti("S2", "S1", ms(11, 0), ms(13, 0)).map { it.tratte[0].suLefrecce })
        assertTrue(Pianificatore(tper).soluzioni("S1", "S3", ms(8, 11)).all { s -> s.tratte.all { it.suLefrecce } })
        val altra = assertNotNull(Orario.leggi(orarioDiProva(giorno)))
        assertEquals(false, altra.suLefrecce("S1") || altra.diretti("S1", "S2", ms(7, 0), ms(8, 0)).any { it.tratte[0].suLefrecce })
    }

    @Test
    fun soluzioni() {
        val p = pianificatore()
        val s = p.soluzioni("S1", "S3", ms(7, 50))
        // Il REG 300 arriva prima ma a Gamma non si scende; il REG 100 parte prima e arriva dopo l'ITA 200.
        assertEquals(listOf(listOf("ITA 200"), listOf("Regionale 500", "Regionale 400")), s.map { v -> v.tratte.map { it.nomeTreno } })
        assertEquals(ms(8, 10), s[0].partenzaMs)
        assertEquals(ms(8, 50), s[0].arrivoMs)
        assertEquals(Pianificatore.STATO, s[0].stato)
        assertEquals(null, s[0].prezzoCentesimi)
        // Dopo l'ITA: il cambio a Beta (REG 500 poi REG 400).
        val dopo = p.soluzioni("S1", "S3", ms(8, 11))
        assertEquals(listOf(listOf("Regionale 500", "Regionale 400")), dopo.map { v -> v.tratte.map { it.nomeTreno } })
        assertEquals(ms(10, 0), dopo[0].arrivoMs)
        assertEquals("Beta", dopo[0].tratte[1].origine)
        // Il terzo giorno il servizio non c'è.
        assertEquals(emptyList(), p.soluzioni("S1", "S3", ms(7, 50, 11)))
        // Stazione che l'orario non conosce.
        assertEquals(emptyList(), p.soluzioni("S1", "S9", ms(7, 50)))
    }

    @Test
    fun aPiedi() {
        val p = pianificatore()
        // Delta non ha treni: si scende a Gamma e si va a piedi.
        val verso = p.soluzioni("S1", "S4", ms(7, 50)).first()
        assertEquals(listOf("ITA 200"), verso.tratte.map { it.nomeTreno })
        assertEquals(6, verso.tratte.single().piediDopoMinuti)
        assertEquals(ms(8, 56), verso.arrivoMs)
        assertEquals("Delta", verso.destinazione)
        // Da Delta si va a piedi a Gamma per il REG 700 delle 9:30.
        val da = p.soluzioni("S4", "S1", ms(9, 0)).first()
        assertEquals(listOf("Regionale 700"), da.tratte.map { it.nomeTreno })
        assertEquals(6, da.tratte.single().piediPrimaMinuti)
        assertEquals(ms(9, 24), da.partenzaMs)
        assertEquals("Gamma", da.tratte.single().origine)
    }

    @Test
    fun vinceLaFerroviaDelPosto() {
        val s = pianificatore().soluzioni("S2", "S1", ms(11, 0))
        assertEquals(listOf("EAV 900"), s.map { v -> v.tratte.single().nomeTreno })
    }
}
