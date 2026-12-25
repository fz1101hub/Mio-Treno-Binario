package it.miotreno.core.schermate

import it.miotreno.core.cambio.CambioOrario
import it.miotreno.core.cambio.CambioTreno
import it.miotreno.core.cambio.CambioTuoi
import it.miotreno.core.cambio.EsitoCambio
import it.miotreno.core.cambio.TuoTreno
import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.sveglia.ImpostazioniSveglia
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta

// «Cambio orario», uguale su Android e iPhone.

/** Una riga della tavola CambioOrario. */
data class RigaCambio(val etichetta: String, val treno: String, val esito: EsitoCambio, val testo: String) {
    /** «Uguale», «Cambia», «Sparito», «Da vedere». */
    val esitoTesto: String
        get() = Testi.t(
            when (esito) {
                EsitoCambio.UGUALE -> Chiave.ESITO_UGUALE
                EsitoCambio.CAMBIA -> Chiave.ESITO_CAMBIA
                EsitoCambio.SPARITO -> Chiave.ESITO_SPARITO
                EsitoCambio.NON_SI_SA -> Chiave.ESITO_DA_VEDERE
            },
        )
}

data class PaginaCambio(
    /** «Da domenica 13 dicembre». */
    val da: String,
    /** «Cambiano 2 dei tuoi treni», null mentre controlla. */
    val titolo: String?,
    val sotto: String?,
    /** Null mentre controlla. */
    val righe: List<RigaCambio>?,
    val pulsante: Boolean,
    /** Perché il pulsante non si può ancora usare, o null. */
    val notaPulsante: String?,
)

/** Una notifica già scritta, da mettere a [quandoMs]. */
data class AvvisoPronto(val quandoMs: Long, val titolo: String, val testo: String)

object CambioDeiTuoi {
    /** Il promemoria del prossimo cambio: due settimane prima, alle 18:30, quando gli orari nuovi di solito ci sono già. */
    fun promemoria(adessoMs: Long): AvvisoPronto {
        val anno = OraRoma.daEpoch(adessoMs).anno
        val cambi = listOf(CambioOrario.data(anno, 6), CambioOrario.data(anno, 12), CambioOrario.data(anno + 1, 6))
        val (cambio, quando) = cambi.map { c ->
            val d = OraRoma.daEpoch(c - GIORNI_PROMEMORIA * 86_400_000L + 3 * 3_600_000L)
            c to OraRoma.aEpoch(d.anno, d.mese, d.giorno, 18, 30)
        }.first { it.second > adessoMs }
        return AvvisoPronto(quando, Testi.t(Chiave.CAMBIO_NOTIFICA_TITOLO, Formati.giornoBreve(cambio)), Testi.t(Chiave.CAMBIO_NOTIFICA_TESTO))
    }

    private const val GIORNI_PROMEMORIA = 14L

    fun cambioMs(adessoMs: Long): Long = CambioOrario.inEvidenza(adessoMs) ?: CambioOrario.data(OraRoma.daEpoch(adessoMs).anno, 12)

    /** Il treno della sveglia e i preferiti delle tratte salvate. */
    fun treni(tratte: List<Tratta>, imp: ImpostazioniSveglia, preferiti: List<TrenoPreferito>): List<TuoTreno> = buildList {
        val prima = tratte.firstOrNull()
        val numero = imp.numero
        val partenza = imp.partenzaMinuti
        if (prima != null && numero != null && partenza != null) {
            add(TuoTreno("${prima.da.nomeBello} → ${prima.a.nomeBello}", numero, imp.sigla, partenza, prima, ritorno = false, sveglia = true))
        }
        for (t in preferiti) {
            if (t.numero == numero) continue
            val parti = t.partenza.split(':')
            val ore = parti.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
            val minuti = ore * 60 + (parti.getOrNull(1)?.trim()?.toIntOrNull() ?: 0)
            val (tratta, ritorno) = tratte.firstNotNullOfOrNull { tr ->
                when {
                    t.da?.codice == tr.da.codice && t.a?.codice == tr.a.codice -> tr to false
                    t.da?.codice == tr.a.codice && t.a?.codice == tr.da.codice -> tr to true
                    else -> null
                }
            } ?: continue
            val etichetta = if (ritorno) "${tratta.a.nomeBello} → ${tratta.da.nomeBello}" else "${tratta.da.nomeBello} → ${tratta.a.nomeBello}"
            add(TuoTreno(etichetta, t.numero, t.nome, minuti, tratta, ritorno))
        }
    }

    @Throws(Exception::class)
    suspend fun controlla(leFrecce: LeFrecce, treni: List<TuoTreno>, cambioMs: Long): CambioTuoi = CambioOrario.tuoi(leFrecce, treni, cambioMs)

