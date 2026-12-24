package it.miotreno.core

import it.miotreno.core.schermate.SchedaCopie
import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.CodiceAllinea
import it.miotreno.core.sincro.Compressione
import it.miotreno.core.sincro.CopieSicurezza
import it.miotreno.core.sincro.EsitoUnione
import it.miotreno.core.sincro.Registro
import it.miotreno.core.sincro.TipoCopia
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AllineaTest {
    private val giorno = 86_400_000L
    private val mercoledi = 1796229000000 // mercoledì 2 dicembre 2026, 17:30

    private fun campioni(): List<ByteArray> = listOf(
        ByteArray(0), "a".encodeToByteArray(), "aaaaaaaaaaaaaaaaaaaaaaaa".encodeToByteArray(), "Roma Termini → Torino Porta Nuova".encodeToByteArray(),
        ("tratte/1\t{\"da\":\"ROMA OSTIENSE\"}\n".repeat(400)).encodeToByteArray(), Random(7).nextBytes(5_000), ByteArray(70_000) { (it % 251).toByte() },
    )

    @Test
    fun laCompressioneÈDeflateStandard() {
        for (c in campioni()) {
            val z = Compressione.comprimi(c)
            // La apre anche java.util.zip…
            val inflater = Inflater(true).apply { setInput(z + 0) }
            val fuori = ByteArray(c.size + 10)
            var n = 0
            while (!inflater.finished()) {
                val letti = inflater.inflate(fuori, n, fuori.size - n)
                if (letti == 0 && inflater.needsInput()) break
                n += letti
            }
            assertContentEquals(c, fuori.copyOf(n))
            assertContentEquals(c, Compressione.espandi(z, 100_000))
        }
    }

    @Test
    fun apreIDatiDiAltri() {
        val c = campioni()[4]
        val d = Deflater(9, true).apply { setStrategy(Deflater.HUFFMAN_ONLY); setInput(c); finish() }
        val z = ByteArray(50_000).let { b -> b.copyOf(d.deflate(b)) }
        // Un altro tipo di blocco, dati a caso, dati tagliati: null, mai un errore.
        Compressione.espandi(z, 100_000)?.let { assertContentEquals(c, it) }
        repeat(300) { Compressione.espandi(Random(it).nextBytes(60), 10_000) }
        val buoni = Compressione.comprimi(c)
        assertNull(Compressione.espandi(buoni.copyOf(buoni.size / 2), 100_000))
        assertNull(Compressione.espandi(buoni, 1_000))
    }

    @Test
    fun base45DelloStandard() {
        assertEquals("BB8", Compressione.base45("AB".encodeToByteArray()))
        assertEquals("%69 VD92EX0", Compressione.base45("Hello!!".encodeToByteArray()))
        assertEquals("ietf!", Compressione.daBase45("QED8WEX0")?.decodeToString())
        assertNull(Compressione.daBase45("GGW"))
        assertNull(Compressione.daBase45("a"))
        for (c in campioni()) assertContentEquals(c, Compressione.daBase45(Compressione.base45(c)))
    }

    private fun registro(nome: String) = Registro(ArchivioInMemoria(), nome)

    @Test
    fun ilCodicePassaIDati() {
        val a = registro("android-1")
        a.imposta("tratte/1", "{\"da\":\"ROMA\\tTERMINI\"}")
        a.imposta("nota", "due\nrighe\te una \\ barra")
        a.imposta("via", "x")
        a.cancella("via")
        val codice = assertNotNull(CodiceAllinea.crea(a.stato))
        assertTrue(codice.testo.all { it in "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:" })
        assertEquals(a.stato, CodiceAllinea.leggi(codice.testo))
        val b = registro("ios-1")
        b.imposta("via", "resta?")
        assertEquals(EsitoUnione.UNITI, b.unisciDaCodice(codice.testo))
        assertEquals("due\nrighe\te una \\ barra", b.valore("nota"))
        assertEquals(EsitoUnione.UGUALI, b.unisciDaCodice(codice.testo))
        assertEquals(EsitoUnione.NON_VALIDO, b.unisciDaCodice("https://esempio.it"))
        assertEquals(EsitoUnione.NON_VALIDO, b.unisciDaCodice("MT1:AAAA"))
    }

    @Test
    fun troppiDatiVannoColFile() {
        val a = registro("android-1")
        repeat(300) { a.imposta("preferiti/treni/$it", Random(it).nextLong().toString()) }
        assertNull(CodiceAllinea.crea(a.stato))
    }

    @Test
    fun setteGiorniDiCopie() {
        val r = registro("android-1")
        val archivio = ArchivioInMemoria()
        val copie = CopieSicurezza(archivio, r)
        copie.diOggi(mercoledi)
        assertTrue(copie.tutte().isEmpty()) // niente da salvare
        for (g in 0..9) {
            r.imposta("tratte/$g", "{}")
            copie.diOggi(mercoledi + g * giorno)
            copie.diOggi(mercoledi + g * giorno + 3_600_000)
        }
        assertEquals(7, copie.tutte().size)
        assertEquals(mercoledi + 9 * giorno, copie.tutte().first().quandoMs)
        // Restano dopo un riavvio.
        assertEquals(copie.tutte(), CopieSicurezza(archivio, r).tutte())
    }

    @Test
    fun ripristinoEDispositivi() {
        Testi.lingua = Lingua.daCodice("it")
        val a = registro("android-1")
        val b = registro("ios-1")
        a.imposta("tratte/1", "uno")
        val copie = CopieSicurezza(ArchivioInMemoria(), a)
        copie.diOggi(mercoledi)
        a.imposta("tratte/1", "cambiata")
        a.imposta("tratte/2", "due")
        b.unisciDa(a.esporta())
        assertTrue(copie.ripristina(copie.tutte().first().id, mercoledi + 60_000))
        assertEquals("uno", a.valore("tratte/1"))
        assertNull(a.valore("tratte/2"))
        // Vale anche sull'altro dispositivo.
        b.unisciDa(a.esporta())
        assertEquals("uno", b.valore("tratte/1"))
        assertNull(b.valore("tratte/2"))
        // E si può tornare indietro.
        val prima = copie.tutte().first()
        assertEquals(TipoCopia.PRIMA_RIPRISTINO, prima.tipo)
        copie.ripristina(prima.id, mercoledi + 120_000)
        assertEquals("cambiata", a.valore("tratte/1"))
        assertEquals("due", a.valore("tratte/2"))

        val righe = SchedaCopie.righe(copie.tutte(), mercoledi + 200_000)
        assertEquals("Oggi, mercoledì 2 dicembre", righe.last().nome)
        assertEquals("alle 17:30 · 1 tratta, 0 preferiti", righe.last().nota)
        assertEquals("mercoledì 2 dicembre, 17:32 · 1 tratta, 0 preferiti", righe.first().nota)
    }

    @Test
    fun unaCopiaPrimaDiImportare() {
        val a = registro("android-1")
        a.imposta("tratte/1", "uno")
        val b = registro("ios-1")
        b.imposta("tratte/2", "due")
        val copie = CopieSicurezza(ArchivioInMemoria(), b)
        assertEquals(EsitoUnione.NON_VALIDO, copie.unisciFile("{}", mercoledi))
        assertTrue(copie.tutte().isEmpty())
        assertEquals(EsitoUnione.UNITI, copie.unisciFile(a.esportaFile(), mercoledi))
        assertEquals(EsitoUnione.UGUALI, copie.unisciFile(a.esportaFile(), mercoledi + 1))
        assertEquals(listOf(TipoCopia.PRIMA_FILE), copie.tutte().map { it.tipo })
        assertNull(copie.tutte().first().stato.valore("tratte/1"))
    }

    @Test
    fun quantoÈGrande() {
        Testi.lingua = Lingua.daCodice("it")
        assertTrue("2,1 KB" in SchedaCopie.contieneCodice(2_150))
        assertTrue("0,6 KB" in SchedaCopie.contieneCodice(640))
        Testi.lingua = Lingua.daCodice("en")
        assertTrue("0.6 KB" in SchedaCopie.contieneCodice(640))
        Testi.lingua = Lingua.daCodice("it")
    }
}
