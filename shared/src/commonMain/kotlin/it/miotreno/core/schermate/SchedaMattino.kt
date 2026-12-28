package it.miotreno.core.schermate

import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.fonti.Lavori
import it.miotreno.core.fonti.PrevisioneMeteo
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.regole.Indennizzo
import it.miotreno.core.regole.IndennizzoTreno
import it.miotreno.core.puntualita.PuntualitaFermata
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.partenzaPrevista
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.viaggi.Viaggio

// «Il tuo mattino», uguale su Android e iPhone.

data class MeteoVista(val titolo: String, val sotto: String, val pioggia: Boolean)

/** «Quando uscire»: il treno da prendere e quanto manca. */
data class UscitaVista(
    /** «Esci tra», «Parte tra» o «Esci adesso». */
    val etichetta: String,
    /** «15 min», null con «Esci adesso». */
    val minuti: String?,
    val sotto: String,
    /** «Regionale 3214 delle 8:12». */
    val treno: String,
    val binario: String?,
    val binarioPrima: String?,
    val statoBinario: StatoBinario,
    val ritardo: Int?,
    val storico: Boolean,
    val nota: String?,
)

data class SeLoPerdiVista(
    val ora: String,
    val testo: String,
    val binario: String?,
    val statoBinario: StatoBinario,
    val ritardo: Int?,
    val storico: Boolean,
    /** Le due parti di [testo], per chi le mostra su righe diverse. */
    val treno: String = testo,
    val esci: String? = null,
)

data class AvvisoMattino(val titolo: String, val testo: String, val sciopero: Boolean)

data class IndennizzoVista(val percentuale: String, val testo: String, val link: String)

data class TestataMattino(val ora: String, val saluto: String, val sottotitolo: String)

/** Il treno da prendere ([primo]), con la sua scheda, e quello dopo. */
data class VistaDelMattino(val primo: ProssimoTreno?, val uscita: UscitaVista?, val seLoPerdi: SeLoPerdiVista?, val dopo: ProssimoTreno? = null)

object Mattino {
    private const val MINUTO = 60_000L
    private const val GIORNO = 86_400_000L

    private fun partenza(t: ProssimoTreno) = partenzaPrevista(t.soluzione.partenzaMs, t.ritardo)

    private fun nomeTreno(t: ProssimoTreno): String {
        val tappa = t.soluzione.tratte.firstOrNull() ?: return ""
        return "${tappa.categoria.ifBlank { NomiTreni.lungo(tappa.sigla) }} ${tappa.numero ?: ""}".trim()
    }

    private fun statoBinario(t: ProssimoTreno) = when {
        t.binarioPrima != null -> StatoBinario.CAMBIATO
        t.binarioConfermato -> StatoBinario.CONFERMATO
        else -> StatoBinario.PREVISTO
    }

    /** Il treno da prendere è il primo che si fa ancora in tempo a prendere uscendo adesso. */
    fun vista(tratta: Tratta?, treni: List<ProssimoTreno>, diSolito: Map<Int, PuntualitaFermata>, piedi: Int?, adessoMs: Long): VistaDelMattino {
        if (tratta == null) return VistaDelMattino(null, null, null)
        val camminata = piedi ?: 0
        val validi = treni.filter { !it.soppresso }
        val iPrimo = validi.indexOfFirst { partenza(it) - camminata * MINUTO >= adessoMs - MINUTO }
        val primo = validi.getOrNull(iPrimo)
        val dopo = if (iPrimo < 0) null else validi.getOrNull(iPrimo + 1)
        fun giorni(t: ProssimoTreno) = t.soluzione.tratte.firstOrNull()?.numero?.let { diSolito[it] }
        fun solito(t: ProssimoTreno) = giorni(t)?.ritardoSolito

        val uscita = primo?.let { t ->
            val parte = partenza(t)
            val esci = parte - camminata * MINUTO
            val mancano = ((esci - adessoMs + MINUTO - 1) / MINUTO).toInt()
            UscitaVista(
                etichetta = when {
                    piedi == null -> Testi.t(Chiave.PARTE_TRA_MINUTI)
                    mancano <= 0 -> Testi.t(Chiave.ESCI_ADESSO)
                    else -> Testi.t(Chiave.ESCI_TRA)
                },
                minuti = if (piedi != null && mancano <= 0) null else (if (mancano >= 100) Formati.durata(mancano) else Testi.t(Chiave.MINUTI_BREVE, mancano.coerceAtLeast(0).toString())),
                sotto = if (piedi != null) {
                    Testi.t(Chiave.ESCI_ALLE_PIEDI, OraRoma.oraMinuti(esci), camminata.toString())
                } else {
                    Testi.t(Chiave.SENZA_POSIZIONE_USCIRE, OraRoma.oraMinuti(parte))
                },
                treno = listOfNotNull(
                    Testi.t(Chiave.TRENO_DELLE, nomeTreno(t), t.soluzione.partenza), giorni(t)?.diSolitoAlBinario?.breve.takeIf { t.binario == null },
                ).joinToString(" · "),
                binario = t.binario,
                binarioPrima = t.binarioPrima,
                statoBinario = statoBinario(t),
                ritardo = t.ritardo ?: solito(t),
                storico = t.ritardo == null && solito(t) != null,
                nota = t.ritardo?.let { Testi.t(Chiave.PARTE_ALLE, OraRoma.oraMinuti(parte)) },
            )
        }
        val seLoPerdi = dopo?.let { t ->
            val esci = partenza(t) - camminata * MINUTO
            SeLoPerdiVista(
                ora = t.soluzione.partenza,
                testo = if (piedi != null) Testi.t(Chiave.ESCI_ALLE, nomeTreno(t), OraRoma.oraMinuti(esci)) else nomeTreno(t),
                binario = t.binario,
                statoBinario = statoBinario(t),
                ritardo = t.ritardo ?: solito(t),
                storico = t.ritardo == null && solito(t) != null,
                treno = nomeTreno(t),
                esci = if (piedi != null) Testi.t(Chiave.ESCI_ALLE_ORA, OraRoma.oraMinuti(esci)) else null,
            )
        }
        return VistaDelMattino(primo, uscita, seLoPerdi, dopo)
    }

