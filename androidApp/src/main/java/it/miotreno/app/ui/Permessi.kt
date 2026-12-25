package it.miotreno.app.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/** Le notifiche di Mio Treno si vedono: permesso dato e non spente nelle impostazioni di Android. */
fun notificheAttive(contesto: Context): Boolean = NotificationManagerCompat.from(contesto).areNotificationsEnabled()

/** Un valore delle impostazioni di Android, riletto ogni volta che si torna nell'app. */
@Composable
fun <T> alRitorno(leggi: () -> T): T {
    var giro by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        giro++
        onPauseOrDispose { }
    }
    return remember(giro) { leggi() }
}

/**
 * Da usare quando si accende qualcosa che avvisa: chiede il permesso delle notifiche solo se manca, poi fa comunque
 * quello che l'utente ha chiesto. Se le notifiche restano spente lo dice, invece di promettere un avviso che non arriva.
 */
@Composable
fun rememberConNotifiche(): (() -> Unit) -> Unit {
    val contesto = LocalContext.current
    var dopo by remember { mutableStateOf<(() -> Unit)?>(null) }
    val fai: (() -> Unit) -> Unit = { azione ->
        azione()
        if (!notificheAttive(contesto)) Toast.makeText(contesto, Testi.t(Chiave.NOTIFICHE_SPENTE), Toast.LENGTH_LONG).show()
    }
    val chiedi = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        dopo?.let(fai)
        dopo = null
    }
    return { azione ->
        if (Build.VERSION.SDK_INT < 33 || notificheAttive(contesto)) {
            fai(azione)
        } else {
            dopo = azione
            chiedi.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Il riquadro arancione di un permesso che manca, con il pulsante per darlo. */
@Composable
fun RiquadroPermesso(testo: String, onConsenti: () -> Unit, modifier: Modifier = Modifier) {
    val p = colori
    Row(
        modifier.fillMaxWidth().background(p.avvisoSfondo, RoundedCornerShape(16.dp)).border(1.dp, p.avvisoBordo, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(testo, style = stile(13, colore = p.avviso), modifier = Modifier.weight(1f))
        Box(
            Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).background(p.avviso).clickable(role = Role.Button, onClick = onConsenti)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Text(Testi.t(Chiave.SVEGLIA_CONSENTI), style = stile(14, FontWeight.Medium, p.suAvviso)) }
    }
}

/** «Le notifiche sono spente», solo se è vero: per le schermate che promettono un avviso. */
@Composable
fun RiquadroNotificheSpente(modifier: Modifier = Modifier) {
    val contesto = LocalContext.current
    if (alRitorno { notificheAttive(contesto) }) return
    RiquadroPermesso(Testi.t(Chiave.NOTIFICHE_SPENTE), { apriImpostazioniNotifiche(contesto) }, modifier)
}

/** Senza il permesso «Sveglie e promemoria» un avviso a un'ora precisa può arrivare tardi. Prima di Android 12 non serve. */
fun sveglieEsatte(contesto: Context): Boolean =
    Build.VERSION.SDK_INT < 31 || contesto.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

fun apriPermessoSveglie(contesto: Context) {
    if (Build.VERSION.SDK_INT < 31) return
    runCatching { contesto.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + contesto.packageName))) }
}

/** Le impostazioni di Mio Treno in Android: da lì si dà un permesso rifiutato, che l'app non può più chiedere. */
fun apriImpostazioniApp(contesto: Context) {
    runCatching { contesto.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + contesto.packageName))) }
}

/**
 * Chiede [permessi] e poi dice com'è andata. Dopo due rifiuti Android non mostra più la domanda e risponde subito di no: si
 * spiega e si aprono le impostazioni, invece di un pulsante che non fa niente.
 */
@Composable
fun rememberPermesso(vararg permessi: String, onEsito: (Boolean) -> Unit): () -> Unit {
    val contesto = LocalContext.current
    val attivita = LocalActivity.current
    val esito by rememberUpdatedState(onEsito)
    var chiestoMs by remember { mutableLongStateOf(0L) }
    val chiedi = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { esiti ->
        val dato = esiti.values.any { it } || permessi.any { contesto.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        // Nessuna domanda sullo schermo: la risposta arriva subito, e Android dice che non c'è niente da spiegare.
        val bloccato = !dato && attivita != null && permessi.none { attivita.shouldShowRequestPermissionRationale(it) } && adessoMs() - chiestoMs < 500L
        if (bloccato) {
            Toast.makeText(contesto, Testi.t(Chiave.PERMESSO_NEGATO), Toast.LENGTH_LONG).show()
            apriImpostazioniApp(contesto)
        }
        esito(dato)
    }
    return {
        chiestoMs = adessoMs()
        chiedi.launch(arrayOf(*permessi))
    }
}

val PERMESSI_POSIZIONE = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

fun apriImpostazioniNotifiche(contesto: Context) {
    runCatching {
        contesto.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, contesto.packageName))
    }
}
