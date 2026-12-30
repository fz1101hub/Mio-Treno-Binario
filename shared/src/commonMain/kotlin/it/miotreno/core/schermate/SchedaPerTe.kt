package it.miotreno.core.schermate

import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.cambio.CambioOrario
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.fonti.Lavori
import it.miotreno.core.fonti.SaluteFonti
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.funzioni.GruppoFunzioni
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.viaggi.Statistiche
import it.miotreno.core.viaggi.Viaggio

// «Per te», Funzioni e Fonti dei dati, uguali su Android e iPhone.

/** Una voce di «Per te»; ogni piattaforma sceglie l'icona dalla [chiave]. */
data class VocePerTe(val chiave: String, val titolo: String, val sotto: String?)

object PerTe {
    const val STAZIONE = "stazione:"
    const val TRATTA = "tratta:"
    const val PREFERITI = "preferiti"
    const val SEGUITO = "seguito"
    const val MATTINO = "mattino"
    const val PUNTUALITA = "puntualita"
    const val MESE = "mese"
    const val ANNO = "anno"
    const val LAVORI = "lavori"
    const val CAMBIO = "cambio"
    const val ACCESSIBILITA = "accessibilita"
    const val ORARI = "orari"
    const val IMPOSTAZIONI = "impostazioni"
    const val AGENDA = "agenda"
    const val ALTRE_FERROVIE = "altreFerrovie"
    const val GITA = "gita"

    /** Oltre questi minuti a piedi non si scrive (la stazione è lontana da dove sei adesso). */
    const val MASSIMO_A_PIEDI = 45

    fun tratte(tratte: List<Tratta>): List<VocePerTe> =
        tratte.map { t -> VocePerTe(TRATTA + t.id, t.nomeBreve, Testi.t(Chiave.TRATTA_GIRA_SOLA)) }

