package it.miotreno.core.fonti

import it.miotreno.core.stima.Posizione
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.Binari
import it.miotreno.core.modello.CorsaTrovata
import it.miotreno.core.modello.Fermata
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Trasforma le risposte di ViaggiaTreno in oggetti. Tollerante: campi mancanti o null
 * non fanno fallire la lettura, una riga illeggibile viene saltata.
 */
object InterpreteViaggiaTreno {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** "ROMA TERMINI|S08409" una per riga. */
    fun stazioni(testo: String): List<Stazione> = testo.lineSequence()
        .mapNotNull { riga ->
            val i = riga.lastIndexOf('|')
            if (i <= 0) return@mapNotNull null
            val nome = riga.substring(0, i).trim()
            val codice = riga.substring(i + 1).trim()
            if (nome.isEmpty() || codice.isEmpty()) null else Stazione(codice, nome)
        }
        .distinctBy { it.codice }
        .toList()

    fun tabellone(testo: String, tipo: TipoTabellone): List<RigaTabellone> {
        val radice = analizza(testo) as? JsonArray ?: return emptyList()
        return radice.mapNotNull { elemento ->
            val o = elemento as? JsonObject ?: return@mapNotNull null
            val numero = o.intero("numeroTreno") ?: return@mapNotNull null
            val partenza = tipo == TipoTabellone.PARTENZE
            val categoria = (o.testo("categoriaDescrizione") ?: o.testo("categoria") ?: "").trim()
            val orarioMs = o.lungo(if (partenza) "orarioPartenza" else "orarioArrivo") ?: return@mapNotNull null
            RigaTabellone(
                numero = numero,
                categoria = categoria,
                sigla = (o.testo("compNumeroTreno") ?: "$categoria $numero").trim(),
                luogo = (o.testo(if (partenza) "destinazione" else "origine") ?: "").trim(),
                orarioMs = orarioMs,
                orario = o.testo(if (partenza) "compOrarioPartenza" else "compOrarioArrivo") ?: "",
                ritardo = o.intero("ritardo") ?: 0,
                binarioProgrammato = programmato(
                    o.binario(if (partenza) "binarioProgrammatoPartenzaDescrizione" else "binarioProgrammatoArrivoDescrizione"),
                    o.binario(if (partenza) "binarioEffettivoPartenzaDescrizione" else "binarioEffettivoArrivoDescrizione"),
                ),
                binarioEffettivo = o.binario(
                    if (partenza) "binarioEffettivoPartenzaDescrizione" else "binarioEffettivoArrivoDescrizione",
                ),
                soppresso = o.intero("provvedimento") == 1 || o.testo("tipoTreno") == "ST",
                inStazione = o.vero("inStazione"),
                codiceOrigine = o.testo("codOrigine") ?: "",
                dataPartenzaMs = o.lungo("dataPartenzaTreno") ?: 0L,
            )
        }
    }

    /** Il binario previsto; scritto come quello [effettivo] se è lo stesso, o sembrerebbe cambiato. */
    private fun programmato(previsto: String?, effettivo: String?): String? =
        if (previsto != null && effettivo != null && Binari.stesso(previsto, effettivo)) effettivo else previsto

    /** "3214 - ROMA OSTIENSE - 02/12/26|3214-S08409-1764630000000" una per riga. */
    fun corseTrovate(testo: String): List<CorsaTrovata> = testo.lineSequence()
        .mapNotNull { riga ->
            val i = riga.indexOf('|')
            if (i <= 0) return@mapNotNull null
            val pezzi = riga.substring(i + 1).trim().split('-')
            if (pezzi.size < 3) return@mapNotNull null
            val numero = pezzi[0].trim().toIntOrNull() ?: return@mapNotNull null
            val data = pezzi[2].trim().toLongOrNull() ?: return@mapNotNull null
            CorsaTrovata(numero, riga.substring(0, i).trim(), pezzi[1].trim(), data)
        }
        .toList()

