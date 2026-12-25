package it.miotreno.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.app.BuildConfig
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.registro.ControlloRegistro
import it.miotreno.core.puntualita.RegistroPreferiti
import it.miotreno.core.schermate.Fonti
import it.miotreno.core.schermate.Licenze
import it.miotreno.core.schermate.Progetto
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi

/** Una riga con titolo, nota e un'icona a destra (freccia o «apre fuori»). */
@Composable
private fun RigaLink(nome: String, nota: String, primo: Boolean, icona: ImageVector?, onClick: (() -> Unit)?) {
    val p = colori
    Separatore(primo)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nome, style = stile(16, FontWeight.Medium, p.testo))
            Text(nota, style = stile(13, colore = p.testo2).copy(lineHeight = 18.sp))
        }
        if (icona != null) Icon(icona, contentDescription = null, tint = p.testo2, modifier = Modifier.size(20.dp))
    }
}

// --- Informazioni ----------------------------------------------------------------------------------------

/** «Informazioni» come nella tavola M3-Informazioni. */
@Composable
fun ContenutoInformazioni(
    versione: String,
    onCodice: () -> Unit,
    onSegnala: () -> Unit,
    onTraduci: () -> Unit,
    onFonti: () -> Unit,
    onPrivacy: () -> Unit,
    onPresentazione: () -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    var licenze by remember { mutableStateOf(false) }
    if (licenze) FoglioLicenze { licenze = false }
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.INFORMAZIONI), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().scheda(p, 24.dp).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(56.dp).background(p.primario, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icone.TrenoLogo, contentDescription = null, tint = p.suPrimario, modifier = Modifier.size(32.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(Testi.t(Chiave.APP_NOME), style = stile(22, FontWeight.Bold, p.testo))
                    Text(Testi.t(Chiave.INFO_VERSIONE, versione), style = stile(14, colore = p.testo2))
                }
            }
            TitoloGruppo(Testi.t(Chiave.CONTRIBUISCI), sopra = 4)
            GruppoRighe {
                RigaLink(Testi.t(Chiave.CODICE_SORGENTE), Testi.t(Chiave.CODICE_NOTA), true, Icone.Esterno, onCodice)
                RigaLink(Testi.t(Chiave.SEGNALA), Testi.t(Chiave.SEGNALA_NOTA), false, Icone.Esterno, onSegnala)
                RigaLink(Testi.t(Chiave.TRADUCI), Testi.t(Chiave.TRADUCI_NOTA), false, Icone.Esterno, onTraduci)
            }
            TitoloGruppo(Testi.t(Chiave.TRASPARENZA), sopra = 4)
            GruppoRighe {
                RigaLink(Testi.t(Chiave.FONTI_DATI), Testi.t(Chiave.FONTI_NOTA), true, Icone.Avanti, onFonti)
                RigaLink(Testi.t(Chiave.PRIVACY_DATI), Testi.t(Chiave.PRIVACY_NOTA), false, Icone.Avanti, onPrivacy)
                RigaLink(Testi.t(Chiave.LICENZE_SOFTWARE), Testi.t(Chiave.LICENZA), false, Icone.Avanti) { licenze = true }
            }
            Text(
                Testi.t(Chiave.INFO_INDIPENDENTE), style = stile(13, colore = p.testo2).copy(lineHeight = 18.9.sp),
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
            )
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = onPresentazione),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    Testi.t(Chiave.RIVEDI_PRESENTAZIONE),
                    style = stile(15, FontWeight.Medium, p.primario).copy(textDecoration = TextDecoration.Underline),
                )
            }
        }
    }
}

