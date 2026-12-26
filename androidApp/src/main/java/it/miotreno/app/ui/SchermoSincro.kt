package it.miotreno.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import it.miotreno.app.MASSIMO_FILE
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.leggiFinoA
import it.miotreno.core.schermate.RigaCopia
import it.miotreno.core.schermate.SchedaCopie
import it.miotreno.core.sincro.CodiceAllinea
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// --- Sincronizzazione ------------------------------------------------------------------------------------

/** «Sincronizzazione» come nella tavola M3-Sincronizzazione; Google Drive non c'è ancora. */
@Composable
fun ContenutoSincronizzazione(onAllinea: () -> Unit, onCopie: () -> Unit, onIndietro: () -> Unit) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.SEZ_SINCRO), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().background(p.barra, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 14.dp).semantics(mergeDescendants = true) { },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(40.dp).background(p.bordo, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icone.Spunta, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(Testi.t(Chiave.SINCRO_SPENTA), style = stile(18, FontWeight.Medium, p.testo))
                    Text(Testi.t(Chiave.SINCRO_SPENTA_ANDROID), style = stile(13, colore = p.testo2))
                }
            }
            TitoloGruppo(Testi.t(Chiave.DOVE_SALVANO), sopra = 4)
            GruppoRighe {
                RigaVoce(Testi.t(Chiave.BACKUP_ANDROID), Testi.t(Chiave.BACKUP_ANDROID_NOTA), true, valore = Testi.t(Chiave.ATTIVO_PAROLA), onClick = null)
                RigaVoce(Testi.t(Chiave.SINCRO_GOOGLE), Testi.t(Chiave.SINCRO_GOOGLE_NOTA), false, valore = Testi.t(Chiave.IN_ARRIVO), onClick = null)
            }
            TitoloGruppo(Testi.t(Chiave.SENZA_ACCOUNT), sopra = 4)
            GruppoRighe {
                RigaVoce(Testi.t(Chiave.ALLINEA_TITOLO), Testi.t(Chiave.ALLINEA_BREVE), true, onClick = onAllinea)
                RigaVoce(Testi.t(Chiave.COPIE_TITOLO), Testi.t(Chiave.COPIE_BREVE), false, onClick = onCopie)
            }
            Text(Testi.t(Chiave.SINCRO_PIEDE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 4.dp))
        }
    }
}

// --- Allinea ---------------------------------------------------------------------------------------------

/** I quadretti di un codice QR; null se il testo non ci sta. */
private fun quadretti(testo: String): BitMatrix? = runCatching {
    QRCodeWriter().encode(testo, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 2))
}.getOrNull()

@Composable
private fun CodiceDisegnato(testo: String, modifier: Modifier) {
    val m = remember(testo) { quadretti(testo) } ?: return
    val nome = Testi.t(Chiave.CODICE_IMMAGINE)
    Canvas(modifier.background(Color.White).semantics { contentDescription = nome }) {
        val lato = size.minDimension / m.width
        for (y in 0 until m.height) for (x in 0 until m.width) {
            // Un filo più grandi, perché tra un quadretto e l'altro non resti una riga chiara.
            if (m.get(x, y)) drawRect(Color(0xFF17241F), Offset(x * lato, y * lato), Size(lato + 0.4f, lato + 0.4f))
        }
    }
}

class AzioniAllinea(
    val onIndietro: () -> Unit = {},
    val onModo: (Int) -> Unit = {},
    val onEsporta: () -> Unit = {},
    val onImporta: () -> Unit = {},
    /** Il file aperto da un'altra app: si unisce solo se lo dici tu. */
    val onUnisci: () -> Unit = {},
)

