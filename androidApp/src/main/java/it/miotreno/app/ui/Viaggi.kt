@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import it.miotreno.core.modello.NomiTreni
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import it.miotreno.core.viaggi.NotaSpese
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
/** Un viaggio della lista: «Giovedì 12 novembre · Roma Termini → Milano Centrale · Frecciarossa 9524 · 7:10». */
data class VoceLavoro(val id: String, val data: String, val tratta: String, val treno: String, val prezzo: String?)

class AzioniLavoro(
    val onIndietro: () -> Unit = {},
    val onMesePrima: () -> Unit = {},
    val onMeseDopo: () -> Unit = {},
    val onPrezzo: (String) -> Unit = {},
    val onSegna: (String) -> Unit = {},
    val onCsv: () -> Unit = {},
    val onPdf: () -> Unit = {},
)

/** «Viaggi di lavoro» come nella tavola M3-NotaSpese. */
@Composable
fun ContenutoViaggiLavoro(
    etichetta: String,
    totale: String,
    daCompletare: Int,
    voci: List<VoceLavoro>,
    altri: List<VoceLavoro>,
    file: String?,
    azioni: AzioniLavoro,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.FUNZIONE_NOTA_SPESE), azioni.onIndietro, altezza = 60.dp) {
            PulsanteIcona(Icone.Indietro, Testi.t(Chiave.MESE_SCORSO), azioni.onMesePrima, tinta = p.testo2)
            PulsanteIcona(Icone.Avanti, Testi.t(Chiave.MESE_DOPO), azioni.onMeseDopo, tinta = p.testo2)
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().background(p.marchio, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 14.dp)
                    .semantics(mergeDescendants = true) { },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(etichetta.uppercase(), style = stile(12, FontWeight.Bold, Color(0xFFC9F2E1)).copy(letterSpacing = 1.sp))
                Text(totale, style = stile(28, FontWeight.Bold, Color.White))
                if (voci.isNotEmpty()) {
                    val (sfondo, colore) = if (daCompletare > 0) p.avvisoSfondo to p.avviso else p.tonale to p.suTonale
                    Box(Modifier.padding(top = 2.dp).height(28.dp).background(sfondo, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        Text(
                            when (daCompletare) {
                                0 -> Testi.t(Chiave.PREZZI_COMPLETI)
                                1 -> Testi.t(Chiave.UN_PREZZO_DA_COMPLETARE)
                                else -> Testi.t(Chiave.PREZZI_DA_COMPLETARE, daCompletare.toString())
                            },
                            style = stile(13, FontWeight.Bold, colore),
                        )
                    }
                }
            }
            if (voci.isNotEmpty()) {
                GruppoRighe { voci.forEachIndexed { i, v -> RigaLavoro(v, i == 0, azioni) } }
            }
            Text(Testi.t(Chiave.NOTA_SEGNA_LAVORO), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
            if (voci.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(p.primario).clickable(role = Role.Button, onClick = azioni.onCsv),
                        contentAlignment = Alignment.Center,
                    ) { Text(Testi.t(Chiave.ESPORTA_FOGLIO), style = stile(15, FontWeight.Medium, p.suPrimario)) }
                    PulsanteContorno(Testi.t(Chiave.ESPORTA_PDF), null, azioni.onPdf, Modifier.weight(1f))
                }
            }
            if (file != null) {
                Text(
                    file, style = stile(13, colore = p.suTonale),
                    modifier = Modifier.fillMaxWidth().background(p.tonale, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            Text(Testi.t(Chiave.NOTA_FILE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
            if (altri.isNotEmpty()) {
                TitoloGruppo(Testi.t(Chiave.ALTRI_VIAGGI_MESE), sopra = 4)
                GruppoRighe {
                    altri.forEachIndexed { i, v ->
                        Separatore(i == 0)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(v.data.uppercase(), style = stile(12, FontWeight.Bold, p.testo2))
                                TestoTratta(v.tratta, stile(15, FontWeight.Medium, p.testo), righe = 2)
                                Text(v.treno, style = stile(12, colore = p.testo2))
                            }
                            ChipScelta(Testi.t(Chiave.SEGNA_LAVORO), false) { azioni.onSegna(v.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaLavoro(v: VoceLavoro, primo: Boolean, azioni: AzioniLavoro) {
    val p = colori
    Separatore(primo)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(v.data.uppercase(), style = stile(12, FontWeight.Bold, p.testo2))
            TestoTratta(v.tratta, stile(15, FontWeight.Medium, p.testo), righe = 2)
            TestoTratta(v.treno, stile(12, colore = p.testo2))
        }
        if (v.prezzo != null) {
            Column(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { azioni.onPrezzo(v.id) },
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(v.prezzo, style = stile(15, FontWeight.Bold, p.testo, cifreUguali = true))
                Text(Testi.t(Chiave.SCRITTO_DA_TE), style = stile(11, colore = p.testo2))
            }
        } else {
            Box(
                Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, p.bordo, RoundedCornerShape(18.dp))
                    .clickable(role = Role.Button) { azioni.onPrezzo(v.id) }.padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text(Testi.t(Chiave.AGGIUNGI_PREZZO), style = stile(13, FontWeight.Medium, p.primario)) }
        }
    }
}

private fun voceLavoro(v: Viaggio): VoceLavoro {
    val d = OraRoma.daEpoch(v.partenzaMs)
    val giorno = "${Formati.nomeGiorno(d.giornoSettimana)} ${d.giorno} ${Formati.nomeMese(d.mese)}"
    val nome = "${NomiTreni.lungo(v.categoria)} ${v.sigla.substringAfterLast(' ')}".trim()
    return VoceLavoro(v.id, giorno, "${v.da} → ${v.a}", "$nome · ${OraRoma.oraMinuti(v.partenzaMs)}", v.prezzoCentesimi?.let { Formati.euro(it) })
}

/** Funzioni › Viaggi di lavoro: i viaggi del mese segnati come lavoro, con il prezzo, da esportare. */
@Composable
fun SchermataViaggiLavoro(app: MioTrenoApp, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val viaggi by app.viaggi.collectAsStateWithLifecycle()
    val oggi = remember { OraRoma.daEpoch(adessoMs()) }
    var periodo by remember { mutableIntStateOf(oggi.anno * 12 + oggi.mese - 1) }
    val anno = periodo / 12
    val mese = periodo % 12 + 1
    val lavoro = remember(viaggi, periodo) { NotaSpese.delMese(viaggi, anno, mese) }
    val altri = remember(viaggi, periodo) {
        viaggi.filter { val d = OraRoma.daEpoch(it.partenzaMs); !it.lavoro && d.anno == anno && d.mese == mese }.sortedBy { it.partenzaMs }
    }
    var daPrezzare by remember { mutableStateOf<Viaggio?>(null) }
    var file by remember { mutableStateOf<String?>(null) }
    val nomeMese = "${Formati.nomeMese(mese).replaceFirstChar { it.uppercase() }} $anno"
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            file = runCatching {
                contesto.contentResolver.openOutputStream(uri, "wt")?.use { it.write(NotaSpese.csv(lavoro).toByteArray()) }
                Testi.t(Chiave.FILE_SALVATO)
            }.getOrElse { Testi.t(Chiave.ERRORE_RETE) }
        }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            file = runCatching {
                contesto.contentResolver.openOutputStream(uri, "wt")?.use { scriviPdf(it, nomeMese, lavoro) }
                Testi.t(Chiave.FILE_SALVATO)
            }.getOrElse { Testi.t(Chiave.ERRORE_RETE) }
        }
    }
    ContenutoViaggiLavoro(
        etichetta = Testi.t(Chiave.NOTA_SPESE_ETICHETTA, nomeMese, lavoro.size.toString()),
        totale = Formati.euro(NotaSpese.totale(lavoro)),
        daCompletare = lavoro.count { it.prezzoCentesimi == null },
        voci = lavoro.map(::voceLavoro),
        altri = altri.map(::voceLavoro),
        file = file,
        azioni = AzioniLavoro(
            onIndietro = onIndietro,
            onMesePrima = { periodo-- },
            onMeseDopo = { if (periodo < oggi.anno * 12 + oggi.mese - 1) periodo++ },
            onPrezzo = { id -> daPrezzare = viaggi.firstOrNull { it.id == id } },
            onSegna = { id -> daPrezzare = viaggi.firstOrNull { it.id == id } },
            onCsv = { csv.launch(NotaSpese.nomeFile(anno, mese)) },
            onPdf = { pdf.launch(NotaSpese.nomeFile(anno, mese).removeSuffix(".csv") + ".pdf") },
        ),
    )

    daPrezzare?.let { v ->
        var prezzo by remember(v.id) { mutableStateOf(v.prezzoCentesimi?.let { Formati.euro(it).filter { c -> c.isDigit() || c == ',' || c == '.' } } ?: "") }
        AlertDialog(
            onDismissRequest = { daPrezzare = null },
            containerColor = colori.superficie,
            title = { Text(Testi.t(Chiave.NOTA_SPESE_LAVORO), style = stile(22, colore = colori.testo)) },
            text = {
                OutlinedTextField(
                    value = prezzo,
                    onValueChange = { nuovo -> prezzo = nuovo.filter { it.isDigit() || it == ',' || it == '.' }.take(8) },
                    label = { Text(Testi.t(Chiave.PREZZO_BIGLIETTO)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    app.diario.segnaLavoro(v.id, true, centesimiDa(prezzo))
                    daPrezzare = null
                }) { Text(Testi.t(Chiave.SALVA), style = stile(14, FontWeight.Medium, colori.primario)) }
            },
            dismissButton = {
                Row {
                    if (v.lavoro) {
                        TextButton(onClick = {
                            app.diario.segnaLavoro(v.id, false, v.prezzoCentesimi)
                            daPrezzare = null
                        }) { Text(Testi.t(Chiave.RIMUOVI), style = stile(14, FontWeight.Medium, colori.errore)) }
                    }
                    TextButton(onClick = { daPrezzare = null }) { Text(Testi.t(Chiave.ANNULLA), style = stile(14, FontWeight.Medium, colori.primario)) }
                }
            },
        )
    }
}

/** Il PDF della nota spese: una tabella su pagine A4, con il totale in fondo. */
private fun scriviPdf(uscita: java.io.OutputStream, mese: String, viaggi: List<Viaggio>) {
    val documento = android.graphics.pdf.PdfDocument()
    val larghezza = 595
    val altezza = 842
    val testo = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f }
    val grassetto = android.graphics.Paint(testo).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD }
    val colonne = listOf(40f, 140f, 360f, 500f)
    var numero = 1
    var pagina = documento.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(larghezza, altezza, numero).create())
    var y = 60f
    fun intestazione() {
        grassetto.textSize = 16f
        pagina.canvas.drawText(Testi.t(Chiave.PDF_TITOLO, mese), 40f, y, grassetto)
        grassetto.textSize = 10f
        y += 30f
        listOf(Chiave.PDF_DATA, Chiave.PDF_TRATTA, Chiave.PDF_TRENO, Chiave.PDF_PREZZO).forEachIndexed { i, k ->
            pagina.canvas.drawText(Testi.t(k), colonne[i], y, grassetto)
        }
        y += 18f
    }
    intestazione()
    for (v in viaggi) {
        if (y > altezza - 60) {
            documento.finishPage(pagina)
            pagina = documento.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(larghezza, altezza, ++numero).create())
            y = 60f
            intestazione()
        }
        val c = pagina.canvas
        c.drawText(OraRoma.data(v.partenzaMs), colonne[0], y, testo)
        c.drawText("${v.da} → ${v.a}".take(42), colonne[1], y, testo)
        c.drawText(v.nomeConOrario, colonne[2], y, testo)
        c.drawText(v.prezzoCentesimi?.let { Formati.euro(it) } ?: "–", colonne[3], y, testo)
        y += 16f
    }
    y += 8f
    pagina.canvas.drawText(Testi.t(Chiave.PDF_TOTALE), colonne[2], y, grassetto)
    pagina.canvas.drawText(Formati.euro(NotaSpese.totale(viaggi)), colonne[3], y, grassetto)
    documento.finishPage(pagina)
    documento.writeTo(uscita)
    documento.close()
}

/** "35", "35,50", "35.5" → centesimi; vuoto o non valido → null. */
internal fun centesimiDa(testo: String): Int? {
    val valore = testo.trim().replace(',', '.').toDoubleOrNull() ?: return null
    return (valore * 100 + 0.5).toInt().takeIf { it > 0 }
}
