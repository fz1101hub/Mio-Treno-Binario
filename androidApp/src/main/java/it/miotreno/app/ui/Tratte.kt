package it.miotreno.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.calendario.Calendario
import it.miotreno.core.calendario.Proposta
import it.miotreno.core.accessibilita.SalaBlu
import it.miotreno.core.cambio.CambioOrario
import it.miotreno.core.vicino.UltimoTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.app.calendario.LettoreCalendario
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import it.miotreno.core.fonti.AvvisoRfi
import it.miotreno.core.fonti.Lavori
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.tratte.PianoB
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Una tratta salvata con i prossimi tre treni; tocca per vedere tutte le soluzioni. */
@Composable
fun SchedaTratta(app: MioTrenoApp, tratta: Tratta, onApri: (Tratta) -> Unit) {
    var ritorno by remember { mutableStateOf(false) }
    val mostrata = if (ritorno) tratta.ritorno() else tratta
    var treni by remember(mostrata.id) { mutableStateOf<List<ProssimoTreno>?>(null) }
    var errore by remember(mostrata.id) { mutableStateOf(false) }

    LaunchedEffect(mostrata.id) {
        while (true) {
            try {
                treni = ProssimiTreni.cerca(app.leFrecce, app.viaggiaTreno, mostrata, 3)
                errore = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (treni == null) errore = true
            }
            delay(120_000)
        }
    }

    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable { onApri(mostrata) },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    mostrata.nome,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { ritorno = !ritorno }) { Text(Testi.t(Chiave.RITORNO)) }
                IconButton(onClick = { app.dati.togliTratta(tratta.id) }) {
                    Icon(Icons.Filled.Delete, contentDescription = Testi.t(Chiave.TOGLI_TRATTA) + " " + tratta.nome)
                }
            }
            val elenco = treni
            when {
                elenco == null && errore -> Text(Testi.t(Chiave.ERRORE_RETE), color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco == null -> CircularProgressIndicator(Modifier.padding(4.dp))
                elenco.isEmpty() -> Text(Testi.t(Chiave.NESSUN_TRENO), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    elenco.forEach { RigaProssimo(it) }
                    // Funzione «Piano B»: se il primo treno salta o ha molto ritardo, quale prendere.
                    val piano = if (app.dati.attiva(Funzione.PIANO_B)) PianoB.cerca(elenco) else null
                    if (piano != null) {
                        Text(
                            piano.messaggio,
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalColoriStato.current.avviso,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LocalColoriStato.current.avvisoSfondo, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaProssimo(p: ProssimoTreno) {
    val s = p.soluzione
    val treni = s.tratte.joinToString(" · ") { it.nomeTreno }
    val ritardo = p.ritardo
    val descrizione = listOfNotNull(
        "${s.partenza} → ${s.arrivo}",
        treni,
        when {
            p.soppresso -> Testi.t(Chiave.SOPPRESSO)
            ritardo == null -> null
            ritardo > 0 -> Testi.t(Chiave.RITARDO_LUNGO, ritardo.toString())
            else -> Testi.t(Chiave.IN_ORARIO)
        },
        p.binario?.let { Testi.t(Chiave.BINARIO, it) },
    ).joinToString(", ")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = descrizione },
    ) {
        Text("${s.partenza} → ${s.arrivo}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        if (p.soppresso || ritardo != null) EtichettaRitardo(ritardo ?: 0, p.soppresso)
        Spacer(Modifier.width(8.dp))
        Text(
            treni,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        p.binario?.let { Text(Testi.t(Chiave.BINARIO, it), style = MaterialTheme.typography.bodySmall) }
    }
}

/** Funzione «Cambio orario»: come cambiano i treni di punta della tratta con l'orario nuovo. */
@Composable
fun SchedaCambio(app: MioTrenoApp, tratta: Tratta, cambioMs: Long) {
    val chiave = "${tratta.id}-$cambioMs"
    var confronto by remember(chiave) { mutableStateOf(app.confrontiCambio[chiave]) }
    var errore by remember(chiave) { mutableStateOf(false) }
    LaunchedEffect(chiave) {
        if (confronto != null) return@LaunchedEffect
        try {
            val c = CambioOrario.confronta(app.leFrecce, tratta, cambioMs)
            if (c == null) errore = true else {
                app.confrontiCambio[chiave] = c
                confronto = c
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        }
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tratta.nome, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val c = confronto
            when {
                c != null && c.uguale -> Text(
                    Testi.t(Chiave.CAMBIO_UGUALE, tratta.nome),
                    color = LocalColoriStato.current.ok,
                )
                c != null -> c.righe.forEach { riga ->
                    Text(riga, color = LocalColoriStato.current.avviso, style = MaterialTheme.typography.bodyLarge)
                }
                errore -> Text(Testi.t(Chiave.ERRORE_RETE), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> Text(Testi.t(Chiave.CAMBIO_IN_CORSO), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Funzione «Lavori e bus sostitutivi»: gli avvisi RFI recenti che nominano le stazioni delle tratte. */
@Composable
fun SchedaLavori(app: MioTrenoApp, tratte: List<Tratta>) {
    var avvisi by remember { mutableStateOf<List<AvvisoRfi>?>(null) }
    var errore by remember { mutableStateOf(false) }
    val apri = LocalUriHandler.current
    LaunchedEffect(tratte) {
        val adesso = adessoMs()
        val memoria = app.ultimiAvvisi
        val tutti = if (memoria != null && adesso - memoria.first < 30 * 60_000L) {
            memoria.second
        } else {
            try {
                app.avvisiRfi.avvisi().also { app.ultimiAvvisi = adesso to it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = true
                return@LaunchedEffect
            }
        }
        avvisi = Lavori.perTratte(tutti, tratte, adesso)
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            val elenco = avvisi
            when {
                elenco == null && errore -> Text(
                    Testi.t(Chiave.ERRORE_RETE),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                elenco == null -> Text(
                    "…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                elenco.isEmpty() -> Text(
                    Testi.t(Chiave.LAVORI_NESSUNO),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                else -> elenco.forEach { a ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { runCatching { apri.openUri(a.link) } }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(a.titoloBello, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            Testi.t(Chiave.LAVORI_DAL, a.data) + if (a.regione.isNotEmpty()) " · ${a.regione}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                Testi.t(Chiave.LAVORI_NOTA),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** Funzione «Calendario»: per gli appuntamenti in altre città, il treno da prendere dalla stazione di casa. */
@Composable
fun SchedaCalendario(app: MioTrenoApp, casa: Stazione?) {
    val contesto = LocalContext.current
    var permesso by remember { mutableStateOf(LettoreCalendario.permesso(contesto)) }
    val chiedi = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concesso -> permesso = concesso }
    var proposte by remember { mutableStateOf<List<Proposta>?>(null) }
    var errore by remember { mutableStateOf(false) }
    LaunchedEffect(permesso, casa?.codice) {
        if (!permesso || casa == null) return@LaunchedEffect
        val adesso = adessoMs()
        val memoria = app.ultimeProposte
        if (memoria != null && adesso - memoria.first < 30 * 60_000L) {
            proposte = memoria.second
            return@LaunchedEffect
        }
        val appuntamenti = withContext(Dispatchers.IO) {
            LettoreCalendario.appuntamenti(contesto, adesso, adesso + Calendario.GIORNI * 86_400_000L)
        }
        val trovate = mutableListOf<Proposta>()
        for (a in Calendario.daGuardare(appuntamenti, adesso)) {
            try {
                Calendario.proponi(app.leFrecce, casa, a)?.let { trovate += it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = true
            }
        }
        app.ultimeProposte = adesso to trovate
        proposte = trovate
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val elenco = proposte
            when {
                !permesso -> {
                    Text(Testi.t(Chiave.CALENDARIO_PERMESSO))
                    TextButton(onClick = { chiedi.launch(android.Manifest.permission.READ_CALENDAR) }) {
                        Text(Testi.t(Chiave.CALENDARIO_CONSENTI))
                    }
                }
                casa == null -> Text(Testi.t(Chiave.NESSUNA_TRATTA), color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco == null -> Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco.isEmpty() -> Text(
                    Testi.t(if (errore) Chiave.ERRORE_RETE else Chiave.CALENDARIO_NESSUNO),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> elenco.forEach { p ->
                    Column {
                        Text(p.appuntamento.titolo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(p.quando, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(p.treno, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Text(
                Testi.t(Chiave.CALENDARIO_NOTA),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Funzione «Accessibilità e Sala Blu»: tempi di prenotazione, numeri e collegamenti di RFI. */
@Composable
fun SchedaSalaBlu() {
    val apri = LocalUriHandler.current
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(
                Testi.t(Chiave.SALA_BLU_TESTO),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            for ((testo, indirizzo) in listOf(
                Testi.t(Chiave.SALA_BLU_CHIAMA, SalaBlu.TELEFONO) to SalaBlu.uriTelefono,
                Testi.t(Chiave.SALA_BLU_VERDE, SalaBlu.NUMERO_VERDE) to SalaBlu.uriNumeroVerde,
                Testi.t(Chiave.SALA_BLU_ONLINE) to SalaBlu.ONLINE,
                Testi.t(Chiave.SALA_BLU_ASCENSORI) to SalaBlu.ASCENSORI,
            )) {
                TextButton(onClick = { runCatching { apri.openUri(indirizzo) } }, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(testo)
                }
            }
        }
    }
}

/** Funzione «Non perdere l'ultimo treno»: gli ultimi due treni della sera per tornare a casa. */
@Composable
fun SchedaUltimo(app: MioTrenoApp, tratta: Tratta) {
    val verso = remember(tratta.id) { tratta.ritorno() }
    var treni by remember(tratta.id) { mutableStateOf<List<it.miotreno.core.fonti.Soluzione>?>(null) }
    var errore by remember { mutableStateOf(false) }
    LaunchedEffect(tratta.id) {
        try {
            treni = UltimoTreno.cerca(app.leFrecce, verso, adessoMs(), 2)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        }
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val elenco = treni
            when {
                elenco == null && errore -> Text(Testi.t(Chiave.ERRORE_RETE), color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco == null -> Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                elenco.isEmpty() -> Text(Testi.t(Chiave.ULTIMO_NESSUNO), color = LocalColoriStato.current.avviso)
                else -> elenco.forEachIndexed { i, s ->
                    Text(
                        UltimoTreno.descrizione(s, verso),
                        style = if (i == elenco.lastIndex) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                        fontWeight = if (i == elenco.lastIndex) FontWeight.Bold else null,
                    )
                }
            }
            Text(
                Testi.t(Chiave.ULTIMO_NOTA),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