    /** «Il mio viaggio»: le voci fisse e quelle delle funzioni accese. */
    fun viaggio(
        dati: DatiUtente, tratte: List<Tratta>, viaggi: List<Viaggio>, orariSalvati: Int, avvisi: List<AvvisoRfi>?, adessoMs: Long,
    ): List<VocePerTe> = buildList {
        add(VocePerTe(PREFERITI, Testi.t(Chiave.TRENI_PREFERITI), Testi.t(Chiave.TRENI_PREFERITI_SOTTO, dati.treniPreferiti().size.toString())))
        add(VocePerTe(SEGUITO, Testi.t(Chiave.PROMEMORIA_AVVISI), sottoSeguito(dati, adessoMs)))
        if (dati.attiva(Funzione.RIEPILOGO)) add(VocePerTe(MATTINO, Testi.t(Chiave.RIEPILOGO_MATTINO), Testi.t(Chiave.RIEPILOGO_OGNI)))
        if (tratte.isNotEmpty()) add(VocePerTe(PUNTUALITA, Testi.t(Chiave.PUNTUALITA_TRATTE), Testi.t(Chiave.PUNTUALITA_VOCE)))
        if (dati.attiva(Funzione.MESE)) {
            val (anno, mese) = Numeri.meseDaRaccontare(viaggi, adessoMs)
            val r = Statistiche.mese(viaggi, anno, mese)
            val nome = Formati.nomeMese(mese)
            add(
                VocePerTe(
                    MESE, Testi.t(Chiave.MESE_IN_TRENO, nome),
                    if (r.viaggi == 0) null
                    else Testi.t(Chiave.MESE_SOTTO, nome.replaceFirstChar { it.uppercase() }, r.viaggi.toString(), r.minutiPersi.toString()),
                ),
            )
        }
        if (dati.attiva(Funzione.ANNO)) {
            val anno = Numeri.annoDaRaccontare(viaggi, adessoMs)
            val r = Statistiche.anno(viaggi, anno)
            add(
                VocePerTe(
                    ANNO, Testi.t(Chiave.ANNO_IN_TRENO, anno.toString()),
                    if (r.viaggi > 0) Testi.t(Chiave.ANNO_SOTTO, r.viaggi.toString()) else null,
                ),
            )
        }
        if (dati.attiva(Funzione.LAVORI) && tratte.isNotEmpty()) {
            val sotto = avvisi?.let { Lavori.regionali(it, tratte, adessoMs).second }
                ?.let { v -> Testi.t(Chiave.LAVORI_VOCE, v.size.toString(), v.count { it.tocca }.toString()) }
            add(VocePerTe(LAVORI, Testi.t(Chiave.LAVORI_SCHERMATA), sotto))
        }
        val cambio = if (dati.attiva(Funzione.CAMBIO_ORARIO)) CambioOrario.inEvidenza(adessoMs) else null
        if (cambio != null && tratte.isNotEmpty()) {
            add(VocePerTe(CAMBIO, Testi.t(Chiave.CAMBIO_TITOLO, Formati.giornoBreve(cambio)), null))
        }
        if (dati.attiva(Funzione.SALA_BLU)) add(VocePerTe(ACCESSIBILITA, Testi.t(Chiave.SALA_BLU_TITOLO), Testi.t(Chiave.SALA_BLU_LINK)))
        add(VocePerTe(AGENDA, Testi.t(Chiave.AGENDA_TITOLO), SchedaAgenda.sotto(dati.viaggiInProgramma(adessoMs), adessoMs)))
        add(VocePerTe(GITA, Testi.t(Chiave.GITA_TITOLO), Testi.t(Chiave.GITA_SOTTO)))
        add(VocePerTe(ORARI, Testi.t(Chiave.ORARI_SALVATI), Testi.t(Chiave.ORARI_SALVATI_SOTTO, orariSalvati.toString())))
        add(VocePerTe(ALTRE_FERROVIE, Testi.t(Chiave.ALTRE_FERROVIE), Testi.t(Chiave.ALTRE_FERROVIE_NOTA)))
        add(VocePerTe(IMPOSTAZIONI, Testi.t(Chiave.SCHEDA_IMPOSTAZIONI), Testi.t(Chiave.IMPOSTAZIONI_SOTTO)))
    }

    private fun sottoSeguito(dati: DatiUtente, adessoMs: Long): String {
        // Appena arrivati la riga porta ancora al viaggio: com'è andato, e dov'era l'uscita.
        val seguito = dati.trenoSeguito(adessoMs) ?: return dati.appenaFinito(adessoMs)?.let { Testi.t(Chiave.APPENA_ARRIVATO, it.sigla) } ?: Testi.t(Chiave.NESSUN_SEGUITO_PER_TE)
        val o = seguito.opzioni
        val accese = listOfNotNull(
            Testi.t(Chiave.SEG_PRIMA).takeIf { o.primaDellaPartenza },
            Testi.t(Chiave.SEG_USCIRE).takeIf { o.uscire },
            Testi.t(Chiave.SEG_ARRIVO).takeIf { o.arrivoA },
            Testi.t(Chiave.SEG_RITARDO).takeIf { o.ritardo },
        ).take(2)
        return Testi.t(Chiave.UN_TRENO_SEGUITO, accese.joinToString(", ").ifEmpty { seguito.sigla })
    }
}

/** Le funzioni facoltative, com'è fatta la schermata Funzioni. */
object PaginaFunzioni {
    /** Le funzioni che si toccano solo da questo dispositivo (usano permessi o servizi del telefono). */
    val SOLO_QUI = setOf(
        Funzione.SVEGLIA, Funzione.ULTIMO, Funzione.STAZIONE, Funzione.CALENDARIO, Funzione.BIGLIETTO, Funzione.CONVALIDA,
        Funzione.STIMA, Funzione.VISTA_SEMPLICE,
    )

    /** Funzioni che mandano notifiche: chiedono il permesso quando si accendono. */
    val CON_NOTIFICHE = setOf(Funzione.RIEPILOGO, Funzione.SVEGLIA, Funzione.LAVORI)

