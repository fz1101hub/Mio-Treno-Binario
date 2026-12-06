package it.miotreno.app.ui

import it.miotreno.core.orario.UnisciSoluzioni
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.preferenze.Ordine
import it.miotreno.core.preferenze.PreferenzeViaggio
import it.miotreno.core.preferenze.TipoPreferenza
import it.miotreno.core.risultati.Coincidenza
import it.miotreno.core.risultati.FiltroSoluzioni
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.risultati.SoluzioneViva
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.risultati.TrattoVivo
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

/** La fascia del cambio sopra un tratto (coincidenza che regge, a rischio, persa, in orario). */
data class FasciaCambio(val stato: StatoCoincidenza, val titolo: String, val sotto: String, val storico: String?)

/** Un treno dentro una scheda dei risultati. */
data class TrattoScheda(
    val treno: String,
    val parte: String,
    val da: String,
    val binarioDa: String?,
    val statoBinarioDa: StatoBinario,
    val binarioDaPrima: String?,
    val arriva: String,
    val a: String,
    val binarioA: String?,
    val ritardo: Int?,
    val storico: Boolean,
    val soppresso: Boolean,
    val nota: String?,
    val cambio: FasciaCambio? = null,
    /** Preferenza «Viaggio con la bici»: sui regionali la bici sale (con la regola del treno). */
    val bici: Boolean = false,
)

/** Una scheda dei risultati: i treni, durata e cambi, prezzo. */
data class SchedaRisultato(
    val chiave: String,
    val tratti: List<TrattoScheda>,
    val durata: String,
    val cambi: String,
    val statoCambi: StatoCoincidenza?,
    val prezzo: String?,
    val preferita: Boolean = false,
)

class AzioniRisultati(
    val onIndietro: () -> Unit = {},
    val onSalvaOrari: () -> Unit = {},
    val onInverti: () -> Unit = {},
    val onAggiorna: () -> Unit = {},
    val onFiltro: (FiltroSoluzioni) -> Unit = {},
    val onDettagli: (String) -> Unit = {},
    val onPreferita: (String) -> Unit = {},
    val onAltre: () -> Unit = {},
    val onRiprova: () -> Unit = {},
)

private val FILTRI = listOf(
    FiltroSoluzioni.TUTTI to Chiave.FILTRO_TUTTI,
    FiltroSoluzioni.DIRETTI to Chiave.FILTRO_DIRETTI,
    FiltroSoluzioni.PIU_VELOCI to Chiave.FILTRO_VELOCI,
    FiltroSoluzioni.MENO_CAMBI to Chiave.FILTRO_CAMBI,
    FiltroSoluzioni.PIU_AFFIDABILI to Chiave.FILTRO_AFFIDABILI,
)

/** I risultati come nella tavola M3-Risultati. */
@Composable
fun ContenutoRisultati(
    titolo: String,
    sottotitolo: String,
    aggiornato: String?,
    filtro: FiltroSoluzioni,
    schede: List<SchedaRisultato>,
    caricamento: Boolean,
    errore: Boolean,
    avviso: String?,
    nota: String?,
    azioni: AzioniRisultati,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PulsanteIcona(Icone.Indietro, Testi.t(Chiave.INDIETRO), azioni.onIndietro)
            Column(Modifier.weight(1f)) {
                TestoTratta(titolo, stile(20, FontWeight.Medium, p.testo))
                Text(sottotitolo, style = stile(13, colore = p.testo2), maxLines = 1)
            }
            PulsanteIcona(Icone.Segnalibro, Testi.t(Chiave.SALVA_ORARI_SENZA_RETE), azioni.onSalvaOrari)
            PulsanteIcona(Icone.Inverti, Testi.t(Chiave.INVERTI_DIREZIONE), azioni.onInverti)
        }
        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (aggiornato != null) PillolaTempoReale(aggiornato, Modifier.weight(1f)) else Box(Modifier.weight(1f))
                Row(
                    Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = azioni.onAggiorna)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icone.Aggiorna, contentDescription = null, tint = p.primario, modifier = Modifier.size(18.dp))
                    Text(Testi.t(Chiave.AGGIORNA), style = stile(14, FontWeight.Medium, p.primario))
                }
            }
            Row(
                // Come nella tavola i filtri scorrono fino al bordo dello schermo.
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                    .semantics { contentDescription = Testi.t(Chiave.FILTRA_SOLUZIONI) },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for ((f, chiave) in FILTRI) ChipScelta(Testi.t(chiave), f == filtro) { azioni.onFiltro(f) }
            }
            when {
                schede.isNotEmpty() -> LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (avviso != null) {
                        item {
                            Text(
                                avviso,
                                style = stile(14, colore = p.avviso),
                                modifier = Modifier.fillMaxWidth().background(p.avvisoSfondo, RoundedCornerShape(12.dp)).padding(12.dp),
                            )
                        }
                    }
                    items(schede, key = { it.chiave }) { s ->
                        SchedaSoluzioneTavola(s, { azioni.onDettagli(s.chiave) }, { azioni.onPreferita(s.chiave) })
                    }
                    item {
                        LaunchedEffect(schede.size) { azioni.onAltre() }
                        if (nota != null) Text(nota, style = stile(12, colore = p.testo2), modifier = Modifier.padding(top = 4.dp))
                    }
                }
                caricamento -> Attesa()
                errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA), azioni.onRiprova)
                else -> Messaggio(Testi.t(Chiave.NESSUNA_SOLUZIONE))
            }
        }
    }
}

