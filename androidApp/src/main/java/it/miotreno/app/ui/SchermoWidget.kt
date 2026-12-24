package it.miotreno.app.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.widget.RicevitoreWidgetTratta
import it.miotreno.app.widget.ScelteWidget
import it.miotreno.app.widget.WidgetTratta
import it.miotreno.core.schermate.CorsaBreve
import it.miotreno.core.schermate.GravitaRitardo
import it.miotreno.core.schermate.OpzioniWidget
import it.miotreno.core.schermate.PaginaPolso
import it.miotreno.core.schermate.SchedaWidget
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.delay

/** «Widget della tratta» come nella tavola M3-Widget. [pulsante]: «Metti sulla schermata Home» o «Fatto». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContenutoWidget(
    o: OpzioniWidget,
    tratte: List<Tratta>,
    ritorno: Boolean,
    anteprima: PaginaPolso,
    ora: String,
    pulsante: String,
    onCambia: (OpzioniWidget) -> Unit,
    onPulsante: () -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    val tratta = SchedaWidget.tratta(o, tratte)
    var scegli by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.WIDGET_OPZIONI), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF1E5A44), Color(0xFF003A28))), RoundedCornerShape(24.dp))
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center,
            ) { AnteprimaWidget(anteprima, ora, o.binario) }
            GruppoRighe {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val nome = Testi.t(Chiave.WIDGET_CAMPO_TITOLO)
                    Text(nome, style = stile(15, FontWeight.Medium, p.testo))
                    BasicTextField(
                        value = o.titolo, onValueChange = { onCambia(o.copy(titolo = it.take(24))) }, singleLine = true,
                        textStyle = stile(15, colore = p.testo).copy(textAlign = TextAlign.End), cursorBrush = SolidColor(p.primario),
                        modifier = Modifier.weight(1f).height(40.dp).border(1.dp, p.bordo, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp)
                            .semantics { contentDescription = nome },
                        decorationBox = { campo -> Box(contentAlignment = Alignment.CenterEnd) { campo() } },
                    )
                }
                RigaVoce(Testi.t(Chiave.TRATTA_PAROLA), tratta?.let { "${it.da.nomeBello} → ${it.a.nomeBello}" } ?: Testi.t(Chiave.NESSUNA_TRATTA), false) {
                    if (tratte.size > 1) scegli = !scegli
                }
                if (scegli) {
                    for (t in tratte) {
                        Separatore(false)
                        val sua = t.id == tratta?.id
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = sua, role = Role.RadioButton) {
                                onCambia(o.copy(trattaId = t.id))
                                scegli = false
                            }.padding(start = 28.dp, end = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(t.nomeBreve, style = stile(14, if (sua) FontWeight.Bold else FontWeight.Normal, p.testo), modifier = Modifier.weight(1f))
                            if (sua) Icon(Icone.Spunta, contentDescription = null, tint = p.primario, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                RigaInterruttoreImpostazioni(Testi.t(Chiave.WIDGET_BINARIO), Testi.t(Chiave.WIDGET_BINARIO_NOTA), o.binario, false) { onCambia(o.copy(binario = it)) }
                RigaInterruttoreImpostazioni(Testi.t(Chiave.RITORNO_TITOLO), tratta?.ritorno()?.nomeBreve.orEmpty(), ritorno, false) { onCambia(o.copy(ritorno = it)) }
            }
            Column(Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(Testi.t(Chiave.WIDGET_ORARI), style = stile(15, FontWeight.Medium, p.testo))
                Text(Testi.t(Chiave.WIDGET_ORARI_NOTA), style = stile(13, colore = p.testo2).copy(lineHeight = 18.sp))
                Text(Testi.t(Chiave.WIDGET_NASCONDI), style = stile(15, FontWeight.Medium, p.testo), modifier = Modifier.padding(top = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in SchedaWidget.nascondibili()) {
                        val premuto = n.tipo in o.nascosti
                        Box(
                            Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (premuto) p.selezione else p.chip)
                                .toggleable(value = premuto, role = Role.Checkbox) { onCambia(o.copy(nascosti = if (it) o.nascosti + n.tipo else o.nascosti - n.tipo)) }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(n.nome, style = stile(14, FontWeight.Medium, if (premuto) p.suSelezione else p.suChip)) }
                    }
                }
            }
        }
        Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 18.dp)) { PulsantePienoLargo(pulsante, onPulsante) }
    }
}

/** Il widget com'è sulla Home, sempre in chiaro come nella tavola. */
@Composable
private fun AnteprimaWidget(v: PaginaPolso, ora: String, conBinario: Boolean) {
    val testo = Color(0xFF17241F)
    val testo2 = Color(0xFF3F5249)
    Column(
        Modifier.fillMaxWidth().widthIn(max = 330.dp).background(Color(0xFFFCFCFC), RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { },
    ) {
        Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                v.titolo ?: Testi.t(Chiave.APP_NOME), style = stile(14, FontWeight.Bold, testo), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("↻ $ora", style = stile(11, colore = testo2))
        }
        if (v.titolo == null || v.errore || v.corse.isEmpty()) {
            Text(
                Testi.t(if (v.titolo == null) Chiave.NESSUNA_TRATTA else if (v.errore) Chiave.ERRORE_RETE else Chiave.NESSUN_TRENO),
                style = stile(13, colore = testo2),
            )
        }
        for (c in v.corse.take(3)) RigaAnteprima(c, conBinario, testo, testo2)
    }
}

