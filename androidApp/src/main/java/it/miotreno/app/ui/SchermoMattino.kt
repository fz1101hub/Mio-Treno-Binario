package it.miotreno.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.fonti.Lavori
import it.miotreno.core.fonti.Scioperi
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.regole.Indennizzo
import it.miotreno.core.regole.IndennizzoTreno
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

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
)

data class AvvisoMattino(val titolo: String, val testo: String, val sciopero: Boolean)

data class IndennizzoVista(val percentuale: String, val testo: String, val link: String)

class AzioniMattino(
    val onIndietro: () -> Unit = {},
    val onAvvisami: () -> Unit = {},
    val onSeLoPerdi: () -> Unit = {},
    val onAvviso: () -> Unit = {},
    val onIndennizzo: () -> Unit = {},
)

/** «Il tuo mattino» come nella tavola M3-Riepilogo. */
@Composable
fun ContenutoMattino(
    ora: String,
    saluto: String,
    sottotitolo: String,
    meteo: MeteoVista?,
    uscita: UscitaVista?,
    seLoPerdi: SeLoPerdiVista?,
    avvisi: List<AvvisoMattino>,
    indennizzo: IndennizzoVista?,
    caricamento: Boolean,
    azioni: AzioniMattino,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PulsanteIcona(Icone.Indietro, Testi.t(Chiave.INDIETRO), azioni.onIndietro, tinta = p.testo)
            Text(Testi.t(Chiave.IL_TUO_MATTINO), style = stile(20, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f))
            Text(ora, style = stile(15, FontWeight.Medium, p.testo2, cifreUguali = true))
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(saluto, style = stile(26, FontWeight.Bold, p.testo))
                TestoTratta(sottotitolo, stile(14, colore = p.testo2), righe = 2)
            }
            if (meteo != null) {
                Row(
                    Modifier.fillMaxWidth().background(p.barra, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(40.dp).background(p.tonale, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (meteo.pioggia) Icone.Ombrello else Icone.Sole, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(22.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(meteo.titolo, style = stile(15, FontWeight.Medium, p.testo))
                        Text(meteo.sotto, style = stile(13, colore = p.testo2))
                    }
                }
            }
            if (uscita != null) SchedaUscita(uscita, azioni.onAvvisami) else if (caricamento) Attesa()
            if (seLoPerdi != null) SchedaSeLoPerdi(seLoPerdi, azioni.onSeLoPerdi)
            avvisi.forEach { a ->
                val forma = RoundedCornerShape(16.dp)
                Row(
                    Modifier.fillMaxWidth().clip(forma)
                        .background(if (a.sciopero) p.superficie else p.avvisoSfondo)
                        .border(1.dp, if (a.sciopero) p.divisore else p.avvisoBordo, forma)
                        .clickable(role = Role.Button, onClick = azioni.onAvviso)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icone.Allarme, contentDescription = null, tint = if (a.sciopero) p.errore else p.avviso, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(a.titolo, style = stile(14, FontWeight.Bold, if (a.sciopero) p.testo else p.avviso))
                        Text(a.testo, style = stile(13, colore = if (a.sciopero) p.testo2 else p.testo))
                    }
                }
            }
            if (indennizzo != null) {
                val forma = RoundedCornerShape(16.dp)
                Row(
                    Modifier.fillMaxWidth().clip(forma).background(p.reggeSfondo).border(1.dp, p.reggeBordo, forma)
                        .clickable(role = Role.Button, onClick = azioni.onIndennizzo)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.height(26.dp).border(2.dp, p.suTonale, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(indennizzo.percentuale, style = stile(13, FontWeight.Bold, p.suTonale))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(Testi.t(Chiave.INDENNIZZO_DA_CHIEDERE), style = stile(14, FontWeight.Bold, p.suTonale))
                        Text(indennizzo.testo, style = stile(13, colore = p.testo))
                    }
                }
            }
        }
    }
}