@Composable
internal fun SchedaSoluzioneTavola(s: SchedaRisultato, onDettagli: () -> Unit, onPreferita: (() -> Unit)?) {
    val p = colori
    val descrizione = s.tratti.joinToString(". ") { t ->
        listOfNotNull(
            t.cambio?.let { listOfNotNull(it.titolo, it.sotto, it.storico).joinToString(", ") },
            t.treno, Testi.t(Chiave.ALLE_ORE, t.parte), t.da, t.binarioDa?.let { Testi.t(Chiave.BINARIO, it) },
            t.a, Testi.t(Chiave.ALLE_ORE, t.arriva), ritardoAParole(t.ritardo, t.storico, t.soppresso),
        ).joinToString(", ")
    } + ". " + listOfNotNull(s.durata, s.cambi, s.prezzo).joinToString(", ")
    Column(Modifier.fillMaxWidth().scheda(p, 20.dp)) {
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onDettagli)
                .clearAndSetSemantics {
                    contentDescription = descrizione
                    role = Role.Button
                },
        ) {
            for (t in s.tratti) {
                t.cambio?.let { FasciaCambioVista(it) }
                RigaTrattoScheda(t)
            }
        }
        Row(
            Modifier.fillMaxWidth().height(48.dp).background(p.divisore).padding(top = 1.dp).background(p.superficie)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val coloreCambi = when (s.statoCambi) {
                StatoCoincidenza.RISCHIO -> p.avviso
                StatoCoincidenza.PERSA -> p.errore
                StatoCoincidenza.REGGE -> p.suTonale
                else -> p.testo2
            }
            val forte = s.statoCambi == StatoCoincidenza.RISCHIO || s.statoCambi == StatoCoincidenza.PERSA
            Text(
                buildAnnotatedString {
                    append(s.durata + " · ")
                    withStyle(SpanStyle(color = coloreCambi, fontWeight = if (forte) FontWeight.Bold else FontWeight.Normal)) { append(s.cambi) }
                    if (s.prezzo != null) append(" · " + s.prezzo)
                },
                style = stile(13, colore = p.testo2),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val parte = s.tratti.firstOrNull()?.parte ?: ""
            if (onPreferita != null) {
                PulsanteIcona(
                    if (s.preferita) Icone.CuorePieno else Icone.Cuore,
                    Testi.t(Chiave.AGGIUNGI_SOLUZIONE_PREFERITI, parte),
                    onPreferita,
                    tinta = p.primario,
                    dimensioneIcona = 20.dp,
                )
            }
            LinkFreccia(Testi.t(Chiave.DETTAGLI), onDettagli, descrizione = Testi.t(Chiave.DETTAGLI_SOLUZIONE, parte))
        }
    }
}

