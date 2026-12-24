package it.miotreno.core

import it.miotreno.core.sincro.ArchivioInMemoria
import it.miotreno.core.sincro.Marca
import it.miotreno.core.sincro.Registro
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.sincro.Voce
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SincroTest {
    private fun voce(valore: String?, ms: Long, dispositivo: String = "a", contatore: Int = 0) =
        Voce(valore, Marca(ms, contatore, dispositivo))

    @Test
    fun vinceLaPiuRecente() {
        val a = StatoSincronizzato(mapOf("x" to voce("uno", 10), "y" to voce("vecchio", 5)))
        val b = StatoSincronizzato(mapOf("x" to voce("due", 20, "b"), "z" to voce("nuovo", 1, "b")))
        val u = a.unisci(b)
        assertEquals("due", u.valore("x"))
        assertEquals("vecchio", u.valore("y"))
        assertEquals("nuovo", u.valore("z"))
    }

    @Test
    fun cancellazioneVinceSeEPiuRecente() {
        val a = StatoSincronizzato(mapOf("x" to voce("uno", 10)))
        val b = StatoSincronizzato(mapOf("x" to voce(null, 11, "b")))
        assertNull(a.unisci(b).valore("x"))
        assertNull(b.unisci(a).valore("x"))
        assertTrue(a.unisci(b).chiavi("").isEmpty())
    }

    @Test
    fun leMarcheSenzaSensoSiIgnorano() {
        val r = Registro(ArchivioInMemoria(), "a") { 1_000L }
        val rovinato = StatoSincronizzato(mapOf("x" to voce("futuro", Long.MAX_VALUE, "b"), "y" to voce("conta", 5, "b", Int.MAX_VALUE), "z" to voce("buono", 5, "b")))
        assertTrue(r.unisciDa(Registro.formato.encodeToString(StatoSincronizzato.serializer(), rovinato)))
        assertNull(r.valore("x"))
        assertNull(r.valore("y"))
        assertEquals("buono", r.valore("z"))
        r.imposta("x", "mio")
        assertEquals("mio", r.valore("x"))
    }

    @Test
    fun proprietaDellUnione() {
        val casuale = Random(42)
        repeat(200) {
            val s = List(3) { statoCasuale(casuale) }
            val (a, b, c) = s
            assertEquals(a.unisci(b), b.unisci(a), "commutativa")
            assertEquals(a.unisci(b).unisci(c), a.unisci(b.unisci(c)), "associativa")
            assertEquals(a.unisci(a), a, "idempotente")
        }
    }

    private fun statoCasuale(r: Random): StatoSincronizzato {
        val voci = HashMap<String, Voce>()
        repeat(r.nextInt(0, 8)) {
            val chiave = "k" + r.nextInt(0, 6)
            val valore = if (r.nextInt(5) == 0) null else "v" + r.nextInt(0, 4)
            voci[chiave] = voce(valore, r.nextLong(0, 5), "d" + r.nextInt(0, 3), r.nextInt(0, 2))
        }
        return StatoSincronizzato(voci)
    }

    @Test
    fun treDispositiviConvergono() {
        val casuale = Random(7)
        repeat(30) { giro ->
            var orologio = 1_000L
            val muro = { orologio }
            val registri = List(3) { i -> Registro(ArchivioInMemoria(), "telefono$i", muro) }
            repeat(60) {
                orologio += casuale.nextLong(0, 3) // a volte stesso millisecondo: decide il contatore
                val r = registri[casuale.nextInt(3)]
                when (casuale.nextInt(4)) {
                    0 -> r.cancella("k" + casuale.nextInt(5))
                    1 -> {
                        val altro = registri[casuale.nextInt(3)]
                        r.unisciDa(altro.esporta())
                    }
                    else -> r.imposta("k" + casuale.nextInt(5), "v$giro-$it")
                }
            }
            // giro completo di scambi: tutti vedono tutto
            for (i in 0 until 2) for (a in registri) for (b in registri) a.unisciDa(b.esporta())
            assertEquals(registri[0].stato, registri[1].stato)
            assertEquals(registri[1].stato, registri[2].stato)
        }
    }

    @Test
    fun orologioNonTornaIndietro() {
        var orologio = 100L
        val r = Registro(ArchivioInMemoria(), "a") { orologio }
        r.imposta("x", "1")
        orologio = 50 // l'utente sposta indietro l'ora del telefono
        r.imposta("x", "2")
        val altro = Registro(ArchivioInMemoria(), "b") { 99L }
        altro.imposta("x", "vecchio")
        r.unisciDa(altro.esporta())
        assertEquals("2", r.valore("x"))
    }

    @Test
    fun salvaERicarica() {
        val archivio = ArchivioInMemoria()
        val r = Registro(archivio, "a") { 1L }
        r.imposta("preferiti/stazioni/S08409", "Roma Termini")
        val di = Registro(archivio, "a") { 1L }
        assertEquals("Roma Termini", di.valore("preferiti/stazioni/S08409"))
        assertFalse(di.unisciDa(r.esporta()))
        assertFalse(di.unisciDa("non è json"))
    }

    @Test
    fun fileTraTelefoni() {
        val android = Registro(ArchivioInMemoria(), "android-1") { 10L }
        val iphone = Registro(ArchivioInMemoria(), "ios-1") { 20L }
        android.imposta("preferiti/stazioni/S08409", "Roma Termini")
        iphone.imposta("funzioni/sveglia", "1")
        val file = android.esportaFile()
        assertEquals(it.miotreno.core.sincro.EsitoUnione.UNITI, iphone.unisciDaFile(file))
        assertEquals(it.miotreno.core.sincro.EsitoUnione.UGUALI, iphone.unisciDaFile(file))
        assertEquals("Roma Termini", iphone.valore("preferiti/stazioni/S08409"))
        assertEquals("1", iphone.valore("funzioni/sveglia"))
        assertEquals(it.miotreno.core.sincro.EsitoUnione.NON_VALIDO, iphone.unisciDaFile("""{"voci":{}}"""))
        assertEquals(it.miotreno.core.sincro.EsitoUnione.NON_VALIDO, iphone.unisciDaFile("ciao"))
    }

    @Test
    fun avvisaGliAscoltatori() {
        val r = Registro(ArchivioInMemoria(), "a") { 1L }
        var volte = 0
        r.osserva { volte++ }
        r.imposta("x", "1")
        r.imposta("x", "1") // uguale: niente avviso
        assertEquals(2, volte)
    }
}
