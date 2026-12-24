package it.miotreno.app.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.promemoria.Promemoria
import it.miotreno.core.schermate.PaginaIndennizzo
import it.miotreno.core.schermate.RiepilogoRitardo
import it.miotreno.core.schermate.Ritardi
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import java.io.File

// --- Indennizzo ------------------------------------------------------------------------------------------

/** «Indennizzo» come nella tavola M3-Indennizzo. */
@Composable
fun ContenutoIndennizzo(v: PaginaIndennizzo, ricordato: Boolean, onChiedi: () -> Unit, onRicorda: () -> Unit, onIndietro: () -> Unit) {
    val p = colori
    val treno = v.treno
    val titolo = v.titolo
    val condizione = v.condizione
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.INDENNIZZO_TITOLO), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (treno != null) {
                val arrivato = treno.arrivato
                val previsto = treno.previsto
                Row(Modifier.fillMaxWidth().scheda(p, 20.dp).padding(16.dp).semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(treno.quando, style = stile(13, colore = p.testo2))
                        Text(treno.treno, style = stile(18, FontWeight.Bold, p.testo))
                        TestoTratta(treno.tratta, stile(14, colore = p.testo), righe = 2)
                        if (arrivato != null) {
                            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(Testi.t(Chiave.INDENNIZZO_ARRIVATO_ALLE), style = stile(14, colore = p.testo2))
                                Text(arrivato, style = stile(18, FontWeight.Bold, p.errore, cifreUguali = true))
                                if (previsto != null) Text(previsto, style = stile(14, colore = p.testo2, barrato = true))
                            }
                        }
                    }
                    Column(
                        Modifier.width(88.dp).background(p.erroreSfondo, RoundedCornerShape(16.dp)).padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(Testi.t(Chiave.VOCE_RITARDO), style = stile(11, FontWeight.Bold, p.errore))
                        Text(treno.ritardo, style = stile(26, FontWeight.Bold, p.errore))
                        Text(Testi.t(Chiave.RITARDO_ALL_ARRIVO), style = stile(11, colore = p.errore))
                    }
                }
            }
            if (titolo != null) {
                Column(
                    Modifier.fillMaxWidth().background(p.marchio, RoundedCornerShape(20.dp)).padding(16.dp).semantics(mergeDescendants = true) { },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(titolo, style = stile(22, FontWeight.Bold, Color.White).copy(lineHeight = 28.sp))
                    if (condizione != null) Text(condizione, style = stile(14, colore = Color(0xFFC9F2E1)))
                }
            } else {
                Text(
                    Testi.t(Chiave.INDENNIZZO_NESSUNO), style = stile(14, colore = p.testo2).copy(lineHeight = 20.sp),
                    modifier = Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
            TitoloGruppo(Testi.t(Chiave.INDENNIZZO_QUANTO), sopra = 4)
            GruppoRighe {
                v.fasce.forEachIndexed { i, f ->
                    Separatore(i == 0)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp).semantics(mergeDescendants = true) { }) {
                        Text(f.minuti, style = stile(14, FontWeight.Bold, if (f.tua) p.suTonale else p.testo), modifier = Modifier.width(100.dp))
                        Text(f.testo, style = stile(14, if (f.tua) FontWeight.Bold else FontWeight.Normal, if (f.tua) p.suTonale else p.testo2), modifier = Modifier.weight(1f))
                    }
                }
            }
            Text(
                Testi.t(Chiave.INDENNIZZO_REGOLA) + " " + Testi.t(Chiave.INDENNIZZO_NOTA), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp),
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            PulsantePienoLargo(v.pulsante, onChiedi, Icone.Esterno)
            if (titolo != null) {
                if (ricordato) Text(Testi.t(Chiave.INDENNIZZO_RICORDATO), style = stile(14, FontWeight.Medium, p.suTonale), modifier = Modifier.align(Alignment.CenterHorizontally))
                else PulsanteContorno(Testi.t(Chiave.INDENNIZZO_RICORDA), null, onRicorda, Modifier.fillMaxWidth())
            }
        }
    }
}

