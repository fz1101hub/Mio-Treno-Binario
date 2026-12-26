package it.miotreno.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import it.miotreno.core.orario.AggiornamentoOrario
import it.miotreno.core.orario.AggiornamentoOrario.Esito
import it.miotreno.core.orario.Orario
import it.miotreno.core.orario.Sha256
import it.miotreno.core.tempo.OraRoma
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AggiornamentoOrarioTest {
    private val giorno = OraRoma.giorniDaData(2026, 12, 9).toInt()
    private val dati = orarioDiProva(giorno)

    private fun aggiornamento(formato: String = "MTO2", impronta: String = Sha256.esadecimale(dati), stato: HttpStatusCode = HttpStatusCode.OK) =
        AggiornamentoOrario(
            HttpClient(MockEngine { richiesta ->
                when {
                    stato != HttpStatusCode.OK -> respond("", stato)
                    richiesta.url.encodedPath.endsWith("orario.json") -> respond(
                        """{"formato":"$formato","sha256":"$impronta","byte":${dati.size},"primoGiorno":$giorno,"data":"2026-12-24","altro":1}""",
                        HttpStatusCode.OK,
                    )
                    else -> respond(dati, HttpStatusCode.OK)
                }
            }),
            "https://esempio.invalid/orari/",
        )

    @Test
    fun impronte() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", Sha256.esadecimale(ByteArray(0)))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Sha256.esadecimale("abc".encodeToByteArray()))
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            Sha256.esadecimale("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray()),
        )
    }

    @Test
    fun nuovoSeVaBene() = runTest {
        val esito = aggiornamento().controlla(null)
        assertIs<Esito.Nuovo>(esito)
        assertEquals(giorno, esito.orario.primoGiorno)
        assertEquals("2026-12-24", esito.data)
        // Già in uso: niente da scaricare.
        assertIs<Esito.GiaAggiornato>(aggiornamento().controlla(esito.orario))
    }

    @Test
    fun rifiutatoOAltroFormato() = runTest {
        assertEquals(Esito.Rifiutato("impronta"), aggiornamento(impronta = "0".repeat(64)).controlla(null))
        assertIs<Esito.GiaAggiornato>(aggiornamento(formato = "MTO9").controlla(null))
        assertIs<Esito.NonRaggiungibile>(aggiornamento(stato = HttpStatusCode.NotFound).controlla(null))
    }

    @Test
    fun fileRovinato() {
        // Un percorso a piedi verso un nodo che non c'è non passa: il calcolo non deve mai uscire dagli array.
        val rotto = dati.copyOf()
        rotto[rotto.size - 3] = 0x7F
        assertNull(Orario.leggi(rotto))
        // Troncato o con byte in più nemmeno.
        assertNull(Orario.leggi(dati.copyOf(dati.size - 1)))
        assertNull(Orario.leggi(dati + byteArrayOf(0)))
    }

    @Test
    fun gliIndirizziDeiDatiSonoQuelliDelFormatoCheSiLegge() {
        assertTrue(AggiornamentoOrario.INDIRIZZO.endsWith("/${Orario.FORMATO}/"))
        assertTrue(it.miotreno.core.citta.RetiUrbane.INDIRIZZO.endsWith("/${it.miotreno.core.citta.ReteUrbana.FORMATO}/"))
    }
}
