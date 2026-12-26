package it.miotreno.core.orario

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * L'orario sul telefono si aggiorna da solo: ogni settimana il workflow «Orari ufficiali» scarica le fonti da chi le
 * pubblica e mette l'indice su GitHub (ramo dati-treni, una cartella per formato, repository pubblico); l'app guarda il
 * piccolo «orario.json» e, se c'è un orario più nuovo del suo, scarica «orario.bin». Nessun server di Mio Treno:
 * GitHub vede la richiesta come per qualunque sito.
 *
 * Il file nuovo vale solo se: è nel [Orario.FORMATO] che l'app legge, ha la lunghezza e lo SHA-256 del manifesto,
 * [Orario.leggi] lo accetta (ogni riferimento nei limiti), è più nuovo di quello in uso e non ha meno della metà
 * delle sue corse. Altrimenti resta quello di prima.
 */
class AggiornamentoOrario(private val client: HttpClient, private val indirizzo: String = INDIRIZZO) {
    /** Con il suo client dai tempi larghi: chi lo usa non deve conoscere Ktor. */
    constructor() : this(client())

    /** Il manifesto che il workflow pubblica accanto all'indice (tools/orari/costruisci_orari.py). */
    @Serializable
    data class Manifesto(val formato: String, val sha256: String, val byte: Int, val primoGiorno: Int, val data: String = "")

    sealed class Esito {
        /** GitHub non ha risposto: si riprova al prossimo avvio. */
        data object NonRaggiungibile : Esito()

        /** L'orario in uso è già il più nuovo (o quello pubblicato è in un altro formato). */
        data object GiaAggiornato : Esito()

        /** Il file pubblicato non ha passato i controlli. */
        data class Rifiutato(val motivo: String) : Esito()

        class Nuovo(val dati: ByteArray, val orario: Orario, val data: String) : Esito()
    }

    /** Guarda se c'è un orario più nuovo di [attuale] e, se c'è e va bene, lo scarica. */
    suspend fun controlla(attuale: Orario?): Esito {
        val manifesto = try {
            val r = client.get(indirizzo + "orario.json")
            if (!r.status.isSuccess()) return Esito.NonRaggiungibile
            formato.decodeFromString(Manifesto.serializer(), r.bodyAsText())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Esito.NonRaggiungibile
        }
        if (manifesto.formato != Orario.FORMATO) return Esito.GiaAggiornato
        if (attuale != null && manifesto.primoGiorno <= attuale.primoGiorno) return Esito.GiaAggiornato
        if (manifesto.byte !in 1..MASSIMO_BYTE) return Esito.Rifiutato("dimensione ${manifesto.byte}")
        val dati = try {
            client.prepareGet(indirizzo + "orario.bin").execute { r ->
                val lunghezza = r.contentLength()
                if (!r.status.isSuccess() || (lunghezza != null && lunghezza != manifesto.byte.toLong())) null else r.readRawBytes()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Esito.NonRaggiungibile
        } ?: return Esito.NonRaggiungibile
        if (dati.size != manifesto.byte) return Esito.Rifiutato("lunghezza")
        if (Sha256.esadecimale(dati) != manifesto.sha256.lowercase()) return Esito.Rifiutato("impronta")
        val orario = Orario.leggi(dati) ?: return Esito.Rifiutato("formato")
        if (orario.primoGiorno != manifesto.primoGiorno) return Esito.Rifiutato("giorno")
        if (attuale != null && orario.corse < attuale.corse / 2) return Esito.Rifiutato("troppe poche corse")
        return Esito.Nuovo(dati, orario, manifesto.data)
    }

    companion object {
        /** La cartella del [Orario.FORMATO]: resta anche quando esce un formato nuovo, per chi non aggiorna l'app. */
        const val INDIRIZZO = "https://raw.githubusercontent.com/fz1101hub/Mio-Treno-Binario/dati-treni/MTO2/"
        const val MASSIMO_BYTE = 30 * 1024 * 1024

        private val formato = Json { ignoreUnknownKeys = true }

        /** Un client con tempi larghi: l'indice è di qualche MB e può arrivare su una rete lenta. */
        fun client(): HttpClient = HttpClient {
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 180_000
                socketTimeoutMillis = 30_000
            }
        }
    }
}