    /** Funzioni con una schermata da vedere («Vedi com'è»). */
    val CON_SCHERMATA = setOf(
        Funzione.RIEPILOGO, Funzione.BONUS, Funzione.SPESE, Funzione.NOTA_SPESE, Funzione.MESE, Funzione.ANNO, Funzione.LAVORI,
        Funzione.CAMBIO_ORARIO, Funzione.SALA_BLU,
    )

    /** Le funzioni che lavorano su una tratta salvata: senza, non fanno niente. */
    private val CON_TRATTA = setOf(
        Funzione.RIEPILOGO, Funzione.VISTA_SEMPLICE, Funzione.ULTIMO, Funzione.LAVORI, Funzione.PIANO_B, Funzione.CAMBIO_ORARIO, Funzione.SVEGLIA,
    )

    fun vuoleTratta(f: Funzione): Boolean = f in CON_TRATTA
    fun soloQui(f: Funzione): Boolean = f in SOLO_QUI
    fun conNotifiche(f: Funzione): Boolean = f in CON_NOTIFICHE
    fun conSchermata(f: Funzione): Boolean = f in CON_SCHERMATA

    fun funzioni(g: GruppoFunzioni): List<Funzione> = Funzione.perGruppo(g)

    /** «6:45 nei giorni feriali · per il Regionale 3214», o null con la funzione spenta. */
    fun sveglia(dati: DatiUtente): String? {
        if (!dati.attiva(Funzione.SVEGLIA)) return null
        if (!dati.svegliaConfermata) return Testi.t(Chiave.SVEGLIA_SCEGLI_ORA)
        val s = dati.sveglia
        return listOfNotNull(
            if (s.giorni == "12345") Testi.t(Chiave.SVEGLIA_FERIALI, s.orario) else s.orario,
            s.treno?.let { Testi.t(Chiave.SVEGLIA_PER, it) },
        ).joinToString(" · ")
    }
}

/** Una fonte dei dati: nome, a cosa serve e se ha risposto l'ultima volta ([risponde] null: non si è ancora chiesto). */
data class FonteDati(val nome: String, val nota: String, val risponde: Boolean? = null, val link: String? = null) {
    /** «attiva» o «non risponde»; null se non si sa. */
    val stato: String? get() = risponde?.let { Testi.t(if (it) Chiave.ATTIVA else Chiave.FONTE_NON_RISPONDE) }
}

object Fonti {
    /** La pagina di ogni fonte: chi legge deve poter controllare. */
    private val PAGINE = mapOf(
        "ViaggiaTreno" to "https://www.viaggiatreno.it",
        "lefrecce.it" to "https://www.lefrecce.it",
        "Orario ufficiale (NAP CCISS)" to "https://www.cciss.it/nap/mmtis/public",
        "Italo in Viaggio" to "https://italoinviaggio.italotreno.com",
        "RFI Infomobilità" to "https://www.rfi.it/it/news-e-media/infomobilita.html",
        "RFI Monitor Arrivi e Partenze" to "https://iechub.rfi.it/ArriviPartenze",
        "RFI Accessibilità" to "https://www.rfi.it/it/stazioni/pagine-stazioni/accessibilita.html",
        "Ministero dei Trasporti" to "https://scioperi.mit.gov.it",
        "Statistiche Binario" to "https://github.com/fz1101hub/binario",
        "Open-Meteo" to "https://open-meteo.com",
        "transport.opendata.ch" to "https://transport.opendata.ch",
        "SNCF, Trenitalia France" to "https://transport.data.gouv.fr",
        "OpenStreetMap, Wikidata, Copernicus" to "https://www.openstreetmap.org/copyright",
    )

    /** Come finisce in citta.json l'attribuzione di un'azienda presa dal National Access Point. */
    private const val DAL_NAP = " (NAP CCISS)"