    fun pagina(r: CambioTuoi?, treni: List<TuoTreno>, sveglia: String, controllatoMs: Long?, cambioMs: Long, adessoMs: Long): PaginaCambio {
        val attivoDa = cambioMs - 86_400_000L
        return PaginaCambio(
            da = Testi.t(Chiave.CAMBIO_DA, Formati.giornoEsteso(cambioMs, conAnno = false)),
            titolo = r?.let {
                when {
                    treni.isEmpty() -> null
                    !it.pronto -> Testi.t(Chiave.CAMBIO_NON_ANCORA)
                    it.cambiano == 1 -> Testi.t(Chiave.CAMBIA_UNO_TUOI)
                    it.cambiano > 1 -> Testi.t(Chiave.CAMBIANO_TUOI, it.cambiano.toString())
                    // «Restano uguali» solo se si è potuto controllarli tutti.
                    it.treni.any { t -> t.esito == EsitoCambio.NON_SI_SA } -> Testi.t(Chiave.CAMBIO_DA_VEDERE)
                    else -> Testi.t(Chiave.TUOI_UGUALI)
                }
            },
            sotto = when {
                r == null || !r.pronto -> null
                else -> controllatoMs?.let { Testi.t(Chiave.CAMBIO_CONTROLLATO, OraRoma.oraMinuti(it)) }
            },
            righe = r?.treni?.map { riga(it, sveglia) },
            pulsante = r != null && r.treni.any { it.esito == EsitoCambio.CAMBIA && it.nuovo != null },
            notaPulsante = if (adessoMs < attivoDa) Testi.t(Chiave.CAMBIO_PULSANTE_DAL, Formati.giornoEsteso(attivoDa, conAnno = false)) else null,
        )
    }

    private fun orario(minuti: Int): String = "${minuti / 60}:${(minuti % 60).toString().padStart(2, '0')}"

    private fun nomeTreno(nome: String): String =
        "${NomiTreni.lungo(nome.substringBeforeLast(' ', nome))} ${nome.substringAfterLast(' ', "")}".trim()

    /** La riga per un tuo treno. */
    fun riga(c: CambioTreno, sveglia: String?): RigaCambio {
        val t = c.tuo
        val n = c.nuovo
        val testo = when (c.esito) {
            EsitoCambio.UGUALE -> if (t.sveglia && sveglia != null) Testi.t(Chiave.CAMBIO_STESSO_SVEGLIA, sveglia) else Testi.t(Chiave.CAMBIO_STESSO)
            EsitoCambio.CAMBIA -> if (n != null && n.numero != t.numero) {
                Testi.t(Chiave.CAMBIO_DIVENTA, nomeTreno(n.treno), n.orario)
            } else {
                Testi.t(Chiave.CAMBIO_PARTE, n?.orario ?: "", orario(t.partenzaMinuti))
            }
            EsitoCambio.SPARITO -> Testi.t(Chiave.CAMBIO_SPARITO_TUO)
            EsitoCambio.NON_SI_SA -> Testi.t(Chiave.CAMBIO_NON_SI_SA)
        }
        return RigaCambio(t.etichetta, Testi.t(Chiave.SVEGLIA_TRENO, nomeTreno(t.nome), orario(t.partenzaMinuti)), c.esito, testo)
    }

    /** «Aggiorna sveglia e preferiti»: i treni che cambiano prendono il numero e l'orario nuovi. */
    fun aggiorna(dati: DatiUtente, r: CambioTuoi) {
        val preferiti = dati.treniPreferiti()
        val vecchi = mutableListOf<Int>()
        val nuovi = mutableListOf<TrenoPreferito>()
        for (c in r.treni) {
            if (c.esito != EsitoCambio.CAMBIA) continue
            val n = c.nuovo ?: continue
            val numero = n.numero ?: continue
            if (c.tuo.sveglia) dati.sveglia = dati.sveglia.copy(numero = numero, sigla = n.treno, partenzaMinuti = n.minuti)
            val vecchio = preferiti.firstOrNull { it.numero == c.tuo.numero } ?: continue
            vecchi += vecchio.numero
            nuovi += TrenoPreferito(numero, n.treno, n.orario, vecchio.da, vecchio.a)
        }
        // Prima si tolgono tutti e poi si aggiungono: il numero nuovo di uno può essere quello vecchio di un altro.
        (vecchi - nuovi.map { it.numero }.toSet()).forEach { dati.togliTrenoPreferito(it) }
        nuovi.forEach { dati.aggiungiTrenoPreferito(it) }
    }
}
