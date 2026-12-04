package it.miotreno.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.viaggi.RiepilogoViaggi
import it.miotreno.core.viaggi.Statistiche
import it.miotreno.core.viaggi.TrenoFrequente
import java.io.File
import kotlin.math.roundToInt

/** Una casella dei numeri: «38 · viaggi · 21 giorni feriali». */
data class Casella(val valore: String, val nome: String, val nota: String?, val colore: Colore)

/** Colori delle caselle e dei record, dalle tavole. */
enum class Colore { TESTO, BUONO, AVVISO, ERRORE }

/** Una riga dei treni o dei record: «Il più affidabile · Regionale 3216 delle 8:27 · 29 volte su 30». */
data class RigaRecord(val titolo: String, val nome: String, val valore: String, val colore: Colore)

@Composable
private fun colore(c: Colore): Color = when (c) {
    Colore.TESTO -> colori.testo
    Colore.BUONO -> colori.suTonale
    Colore.AVVISO -> colori.avviso
    Colore.ERRORE -> colori.errore
}

@Composable
private fun Caselle(caselle: List<Casella>, dimensione: Int) {
    val p = colori
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        caselle.chunked(2).forEach { coppia ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                coppia.forEach { c ->
                    Column(
                        Modifier.weight(1f).scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(c.valore, style = stile(dimensione, FontWeight.Bold, colore(c.colore)).copy(lineHeight = (dimensione * 1.1f).sp))
                        Text(c.nome, style = stile(14, FontWeight.Medium, p.testo))
                        if (c.nota != null) Text(c.nota, style = stile(12, colore = p.testo2))
                    }
                }
                if (coppia.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

/** Le barre dei minuti persi: la più alta in arancio, come nelle tavole. */
@Composable
private fun Barre(titolo: String, valori: List<Int>, etichette: List<String>, descrizione: String, conNumeri: Boolean, altezza: Int, nota: String?) {
    val p = colori
    val massimo = (valori.maxOrNull() ?: 0).coerceAtLeast(1)
    Column(
        Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp).semantics { contentDescription = descrizione },
        verticalArrangement = Arrangement.spacedBy(if (conNumeri) 10.dp else 8.dp),
    ) {
        Text(titolo, style = stile(14, FontWeight.Medium, p.testo))
        Row(
            Modifier.fillMaxWidth().height((altezza + if (conNumeri) 44 else 0).dp).clearAndSetSemantics { },
            horizontalArrangement = Arrangement.spacedBy(if (conNumeri) 12.dp else 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            valori.forEachIndexed { i, v ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (conNumeri) Text(v.toString(), style = stile(12, FontWeight.Bold, p.testo))
                    Box(
                        Modifier.fillMaxWidth().height((v * altezza / massimo).coerceAtLeast(2).dp)
                            .background(
                                if (v == massimo && v > 0) p.avviso else p.linea,
                                RoundedCornerShape(topStart = if (conNumeri) 6.dp else 4.dp, topEnd = if (conNumeri) 6.dp else 4.dp, bottomStart = 2.dp, bottomEnd = 2.dp),
                            ),
                    )
                    if (conNumeri) Text(etichette.getOrElse(i) { "" }, style = stile(11, colore = p.testo2), maxLines = 1)
                }
            }
        }
        if (!conNumeri) {
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                etichette.forEach { Text(it, style = stile(10, colore = p.testo2), textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
            }
        }
        if (nota != null) Text(nota, style = stile(12, colore = p.testo2))
    }
}

@Composable
private fun Record(righe: List<RigaRecord>) {
    val p = colori
    Column(Modifier.fillMaxWidth().scheda(p, 16.dp)) {
        righe.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.divisore))
            Column(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
                Text(r.titolo, style = stile(12, colore = p.testo2))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(r.nome, style = stile(15, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f))
                    Text(r.valore, style = stile(13, FontWeight.Medium, colore(r.colore)))
                }
            }
        }
    }
}