/** L'indennizzo dell'ultimo viaggio in ritardo, o del treno [numero] aperto nell'app; senza, la regola. */
@Composable
fun SchermataIndennizzo(app: MioTrenoApp, numero: Int?, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val viaggi by app.viaggi.collectAsStateWithLifecycle()
    var delTreno by remember { mutableStateOf<PaginaIndennizzo?>(null) }
    var ricordato by remember { mutableStateOf(false) }
    LaunchedEffect(numero) {
        if (numero == null) return@LaunchedEffect
        delTreno = try {
            app.viaggiaTreno.andamentoDiOggi(numero)?.let { Ritardi.indennizzo(it, adessoMs()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    val v = delTreno ?: remember(viaggi) { Ritardi.indennizzo(viaggi, adessoMs()) ?: Ritardi.regola() }
    ContenutoIndennizzo(
        v, ricordato,
        onChiedi = { runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(v.link))) } },
        onRicorda = {
            val d = OraRoma.daEpoch(adessoMs())
            val stasera = OraRoma.aEpoch(d.anno, d.mese, d.giorno, 20, 0)
            Promemoria.programma(
                contesto, if (stasera > adessoMs()) stasera else adessoMs() + 3_600_000L, numero ?: ID_INDENNIZZO,
                Testi.t(Chiave.INDENNIZZO_PROMEMORIA, v.treno?.treno.orEmpty()), v.promemoria, "indennizzo",
            )
            ricordato = true
        },
        onIndietro = onIndietro,
    )
}

private const val ID_INDENNIZZO = 12

// --- Riepilogo del ritardo ---------------------------------------------------------------------------------

/** «Riepilogo del ritardo» come nella tavola M3-RiepilogoRitardo. */
@Composable
fun ContenutoRiepilogoRitardo(
    v: RiepilogoRitardo?, caricamento: Boolean, messaggio: String?, onCondividi: () -> Unit, onSalva: (() -> Unit)?, onRimborsi: () -> Unit, onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.RITARDO_TITOLO), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(Testi.t(Chiave.RITARDO_INTRO), style = stile(14, colore = p.testo2).copy(lineHeight = 20.sp))
            if (v == null) {
                if (caricamento) Attesa() else Text(Testi.t(Chiave.RITARDO_NON_ANCORA), style = stile(15, colore = p.testo))
            } else {
                val reale = v.reale
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.superficie).semantics(mergeDescendants = true) { }) {
                    Column(Modifier.fillMaxWidth().background(p.marchio).padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(Testi.t(Chiave.RITARDO_ETICHETTA).uppercase(), style = stile(12, FontWeight.Bold, Color(0xFFC9F2E1)).copy(letterSpacing = 1.sp))
                        Text(v.treno, style = stile(24, FontWeight.Bold, Color.White))
                        Text(v.giorno, style = stile(14, colore = Color(0xFFC9F2E1)))
                    }
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RigaDato(Testi.t(Chiave.RITARDO_PARTENZA), v.partenza, false)
                        RigaDato(Testi.t(Chiave.RITARDO_PREVISTO), v.previsto, false)
                        if (reale != null) RigaDato(Testi.t(Chiave.RITARDO_REALE), reale, true)
                        Row(
                            Modifier.padding(top = 4.dp).fillMaxWidth().background(p.erroreSfondo, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(v.ritardo, style = stile(30, FontWeight.Bold, p.errore))
                            if (!v.soppresso) Text(Testi.t(Chiave.RITARDO_ALL_ARRIVO), style = stile(14, colore = p.errore), modifier = Modifier.padding(bottom = 5.dp))
                        }
                        Text(v.fonte, style = stile(12, colore = p.testo2).copy(lineHeight = 17.sp))
                    }
                }
                PulsantePienoLargo(Testi.t(Chiave.RITARDO_CONDIVIDI), onCondividi)
                if (onSalva != null) PulsanteContorno(Testi.t(Chiave.RITARDO_SALVA_FOTO), null, onSalva, Modifier.fillMaxWidth())
                if (messaggio != null) Text(messaggio, style = stile(13, FontWeight.Medium, p.suTonale), modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            GruppoRighe { RigaVoce(Testi.t(Chiave.RITARDO_RIMBORSI), Testi.t(Chiave.RITARDO_RIMBORSI_NOTA), true, onClick = onRimborsi) }
        }
    }
}

