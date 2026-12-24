package it.miotreno.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.Svizzera
import it.miotreno.core.orario.LineaRegionale
import it.miotreno.core.orario.LineeRegionali
import it.miotreno.core.orario.Orario
import it.miotreno.core.schermate.PaginaRegionale
import it.miotreno.core.schermate.RigaEstero
import it.miotreno.core.schermate.RigaFrancia
import it.miotreno.core.schermate.RigaStazione
import it.miotreno.core.schermate.SchedaEstero
import it.miotreno.core.schermate.SchedaFrancia
import it.miotreno.core.schermate.SchedaRegionali
import it.miotreno.core.schermate.StatoBinario
import it.miotreno.core.schermate.TipoTreno
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val PREFERENZE = "altre_ferrovie"

private fun leggi(contesto: Context, chiave: String): String? = contesto.getSharedPreferences(PREFERENZE, Context.MODE_PRIVATE).getString(chiave, null)

private fun scrivi(contesto: Context, chiave: String, valore: String) =
    contesto.getSharedPreferences(PREFERENZE, Context.MODE_PRIVATE).edit().putString(chiave, valore).apply()

// --- Ferrovie regionali ----------------------------------------------------------------------------------

/** «Ferrovie regionali» come nella tavola M3-Regionali. */
@Composable
fun ContenutoRegionali(
    linee: List<LineaRegionale>, scelta: String?, v: PaginaRegionale?, caricamento: Boolean, onLinea: (String) -> Unit, onGira: () -> Unit, onAltri: () -> Unit, onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(v?.nome ?: Testi.t(Chiave.REGIONALI_TITOLO), onIndietro, sottotitolo = v?.sotto) {
            if (v != null) PulsanteIcona(Icone.Inverti, Testi.t(Chiave.CAMBIA_DIREZIONE), onGira, tinta = p.testo)
        }
        if (linee.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) { for (l in linee) ChipScelta(l.nome, l.id == scelta) { onLinea(l.id) } }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (v == null) {
                if (caricamento) Attesa() else Text(Testi.t(Chiave.REGIONALI_NESSUNA), style = stile(15, colore = p.testo2))
                return@Column
            }
            Row(
                Modifier.fillMaxWidth().background(p.barra, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icone.Orologio, contentDescription = null, tint = p.testo, modifier = Modifier.size(18.dp))
                Text(Testi.t(Chiave.REGIONALI_PROGRAMMATI), style = stile(13, colore = p.testo).copy(lineHeight = 17.sp))
            }
            if (v.corse.isEmpty()) {
                Text(Testi.t(Chiave.REGIONALI_SENZA_TRENI), style = stile(15, colore = p.testo2))
            } else {
                GruppoRighe {
                    v.corse.forEachIndexed { i, c ->
                        Separatore(i == 0)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 14.dp).semantics(mergeDescendants = true) { },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(c.parte, style = stile(18, FontWeight.Bold, p.testo, cifreUguali = true))
                            Text(
                                buildAnnotatedString {
                                    append(v.arrivaA + " ")
                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = p.testo)) { append(c.arriva) }
                                },
                                style = stile(14, colore = p.testo2),
                            )
                        }
                    }
                }
                if (v.altre) PulsanteContorno(Testi.t(Chiave.SUCCESSIVI), null, onAltri, Modifier.fillMaxWidth())
            }
            val primoUltimo = v.primoUltimo
            if (primoUltimo != null) {
                Column(Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(primoUltimo, style = stile(15, FontWeight.Medium, p.testo))
                    Text(v.daDove, style = stile(12, colore = p.testo2))
                }
            }
            Text(Testi.t(Chiave.REGIONALI_PIEDE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.sp))
        }
    }
}

@Composable
fun SchermataRegionali(app: MioTrenoApp, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    var orario by remember { mutableStateOf<Orario?>(null) }
    var linee by remember { mutableStateOf<List<LineaRegionale>>(emptyList()) }
    var caricamento by remember { mutableStateOf(true) }
    var scelta by rememberSaveable { mutableStateOf(leggi(contesto, "linea")) }
    var inversa by rememberSaveable { mutableStateOf(false) }
    var quante by rememberSaveable { mutableIntStateOf(QUANTE) }
    var pagina by remember { mutableStateOf<PaginaRegionale?>(null) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) { app.orario?.let { it to LineeRegionali.attive(it, adessoMs()) } }?.let { (o, l) ->
            orario = o
            linee = l
        }
        caricamento = false
    }
    val linea = linee.firstOrNull { it.id == scelta } ?: linee.firstOrNull()
    MentreSiVede(linea, inversa, quante) {
        val o = orario ?: return@MentreSiVede
        if (linea == null) return@MentreSiVede
        while (true) {
            pagina = withContext(Dispatchers.Default) { SchedaRegionali.pagina(o, linea, inversa, quante, adessoMs()) }
            delay(30_000)
        }
    }
    ContenutoRegionali(
        // La linea usata per ultima viene per prima.
        linee = remember(linee) { linee.sortedByDescending { it.id == scelta } }, scelta = linea?.id, v = pagina, caricamento = caricamento || (linea != null && pagina == null),
        onLinea = {
            scelta = it
            inversa = false
            quante = QUANTE
            scrivi(contesto, "linea", it)
        },
        onGira = { inversa = !inversa }, onAltri = { quante += 2 * QUANTE }, onIndietro = onIndietro,
    )
}