/** «Allinea con un altro telefono» come nella tavola M3-Allinea. [modo] 0 = mostra, 1 = inquadra. */
@Composable
fun ContenutoAllinea(
    modo: Int, codice: String?, contiene: String?, messaggio: String?, fileArrivato: Boolean, azioni: AzioniAllinea, fotocamera: @Composable () -> Unit = {},
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.ALLINEA_TITOLO), azioni.onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (fileArrivato) {
                Column(Modifier.fillMaxWidth().background(p.tonale, RoundedCornerShape(20.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(Testi.t(Chiave.FILE_ARRIVATO), style = stile(16, FontWeight.Medium, p.suTonale))
                    Text(Testi.t(Chiave.CODICE_PRIMA), style = stile(13, colore = p.testo2))
                    PulsantePienoLargo(Testi.t(Chiave.FILE_UNISCI), azioni.onUnisci)
                }
            }
            SegmentatoContorno(listOf(Testi.t(Chiave.CODICE_MOSTRA), Testi.t(Chiave.CODICE_INQUADRA)), modo, Testi.t(Chiave.ALLINEA_TITOLO), azioni.onModo)
            if (modo == 0) {
                Column(
                    Modifier.fillMaxWidth().scheda(p, 20.dp).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (codice == null) {
                        Text(Testi.t(Chiave.CODICE_TROPPO), style = stile(14, colore = p.testo), textAlign = TextAlign.Center)
                    } else {
                        // I codici fitti prendono tutta la larghezza: si leggono meglio.
                        CodiceDisegnato(codice, if (codice.length > 700) Modifier.fillMaxWidth().aspectRatio(1f) else Modifier.size(232.dp))
                        Text(
                            buildAnnotatedString {
                                append(Testi.t(Chiave.CODICE_ISTRUZIONI) + " ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(Testi.t(Chiave.CODICE_INQUADRA)) }
                            },
                            style = stile(14, colore = p.testo).copy(lineHeight = 19.6.sp), textAlign = TextAlign.Center,
                        )
                        if (contiene != null) Text(contiene, style = stile(12, colore = p.testo2).copy(lineHeight = 16.8.sp), textAlign = TextAlign.Center)
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF10231B)), contentAlignment = Alignment.Center) {
                    fotocamera()
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Canvas(Modifier.size(200.dp)) {
                            val lungo = 40.dp.toPx()
                            val b = 4.dp.toPx()
                            val s = 5.dp.toPx()
                            for (x in listOf(b, size.width - b)) for (y in listOf(b, size.height - b)) {
                                val dx = if (x == b) lungo else -lungo
                                val dy = if (y == b) lungo else -lungo
                                drawLine(Color(0xFF7FDBB5), Offset(x, y), Offset(x + dx, y), s, StrokeCap.Round)
                                drawLine(Color(0xFF7FDBB5), Offset(x, y), Offset(x, y + dy), s, StrokeCap.Round)
                            }
                        }
                        Text(Testi.t(Chiave.CODICE_ALTRO), style = stile(14, colore = Color(0xFFC9F2E1)))
                    }
                }
                Text(Testi.t(Chiave.CODICE_PRIMA), style = stile(12, colore = p.testo2))
            }
            if (messaggio != null) Text(messaggio, style = stile(14, FontWeight.Medium, p.suTonale))
            TitoloGruppo(Testi.t(Chiave.FILE_DISTANZA), sopra = 6)
            Column(Modifier.fillMaxWidth().scheda(p, 16.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(Testi.t(Chiave.FILE_COME_ANDROID), style = stile(14, colore = p.testo).copy(lineHeight = 19.6.sp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { PulsantePienoLargo(Testi.t(Chiave.ESPORTA_FILE), azioni.onEsporta) }
                    PulsanteContorno(Testi.t(Chiave.IMPORTA_FILE), null, azioni.onImporta, Modifier.weight(1f), altezza = 52.dp)
                }
                Text(Testi.t(Chiave.FILE_AVVISO), style = stile(12, colore = p.testo2).copy(lineHeight = 16.8.sp))
            }
            Text(Testi.t(Chiave.ALLINEA_PIEDE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

/** La fotocamera che cerca un codice QR; [onCodice] torna false per continuare a cercare. */
@Composable
private fun Fotocamera(onCodice: (String) -> Unit) {
    val contesto = LocalContext.current
    val alCodice by rememberUpdatedState(onCodice)
    val vista = remember {
        BarcodeView(contesto).apply {
            decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
            var ultimo: String? = null
            decodeContinuous(
                BarcodeCallback { r ->
                    // Lo stesso codice resta inquadrato: si legge una volta sola.
                    if (r.text != null && r.text != ultimo) {
                        ultimo = r.text
                        alCodice(r.text)
                    }
                },
            )
        }
    }
    LifecycleResumeEffect(vista) {
        vista.resume()
        onPauseOrDispose { vista.pause() }
    }
    AndroidView(factory = { vista }, modifier = Modifier.fillMaxSize())
}

@Composable
fun SchermataAllinea(app: MioTrenoApp, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val stato by app.stato.collectAsStateWithLifecycle()
    val arrivato by app.fileDaUnire.collectAsStateWithLifecycle()
    var modo by rememberSaveable { mutableIntStateOf(0) }
    var messaggio by rememberSaveable { mutableStateOf<String?>(null) }
    val ambito = rememberCoroutineScope()
    // Girando il telefono mentre un file arrivava, la lettura si è fermata: si dice, invece di «Un attimo…» per sempre.
    LaunchedEffect(Unit) { if (messaggio == Testi.t(Chiave.CARICAMENTO)) messaggio = Testi.t(Chiave.FILE_NON_LETTO) }
    var permesso by remember { mutableStateOf(ContextCompat.checkSelfPermission(contesto, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val codice = remember(stato) { CodiceAllinea.crea(stato) }
    val chiedi = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { si ->
        permesso = si
        if (!si) messaggio = Testi.t(Chiave.FOTOCAMERA_NEGATA)
    }
    val importa = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            ambito.launch {
                messaggio = Testi.t(Chiave.CARICAMENTO)
                // Un file ancora su Drive arriva lentamente: non si legge dal thread dello schermo.
                val testo = withContext(Dispatchers.IO) { runCatching { contesto.contentResolver.openInputStream(uri)?.use { it.leggiFinoA(MASSIMO_FILE).decodeToString() } }.getOrNull() }
                messaggio = if (testo == null) Testi.t(Chiave.FILE_NON_LETTO) else SchedaCopie.esito(app.unisciFile(testo), daCodice = false)
            }
        }
    }
    LaunchedEffect(modo) { if (modo == 1 && !permesso) chiedi.launch(Manifest.permission.CAMERA) }
    // Girando il telefono il file arrivato resta: si dimentica solo uscendo dalla schermata.
    val attivita = LocalActivity.current
    DisposableEffect(Unit) { onDispose { if (attivita?.isChangingConfigurations != true) app.fileDaUnire.value = null } }
    ContenutoAllinea(
        modo = modo, codice = codice?.testo, contiene = codice?.let { SchedaCopie.contieneCodice(it.byte) }, messaggio = messaggio, fileArrivato = arrivato != null,
        azioni = AzioniAllinea(
            onIndietro = onIndietro,
            onModo = {
                modo = it
                messaggio = null
            },
            onEsporta = { if (!mandaFile(contesto, app.dati.registro.esportaFile())) messaggio = Testi.t(Chiave.FILE_NON_SALVATO) },
            onImporta = { importa.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            onUnisci = {
                arrivato?.let { messaggio = SchedaCopie.esito(app.unisciFile(it), daCodice = false) }
                app.fileDaUnire.value = null
            },
        ),
        fotocamera = {
            if (permesso) {
                Fotocamera { letto -> messaggio = SchedaCopie.esito(app.copie.unisciCodice(letto, adessoMs()), daCodice = true) }
            }
        },
    )
}

/** Il file di Mio Treno, da mandare con Quick Share, un messaggio o un'email. */
private fun mandaFile(contesto: Context, testo: String): Boolean = try {
    val file = File(File(contesto.cacheDir, "condivisi").apply { mkdirs() }, "mio-treno.json")
    file.writeText(testo)
    val uri = FileProvider.getUriForFile(contesto, contesto.packageName + ".file", file)
    val invio = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    contesto.startActivity(Intent.createChooser(invio, null))
    true
} catch (e: java.io.IOException) {
    false
} catch (e: ActivityNotFoundException) {
    false
}

// --- Copie di sicurezza ----------------------------------------------------------------------------------

/** «Copie di sicurezza» come nella tavola M3-Copie. */
@Composable
fun ContenutoCopie(righe: List<RigaCopia>, scelta: String?, messaggio: String?, onScegli: (String) -> Unit, onRipristina: () -> Unit, onIndietro: () -> Unit) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.COPIE_TITOLO), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(Testi.t(Chiave.COPIE_NOTA), style = stile(14, colore = p.testo2).copy(lineHeight = 19.6.sp), modifier = Modifier.padding(horizontal = 2.dp))
            if (righe.isEmpty()) {
                Text(
                    Testi.t(Chiave.COPIE_NESSUNA), style = stile(14, colore = p.testo2),
                    modifier = Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                )
            } else {
                GruppoRighe {
                    righe.forEachIndexed { i, r ->
                        val sua = r.id == scelta
                        Separatore(i == 0)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 58.dp).background(if (sua) p.barra else p.superficie)
                                .selectable(selected = sua, role = Role.RadioButton) { onScegli(r.id) }.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(Modifier.size(20.dp).border(2.dp, if (sua) p.primario else p.bordo, CircleShape), contentAlignment = Alignment.Center) {
                                if (sua) Box(Modifier.size(10.dp).background(p.primario, CircleShape))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(r.nome, style = stile(15, FontWeight.Medium, p.testo))
                                Text(r.nota, style = stile(12, colore = p.testo2))
                            }
                        }
                    }
                }
            }
        }
        if (righe.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.divisore))
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (messaggio != null) Text(messaggio, style = stile(13, FontWeight.Medium, p.suTonale))
                PulsantePienoLargo(Testi.t(Chiave.COPIE_RIPRISTINA), onRipristina)
                Text(Testi.t(Chiave.COPIE_PIEDE_ANDROID), style = stile(12, colore = p.testo2).copy(lineHeight = 16.8.sp))
            }
        }
    }
}

@Composable
fun SchermataCopie(app: MioTrenoApp, onIndietro: () -> Unit) {
    var giro by remember { mutableIntStateOf(0) }
    val righe = remember(giro) { SchedaCopie.righe(app.copie.tutte(), adessoMs()) }
    var scelta by rememberSaveable { mutableStateOf<String?>(null) }
    var messaggio by remember { mutableStateOf<String?>(null) }
    val questa = righe.firstOrNull { it.id == scelta } ?: righe.firstOrNull()
    ContenutoCopie(
        righe = righe, scelta = questa?.id, messaggio = messaggio,
        onScegli = {
            scelta = it
            messaggio = null
        },
        onRipristina = {
            if (questa != null && app.copie.ripristina(questa.id, adessoMs())) {
                scelta = questa.id
                messaggio = SchedaCopie.ripristinata(questa)
                giro++
            }
        },
        onIndietro = onIndietro,
    )
}