    fun andamento(testo: String): Andamento? {
        val o = analizza(testo) as? JsonObject ?: return null
        val numero = o.intero("numeroTreno") ?: return null
        val fermate = (o["fermate"] as? JsonArray).orEmpty().mapNotNull { elemento ->
            val f = elemento as? JsonObject ?: return@mapNotNull null
            val effettivo = f.binario("binarioEffettivoPartenzaDescrizione") ?: f.binario("binarioEffettivoArrivoDescrizione")
            Fermata(
                codice = f.testo("id") ?: "",
                nome = f.testo("stazione") ?: "",
                tipo = f.testo("tipoFermata") ?: "F",
                arrivoProgrammatoMs = f.lungo("arrivo_teorico"),
                partenzaProgrammataMs = f.lungo("partenza_teorica") ?: f.lungo("programmata"),
                arrivoRealeMs = f.lungo("arrivoReale"),
                partenzaRealeMs = f.lungo("partenzaReale"),
                ritardo = f.intero("ritardo") ?: 0,
                binarioProgrammato = programmato(
                    f.binario("binarioProgrammatoPartenzaDescrizione") ?: f.binario("binarioProgrammatoArrivoDescrizione"), effettivo,
                ),
                binarioEffettivo = effettivo,
                soppressa = f.intero("actualFermataType") == 3,
            )
        }
        val tipoTreno = o.testo("tipoTreno")
        return Andamento(
            numero = numero,
            categoria = (o.testo("categoria") ?: o.testo("categoriaDescrizione") ?: "").trim(),
            origine = o.testo("origine") ?: fermate.firstOrNull()?.nome ?: "",
            destinazione = o.testo("destinazione") ?: fermate.lastOrNull()?.nome ?: "",
            ritardo = o.intero("ritardo") ?: 0,
            soppresso = tipoTreno == "ST" || o.intero("provvedimento") == 1,
            variato = tipoTreno == "PP" || tipoTreno == "SI" || tipoTreno == "SF" || tipoTreno == "DV",
            arrivato = o.vero("arrivato"),
            nonPartito = o.vero("nonPartito"),
            ultimoRilevamentoLuogo = o.testo("stazioneUltimoRilevamento")?.takeIf { it != "--" },
            ultimoRilevamentoMs = o.lungo("oraUltimoRilevamento"),
            fermate = fermate,
            codiceOrigine = o.testo("idOrigine") ?: "",
            dataPartenzaMs = o.lungo("dataPartenzaTreno") ?: 0L,
        )
    }

    /** Coordinate di una stazione da "dettaglioStazione": campi "lat" e "lon". */
    /** L'elenco delle stazioni di una regione (elencoStazioni) con le coordinate. */
    fun elencoStazioni(testo: String): List<Pair<Stazione, Posizione>> {
        val radice = analizza(testo) as? JsonArray ?: return emptyList()
        return radice.mapNotNull { elemento ->
            val o = elemento as? JsonObject ?: return@mapNotNull null
            val codice = o.testo("codStazione") ?: o.testo("codiceStazione") ?: return@mapNotNull null
            val lat = o.primitivo("lat")?.doubleOrNull ?: return@mapNotNull null
            val lon = o.primitivo("lon")?.doubleOrNull ?: return@mapNotNull null
            if (lat == 0.0 && lon == 0.0) return@mapNotNull null
            val localita = o["localita"] as? JsonObject
            val nome = localita?.testo("nomeLungo") ?: localita?.testo("nomeBreve") ?: return@mapNotNull null
            Stazione(codice, nome) to Posizione(lat, lon)
        }.distinctBy { it.first.codice }
    }

    fun posizione(testo: String): Posizione? {
        val o = analizza(testo) as? JsonObject ?: return null
        val lat = o.primitivo("lat")?.doubleOrNull ?: return null
        val lon = o.primitivo("lon")?.doubleOrNull ?: return null
        if (lat == 0.0 && lon == 0.0) return null
        return Posizione(lat, lon)
    }

    private fun analizza(testo: String): JsonElement? =
        if (testo.isBlank()) null else runCatching { json.parseToJsonElement(testo) }.getOrNull()

    private fun JsonObject.primitivo(nome: String): JsonPrimitive? {
        val v = this[nome]
        return if (v == null || v is JsonNull) null else v as? JsonPrimitive
    }

    private fun JsonObject.testo(nome: String): String? =
        primitivo(nome)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.lungo(nome: String): Long? {
        val p = primitivo(nome) ?: return null
        return p.longOrNull ?: p.doubleOrNull?.toLong() ?: p.contentOrNull?.trim()?.toLongOrNull()
    }

    private fun JsonObject.intero(nome: String): Int? = lungo(nome)?.toInt()

    private fun JsonObject.vero(nome: String): Boolean {
        val p = primitivo(nome) ?: return false
        return p.booleanOrNull ?: (p.contentOrNull == "1")
    }

    /** I binari arrivano a volte con spazi o come "--". */
    private fun JsonObject.binario(nome: String): String? =
        testo(nome)?.trim()?.takeIf { it.isNotEmpty() && it != "--" && it != "0" }
}