/** Un treno di una soluzione: nome, partenza e arrivo con i binari, colonna del ritardo. */
@Composable
internal fun RigaTrattoScheda(t: TrattoScheda, conLinea: Boolean = true) {
    val p = colori
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(
            Modifier.weight(1f).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = if (conLinea) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(t.treno, style = stile(14, FontWeight.Medium, p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (t.bici) Icon(Icone.Bici, contentDescription = null, tint = p.linea, modifier = Modifier.size(18.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (conLinea) LineaFermate(Modifier.width(10.dp).height(44.dp).padding(vertical = 6.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (conLinea) 2.dp else 4.dp)) {
                    RigaOrario(t.parte, t.da) {
                        if (t.binarioDa != null) RiquadroBinarioPiccolo(t.binarioDa, t.statoBinarioDa, t.binarioDaPrima)
                    }
                    RigaOrario(t.arriva, t.a) {
                        if (t.binarioA != null) RiquadroBinarioPiccolo(t.binarioA, StatoBinario.PREVISTO)
                    }
                }
            }
        }
        DivisoreTratteggiato()
        when {
            t.soppresso -> ColonnaRitardo("", Testi.t(Chiave.SOPPRESSO).uppercase(), p.errore, dimensione = 12)
            t.ritardo == null -> ColonnaRitardo(Testi.t(Chiave.VOCE_RITARDO), "–", p.testo2, nota = t.nota)
            else -> ColonnaRitardo(
                Testi.t(if (t.storico) Chiave.VOCE_DI_SOLITO else Chiave.VOCE_RITARDO),
                numeroRitardo(t.ritardo),
                coloreRitardo(p, t.ritardo, t.storico),
                nota = t.nota,
            )
        }
    }
}

@Composable
private fun RigaOrario(ora: String, stazione: String, binario: @Composable () -> Unit) {
    val p = colori
    Row(Modifier.height(22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(ora, style = stile(15, FontWeight.Bold, p.testo, cifreUguali = true))
        Text(stazione, style = stile(14, colore = p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        binario()
    }
}

/** Pallino pieno, puntini, pallino vuoto: la partenza e l'arrivo di un treno. */
@Composable
private fun LineaFermate(modifier: Modifier) {
    val p = colori
    val linea = p.linea
    val puntini = p.bordo
    Canvas(modifier) {
        val r = 5.dp.toPx()
        val x = size.width / 2
        drawCircle(linea, r, Offset(x, r))
        drawLine(
            puntini, Offset(x, 2 * r + 2.dp.toPx()), Offset(x, size.height - 2 * r - 2.dp.toPx()),
            strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 3.dp.toPx())),
        )
        drawCircle(linea, r - 1.dp.toPx(), Offset(x, size.height - r), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}

@Composable
private fun FasciaCambioVista(c: FasciaCambio) {
    val p = colori
    val (sfondo, bordo, testo) = when (c.stato) {
        StatoCoincidenza.REGGE -> Triple(p.reggeSfondo, p.reggeBordo, p.suTonale)
        StatoCoincidenza.RISCHIO -> Triple(p.avvisoSfondo, p.avvisoBordo, p.avviso)
        StatoCoincidenza.PERSA -> Triple(p.erroreSfondo, p.erroreBordo, p.erroreTesto)
        StatoCoincidenza.ORARIO -> Triple(p.neutroSfondo, p.divisore, p.testo2)
    }
    val icona = if (c.stato == StatoCoincidenza.RISCHIO || c.stato == StatoCoincidenza.PERSA) Icone.Allarme else Icone.Inverti
    val coloreIcona = if (c.stato == StatoCoincidenza.PERSA) p.errore else testo
    Column(Modifier.fillMaxWidth().background(bordo)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 1.dp).background(sfondo).padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icona, contentDescription = null, tint = coloreIcona, modifier = Modifier.size(18.dp))
            Column {
                Text(c.titolo, style = stile(13, FontWeight.Bold, testo))
                Text(c.sotto, style = stile(12, colore = testo))
                if (c.storico != null) Text(c.storico, style = stile(12, FontWeight.Medium, testo))
            }
        }
    }
}

// --- Dai dati alla scheda --------------------------------------------------------------------

private fun nomeLungo(t: TrattoVivo): String {
    val numero = t.tappa.numero
    val nome = t.tappa.categoria.ifBlank { t.tappa.sigla }
    return if (numero != null) "$nome $numero" else nome
}

private fun fascia(c: Coincidenza): FasciaCambio {
    val stazione = NomiStazioni.bello(c.stazione)
    val storico = c.riesce?.let { (volte, campioni) -> Testi.t(Chiave.RIESCE_VOLTE, volte.toString(), campioni.toString()) }
    return when (c.stato) {
        StatoCoincidenza.REGGE -> FasciaCambio(
            c.stato, Testi.t(Chiave.COINCIDENZA_REGGE, stazione),
            Testi.t(Chiave.COINCIDENZA_REGGE_SOTTO, c.arriviAlle ?: "", c.restano.toString()), storico,
        )
        StatoCoincidenza.RISCHIO -> FasciaCambio(
            c.stato, Testi.t(Chiave.COINCIDENZA_RISCHIO, stazione),
            Testi.t(Chiave.COINCIDENZA_RISCHIO_SOTTO, c.arriviAlle ?: "", c.restano.toString(), c.servono.toString()), storico,
        )
        StatoCoincidenza.PERSA -> FasciaCambio(
            c.stato, Testi.t(Chiave.COINCIDENZA_PERSA, stazione),
            c.arriviAlle?.let { Testi.t(Chiave.COINCIDENZA_PERSA_SOTTO, it, c.parteAlle) } ?: Testi.t(Chiave.COINCIDENZA_SOPPRESSA),
            null,
        )
        StatoCoincidenza.ORARIO -> FasciaCambio(
            c.stato, Testi.t(Chiave.CAMBIO_A, stazione), Testi.t(Chiave.COINCIDENZA_MINUTI, c.restano.toString()), storico,
        )
    }
}

/** Da una soluzione con i dati di adesso alla scheda della tavola. */
fun schedaDa(v: SoluzioneViva, preferita: Boolean, bici: Boolean = false): SchedaRisultato {
    val s = v.soluzione
    val tratti = v.tratti.mapIndexed { i, t ->
        val vivo = t.ritardoPartenza
        val solito = t.statistichePartenza?.ritardoSolito
        val inOrario = t.volteInOrarioArrivo()
        TrattoScheda(
            treno = nomeLungo(t),
            parte = t.tappa.partenza,
            da = NomiStazioni.bello(t.tappa.origine),
            binarioDa = t.binarioPartenza,
            statoBinarioDa = when {
                t.binarioPartenzaPrima != null -> StatoBinario.CAMBIATO
                t.binarioPartenzaConfermato -> StatoBinario.CONFERMATO
                else -> StatoBinario.PREVISTO
            },
            binarioDaPrima = t.binarioPartenzaPrima,
            arriva = t.tappa.arrivo,
            a = NomiStazioni.bello(t.tappa.destinazione),
            binarioA = t.binarioArrivo,
            ritardo = vivo ?: solito,
            storico = vivo == null && solito != null,
            soppresso = t.soppresso,
            nota = listOfNotNull(
                // Il tratto a piedi verso la stazione accanto (la ferrovia del posto), dall'orario sul telefono.
                t.tappa.piediPrimaMinuti?.let { m ->
                    val daDove = if (i == 0) s.origine else v.tratti[i - 1].tappa.destinazione
                    Testi.t(Chiave.A_PIEDI_DA, m.toString(), NomiStazioni.bello(daDove))
                },
                when {
                    vivo != null -> Testi.t(Chiave.PARTE_ALLE, OraRoma.oraMinuti(t.tappa.partenzaMs + vivo * 60_000L))
                    inOrario != null -> Testi.t(Chiave.IN_ORARIO_VOLTE, inOrario.first.toString(), inOrario.second.toString())
                    else -> null
                },
                t.tappa.piediDopoMinuti?.let { m -> Testi.t(Chiave.A_PIEDI_FINO, m.toString(), NomiStazioni.bello(s.destinazione)) },
            ).joinToString(" · ").ifEmpty { null },
            cambio = if (i > 0) v.coincidenze.getOrNull(i - 1)?.let { fascia(it) } else null,
            bici = bici && PreferenzeViaggio.tipoDi(t.tappa) == TipoPreferenza.REGIONALI,
        )
    }
    val peggiore = v.coincidenzaPeggiore
    val cambi = when {
        peggiore?.stato == StatoCoincidenza.PERSA -> Formati.cambi(s.cambi) + " · " + Testi.t(Chiave.COINCIDENZA_PERSA_BREVE)
        peggiore?.stato == StatoCoincidenza.RISCHIO && s.cambi == 1 -> Testi.t(Chiave.UN_CAMBIO_RISCHIO)
        peggiore?.stato == StatoCoincidenza.RISCHIO -> Testi.t(Chiave.CAMBI_UNO_RISCHIO, s.cambi.toString())
        else -> Formati.cambi(s.cambi)
    }
    return SchedaRisultato(
        chiave = chiaveSoluzione(s),
        tratti = tratti,
        durata = Formati.durata(s.durataMinuti),
        cambi = cambi,
        statoCambi = peggiore?.stato,
        prezzo = s.prezzoCentesimi?.let { Testi.t(Chiave.PREZZO_DA, Formati.euro(it)) },
        preferita = preferita,
    )
}

fun chiaveSoluzione(s: Soluzione): String = "${s.partenzaMs}-${s.arrivoMs}-${s.tratte.joinToString("+") { (it.numero ?: 0).toString() }}"

/** I risultati collegati ai dati: lefrecce.it per le soluzioni, ViaggiaTreno e Binario per ritardi e statistiche. */
@Composable
fun SchermataRisultati(
    app: MioTrenoApp,
    piano: PianoViaggio,
    onDettagli: (Soluzione) -> Unit,
    onIndietro: () -> Unit,
) {
    val contesto = LocalContext.current
    val da = piano.da
    val a = piano.a
    var soluzioni by remember { mutableStateOf<List<SoluzioneViva>>(emptyList()) }
    var caricamento by remember { mutableStateOf(true) }
    var errore by remember { mutableStateOf(false) }
    var quando by remember { mutableStateOf<Long?>(null) }
    var giro by remember { mutableIntStateOf(0) }
    var ancora by remember { mutableIntStateOf(0) }
    var fine by remember { mutableStateOf(false) }
    var filtro by rememberSaveable { mutableStateOf(FiltroSoluzioni.TUTTI) }
    var ids by remember { mutableStateOf<Pair<Long, Long>?>(null) }

    LaunchedEffect(da?.codice, a?.codice, giro) {
        if (da == null || a == null) return@LaunchedEffect
        caricamento = true
        errore = false
        // Come Binario: le soluzioni di lefrecce (Trenitalia, con il prezzo) più quelle calcolate sul telefono
        // dall'orario ufficiale (Italo, cambi fra imprese); senza rete restano quelle del telefono.
        val dalTelefono = app.soluzioniDalTelefono(da.codice, a.codice, piano.quandoMs())
        val daLefrecce = try {
            // Le stazioni che ViaggiaTreno non conosce (ferrovie regionali) lefrecce non le vende: solo il telefono.
            val vendute = da.codice.startsWith("S") && a.codice.startsWith("S")
            val idDa = if (vendute) app.leFrecce.idDi(da) else null
            val idA = if (vendute) app.leFrecce.idDi(a) else null
            if (idDa == null || idA == null) {
                null
            } else {
                ids = idDa to idA
                app.leFrecce.soluzioni(idDa, idA, piano.quandoMs())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val trovate = UnisciSoluzioni.unisci(daLefrecce.orEmpty(), dalTelefono)
        if (trovate.isEmpty() && daLefrecce == null) {
            errore = true
        } else {
            try {
                soluzioni = Risultati.arricchisci(app.viaggiaTreno, app.puntualita(), trovate)
                quando = adessoMs()
                fine = trovate.isEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = true
            }
        }
        caricamento = false
    }
    LaunchedEffect(ancora) {
        val coppia = ids
        val ultima = soluzioni.lastOrNull()?.soluzione
        if (ancora == 0 || ultima == null || fine) return@LaunchedEffect
        try {
            val telefono = app.soluzioniDalTelefono(da?.codice.orEmpty(), a?.codice.orEmpty(), ultima.partenzaMs + 60_000L)
            val dalSito = coppia?.let {
                try {
                    app.leFrecce.soluzioni(it.first, it.second, ultima.partenzaMs + 60_000L)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
            val nuove = UnisciSoluzioni.unisci(dalSito.orEmpty(), telefono)
            val viste = soluzioni.map { chiaveSoluzione(it.soluzione) }.toSet()
            val davvero = nuove.filter { chiaveSoluzione(it) !in viste }
            if (davvero.isEmpty()) fine = true
            soluzioni = soluzioni + Risultati.arricchisci(app.viaggiaTreno, app.puntualita(), davvero)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fine = true
        }
    }

    val stato by app.stato.collectAsStateWithLifecycle()
    val preferiti = remember(stato) { app.dati.treniPreferitiDa(stato).map { it.numero }.toSet() }
    val preferenze = remember(stato) { app.dati.preferenzeViaggioDa(stato) }
    val salaBlu = remember(stato) { app.dati.attiva(Funzione.SALA_BLU) } || preferenze.sedia
    // Preferenze di viaggio: tipi evitati via, preferiti prima; in «Tutti» l'ordine scelto («Metti prima»).
    val conPreferenze = PreferenzeViaggio.applica(soluzioni.map { it.soluzione }, preferenze)
        .mapNotNull { s -> soluzioni.firstOrNull { it.soluzione === s } }
    // Abbonamento › «Solo i treni validi»: sulla tratta dell'abbonamento niente Frecce e Italo.
    val abbonamento = remember(stato) { app.dati.abbonamentoAttuale(adessoMs()) }
    val soloValidi = remember(stato) { app.dati.soloTreniValidi } && abbonamento != null &&
        setOf(piano.da?.codice, piano.a?.codice) == setOf(abbonamento.da.codice, abbonamento.a.codice)
    val valide = if (!soloValidi) conPreferenze else conPreferenze.filter { s ->
        s.soluzione.tratte.none { PreferenzeViaggio.tipoDi(it) == TipoPreferenza.FRECCE || PreferenzeViaggio.tipoDi(it) == TipoPreferenza.ITALO }
    }
    val ordinate = if (filtro != FiltroSoluzioni.TUTTI) valide else when (preferenze.ordine) {
        Ordine.VELOCI -> valide.sortedBy { it.soluzione.durataMinuti }
        Ordine.CAMBI -> valide.sortedBy { it.soluzione.cambi }
        Ordine.PIEDI -> valide
    }
    val mostrate = Risultati.filtra(ordinate, filtro)

    ContenutoRisultati(
        titolo = if (da != null && a != null) NomiStazioni.tratta(da.nomeBello, a.nomeBello) else "",
        sottotitolo = piano.testoGiorno() + " · " + Testi.t(Chiave.SOLO_ANDATA),
        aggiornato = quando?.let { Testi.t(Chiave.TEMPO_REALE_BREVE, OraRoma.oraMinuti(it)) },
        filtro = filtro,
        schede = mostrate.map { v ->
            val numeri = v.soluzione.tratte.mapNotNull { it.numero }
            schedaDa(v, numeri.isNotEmpty() && numeri.all { it in preferiti }, preferenze.bici)
        },
        caricamento = caricamento,
        errore = errore,
        avviso = if (salaBlu) Testi.t(Chiave.SALA_BLU_PROMEMORIA) else null,
        nota = Testi.t(Chiave.FONTE_LE_FRECCE),
        azioni = AzioniRisultati(
            onIndietro = onIndietro,
            onSalvaOrari = {
                if (da != null && a != null && soluzioni.isNotEmpty()) {
                    app.orari.salvaSoluzioni(da, a, soluzioni.map { it.soluzione }, adessoMs())
                    Toast.makeText(contesto, Testi.t(Chiave.ORARIO_SALVATO), Toast.LENGTH_SHORT).show()
                }
            },
            onInverti = {
                piano.scambia()
                giro++
            },
            onAggiorna = { giro++ },
            onFiltro = { filtro = it },
            onDettagli = { chiave -> soluzioni.firstOrNull { chiaveSoluzione(it.soluzione) == chiave }?.let { onDettagli(it.soluzione) } },
            onPreferita = { chiave ->
                val tappe = soluzioni.firstOrNull { chiaveSoluzione(it.soluzione) == chiave }?.soluzione?.tratte.orEmpty()
                    .filter { it.numero != null }
                if (tappe.isEmpty()) {
                    Unit
                } else if (tappe.all { it.numero in preferiti }) {
                    tappe.forEach { t -> t.numero?.let { app.dati.togliTrenoPreferito(it) } }
                } else {
                    for (t in tappe) {
                        val numero = t.numero ?: continue
                        val ok = app.dati.aggiungiTrenoPreferito(TrenoPreferito(numero, t.nomeTreno, t.partenza, da, a))
                        if (!ok) {
                            Toast.makeText(contesto, Testi.t(Chiave.PREFERITI_PIENI), Toast.LENGTH_SHORT).show()
                            break
                        }
                    }
                }
            },
            onAltre = { if (!fine && !caricamento && ancora < MASSIMO_PAGINE) ancora++ },
            onRiprova = { giro++ },
        ),
    )
}

/** Quante volte al massimo si caricano altre soluzioni scorrendo. */
private const val MASSIMO_PAGINE = 4