private const val QUANTE = 7

// --- Treni all'estero ------------------------------------------------------------------------------------

/** Le schede di «Francia e Riviera», il verso mostrato e se ce ne sono altre; [treni] null finché l'orario si legge. */
class SezioneFrancia(
    val treni: List<RigaFrancia>?, val altri: Boolean = false, val onGira: () -> Unit = {}, val onAltri: () -> Unit = {}, val onTreno: (RigaFrancia) -> Unit = {},
)

/** «Lugano · Svizzera» e «Francia e Riviera» come nella tavola M3-Estero. */
@Composable
fun ContenutoEstero(
    stazione: String, stazioni: List<String>, fonte: String?, righe: List<RigaEstero>, caricamento: Boolean, errore: Boolean, francia: SezioneFrancia,
    onStazione: (String) -> Unit, onRiprova: () -> Unit, onRegionali: () -> Unit, onIndietro: () -> Unit,
) {
    val p = colori
    var cerca by rememberSaveable { mutableStateOf("") }
    var tutte by rememberSaveable(stazione) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(stazione, onIndietro, sottotitolo = Testi.t(Chiave.ESTERO_SVIZZERA))
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in stazioni) ChipScelta(s, s == stazione) { onStazione(s) }
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (fonte != null) PillolaTempoReale(fonte, Modifier.fillMaxWidth())
                when {
                    errore && righe.isEmpty() -> Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA), onRiprova)
                    caricamento && righe.isEmpty() -> Attesa()
                    righe.isEmpty() -> Text(Testi.t(Chiave.NESSUN_TRENO), style = stile(14, colore = p.testo2))
                    else -> {
                        Column { for (r in if (tutte) righe else righe.take(SchedaEstero.PRIME)) RigaTabelloneVista(perTabellone(r), onClick = null) }
                        if (!tutte && righe.size > SchedaEstero.PRIME) PulsanteContorno(Testi.t(Chiave.SUCCESSIVI), null, { tutte = true }, Modifier.fillMaxWidth())
                    }
                }
                val nome = Testi.t(Chiave.ESTERO_CERCA)
                Row(
                    Modifier.fillMaxWidth().height(48.dp).border(1.dp, p.bordo, RoundedCornerShape(24.dp)).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icone.Cerca, contentDescription = null, tint = p.testo2, modifier = Modifier.size(20.dp))
                    BasicTextField(
                        value = cerca, onValueChange = { cerca = it.take(40) }, singleLine = true, textStyle = stile(15, colore = p.testo), cursorBrush = SolidColor(p.primario),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            if (cerca.isNotBlank()) onStazione(cerca.trim())
                            cerca = ""
                        }),
                        modifier = Modifier.weight(1f).semantics { contentDescription = nome },
                        decorationBox = { campo -> Box { if (cerca.isEmpty()) Text(nome, style = stile(15, colore = p.testo2)); campo() } },
                    )
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Testi.t(Chiave.ESTERO_FRANCIA), style = stile(16, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f).semantics { heading() })
                    PulsanteIcona(Icone.Inverti, Testi.t(Chiave.CAMBIA_DIREZIONE), francia.onGira, tinta = p.testo)
                }
                val treni = francia.treni
                when {
                    treni == null -> Attesa()
                    treni.isEmpty() -> Text(Testi.t(Chiave.NESSUN_TRENO), style = stile(14, colore = p.testo2))
                    else -> for (t in treni) SchedaFranciaVista(t) { francia.onTreno(t) }
                }
                if (francia.altri) PulsanteContorno(Testi.t(Chiave.SUCCESSIVI), null, francia.onAltri, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icone.Info, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
                    Text(Testi.t(Chiave.ESTERO_NOTA), style = stile(13, colore = p.testo2).copy(lineHeight = 18.sp))
                }
                GruppoRighe { RigaVoce(Testi.t(Chiave.REGIONALI_TITOLO), Testi.t(Chiave.REGIONALI_NOTA), true, onClick = onRegionali) }
            }
        }
    }
}

