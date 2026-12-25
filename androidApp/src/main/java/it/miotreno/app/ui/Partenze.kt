@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.posizione.Indirizzi
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.citta.Luogo
import it.miotreno.core.modello.Stazione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.schermate.SchedaPianifica
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RicercaStazione(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    titolo: String,
    onIndietro: (() -> Unit)?,
    /** Per Pianifica: anche le stazioni dell'orario sul telefono che ViaggiaTreno non conosce (ferrovie regionali). */
    ancheOrario: Boolean = false,
    /** «Porta a porta»: anche gli indirizzi e la tua posizione. */
    indirizzi: Boolean = false,
    onScelta: (Stazione) -> Unit,
) {
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    var luoghi by remember { mutableStateOf<List<Stazione>>(emptyList()) }
    val recenti = remember(stato) { if (indirizzi) app.dati.luoghiRecenti() else emptyList() }
    val scegliLuogo: (Stazione) -> Unit = { l ->
        app.dati.usaLuogo(l)
        onScelta(l)
    }
    val daQui: () -> Unit = {
        ambito.launch {
            val tu = PosizioneTelefono.attuale(contesto)
            if (tu == null) Toast.makeText(contesto, Testi.t(Chiave.STIMA_NO_POSIZIONE), Toast.LENGTH_SHORT).show()
            // Non fra i recenti: domani «La tua posizione» è un'altra.
            else onScelta(Luogo.stazione(Testi.t(Chiave.TUA_POSIZIONE), tu.lat, tu.lon))
        }
    }
    val permesso = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { esiti -> if (esiti.values.any { it }) daQui() }
    var testo by remember { mutableStateOf("") }
    var risultati by remember { mutableStateOf<List<Stazione>>(emptyList()) }
    var errore by remember { mutableStateOf(false) }
    val preferite = remember(stato) { app.dati.stazioniPreferiteDa(stato) }

    LaunchedEffect(testo) {
        errore = false
        if (testo.trim().length < 2) {
            risultati = emptyList()
            luoghi = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        val dalTelefono = if (ancheOrario) app.stazioniDalTelefono(testo, 12) else emptyList()
        try {
            risultati = SchedaPianifica.stazioniTrovate(app.viaggiaTreno.cercaStazioni(testo), dalTelefono)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Senza rete restano le stazioni dell'orario sul telefono.
            if (dalTelefono.isEmpty()) errore = true else risultati = dalTelefono
        }
    }
    LaunchedEffect(testo, indirizzi) {
        if (!indirizzi || testo.trim().length < 4) {
            luoghi = emptyList()
            return@LaunchedEffect
        }
        // Più lento delle stazioni: si aspetta che si smetta di scrivere.
        delay(600)
        luoghi = Indirizzi.cerca(contesto, testo)
    }

    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        if (onIndietro != null) {
            TestataIndietro(titolo, onIndietro)
        } else {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                TitoloGrande(titolo)
            }
        }
        OutlinedTextField(
            value = testo,
            onValueChange = { testo = it },
            label = { Text(Testi.t(if (indirizzi) Chiave.CERCA_INDIRIZZO else Chiave.CERCA_STAZIONE)) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = p.bordo,
                focusedBorderColor = p.primario,
                unfocusedContainerColor = p.superficie,
                focusedContainerColor = p.superficie,
            ),
            leadingIcon = { Icon(Icone.Cerca, contentDescription = null, tint = p.testo2, modifier = Modifier.size(22.dp)) },
            trailingIcon = {
                if (testo.isNotEmpty()) PulsanteIcona(Icone.Chiudi, Testi.t(Chiave.CHIUDI), { testo = "" }, tinta = p.testo2)
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        val corto = testo.trim().length < 2
        val elenco = if (corto) preferite else risultati
        val vie = if (corto) recenti else luoghi
        when {
            errore && vie.isEmpty() -> Messaggio(Testi.t(Chiave.ERRORE_RETE))
            !corto && risultati.isEmpty() && vie.isEmpty() -> Text(
                Testi.t(Chiave.NESSUN_RISULTATO),
                style = stile(15, colore = p.testo2),
                modifier = Modifier.padding(24.dp),
            )
            elenco.isNotEmpty() || vie.isNotEmpty() || indirizzi -> Column(
                Modifier.fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (corto && indirizzi) ElencoUnito {
                    RigaLuogo(Icone.Mirino, Testi.t(Chiave.TUA_POSIZIONE)) {
                        if (PosizioneTelefono.permesso(contesto)) daQui()
                        else permesso.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                    }
                }
                if (elenco.isNotEmpty()) {
                    if (testo.isBlank()) TitoloSezioneLink(Testi.t(Chiave.MIE_STAZIONI))
                    ElencoUnito { for (s in elenco) RigaLuogo(Icone.Stazione, s.nomeBello) { onScelta(s) } }
                }
                if (vie.isNotEmpty()) {
                    TitoloSezioneLink(Testi.t(if (corto) Chiave.INDIRIZZI_RECENTI else Chiave.INDIRIZZI))
                    ElencoUnito { for (l in vie) RigaLuogo(Icone.Luogo, l.nome) { scegliLuogo(l) } }
                }
            }
        }
    }
}

@Composable
private fun RigaLuogo(icona: ImageVector, nome: String, onClick: () -> Unit) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).background(p.superficie).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icona, contentDescription = null, tint = p.testo2, modifier = Modifier.size(22.dp))
        Text(nome, style = stile(16, colore = p.testo), modifier = Modifier.weight(1f))
    }
}