@Composable
private fun SchedaUscita(u: UscitaVista, onAvvisami: () -> Unit) {
    val p = colori
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).scheda(p, 20.dp)) {
        Column(Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(Testi.t(Chiave.QUANDO_USCIRE), style = stile(14, FontWeight.Medium, p.testo2))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(u.etichetta, style = stile(15, colore = p.testo), modifier = Modifier.padding(bottom = 7.dp))
                if (u.minuti != null) Text(u.minuti, style = stile(40, FontWeight.Bold, p.testo, cifreUguali = true).copy(lineHeight = 44.sp))
            }
            Text(u.sotto, style = stile(14, colore = p.testo2))
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(p.divisore))
            Text(u.treno, style = stile(15, FontWeight.Medium, p.testo))
            if (u.binario != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(Testi.t(Chiave.BINARIO_PAROLA), style = stile(14, colore = p.testo2))
                    RiquadroBinarioPiccolo(u.binario, u.statoBinario, u.binarioPrima)
                }
            }
            Row(
                Modifier.padding(top = 6.dp).height(40.dp).clip(RoundedCornerShape(20.dp)).background(p.tonale)
                    .clickable(role = Role.Button, onClick = onAvvisami).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icone.Campanella, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
                Text(Testi.t(Chiave.AVVISAMI_USCIRE), style = stile(14, FontWeight.Medium, p.suTonale))
            }
        }
        DivisoreTratteggiato(14.dp)
        val r = u.ritardo
        ColonnaRitardo(
            Testi.t(if (u.storico) Chiave.VOCE_DI_SOLITO else Chiave.VOCE_RITARDO),
            if (r != null) numeroRitardo(r) else "–",
            if (r != null) coloreRitardo(p, r, u.storico) else p.testo2,
            larghezza = 92.dp, dimensione = 32, nota = u.nota,
        )
    }
}

@Composable
private fun SchedaSeLoPerdi(s: SeLoPerdiVista, onClick: () -> Unit) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).height(IntrinsicSize.Min).scheda(p, 16.dp)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(
            Modifier.weight(1f).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Text(Testi.t(Chiave.SE_LO_PERDI), style = stile(12, colore = p.testo2))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.ora, style = stile(17, FontWeight.Bold, p.testo, cifreUguali = true))
                Text(s.testo, style = stile(14, colore = p.testo), modifier = Modifier.weight(1f))
                if (s.binario != null) RiquadroBinarioPiccolo(s.binario, s.statoBinario)
            }
        }
        DivisoreTratteggiato(10.dp)
        val r = s.ritardo
        ColonnaRitardo(
            Testi.t(if (s.storico) Chiave.VOCE_DI_SOLITO else Chiave.VOCE_RITARDO),
            if (r != null) numeroRitardo(r) else "–",
            if (r != null) coloreRitardo(p, r, s.storico) else p.testo2,
            dimensione = 22,
        )
    }
}

/**
 * Il tuo mattino collegato ai dati: il prossimo treno della tratta del momento, il tempo a piedi dalla posizione,
 * il meteo della stazione (Open-Meteo), gli avvisi della linea, lo sciopero in arrivo e un indennizzo da chiedere.
 */