/** Le librerie dentro l'app, ognuna con la sua licenza e il collegamento al progetto. */
@Composable
private fun FoglioLicenze(onChiudi: () -> Unit) {
    val p = colori
    val contesto = LocalContext.current
    val apri: (String) -> Unit = { link -> runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }
    AlertDialog(
        onDismissRequest = onChiudi,
        containerColor = p.superficie,
        title = { Text(Testi.t(Chiave.LICENZE_SOFTWARE), style = stile(20, FontWeight.Bold, p.testo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (l in Licenze.android) RigaLink(l.nome, l.licenza, true, Icone.Esterno) { apri(l.link) }
            }
        },
        confirmButton = { TextButton(onClick = onChiudi) { Text(Testi.t(Chiave.CHIUDI), style = stile(14, FontWeight.Medium, p.primario)) } },
        dismissButton = { TextButton(onClick = { apri(Licenze.TESTO_APACHE) }) { Text("Apache 2.0", style = stile(14, FontWeight.Medium, p.primario)) } },
    )
}

@Composable
fun SchermataInformazioni(onFonti: () -> Unit, onPrivacy: () -> Unit, onPresentazione: () -> Unit, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val apri: (String) -> Unit = { link -> runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }
    ContenutoInformazioni(
        versione = BuildConfig.VERSION_NAME,
        onCodice = { apri(INDIRIZZO_CODICE) },
        onSegnala = {
            // Una segnalazione già compilata con le versioni, nessun dato personale.
            val corpo = Uri.encode("\n\n---\nMio Treno ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            apri("$INDIRIZZO_CODICE/issues/new?body=$corpo")
        },
        onTraduci = { apri("$INDIRIZZO_CODICE/blob/main/shared/testi/testi.tsv") },
        onFonti = onFonti,
        onPrivacy = onPrivacy,
        onPresentazione = onPresentazione,
        onIndietro = onIndietro,
    )
}

// --- Fonti dei dati --------------------------------------------------------------------------------------

/** «Fonti dei dati» come nella tavola M3-Fonti. */
@Composable
fun ContenutoFonti(
    /** Il giorno dell'orario sul telefono in uso, che si aggiorna da solo ogni settimana. */
    dataOrario: String? = null,
    onIndietro: () -> Unit,
) {
    val p = colori
    val contesto = LocalContext.current
    val apri: (String) -> Unit = { link -> runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.FONTI_DATI), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(Testi.t(Chiave.FONTI_INTRO), style = stile(14, colore = p.testo2).copy(lineHeight = 19.6.sp), modifier = Modifier.padding(horizontal = 2.dp))
            GruppoRighe {
                Fonti.elenco(dataOrario).forEachIndexed { i, f ->
                    Separatore(i == 0)
                    val link = f.link
                    Row(
                        Modifier.fillMaxWidth().then(if (link != null) Modifier.clickable(role = Role.Button) { apri(link) } else Modifier)
                            .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(10.dp).background(if (f.risponde == false) p.avviso else if (f.risponde == true) p.linea else p.trattino, CircleShape))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(f.nome, style = stile(16, FontWeight.Medium, p.testo))
                            Text(f.nota, style = stile(13, colore = p.testo2))
                        }
                        f.stato?.let { Text(it, style = stile(14, FontWeight.Bold, if (f.risponde == false) p.avviso else p.suTonale)) }
                    }
                }
            }
            Text(Testi.t(Chiave.INFO_INDIPENDENTE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

// --- Privacy e dati --------------------------------------------------------------------------------------

/** «Privacy e dati» come nella tavola M3-Privacy. */
@Composable
fun ContenutoPrivacy(
    messaggio: String?,
    onFonti: () -> Unit,
    onEsporta: () -> Unit,
    onCancella: () -> Unit,
    onIndietro: () -> Unit,
    onInformativa: () -> Unit = {},
) {
    val p = colori
    var conferma by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.PRIVACY_DATI), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().background(p.tonale, RoundedCornerShape(24.dp)).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(44.dp).background(p.primario, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icone.Scudo, contentDescription = null, tint = p.suPrimario, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(Testi.t(Chiave.PRIVACY_TITOLO), style = stile(20, FontWeight.Medium, p.suTonale))
                    Text(Testi.t(Chiave.PRIVACY_TESTO), style = stile(15, colore = p.testo).copy(lineHeight = 21.sp))
                }
            }
            TitoloGruppo(Testi.t(Chiave.DOVE_DATI), sopra = 4)
            GruppoRighe {
                RigaLink(Testi.t(Chiave.SU_TELEFONO), Testi.t(Chiave.SU_TELEFONO_NOTA), true, null, null)
                RigaLink(Testi.t(Chiave.NEL_BACKUP), Testi.t(Chiave.NEL_BACKUP_NOTA), false, null, null)
            }
            TitoloGruppo(Testi.t(Chiave.POSIZIONE), sopra = 4)
            Box(Modifier.fillMaxWidth().scheda(p, 16.dp).padding(16.dp)) {
                Text(Testi.t(Chiave.POSIZIONE_TESTO), style = stile(15, colore = p.testo).copy(lineHeight = 21.sp))
            }
            TitoloGruppo(Testi.t(Chiave.RICHIESTE_FONTI), sopra = 4)
            GruppoRighe {
                RigaLink(Testi.t(Chiave.PARTONO_TELEFONO), Testi.t(Chiave.PARTONO_TELEFONO_NOTA), true, Icone.Avanti, onFonti)
                RigaLink(Testi.t(Chiave.INFORMATIVA_PRIVACY), Testi.t(Chiave.INFORMATIVA_NOTA), false, Icone.Esterno, onInformativa)
            }
            TitoloGruppo(Testi.t(Chiave.TUOI_DATI), sopra = 4)
            Column(
                Modifier.fillMaxWidth().scheda(p, 16.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PulsanteContorno(Testi.t(Chiave.ESPORTA_TUTTO), null, onEsporta, Modifier.fillMaxWidth())
                Box(
                    Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).border(1.dp, p.errore, RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button) { if (conferma) onCancella().also { conferma = false } else conferma = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(Testi.t(if (conferma) Chiave.TOCCA_CONFERMARE else Chiave.CANCELLA_TUTTO), style = stile(15, FontWeight.Medium, p.errore))
                }
                Text(
                    messaggio ?: Testi.t(Chiave.CANCELLA_NOTA), style = stile(13, colore = if (messaggio != null) p.suTonale else p.testo2),
                    textAlign = TextAlign.Start,
                )
            }
        }
    }
}

@Composable
fun SchermataPrivacy(app: MioTrenoApp, onFonti: () -> Unit, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    var messaggio by remember { mutableStateOf<String?>(null) }
    val esporta = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            messaggio = runCatching {
                contesto.contentResolver.openOutputStream(uri, "wt")?.use { it.write(app.dati.registro.esportaTutto(app.diario, app.orari, RegistroPreferiti.scrivi(ControlloRegistro.leggi(app))).toByteArray()) }
                Testi.t(Chiave.FILE_SALVATO)
            }.getOrElse { Testi.t(Chiave.FILE_NON_SALVATO) }
        }
    }
    ContenutoPrivacy(
        messaggio = messaggio,
        onInformativa = { runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Progetto.PRIVACY))) } },
        onFonti = onFonti,
        onEsporta = { esporta.launch("mio-treno.json") },
        onCancella = {
            app.cancellaTutto()
            messaggio = Testi.t(Chiave.CANCELLATO)
        },
        onIndietro = onIndietro,
    )
}