@Composable
private fun Titoletto(testo: String) {
    Text(testo, style = stile(13, FontWeight.Bold, colori.testo2), modifier = Modifier.padding(top = 4.dp))
}

/** «Il tuo novembre in treno» come nella tavola M3-Mese. */
@Composable
fun ContenutoMese(
    titolo: String,
    sottotitolo: String,
    caselle: List<Casella>,
    settimane: List<Int>,
    etichette: List<String>,
    treni: List<RigaRecord>,
    ritardo: Pair<String, String>?,
    vuoto: Boolean,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(titolo, onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(sottotitolo, style = stile(14, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp))
            if (vuoto) {
                Messaggio(Testi.t(Chiave.STAT_NESSUN_VIAGGIO))
            } else {
                Caselle(caselle, 28)
                Barre(
                    Testi.t(Chiave.STAT_PER_SETTIMANA), settimane, etichette,
                    Testi.t(Chiave.STAT_PER_SETTIMANA) + ": " + etichette.zip(settimane).joinToString(", ") { "${it.first} ${it.second}" },
                    conNumeri = true, altezza = 84, nota = null,
                )
                if (treni.isNotEmpty()) {
                    Titoletto(Testi.t(Chiave.STAT_TRENI))
                    Record(treni)
                }
                if (ritardo != null) {
                    Titoletto(Testi.t(Chiave.STAT_RITARDO_PIU_LUNGO))
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(ritardo.first, style = stile(15, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f))
                        Box(Modifier.height(26.dp).background(p.erroreSfondo, RoundedCornerShape(13.dp)).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                            Text(ritardo.second, style = stile(13, FontWeight.Bold, p.errore))
                        }
                    }
                }
            }
            Text(Testi.t(Chiave.STAT_NOTA_MESE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

/** «Il tuo 2026 in treno» come nella tavola M3-Anno. */
@Composable
fun ContenutoAnno(
    titolo: String,
    sottotitolo: String?,
    viaggi: String,
    km: String,
    paragone: String?,
    caselle: List<Casella>,
    mesi: List<Int>,
    notaMesi: String?,
    record: List<RigaRecord>,
    vuoto: Boolean,
    condivisa: Boolean,
    onCondividi: () -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(titolo, onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (sottotitolo != null) Text(sottotitolo, style = stile(13, colore = p.testo2), modifier = Modifier.padding(horizontal = 2.dp))
            if (vuoto) {
                Messaggio(Testi.t(Chiave.STAT_NESSUN_VIAGGIO))
            } else {
                Column(
                    Modifier.fillMaxWidth().background(p.marchio, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 18.dp)
                        .semantics(mergeDescendants = true) { },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(viaggi, style = stile(44, FontWeight.Bold, Color.White).copy(lineHeight = 44.sp))
                    Text(km, style = stile(18, FontWeight.Medium, Color(0xFF7FDBB5)))
                    if (paragone != null) Text(paragone, style = stile(14, colore = Color(0xFFC9F2E1)))
                }
                Caselle(caselle, 26)
                val iniziali = Testi.t(Chiave.INIZI_MESI).split(',')
                Barre(
                    Testi.t(Chiave.STAT_PER_MESE), mesi, iniziali.take(mesi.size),
                    Testi.t(Chiave.STAT_PER_MESE) + ": " + mesi.mapIndexed { i, v -> "${Formati.nomeMese(i + 1)} $v" }.joinToString(", "),
                    conNumeri = false, altezza = 80, nota = notaMesi,
                )
                if (record.isNotEmpty()) {
                    Titoletto(Testi.t(Chiave.STAT_RECORD))
                    Record(record)
                }
                Box(
                    Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(p.primario)
                        .clickable(role = Role.Button, onClick = onCondividi),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(Testi.t(Chiave.CONDIVIDI_ANNO), style = stile(16, FontWeight.Medium, p.suPrimario))
                }
                Text(
                    Testi.t(if (condivisa) Chiave.CONDIVIDI_ANNO_PRONTA else Chiave.CONDIVIDI_ANNO_NOTA),
                    style = stile(12, colore = if (condivisa) p.suTonale else p.testo2), textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(Testi.t(Chiave.STAT_NOTA_ANNO), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

// --- Dai viaggi alle tavole -------------------------------------------------------------------------

/** Chilometri stimati per viaggio, come scritto nelle tavole. */
private const val KM_A_VIAGGIO = 10

/** kg di CO₂ risparmiati per km rispetto all'auto (0,16 − 0,03, come nel dettaglio). */
private const val CO2_RISPARMIO_KM = 0.13

/** «REG 3216 · 8:27» → «Regionale 3216 delle 8:27». */
private fun nomeTreno(t: TrenoFrequente): String {
    val (sigla, ora) = t.nome.split(" · ").let { it[0] to it.getOrNull(1) }
    val codice = sigla.substringBefore(' ')
    val numero = sigla.substringAfter(' ', "")
    val nome = "${NomiTreni.lungo(codice)} $numero".trim()
    return if (ora != null) Testi.t(Chiave.TRENO_DELLE, nome, ora) else nome
}

private fun caselleBase(r: RiepilogoViaggi): Pair<Casella, Casella> {
    val inOrario = Casella(
        r.inOrario.toString(), Testi.t(Chiave.STAT_IN_ORARIO_NOME),
        Testi.t(Chiave.STAT_IN_ORARIO_NOTA, (r.percentualeInOrario ?: 0).toString()), Colore.BUONO,
    )
    val co2 = Casella(
        "~${(r.viaggi * KM_A_VIAGGIO * CO2_RISPARMIO_KM).roundToInt()} kg", Testi.t(Chiave.STAT_CO2_NOME), Testi.t(Chiave.STAT_CO2_NOTA), Colore.TESTO,
    )
    return inOrario to co2
}

@Composable
fun SchermataMese(app: MioTrenoApp, onIndietro: () -> Unit) {
    val viaggi by app.viaggi.collectAsStateWithLifecycle()
    val adesso = remember { adessoMs() }
    val oggi = OraRoma.daEpoch(adesso)
    val r = remember(viaggi) { Statistiche.mese(viaggi, oggi.anno, oggi.mese) }
    val delMese = viaggi.filter { val d = OraRoma.daEpoch(it.partenzaMs); d.anno == oggi.anno && d.mese == oggi.mese }
    val giorni = delMese.map { OraRoma.daEpoch(it.partenzaMs) }.filter { it.giornoSettimana <= 5 }.map { it.giorno }.distinct().size
    val tratta = remember { app.dati.tratte().firstOrNull() }
    val nomeMese = Formati.nomeMese(oggi.mese)
    val (inOrario, co2) = caselleBase(r)
    val treni = listOfNotNull(
        r.piuAffidabile?.let { RigaRecord(Testi.t(Chiave.STAT_PIU_AFFIDABILE), nomeTreno(it), Testi.t(Chiave.STAT_VOLTE_IN_ORARIO, it.inOrario.toString(), it.volte.toString()), Colore.BUONO) },
        r.menoAffidabile?.let { RigaRecord(Testi.t(Chiave.STAT_MENO_AFFIDABILE), nomeTreno(it), Testi.t(Chiave.STAT_RITARDO_MEDIO, it.ritardoMedio.toString()), Colore.ERRORE) },
    )
    val lungo = r.ritardoPiuLungo?.let { v ->
        val d = OraRoma.daEpoch(v.partenzaMs)
        val giorno = "${Formati.nomeGiorno(d.giornoSettimana).replaceFirstChar { it.uppercase() }} ${d.giorno} ${Formati.nomeMese(d.mese)}"
        Testi.t(Chiave.STAT_RITARDO_GIORNO, giorno, "${NomiTreni.lungo(v.categoria)} ${v.sigla.substringAfterLast(' ')}".trim()) to "+${v.ritardo} min"
    }
    ContenutoMese(
        titolo = Testi.t(Chiave.MESE_IN_TRENO, nomeMese),
        sottotitolo = listOfNotNull("${nomeMese.replaceFirstChar { it.uppercase() }} ${oggi.anno}", tratta?.let { "${it.da.nomeBello} ↔ ${it.a.nomeBello}" }).joinToString(" · "),
        caselle = listOf(
            Casella(r.viaggi.toString(), Testi.t(Chiave.STAT_VIAGGI_NOME), Testi.t(Chiave.STAT_GIORNI_FERIALI, giorni.toString()), Colore.TESTO),
            inOrario,
            Casella("${r.minutiPersi}′", Testi.t(Chiave.STAT_PERSI_NOME), Testi.t(Chiave.STAT_MINUTI_VIAGGIO, Formati.decimi(r.minutiAViaggioPer10)), Colore.AVVISO),
            co2,
        ),
        settimane = r.perPeriodo,
        etichette = r.etichette,
        treni = treni,
        ritardo = lungo,
        vuoto = r.viaggi == 0,
        onIndietro = onIndietro,
    )
}

@Composable
fun SchermataAnno(app: MioTrenoApp, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val viaggi by app.viaggi.collectAsStateWithLifecycle()
    val adesso = remember { adessoMs() }
    val oggi = OraRoma.daEpoch(adesso)
    val r = remember(viaggi) { Statistiche.anno(viaggi, oggi.anno) }
    var condivisa by remember { mutableStateOf(false) }
    val km = r.viaggi * KM_A_VIAGGIO
    val paragone = when {
        km > 6900 -> Testi.t(Chiave.KM_NEW_YORK)
        km > 2400 -> Testi.t(Chiave.KM_MOSCA)
        km > 1430 -> Testi.t(Chiave.KM_LONDRA)
        km > 1100 -> Testi.t(Chiave.KM_PARIGI)
        km > 480 -> Testi.t(Chiave.KM_MILANO)
        else -> null
    }
    val mesi = r.perPeriodo.take(if (oggi.mese == 12 && oggi.giorno == 31) 12 else oggi.mese)
    val peggiore = mesi.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }
    val (inOrario, co2) = caselleBase(r)
    val ore = r.minutiPersi / 60
    val caselle = listOf(
        Casella(Testi.t(Chiave.STAT_PERCENTO, (r.percentualeInOrario ?: 0).toString()), Testi.t(Chiave.STAT_IN_ORARIO_NOME), inOrario.nota, Colore.BUONO),
        Casella(
            if (ore >= 1) Testi.t(Chiave.STAT_ORE_PERSE, ore.toString()) else "${r.minutiPersi}′", Testi.t(Chiave.STAT_PERSI_NOME),
            Testi.t(Chiave.STAT_MINUTI_PER_VIAGGIO, Formati.migliaia(r.minutiPersi), Formati.decimi(r.minutiAViaggioPer10)), Colore.AVVISO,
        ),
        co2,
        Casella(r.soppressi.toString(), Testi.t(Chiave.STAT_SOPPRESSI_NOME), Testi.t(Chiave.STAT_SOPPRESSI_NOTA), Colore.TESTO),
    )
    val record = listOfNotNull(
        r.piuPreso?.let { RigaRecord(Testi.t(Chiave.STAT_PIU_PRESO), nomeTreno(it), Testi.t(Chiave.STAT_VOLTE, it.volte.toString()), Colore.TESTO) },
        r.piuAffidabile?.let {
            RigaRecord(Testi.t(Chiave.STAT_PIU_AFFIDABILE), nomeTreno(it), Testi.t(Chiave.STAT_IN_ORARIO_PERCENTO, (it.inOrario * 100 / it.volte).toString()), Colore.BUONO)
        },
        r.ritardoPiuLungo?.let { v ->
            val d = OraRoma.daEpoch(v.partenzaMs)
            val giorno = "${Formati.nomeGiorno(d.giornoSettimana)} ${d.giorno} ${Formati.nomeMese(d.mese)}"
            RigaRecord(
                Testi.t(Chiave.STAT_RITARDO_PIU_LUNGO),
                Testi.t(Chiave.STAT_RITARDO_GIORNO, "${NomiTreni.lungo(v.categoria)} ${v.sigla.substringAfterLast(' ')}".trim(), giorno),
                "+${v.ritardo} min", Colore.ERRORE,
            )
        },
    )
    val ultimoGiorno = oggi.mese == 12 && oggi.giorno == 31
    ContenutoAnno(
        titolo = Testi.t(Chiave.ANNO_IN_TRENO, oggi.anno.toString()),
        sottotitolo = if (ultimoGiorno) null else Testi.t(Chiave.ANNO_DAL, "${oggi.giorno} ${Formati.nomeMese(oggi.mese)}"),
        viaggi = Testi.t(Chiave.ANNO_VIAGGI, Formati.migliaia(r.viaggi)),
        km = Testi.t(Chiave.ANNO_KM, Formati.migliaia(km)),
        paragone = paragone,
        caselle = caselle,
        mesi = mesi,
        notaMesi = peggiore?.let { Testi.t(Chiave.STAT_MESE_PEGGIORE, Formati.nomeMese(it.index + 1), it.value.toString()) },
        record = record,
        vuoto = r.viaggi == 0,
        condivisa = condivisa,
        onCondividi = {
            condivisa = condividiImmagineAnno(contesto, oggi.anno, r.viaggi, km, caselle)
        },
        onIndietro = onIndietro,
    )
}

/** L'immagine dell'anno, solo numeri (niente stazioni), condivisa con il foglio di condivisione del telefono. */
private fun condividiImmagineAnno(contesto: Context, anno: Int, viaggi: Int, km: Int, caselle: List<Casella>): Boolean = runCatching {
    val lato = 1080
    val bitmap = Bitmap.createBitmap(lato, 1350, Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    c.drawColor(Color(0xFF003A28).toArgb())
    val pennello = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    var y = 180f
    pennello.textSize = 56f
    c.drawText(Testi.t(Chiave.ANNO_IMMAGINE_TITOLO, anno.toString()), 90f, y, pennello)
    y += 190f
    pennello.textSize = 150f
    c.drawText(Testi.t(Chiave.ANNO_VIAGGI, Formati.migliaia(viaggi)), 90f, y, pennello)
    y += 100f
    pennello.textSize = 64f
    pennello.color = Color(0xFF7FDBB5).toArgb()
    c.drawText(Testi.t(Chiave.ANNO_KM, Formati.migliaia(km)), 90f, y, pennello)
    y += 80f
    caselle.forEach { casella ->
        y += 140f
        pennello.color = android.graphics.Color.WHITE
        pennello.textSize = 84f
        c.drawText(casella.valore, 90f, y, pennello)
        pennello.textSize = 44f
        pennello.color = Color(0xFFC9F2E1).toArgb()
        c.drawText(casella.nome, 90f + pennello.measureText(" ") + Paint(pennello).apply { textSize = 84f }.measureText(casella.valore) + 30f, y, pennello)
    }
    pennello.textSize = 40f
    pennello.color = Color(0xFFC9F2E1).toArgb()
    c.drawText("Mio Treno", 90f, 1270f, pennello)
    val cartella = File(contesto.cacheDir, "condivisi").apply { mkdirs() }
    val file = File(cartella, "anno-$anno.png")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(contesto, contesto.packageName + ".file", file)
    val invio = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    contesto.startActivity(Intent.createChooser(invio, null))
    true
}.getOrDefault(false)