/** «TER 86014 [2] · Ventimiglia 17:41 → Monaco 18:07 · RITARDO 0′»; tocca per le fermate. */
@Composable
private fun SchedaFranciaVista(t: RigaFrancia, onClick: () -> Unit) {
    val p = colori
    val binario = t.binario
    val descrizione = listOfNotNull(
        t.treno, binario?.let { Testi.t(Chiave.BINARIO, it) }, t.tragitto, t.nota.ifEmpty { null }, t.avviso, ritardoAParole(t.ritardo, false, t.soppresso),
    ).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).scheda(p, 20.dp).clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = descrizione
                role = Role.Button
            }
            .padding(vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f).align(Alignment.CenterVertically).padding(start = 16.dp, end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t.treno, style = stile(15, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f))
                if (binario != null) RiquadroBinarioPiccolo(binario, StatoBinario.CONFERMATO)
            }
            Text(t.tragitto, style = stile(13, colore = p.testo2).copy(lineHeight = 18.sp))
            if (t.nota.isNotEmpty()) Text(t.nota, style = stile(12, colore = p.testo2).copy(lineHeight = 16.sp))
            t.avviso?.let { Text(it, style = stile(12, FontWeight.Bold, p.avviso).copy(lineHeight = 16.sp), maxLines = 3, overflow = TextOverflow.Ellipsis) }
        }
        DivisoreTratteggiato()
        ColonnaRitardoTratta(t.ritardo, storico = false, soppresso = t.soppresso)
    }
}

private fun perTabellone(r: RigaEstero) = RigaStazione(
    chiave = r.chiave, ora = r.ora, luogo = r.luogo, treno = r.treno, binario = r.binario,
    statoBinario = if (r.binarioPrima != null) StatoBinario.CAMBIATO else StatoBinario.CONFERMATO, binarioPrima = r.binarioPrima, ritardo = r.ritardo, storico = false,
    soppresso = false, tipo = TipoTreno.TUTTI,
)

@Composable
fun SchermataEstero(app: MioTrenoApp, onTreno: (Soluzione) -> Unit, onRegionali: () -> Unit, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    var versoItalia by rememberSaveable { mutableStateOf(leggi(contesto, "versoItalia") == "si") }
    var quante by rememberSaveable { mutableIntStateOf(1) }
    var treni by remember(versoItalia) { mutableStateOf<List<RigaFrancia>?>(null) }
    // Prima l'orario, che c'è subito; poi ritardi, binari e avvisi.
    MentreSiVede(versoItalia, quante) {
        if (treni.orEmpty().size < quante * SchedaFrancia.PER_VOLTA) treni = SchedaFrancia.programmate(versoItalia, quante, treni.orEmpty(), adessoMs())
        while (true) {
            treni = SchedaFrancia.carica(app.viaggiaTreno, versoItalia, quante, adessoMs())
            delay(60_000)
        }
    }
    val fonte = remember { Svizzera() }
    var stazione by rememberSaveable { mutableStateOf(leggi(contesto, "stazione") ?: SchedaEstero.STAZIONI.first()) }
    var righe by remember(stazione) { mutableStateOf<List<RigaEstero>>(emptyList()) }
    var nome by remember(stazione) { mutableStateOf(stazione) }
    var quando by remember(stazione) { mutableStateOf<Long?>(null) }
    var errore by remember(stazione) { mutableStateOf(false) }
    var giro by remember { mutableIntStateOf(0) }
    MentreSiVede(stazione, giro) {
        while (true) {
            try {
                val t = fonte.partenze(stazione, 15)
                righe = SchedaEstero.righe(t, adessoMs())
                if (t.stazione.isNotEmpty()) nome = t.stazione
                quando = adessoMs()
                errore = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = true
            }
            delay(60_000)
        }
    }
    ContenutoEstero(
        stazione = if (stazione in SchedaEstero.STAZIONI) stazione else nome, stazioni = SchedaEstero.STAZIONI, fonte = quando?.let { SchedaEstero.fonte(it) }, righe = righe,
        caricamento = quando == null && !errore, errore = errore,
        francia = SezioneFrancia(
            treni = treni, altri = quante < 4 && treni.orEmpty().size >= quante * SchedaFrancia.PER_VOLTA,
            onGira = {
                versoItalia = !versoItalia
                quante = 1
                scrivi(contesto, "versoItalia", if (versoItalia) "si" else "no")
            },
            onAltri = { quante++ }, onTreno = { onTreno(it.soluzione) },
        ),
        onStazione = {
            stazione = it
            scrivi(contesto, "stazione", it)
        },
        onRiprova = { giro++ }, onRegionali = onRegionali, onIndietro = onIndietro,
    )
}
