@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.viaggi.RiepilogoViaggi
import it.miotreno.core.viaggi.Statistiche
import it.miotreno.core.viaggi.Viaggio

/** Funzioni «Il tuo mese in treno» e «Il tuo anno in treno»: dai treni seguiti fino all'arrivo. */
@Composable
fun SchermataRiepilogoViaggi(app: MioTrenoApp, annuale: Boolean, onIndietro: () -> Unit) {
    val viaggi by app.viaggi.collectAsStateWithLifecycle()
    val oggi = remember { OraRoma.daEpoch(adessoMs()) }
    // Mesi dall'anno 0 (per il mese) o anni (per l'anno): si scorre con le frecce.
    var periodo by rememberSaveable { mutableIntStateOf(if (annuale) oggi.anno else oggi.anno * 12 + oggi.mese - 1) }
    val anno = if (annuale) periodo else periodo / 12
    val mese = periodo % 12 + 1
    val r = remember(viaggi, periodo) { if (annuale) Statistiche.anno(viaggi, anno) else Statistiche.mese(viaggi, anno, mese) }
    val delPeriodo = remember(viaggi, periodo) {
        viaggi.filter { val d = OraRoma.daEpoch(it.partenzaMs); d.anno == anno && (annuale || d.mese == mese) }
    }
    val titolo = if (annuale) Testi.t(Chiave.ANNO_IN_TRENO, anno.toString()) else Testi.t(Chiave.MESE_IN_TRENO, Formati.nomeMese(mese))
    val ultimo = if (annuale) oggi.anno else oggi.anno * 12 + oggi.mese - 1

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(titolo) },
            navigationIcon = {
                IconButton(onClick = onIndietro) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = Testi.t(Chiave.INDIETRO))
                }
            },
            actions = {
                IconButton(onClick = { periodo-- }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = Testi.t(Chiave.PERIODO_PRECEDENTE))
                }
                IconButton(onClick = { periodo++ }, enabled = periodo < ultimo) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = Testi.t(Chiave.PERIODO_SUCCESSIVO))
                }
            },
        )
        LazyColumn(Modifier.fillMaxSize()) {
            if (!annuale) {
                item {
                    Text(
                        Formati.nomeMese(mese).replaceFirstChar { it.uppercase() } + " $anno",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            if (r.viaggi == 0) {
                item { Messaggio(Testi.t(Chiave.STAT_NESSUN_VIAGGIO)) }
            } else {
                item { Numeri(r) }
                item { Barre(r, annuale) }
                item { TreniDelPeriodo(r) }
            }
            item {
                Text(
                    Testi.t(Chiave.STAT_NOTA),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            if (!annuale && delPeriodo.isNotEmpty()) {
                item { TitoloSezione(Testi.t(Chiave.STAT_VIAGGI_ELENCO)) }
                items(delPeriodo, key = { it.id }) { v -> RigaViaggio(v) { app.diario.togli(v.id) } }
            }
        }
    }
}

@Composable
private fun Numeri(r: RiepilogoViaggi) {
    val c = LocalColoriStato.current
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Numero(r.viaggi.toString(), Testi.t(Chiave.STAT_VIAGGI), null, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            Numero(
                r.inOrario.toString(), Testi.t(Chiave.STAT_IN_ORARIO),
                Testi.t(Chiave.STAT_IN_ORARIO_NOTA, (r.percentualeInOrario ?: 0).toString()), c.ok, Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Numero(
                "${r.minutiPersi}′", Testi.t(Chiave.STAT_MINUTI_PERSI),
                Testi.t(Chiave.STAT_MINUTI_NOTA, Formati.decimi(r.minutiAViaggioPer10)), c.avviso, Modifier.weight(1f),
            )
            Numero(
                r.soppressi.toString(), Testi.t(Chiave.STAT_SOPPRESSI), null,
                if (r.soppressi > 0) c.errore else MaterialTheme.colorScheme.onSurface, Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Numero(valore: String, nome: String, nota: String?, colore: Color, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(14.dp).semantics(mergeDescendants = true) {}) {
            Text(valore, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = colore)
            Text(nome, style = MaterialTheme.typography.bodyMedium)
            if (nota != null) Text(nota, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Minuti persi per settimana o per mese, come barre; la peggiore in arancione. */
@Composable
private fun Barre(r: RiepilogoViaggi, annuale: Boolean) {
    val c = LocalColoriStato.current
    val massimo = (r.perPeriodo.maxOrNull() ?: 0).coerceAtLeast(1)
    val peggiore = r.periodoPeggiore
    val frase = peggiore?.let { i ->
        if (annuale) {
            Testi.t(Chiave.STAT_MESE_PEGGIORE, Formati.nomeMese(i + 1), r.perPeriodo[i].toString())
        } else {
            Testi.t(Chiave.STAT_SETTIMANA_PEGGIORE, r.etichette[i], r.perPeriodo[i].toString())
        }
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            Testi.t(if (annuale) Chiave.STAT_PER_MESE else Chiave.STAT_PER_SETTIMANA),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Row(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .padding(top = 8.dp)
                .clearAndSetSemantics { if (frase != null) contentDescription = frase },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            r.perPeriodo.forEachIndexed { i, minuti ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!annuale) Text(minuti.toString(), style = MaterialTheme.typography.labelSmall)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height((70 * minuti / massimo).coerceAtLeast(2).dp)
                            .background(if (i == peggiore) c.avviso else MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)),
                    )
                    Text(
                        if (annuale) Formati.nomeMese(i + 1).take(1).uppercase() else r.etichette[i],
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (frase != null) Text(frase, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun TreniDelPeriodo(r: RiepilogoViaggi) {
    Column {
        TitoloSezione(Testi.t(Chiave.STAT_TRENI))
        r.piuAffidabile?.let {
            ListItem(
                overlineContent = { Text(Testi.t(Chiave.STAT_PIU_AFFIDABILE)) },
                headlineContent = { Text(it.nome) },
                supportingContent = { Text(Testi.t(Chiave.STAT_VOLTE_IN_ORARIO, it.inOrario.toString(), it.volte.toString())) },
            )
        }
        r.menoAffidabile?.let {
            ListItem(
                overlineContent = { Text(Testi.t(Chiave.STAT_MENO_AFFIDABILE)) },
                headlineContent = { Text(it.nome) },
                supportingContent = { Text(Testi.t(Chiave.STAT_RITARDO_MEDIO, it.ritardoMedio.toString())) },
            )
        }
        r.piuPreso?.let {
            ListItem(
                overlineContent = { Text(Testi.t(Chiave.STAT_PIU_PRESO)) },
                headlineContent = { Text(it.nome) },
                supportingContent = { Text(Testi.t(Chiave.STAT_VOLTE, it.volte.toString())) },
            )
        }
        r.ritardoPiuLungo?.let {
            ListItem(
                overlineContent = { Text(Testi.t(Chiave.STAT_RITARDO_PIU_LUNGO)) },
                headlineContent = { Text(OraRoma.data(it.partenzaMs) + " · " + it.sigla) },
                trailingContent = { EtichettaRitardo(it.ritardo, false) },
            )
        }
    }
}

@Composable
private fun RigaViaggio(v: Viaggio, onTogli: () -> Unit) {
    ListItem(
        headlineContent = { Text("${OraRoma.data(v.partenzaMs)} · ${v.nomeConOrario}") },
        supportingContent = { Text("${v.da} → ${v.a}") },
        leadingContent = { EtichettaRitardo(v.ritardo, v.soppresso) },
        trailingContent = {
            IconButton(onClick = onTogli) {
                Icon(Icons.Filled.Delete, contentDescription = Testi.t(Chiave.ELIMINA) + " " + v.sigla)
            }
        },
    )
    HorizontalDivider()
}