@Composable
fun SchermataMattino(
    app: MioTrenoApp,
    trattaId: String?,
    onIndietro: () -> Unit,
    onPartenze: () -> Unit,
    onAvvisi: () -> Unit,
    onAnteprima: (it.miotreno.core.seguito.TrenoSeguito) -> Unit,
) {
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    val scioperi by app.scioperi.collectAsStateWithLifecycle()
    val tratte = remember { app.dati.tratte() }
    val adesso = remember { adessoMs() }
    val base = tratte.firstOrNull { it.id == trattaId } ?: tratte.firstOrNull()
    val tratta = base?.versoDelMomento(adesso, app.dati.ritornoDalle13)
    var treni by remember { mutableStateOf<List<ProssimoTreno>>(emptyList()) }
    var diSolito by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var piedi by remember { mutableStateOf<Int?>(null) }
    var meteo by remember { mutableStateOf<MeteoVista?>(null) }
    var lineaAvviso by remember { mutableStateOf<AvvisoMattino?>(null) }
    var caricamento by remember { mutableStateOf(true) }
    var richiesta by remember { mutableStateOf<RichiestaSegui?>(null) }

    LaunchedEffect(tratta?.id) {
        if (tratta == null) {
            caricamento = false
            return@LaunchedEffect
        }
        app.aggiornaScioperi()
        coroutineScope {
            val posizione = async { if (PosizioneTelefono.permesso(contesto)) PosizioneTelefono.attuale(contesto) else null }
            val stazione = async { runCatching { app.viaggiaTreno.posizioneStazione(tratta.da.codice) }.getOrNull() }
            launch {
                try {
                    treni = ProssimiTreni.cerca(app.leFrecce, app.viaggiaTreno, tratta, 4)
                    val statistiche = app.puntualita()
                    diSolito = if (statistiche == null) emptyMap() else treni.mapNotNull { t ->
                        val numero = t.soluzione.tratte.firstOrNull()?.numero ?: return@mapNotNull null
                        statistiche.fermata(numero, t.codiceStazione ?: tratta.da.codice)?.let { numero to it.second.ritardoSolito }
                    }.toMap()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Senza rete restano meteo e avvisi.
                }
                caricamento = false
            }
            launch {
                val avvisi = try {
                    app.avvisiRfi.aggiornamenti() + app.avvisiRfi.avvisi()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                lineaAvviso = Lavori.perTratte(avvisi.distinctBy { it.link }, listOf(tratta), adessoMs()).firstOrNull()?.let {
                    AvvisoMattino(it.titoloBello, it.testo.lineSequence().firstOrNull { r -> r.isNotBlank() }?.trim() ?: "", sciopero = false)
                }
            }
            val st = stazione.await()
            val tu = posizione.await()
            if (st != null && tu != null) piedi = minutiAPiedi(tu, st, app.dati.preferenzeViaggio.passo.metriAlMinuto)
            if (st != null && app.dati.meteoRiepilogo) {
                try {
                    val m = app.meteo.previsione(st, adessoMs())
                    val nome = tratta.da.nomeBello
                    val gradi = m.temperatura?.toString() ?: "–"
                    meteo = m.pioggiaDaMs?.let {
                        MeteoVista(Testi.t(Chiave.METEO_PIOGGIA, nome, gradi, OraRoma.oraMinuti(it)), Testi.t(Chiave.PORTA_OMBRELLO), pioggia = true)
                    } ?: MeteoVista(Testi.t(Chiave.METEO_ASCIUTTO, nome, gradi), Testi.t(Chiave.METEO_FINO_ALLE, OraRoma.oraMinuti(m.finoMs)), pioggia = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Niente meteo: la scheda non compare.
                }
            }
        }
    }

    richiesta?.let { r ->
        FoglioAvvisami(app, r, onChiudi = { richiesta = null }) { t ->
            richiesta = null
            onAnteprima(t)
        }
    }

    // Il treno da prendere: il primo che si fa ancora in tempo a prendere uscendo adesso.
    val minuto = 60_000L
    val validi = treni.filter { !it.soppresso }
    fun partenza(t: ProssimoTreno) = t.soluzione.partenzaMs + (t.ritardo ?: 0) * minuto
    val camminata = piedi ?: 0
    val iPrimo = validi.indexOfFirst { partenza(it) - camminata * minuto >= adesso - minuto }
    val primo = validi.getOrNull(iPrimo)
    val dopo = validi.getOrNull(iPrimo + 1)

    fun nomeTreno(t: ProssimoTreno): String {
        val tappa = t.soluzione.tratte.firstOrNull() ?: return ""
        return "${tappa.categoria.ifBlank { NomiTreni.lungo(tappa.sigla) }} ${tappa.numero ?: ""}".trim()
    }
    fun statoBinario(t: ProssimoTreno) = when {
        t.binarioPrima != null -> StatoBinario.CAMBIATO
        t.binarioConfermato -> StatoBinario.CONFERMATO
        else -> StatoBinario.PREVISTO
    }

    val uscita = primo?.let { t ->
        val parte = partenza(t)
        val esci = parte - camminata * minuto
        val mancano = ((esci - adesso + minuto - 1) / minuto).toInt()
        val numero = t.soluzione.tratte.firstOrNull()?.numero
        val solito = numero?.let { diSolito[it] }
        UscitaVista(
            etichetta = when {
                piedi == null -> Testi.t(Chiave.PARTE_TRA_MINUTI)
                mancano <= 0 -> Testi.t(Chiave.ESCI_ADESSO)
                else -> Testi.t(Chiave.ESCI_TRA)
            },
            minuti = if (piedi != null && mancano <= 0) null else Testi.t(Chiave.MINUTI_BREVE, mancano.coerceAtLeast(0).toString()),
            sotto = if (piedi != null) {
                Testi.t(Chiave.ESCI_ALLE_PIEDI, OraRoma.oraMinuti(esci), camminata.toString())
            } else {
                Testi.t(Chiave.SENZA_POSIZIONE_USCIRE, OraRoma.oraMinuti(parte))
            },
            treno = Testi.t(Chiave.TRENO_DELLE, nomeTreno(t), t.soluzione.partenza),
            binario = t.binario,
            binarioPrima = t.binarioPrima,
            statoBinario = statoBinario(t),
            ritardo = t.ritardo ?: solito,
            storico = t.ritardo == null && solito != null,
            nota = t.ritardo?.let { Testi.t(Chiave.PARTE_ALLE, OraRoma.oraMinuti(parte)) },
        )
    }
    val seLoPerdi = dopo?.let { t ->
        val numero = t.soluzione.tratte.firstOrNull()?.numero
        val solito = numero?.let { diSolito[it] }
        val esci = partenza(t) - camminata * minuto
        SeLoPerdiVista(
            ora = t.soluzione.partenza,
            testo = if (piedi != null) Testi.t(Chiave.ESCI_ALLE, nomeTreno(t), OraRoma.oraMinuti(esci)) else nomeTreno(t),
            binario = t.binario,
            statoBinario = statoBinario(t),
            ritardo = t.ritardo ?: solito,
            storico = t.ritardo == null && solito != null,
        )
    }
    val sciopero = Scioperi.prossimi(scioperi, adesso).firstOrNull { (it.inizioMs ?: Long.MAX_VALUE) < adesso + 7 * 86_400_000L }?.let { s ->
        AvvisoMattino(s.titolo, listOfNotNull(Scioperi.periodo(s), s.testo.takeIf { it.isNotEmpty() }).joinToString(" · "), sciopero = true)
    }
    val indennizzo = remember {
        app.diario.tutti().firstOrNull { v ->
            v.partenzaMs > adesso - 3 * 86_400_000L && !v.soppresso && Indennizzo.percentuale(v.ritardo, v.categoria) > 0
        }?.let { v ->
            val quando = when {
                OraRoma.stessoGiorno(v.partenzaMs, adesso) -> Testi.t(Chiave.DI_OGGI)
                OraRoma.stessoGiorno(v.partenzaMs, adesso - 86_400_000L) -> Testi.t(Chiave.DI_IERI)
                else -> OraRoma.daEpoch(v.partenzaMs).let { Testi.t(Chiave.DEL_GIORNO, "${it.giorno} ${Formati.nomeMese(it.mese)}") }
            }
            val nome = "${NomiTreni.lungo(v.categoria)} ${v.sigla.substringAfterLast(' ')}".trim()
            IndennizzoVista(
                "${Indennizzo.percentuale(v.ritardo, v.categoria)}%",
                Testi.t(Chiave.INDENNIZZO_ARRIVATO, nome, quando, v.ritardo.toString()),
                if (v.categoria.uppercase() == "ITALO") IndennizzoTreno.ITALO else IndennizzoTreno.TRENITALIA,
            )
        }
    }
    val ore = OraRoma.daEpoch(adesso)
    val saluto = when (ore.ora) {
        in 0..11 -> Testi.t(Chiave.BUONGIORNO)
        in 12..17 -> Testi.t(Chiave.BUON_POMERIGGIO)
        else -> Testi.t(Chiave.BUONASERA)
    }
    val oggi = "${Formati.nomeGiorno(ore.giornoSettimana).replaceFirstChar { it.uppercase() }} ${ore.giorno} ${Formati.nomeMese(ore.mese)}"
    val andata = base != null && tratta?.da?.codice == base.da.codice

    ContenutoMattino(
        ora = "${ore.ora.toString().padStart(2, '0')}:${ore.minuto.toString().padStart(2, '0')}",
        saluto = saluto,
        sottotitolo = if (tratta != null) {
            Testi.t(
                Chiave.DATA_VERSO, oggi, Testi.t(if (andata) Chiave.ANDATA_MINUSCOLO else Chiave.RITORNO_MINUSCOLO),
                NomiStazioni.tratta(tratta.da.nomeBello, tratta.a.nomeBello),
            )
        } else {
            oggi
        },
        meteo = meteo,
        uscita = uscita,
        seLoPerdi = seLoPerdi,
        avvisi = listOfNotNull(lineaAvviso, sciopero),
        indennizzo = indennizzo,
        caricamento = caricamento,
        azioni = AzioniMattino(
            onIndietro = onIndietro,
            onAvvisami = avvisami@{
                val t = primo ?: return@avvisami
                val numero = t.soluzione.tratte.firstOrNull()?.numero ?: return@avvisami
                ambito.launch {
                    val a = try {
                        app.viaggiaTreno.andamentoDiOggi(numero)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    } ?: return@launch
                    val tappa = t.soluzione.tratte.first()
                    val sali = t.codiceStazione ?: tratta?.da?.codice
                    val scendi = a.fermate.firstOrNull { NomiStazioni.bello(it.nome) == NomiStazioni.bello(tappa.destinazione) }?.codice
                    richiesta = RichiestaSegui(
                        titolo = Testi.t(Chiave.SEGUI_IL_TRENO, nomeTreno(t)),
                        sottotitolo = "${NomiStazioni.bello(tappa.origine)} ${tappa.partenza} → ${NomiStazioni.bello(tappa.destinazione)} ${tappa.arrivo}",
                        andamento = a,
                        sali = sali,
                        scendi = scendi,
                        attesoA = scendi,
                    )
                }
            },
            onSeLoPerdi = onPartenze,
            onAvviso = onAvvisi,
            onIndennizzo = {
                indennizzo?.let { runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it.link))) } }
            },
        ),
    )
}