@Composable
private fun RigaDato(nome: String, valore: String, forte: Boolean) {
    val p = colori
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(nome, style = stile(14, colore = p.testo2))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Text(valore, style = stile(14, if (forte) FontWeight.Bold else FontWeight.Medium, p.testo), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

/** Il riepilogo di un viaggio del diario ([idViaggio]) o del treno di oggi [numero]. */
@Composable
fun SchermataRiepilogoRitardo(app: MioTrenoApp, idViaggio: String?, numero: Int?, onRimborsi: () -> Unit, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    var v by remember { mutableStateOf<RiepilogoRitardo?>(null) }
    var caricamento by remember { mutableStateOf(true) }
    var messaggio by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(idViaggio, numero) {
        v = app.diario.tutti().firstOrNull { it.id == idViaggio }?.let { Ritardi.riepilogo(it) }
        if (v == null && numero != null) {
            val seguito = app.dati.trenoSeguito(adessoMs())?.takeIf { it.numero == numero }
            v = try {
                app.viaggiaTreno.andamentoDiOggi(numero)?.let { Ritardi.riepilogo(it, seguito?.sali, seguito?.scendi) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
        caricamento = false
    }
    ContenutoRiepilogoRitardo(
        v = v, caricamento = caricamento, messaggio = messaggio,
        onCondividi = { v?.let { condividi(contesto, it) } },
        onSalva = if (Build.VERSION.SDK_INT >= 29) ({ v?.let { messaggio = Testi.t(if (salvaFoto(contesto, it)) Chiave.RITARDO_SALVATA else Chiave.FILE_NON_SALVATO) } }) else null,
        onRimborsi = onRimborsi, onIndietro = onIndietro,
    )
}

/** La scheda come immagine, larga 1080 punti, sempre in chiaro: si legge anche stampata. */
private fun immagine(v: RiepilogoRitardo): Bitmap {
    val largo = 1080
    val margine = 64f
    val verde = Color(0xFF003A28).toArgb()
    val rosso = Color(0xFFB3261E).toArgb()
    val grigio = Color(0xFF3F5249).toArgb()
    val bitmap = Bitmap.createBitmap(largo, 1180, Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    c.drawColor(android.graphics.Color.WHITE)
    val penna = Paint(Paint.ANTI_ALIAS_FLAG)
    fun testo(s: String, x: Float, y: Float, dimensione: Float, colore: Int, forte: Boolean = false, destra: Boolean = false) {
        penna.textSize = dimensione
        penna.color = colore
        penna.typeface = Typeface.create(Typeface.DEFAULT, if (forte) Typeface.BOLD else Typeface.NORMAL)
        penna.textAlign = if (destra) Paint.Align.RIGHT else Paint.Align.LEFT
        c.drawText(s, x, y, penna)
    }
    penna.color = verde
    c.drawRect(0f, 0f, largo.toFloat(), 340f, penna)
    testo(Testi.t(Chiave.RITARDO_ETICHETTA).uppercase(), margine, 100f, 34f, Color(0xFFC9F2E1).toArgb(), forte = true)
    testo(v.treno, margine, 195f, 76f, android.graphics.Color.WHITE, forte = true)
    testo(v.giorno, margine, 270f, 42f, Color(0xFFC9F2E1).toArgb())
    var y = 440f
    val righe = listOfNotNull(
        Testi.t(Chiave.RITARDO_PARTENZA) to v.partenza, Testi.t(Chiave.RITARDO_PREVISTO) to v.previsto, v.reale?.let { Testi.t(Chiave.RITARDO_REALE) to it },
    )
    for ((nome, valore) in righe) {
        testo(nome, margine, y, 40f, grigio)
        testo(valore, largo - margine, y, 40f, android.graphics.Color.BLACK, forte = true, destra = true)
        y += 84f
    }
    penna.color = Color(0xFFFCE8E6).toArgb()
    c.drawRoundRect(RectF(margine, y, largo - margine, y + 200f), 44f, 44f, penna)
    testo(v.ritardo, margine + 48f, y + 132f, 96f, rosso, forte = true)
    y += 290f
    // La fonte va a capo da sola.
    penna.textSize = 32f
    var riga = ""
    for (parola in v.fonte.split(' ')) {
        if (penna.measureText("$riga $parola") > largo - 2 * margine) {
            testo(riga.trim(), margine, y, 32f, grigio)
            y += 46f
            riga = ""
        }
        riga += " $parola"
    }
    testo(riga.trim(), margine, y, 32f, grigio)
    return bitmap
}

private fun condividi(contesto: Context, v: RiepilogoRitardo) {
    runCatching {
        val cartella = File(contesto.cacheDir, "condivisi").apply { mkdirs() }
        val file = File(cartella, "ritardo.png")
        file.outputStream().use { immagine(v).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(contesto, contesto.packageName + ".file", file)
        val invio = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, v.testo)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        contesto.startActivity(Intent.createChooser(invio, null))
    }
}

/** Nella cartella Immagini, da Android 10 senza permessi. */
private fun salvaFoto(contesto: Context, v: RiepilogoRitardo): Boolean = runCatching {
    val valori = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "mio-treno-ritardo-${adessoMs()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Mio Treno")
    }
    val uri = contesto.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valori) ?: return false
    contesto.contentResolver.openOutputStream(uri)?.use { immagine(v).compress(Bitmap.CompressFormat.PNG, 100, it) } ?: return false
    true
}.getOrDefault(false)
