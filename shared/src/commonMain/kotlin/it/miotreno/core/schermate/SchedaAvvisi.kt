package it.miotreno.core.schermate

import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.fonti.Lavori
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta

// «Avvisi e scioperi», uguale su Android e iPhone.

/** Che cosa dice un avviso: guasto (arancione), sciopero (rosso), informazione (grigio). */
enum class TipoAvviso { GUASTO, SCIOPERO, INFO }

data class AvvisoVista(val tipo: TipoAvviso, val titolo: String, val testo: String, val fonte: String, val link: String?)

data class GruppoAvvisi(val titolo: String, val avvisi: List<AvvisoVista>, val vuoto: String? = null)

/** I nomi dei filtri e i gruppi da mostrare con quello scelto. */
data class PaginaAvvisi(val filtri: List<String>, val gruppi: List<GruppoAvvisi>)

/** «Ricordami gli scioperi»: la notifica delle 18 del giorno prima. */
data class PromemoriaSciopero(val quandoMs: Long, val titolo: String, val testo: String)

/** Una fonte degli avvisi: si sta ancora chiedendo, non ha risposto, o l'elenco (anche vuoto) è quello vero. */
enum class StatoFonte { ATTESA, ERRORE, LETTA }

object Avvisi {
    /** Lo sciopero dei treni è nazionale o nomina una stazione delle tue tratte. */
    fun toccaLeTratte(s: Sciopero, tratte: List<Tratta>): Boolean {
        if (!s.treni) return false
        if (s.nazionale) return true
        return Lavori.nomina(listOf(s.titolo, s.testo, s.provincia).joinToString(" "), tratte.flatMap { listOf(it.da, it.a) })
    }

    /** Uno sciopero da ricordare: tocca i tuoi treni, o ferma bus e metro di una città che usi (l'elenco ha solo quelli). */
    fun daRicordare(s: Sciopero, tratte: List<Tratta>): Boolean = !s.treni || toccaLeTratte(s, tratte)

    /** «Bus e metro · AMT di Genova». */
    fun titolo(s: Sciopero): String = Testi.t(if (!s.treni) Chiave.SCIOPERO_MEZZI else if (s.mezzi) Chiave.SCIOPERO_TUTTO else Chiave.SCIOPERO_TRENI) + " · " + s.titolo

    /** Una notifica per giorno, alle 18 del giorno prima, per gli scioperi in arrivo che toccano le tue tratte o le tue città. */
    fun promemoria(scioperi: List<Sciopero>, tratte: List<Tratta>, adessoMs: Long): List<PromemoriaSciopero> =
        Scioperi.prossimi(scioperi, adessoMs).filter { daRicordare(it, tratte) }.groupBy { quandoPromemoria(it, adessoMs) }
            .mapNotNull { (quando, delGiorno) -> quando?.let { avviso(delGiorno, it) } }.sortedBy { it.quandoMs }

    /** La notifica per gli scioperi di domani. */
    fun avviso(delGiorno: List<Sciopero>, quandoMs: Long): PromemoriaSciopero {
        val treni = delGiorno.any { it.treni }
        val mezzi = delGiorno.any { it.mezzi }
        val chiave = if (treni && mezzi) Chiave.SCIOPERO_DOMANI_TUTTO else if (mezzi) Chiave.SCIOPERO_DOMANI_MEZZI else Chiave.SCIOPERO_DOMANI
        val righe = delGiorno.take(3).map { listOfNotNull(Scioperi.periodo(it), if (treni && mezzi) titolo(it) else it.titolo).joinToString(" · ") }
        return PromemoriaSciopero(quandoMs, Testi.t(chiave), righe.joinToString("\n"))
    }

    /** Le 18 del giorno prima; null se è già passato. */
    fun quandoPromemoria(s: Sciopero, adessoMs: Long): Long? {
        val prima = OraRoma.daEpoch(OraRoma.mezzanotte(s.inizioMs ?: return null) - 12 * 3_600_000L)
        return OraRoma.aEpoch(prima.anno, prima.mese, prima.giorno, 18, 0).takeIf { it > adessoMs }
    }

    /** La pagina di Trenitalia con i treni garantiti durante gli scioperi (Infomobilità). */
    const val TRENI_GARANTITI = "https://www.trenitalia.com/it/informazioni/Infomobilita/notizie-infomobilita.html"

    /** Quanti scioperi cominciano nei prossimi 7 giorni. */
    fun scioperiInArrivo(scioperi: List<Sciopero>, adessoMs: Long): Int =
        Scioperi.prossimi(scioperi, adessoMs).count { s -> (s.inizioMs ?: Long.MAX_VALUE) < adessoMs + 7 * 86_400_000L }

