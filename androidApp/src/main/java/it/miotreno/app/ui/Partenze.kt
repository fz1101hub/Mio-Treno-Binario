@file:OptIn(ExperimentalMaterial3Api::class)

package it.miotreno.app.ui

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.Stazione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun RicercaStazione(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    titolo: String,
    onIndietro: (() -> Unit)?,
    /** Per Pianifica: anche le stazioni dell'orario sul telefono che ViaggiaTreno non conosce (ferrovie regionali). */
    ancheOrario: Boolean = false,
    onScelta: (Stazione) -> Unit,
) {
    var testo by remember { mutableStateOf("") }
    var risultati by remember { mutableStateOf<List<Stazione>>(emptyList()) }
    var errore by remember { mutableStateOf(false) }
    val preferite = remember(stato) { app.dati.stazioniPreferiteDa(stato) }

    LaunchedEffect(testo) {
        errore = false
        if (testo.trim().length < 2) {
            risultati = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        val dalTelefono = if (ancheOrario) app.stazioniDalTelefono(testo, 12) else emptyList()
        try {
            val trovate = app.viaggiaTreno.cercaStazioni(testo)
            val codici = trovate.map { it.codice }.toSet()
            risultati = trovate + dalTelefono.filter { it.codice !in codici && !it.codice.startsWith("S") }.take(6)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Senza rete restano le stazioni dell'orario sul telefono.
            if (dalTelefono.isEmpty()) errore = true else risultati = dalTelefono
        }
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
            label = { Text(Testi.t(Chiave.CERCA_STAZIONE)) },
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
        val elenco = if (testo.trim().length < 2) preferite else risultati
        when {
            errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE))
            testo.trim().length >= 2 && risultati.isEmpty() -> Text(
                Testi.t(Chiave.NESSUN_RISULTATO),
                style = stile(15, colore = p.testo2),
                modifier = Modifier.padding(24.dp),
            )
            elenco.isNotEmpty() -> Column(
                Modifier.fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (testo.isBlank()) TitoloSezioneLink(Testi.t(Chiave.MIE_STAZIONI))
                ElencoUnito {
                    for (s in elenco) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).background(p.superficie)
                                .clickable(role = Role.Button) { onScelta(s) }.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icone.Stazione, contentDescription = null, tint = p.testo2, modifier = Modifier.size(22.dp))
                            Text(s.nomeBello, style = stile(16, colore = p.testo), modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