    /** Le fonti che Mio Treno usa davvero; [dataOrario] è il giorno dell'orario sul telefono in uso. */
    fun elenco(dataOrario: String?): List<FonteDati> = listOf(
        "ViaggiaTreno" to Chiave.FONTE_VIAGGIA_TRENO,
        "lefrecce.it" to Chiave.FONTE_LEFRECCE,
        "Orario ufficiale (NAP CCISS)" to Chiave.FONTE_ORARIO_UFFICIALE,
        "Ferrovie regionali" to Chiave.FONTE_FERROVIE_REGIONALI,
        "Italo in Viaggio" to Chiave.FONTE_ITALO,
        "RFI Infomobilità" to Chiave.FONTE_RFI,
        "RFI Monitor Arrivi e Partenze" to Chiave.FONTE_MONITOR_RFI,
        "RFI Accessibilità" to Chiave.FONTE_ACCESSIBILITA_RFI,
        "Ministero dei Trasporti" to Chiave.FONTE_SCIOPERI,
        "Statistiche Binario" to Chiave.FONTE_BINARIO,
        "Open-Meteo" to Chiave.FONTE_METEO,
        "transport.opendata.ch" to Chiave.FONTE_SVIZZERA,
        "SNCF, Trenitalia France" to Chiave.FONTE_FRANCIA,
        "OpenStreetMap, Wikidata, Copernicus" to Chiave.FONTE_FINESTRINO,
    ).map { (nome, nota) ->
        val aggiornato = dataOrario?.takeIf { nota == Chiave.FONTE_ORARIO_UFFICIALE }?.let { " · " + Testi.t(Chiave.ORARIO_AGGIORNATO_IL, it) }
        val manca = Testi.t(Chiave.ORARIO_SENZA_TPER).takeIf { nota == Chiave.FONTE_ORARIO_UFFICIALE && ProssimiTreni.calcolo?.orario?.incompleto == true }
        FonteDati(nome, listOfNotNull(Testi.t(nota) + aggiornato.orEmpty(), manca).joinToString("\n"), SaluteFonti.risponde(nome), PAGINE[nome])
    }.let { altre ->
        // Le aziende di trasporto delle città che l'app ha davvero, subito dopo le ferrovie.
        val reti = PortaAPorta.reti
        val aziende = reti?.citta.orEmpty().flatMap { it.attribuzioni }.distinct()
        // Quelle del punto di accesso nazionale sono tante: la fonte si scrive una volta sola.
        val (nap, dirette) = aziende.partition { it.endsWith(DAL_NAP) }
        val chi = dirette + nap.takeIf { it.isNotEmpty() }?.let { l -> "National Access Point CCISS: " + l.joinToString(", ") { it.removeSuffix(DAL_NAP) } }.let(::listOfNotNull)
        // Dove l'orario non c'è o è a metà si dice: chi non vede il suo bus deve sapere perché.
        val nota = listOfNotNull(
            Testi.t(Chiave.FONTE_CITTA_NOTA, reti?.citta.orEmpty().size.toString(), chi.joinToString("; ")),
            Testi.t(Chiave.FONTE_CITTA_DIRETTA).takeIf { reti?.citta.orEmpty().any { it.vivo != null } },
            reti?.citta.orEmpty().filter { it.parziale }.takeIf { it.isNotEmpty() }?.let { l -> Testi.t(Chiave.CITTA_PARZIALI, l.joinToString(", ") { it.nome }) },
            reti?.mancano.orEmpty().takeIf { it.isNotEmpty() }?.let { Testi.t(Chiave.CITTA_MANCANO, it.joinToString(", ")) },
        ).joinToString("\n")
        if (aziende.isEmpty()) altre else altre.take(4) + FonteDati(Testi.t(Chiave.FONTE_CITTA), nota) +
            FonteDati(Testi.t(Chiave.INDIRIZZI), Testi.t(Chiave.FONTE_INDIRIZZI)) + altre.drop(4)
    }
}