    /**
     * [filtro]: 0 le tue linee, 1 la regione, 2 le stazioni preferite. «Nessun avviso» e «nessuno sciopero» si scrivono solo
     * se la fonte ha risposto ([rfi], [ministero]): senza rete non è una buona notizia.
     */
    fun pagina(
        avvisi: List<AvvisoRfi>, scioperi: List<Sciopero>, tratte: List<Tratta>, stazioni: List<Stazione>, filtro: Int, adessoMs: Long,
        rfi: StatoFonte, ministero: StatoFonte,
    ): PaginaAvvisi {
        fun vuoto(stato: StatoFonte, testo: Chiave) = Testi.t(
            when (stato) {
                StatoFonte.ATTESA -> Chiave.CARICAMENTO
                StatoFonte.ERRORE -> Chiave.AVVISI_ERRORE
                StatoFonte.LETTA -> testo
            },
        )
        val nessunAvviso = vuoto(rfi, Chiave.NESSUN_AVVISO)
        val sullaLinea = Lavori.perTratte(avvisi, tratte, adessoMs)
        val nelleStazioni = Lavori.perStazioni(avvisi, stazioni, adessoMs).filter { it !in sullaLinea }
        val regione = (sullaLinea + nelleStazioni).flatMap { it.regioni }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val diRegione = if (regione != null) avvisi.filter { a -> a.regioni.any { it.equals(regione, ignoreCase = true) } } else avvisi
        val gruppoScioperi = GruppoAvvisi(
            Testi.t(Chiave.GRUPPO_SCIOPERI),
            Scioperi.prossimi(scioperi, adessoMs).take(6).map { s ->
                AvvisoVista(
                    TipoAvviso.SCIOPERO, titolo(s),
                    listOfNotNull(Scioperi.periodo(s), s.testo.takeIf { it.isNotEmpty() }).joinToString(" · "),
                    Testi.t(Chiave.FONTE_MINISTERO), s.link ?: Scioperi.PAGINA,
                )
            },
            vuoto = vuoto(ministero, Chiave.NESSUN_SCIOPERO),
        )
        val gruppi = when (filtro) {
            0 -> listOf(
                GruppoAvvisi(Testi.t(Chiave.GRUPPO_LINEA), sullaLinea.map(::vista), vuoto = nessunAvviso),
                GruppoAvvisi(Testi.t(Chiave.GRUPPO_STAZIONI), nelleStazioni.map(::vista)),
                gruppoScioperi,
            ).filter { it.avvisi.isNotEmpty() || it.vuoto != null }
            1 -> listOf(GruppoAvvisi(Testi.t(Chiave.GRUPPO_REGIONE), diRegione.take(20).map(::vista), vuoto = nessunAvviso), gruppoScioperi)
            else -> listOf(
                GruppoAvvisi(
                    Testi.t(Chiave.GRUPPO_STAZIONI), Lavori.perStazioni(avvisi, stazioni, adessoMs).map(::vista), vuoto = nessunAvviso,
                ),
            )
        }
        return PaginaAvvisi(
            filtri = listOf(
                Testi.t(Chiave.FILTRO_MIE_LINEE), regione?.let { tuttaLaRegione(it) } ?: Testi.t(Chiave.FILTRO_REGIONE), Testi.t(Chiave.FILTRO_STAZIONI),
            ),
            gruppi = gruppi,
        )
    }
}

internal fun vista(a: AvvisoRfi): AvvisoVista {
    val parole = (a.titolo + " " + a.testo).lowercase()
    val guasto = listOf("guasto", "rallent", "interrott", "sospes", "ritard", "inconveniente", "soccorso").any { it in parole }
    return AvvisoVista(
        tipo = if (guasto) TipoAvviso.GUASTO else TipoAvviso.INFO,
        titolo = a.titoloBello,
        testo = a.testo,
        fonte = "RFI · " + a.data,
        link = a.link,
    )
}

/** Gli articoli italiani delle regioni, per «Tutto il Lazio», «Tutta la Lombardia», «Tutte le Marche». */
internal fun tuttaLaRegione(regione: String): String {
    val r = regione.trim().lowercase().replaceFirstChar { it.uppercase() }
    if (Testi.lingua.name != "IT") return r
    return when (r.lowercase()) {
        "lombardia", "liguria", "valle d'aosta", "toscana", "campania", "puglia", "basilicata", "calabria", "sicilia", "sardegna" -> "Tutta la $r"
        "marche" -> "Tutte le $r"
        "abruzzo", "umbria", "emilia-romagna", "emilia romagna" -> "Tutto l'$r".replace("Tutto l'Umbria", "Tutta l'Umbria").replace("Tutto l'Emilia", "Tutta l'Emilia")
        else -> "Tutto il $r"
    }
}