    /** «Buongiorno», «Martedì 1 dicembre · andata: Casa → Lavoro»; [base] è la tratta com'è salvata. */
    fun testata(base: Tratta?, mostrata: Tratta?, adessoMs: Long): TestataMattino {
        val d = OraRoma.daEpoch(adessoMs)
        val oggi = Formati.giornoEsteso(adessoMs, conAnno = false).replaceFirstChar { it.uppercase() }
        val andata = base != null && mostrata?.da?.codice == base.da.codice
        return TestataMattino(
            ora = "${d.ora.toString().padStart(2, '0')}:${d.minuto.toString().padStart(2, '0')}",
            saluto = Testi.t(if (d.ora < 12) Chiave.BUONGIORNO else if (d.ora < 18) Chiave.BUON_POMERIGGIO else Chiave.BUONASERA),
            sottotitolo = if (mostrata == null) oggi else Testi.t(
                Chiave.DATA_VERSO, oggi, Testi.t(if (andata) Chiave.ANDATA_MINUSCOLO else Chiave.RITORNO_MINUSCOLO),
                mostrata.nomeBreve,
            ),
        )
    }

    fun meteo(tratta: Tratta, m: PrevisioneMeteo): MeteoVista {
        val nome = tratta.da.nomeBello
        val gradi = m.temperatura?.toString() ?: "–"
        return m.pioggiaDaMs?.let {
            MeteoVista(Testi.t(Chiave.METEO_PIOGGIA, nome, gradi, OraRoma.oraMinuti(it)), Testi.t(Chiave.PORTA_OMBRELLO), pioggia = true)
        } ?: MeteoVista(Testi.t(Chiave.METEO_ASCIUTTO, nome, gradi), Testi.t(Chiave.METEO_FINO_ALLE, OraRoma.oraMinuti(m.finoMs)), pioggia = false)
    }

    /** Il primo avviso di RFI che tocca la tratta. */
    fun avvisoLinea(avvisi: List<AvvisoRfi>, tratta: Tratta, adessoMs: Long): AvvisoMattino? =
        Lavori.perTratte(avvisi.distinctBy { it.link }, listOf(tratta), adessoMs).firstOrNull()?.let {
            AvvisoMattino(it.titoloBello, it.testo.lineSequence().firstOrNull { r -> r.isNotBlank() }?.trim() ?: "", sciopero = false)
        }

    /** Lo sciopero dei prossimi sette giorni. */
    fun sciopero(scioperi: List<Sciopero>, adessoMs: Long): AvvisoMattino? =
        Scioperi.prossimi(scioperi, adessoMs).firstOrNull { (it.inizioMs ?: Long.MAX_VALUE) < adessoMs + 7 * GIORNO }?.let { s ->
            AvvisoMattino(Avvisi.titolo(s), listOfNotNull(Scioperi.periodo(s), s.testo.takeIf { it.isNotEmpty() }).joinToString(" · "), sciopero = true)
        }

    /** Un viaggio degli ultimi tre giorni arrivato abbastanza tardi da avere un indennizzo. */
    fun indennizzo(viaggi: List<Viaggio>, adessoMs: Long): IndennizzoVista? = viaggi.firstOrNull { v ->
        v.partenzaMs > adessoMs - 3 * GIORNO && Ritardi.conIndennizzo(v)
    }?.let { v ->
        val quando = when {
            OraRoma.stessoGiorno(v.partenzaMs, adessoMs) -> Testi.t(Chiave.DI_OGGI)
            OraRoma.stessoGiorno(v.partenzaMs, adessoMs - GIORNO) -> Testi.t(Chiave.DI_IERI)
            else -> Testi.t(Chiave.DEL_GIORNO, Formati.giornoBreve(v.partenzaMs))
        }
        val nome = "${NomiTreni.lungo(v.categoria)} ${v.sigla.substringAfterLast(' ')}".trim()
        IndennizzoVista(
            "${Indennizzo.percentuale(v.ritardo, v.categoria)}%",
            Testi.t(Chiave.INDENNIZZO_ARRIVATO, nome, quando, v.ritardo.toString()),
            IndennizzoTreno.link(v.categoria),
        )
    }

    /** «Avvisami quando uscire»: il foglio Segui del treno da prendere. */
    fun richiesta(t: ProssimoTreno, tratta: Tratta?, a: Andamento): RichiestaSegui {
        val tappa = t.soluzione.tratte.first()
        val scendi = a.fermate.firstOrNull { NomiStazioni.bello(it.nome) == NomiStazioni.bello(tappa.destinazione) }?.codice
        return RichiestaSegui(
            titolo = Testi.t(Chiave.SEGUI_IL_TRENO, nomeTreno(t)),
            sottotitolo = "${NomiStazioni.bello(tappa.origine)} ${tappa.partenza} → ${NomiStazioni.bello(tappa.destinazione)} ${tappa.arrivo}",
            andamento = a,
            sali = t.codiceStazione ?: tratta?.da?.codice,
            scendi = scendi,
            attesoA = scendi,
        )
    }
}