@Composable
private fun RigaAnteprima(c: CorsaBreve, conBinario: Boolean, testo: Color, testo2: Color) {
    val binario = c.binario
    val prima = c.binarioPrima
    val forma = RoundedCornerShape(6.dp)
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE1E8E4)))
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(c.ora, style = stile(16, FontWeight.Bold, testo, cifreUguali = true, barrato = c.soppresso), maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 44.dp))
        Text(c.treno, style = stile(13, colore = testo2), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (conBinario && binario != null) {
            if (prima != null) Text(prima, style = stile(11, colore = testo2, barrato = true))
            val (fondo, bordo, colore) = when {
                prima != null -> Triple(Color(0xFFFFF1E2), Color(0xFFE2B48A), Color(0xFF8F4F14))
                c.binarioConfermato -> Triple(Color(0xFFD8F4EA), Color(0xFFD8F4EA), Color(0xFF00513A))
                else -> Triple(Color.Transparent, Color(0xFF74857D), testo2)
            }
            Box(
                Modifier.height(20.dp).widthIn(min = 26.dp).background(fondo, forma).border(1.dp, bordo, forma).padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) { Text(binario, style = stile(12, FontWeight.Bold, colore)) }
        }
        val colore = when (c.gravita) {
            GravitaRitardo.MOLTO -> Color(0xFFB3261E)
            GravitaRitardo.POCO -> Color(0xFF8F4F14)
            else -> Color(0xFF00703E)
        }
        Text(c.ritardoTesto, style = stile(15, FontWeight.Bold, colore), textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 44.dp))
    }
}

/** Le scelte del widget [id], o di quelli nuovi ([ScelteWidget.MODELLO], da Impostazioni). */
@Composable
fun SchermataWidget(app: MioTrenoApp, id: Int, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val stato by app.stato.collectAsStateWithLifecycle()
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    val girare = remember(stato) { app.dati.ritornoDalle13Da(stato) }
    var o by remember { mutableStateOf(ScelteWidget.leggi(contesto, id)) }
    var pagina by remember { mutableStateOf(PaginaPolso(null, emptyList(), false)) }
    LaunchedEffect(o.trattaId, o.ritorno, o.nascosti, tratte) {
        // Solo il titolo, intanto che arrivano i treni.
        val adesso = adessoMs()
        pagina = PaginaPolso(SchedaWidget.intestazione(o, SchedaWidget.verso(o, tratte, girare, adesso)), pagina.corse, false)
        delay(300)
        pagina = SchedaWidget.pagina(app.leFrecce, app.viaggiaTreno, o, tratte, girare, 3, adesso)
    }
    // Il titolo cambia mentre si scrive, senza riscaricare i treni.
    val titolo = SchedaWidget.intestazione(o, SchedaWidget.verso(o, tratte, girare, adessoMs()))
    val nuovo = id == ScelteWidget.MODELLO
    DisposableEffect(Unit) { onDispose { WidgetTratta.aggiornaDopo(contesto) } }
    ContenutoWidget(
        o = o, tratte = tratte, ritorno = o.ritorno ?: girare, anteprima = pagina.copy(titolo = titolo), ora = OraRoma.oraMinuti(adessoMs()),
        pulsante = Testi.t(if (nuovo) Chiave.WIDGET_METTI else Chiave.WIDGET_FATTO),
        onCambia = {
            o = it
            ScelteWidget.scrivi(contesto, id, it)
        },
        onPulsante = {
            if (!nuovo) {
                onIndietro()
            } else {
                val gestore = AppWidgetManager.getInstance(contesto)
                val messo = gestore.isRequestPinAppWidgetSupported &&
                    gestore.requestPinAppWidget(ComponentName(contesto, RicevitoreWidgetTratta::class.java), null, null)
                if (!messo) Toast.makeText(contesto, Testi.t(Chiave.WIDGET_STATO), Toast.LENGTH_LONG).show()
            }
        },
        onIndietro = onIndietro,
    )
}
