package it.miotreno.app.ui

import it.miotreno.core.sveglia.FasciaGarantita
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.sveglia.SvegliaAndroid
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.sveglia.ImpostazioniSveglia
import it.miotreno.core.sveglia.Sveglia
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException

/** Un giorno di «I prossimi giorni»: «Giovedì 3 dicembre · Sciopero: può suonare dalle 6:15 · 6:45». */
data class GiornoSveglia(val giorno: String, val nota: String, val ora: String)

class AzioniSveglia(
    val onIndietro: () -> Unit = {},
    val onAccesa: (Boolean) -> Unit = {},
    val onOra: () -> Unit = {},
    val onTreno: () -> Unit = {},
    val onMassimo: (Int) -> Unit = {},
    val onPermesso: () -> Unit = {},
)

/** «Sveglia che segue il treno» come nella tavola M3-Sveglia. */
@Composable
fun ContenutoSveglia(
    ora: String,
    giorni: String,
    treno: String,
    accesa: Boolean,
    massimo: Int,
    notaMassimo: String,
    prossimi: List<GiornoSveglia>,
    servePermesso: Boolean,
    azioni: AzioniSveglia,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.FUNZIONE_SVEGLIA), azioni.onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().background(p.marchio, RoundedCornerShape(24.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        ora, style = stile(52, FontWeight.Medium, Color.White, cifreUguali = true).copy(lineHeight = 52.sp),
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = azioni.onOra)
                            .semantics { contentDescription = Testi.t(Chiave.ORA_SVEGLIA) + " " + ora },
                    )
                    Text(giorni, style = stile(14, colore = Color(0xFFC9F2E1)))
                    TestoTratta(
                        treno, stile(14, colore = Color(0xFFC9F2E1)),
                        Modifier.clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button, onClick = azioni.onTreno), righe = 2,
                    )
                }
                // L'interruttore della tavola, su fondo scuro: verde chiaro quando è accesa.
                Box(
                    Modifier.size(width = 52.dp, height = 32.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (accesa) Color(0xFF7FDBB5) else Color(0xFF74857D))
                        .toggleable(value = accesa, role = Role.Switch, onValueChange = azioni.onAccesa)
                        .semantics { contentDescription = Testi.t(Chiave.SVEGLIA_ATTIVA) }
                        .padding(4.dp),
                    contentAlignment = if (accesa) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    Box(Modifier.size(24.dp).background(if (accesa) p.marchio else Color.White, CircleShape))
                }
            }
            if (servePermesso) {
                Row(
                    Modifier.fillMaxWidth().background(p.avvisoSfondo, RoundedCornerShape(16.dp)).border(1.dp, p.avvisoBordo, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(Testi.t(Chiave.SVEGLIA_PERMESSO), style = stile(13, colore = p.avviso), modifier = Modifier.weight(1f))
                    Box(
                        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(p.avviso).clickable(role = Role.Button, onClick = azioni.onPermesso)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(Testi.t(Chiave.SVEGLIA_CONSENTI), style = stile(14, FontWeight.Medium, Color.White)) }
                }
            }
            TitoloGruppo(Testi.t(Chiave.ANTICIPA_MASSIMO), sopra = 4)
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in listOf(15, 30, 45)) {
                    val scelto = m == massimo
                    Box(
                        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (scelto) p.selezione else p.chip)
                            .selectable(selected = scelto, role = Role.RadioButton) { azioni.onMassimo(m) }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(Testi.t(Chiave.MINUTI_BREVE, m.toString()), style = stile(14, FontWeight.Medium, if (scelto) Color.White else p.suChip))
                    }
                }
            }
            Text(notaMassimo, style = stile(12, colore = p.testo2).copy(lineHeight = 16.8.sp), modifier = Modifier.padding(horizontal = 2.dp))
            TitoloGruppo(Testi.t(Chiave.QUANDO_ANTICIPA), sopra = 4)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.superficie).border(1.dp, p.divisore, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                listOf(Chiave.MOTIVO_SOPPRESSO, Chiave.MOTIVO_SCIOPERO, Chiave.MOTIVO_COINCIDENZA).forEachIndexed { i, k ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.divisore))
                    Text(Testi.t(k), style = stile(14, colore = p.testo), modifier = Modifier.padding(vertical = 8.dp))
                }
            }
            if (prossimi.isNotEmpty()) {
                TitoloGruppo(Testi.t(Chiave.PROSSIMI_GIORNI), sopra = 4)
                GruppoRighe {
                    prossimi.forEachIndexed { i, g ->
                        Separatore(i == 0)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(g.giorno, style = stile(15, FontWeight.Medium, p.testo))
                                Text(g.nota, style = stile(12, colore = p.testo2))
                            }
                            Text(g.ora, style = stile(18, FontWeight.Medium, p.testo, cifreUguali = true))
                        }
                    }
                }
            }
            Text(Testi.t(Chiave.SVEGLIA_PIEDE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchermataSveglia(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val imp = remember(stato) { app.dati.svegliaDa(stato) }
    val accesa = remember(stato) { app.dati.attiva(Funzione.SVEGLIA) }
    val tratta = remember(stato) { app.dati.tratteDa(stato).firstOrNull() }
    val scioperi by app.scioperi.collectAsStateWithLifecycle()
    var scegliOra by remember { mutableStateOf(false) }
    var scegliTreno by remember { mutableStateOf(false) }
    var esatta by remember { mutableStateOf(SvegliaAndroid.puoEsatta(contesto)) }
    LaunchedEffect(Unit) { app.aggiornaScioperi() }

    val massimo = if (imp.anticipoSciopero in listOf(15, 30, 45)) imp.anticipoSciopero else 30
    val minuti = imp.ora * 60 + imp.minuto
    val limite = (minuti - massimo).coerceAtLeast(0).let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }
    val iniziali = Testi.t(Chiave.GIORNI_BREVI).split(',')
    // I prossimi quattro giorni di sveglia, con gli scioperi del calendario.
    val prossimi = remember(imp, scioperi) {
        val elenco = mutableListOf<GiornoSveglia>()
        var da = adessoMs()
        repeat(4) {
            val quando = Sveglia.prossima(imp, da) ?: return@repeat
            val giorno = OraRoma.mezzanotte(quando)
            val sciopero = scioperi.any { s ->
                val inizio = s.inizioMs ?: return@any false
                inizio < giorno + 86_400_000L && (s.fineMs ?: inizio) >= giorno - 6 * 3_600_000L
            }
            val partenza = imp.partenzaMinuti
            val fascia = partenza?.let { FasciaGarantita.di(imp.sigla, it) }
            elenco += GiornoSveglia(
                giornoEsteso(quando, conAnno = false).replaceFirstChar { it.uppercase() },
                when {
                    !sciopero -> Testi.t(Chiave.NESSUNO_SCIOPERO)
                    fascia != null && partenza != null -> Testi.t(
                        Chiave.SCIOPERO_FASCIA_GARANTITA,
                        imp.numero?.toString() ?: imp.sigla,
                        "${partenza / 60}:${(partenza % 60).toString().padStart(2, '0')}",
                        fascia,
                    )
                    else -> Testi.t(Chiave.SCIOPERO_PUO_SUONARE, limite)
                },
                imp.orario,
            )
            da = quando + 60_000L
        }
        elenco
    }
    ContenutoSveglia(
        ora = imp.orario,
        giorni = if (imp.giorni == "12345") Testi.t(Chiave.SVEGLIA_GIORNI_FERIALI) else
            Testi.t(Chiave.SVEGLIA_NEI_GIORNI, imp.giorni.map { iniziali.getOrElse(it.digitToInt() - 1) { "" } }.joinToString(" ")),
        treno = imp.treno?.let { Testi.t(Chiave.SVEGLIA_PER_TRENO, it, tratta?.nome ?: "") } ?: Testi.t(Chiave.SVEGLIA_SENZA_TRENO),
        accesa = accesa,
        massimo = massimo,
        notaMassimo = Testi.t(Chiave.ANTICIPA_NOTA, massimo.toString(), limite),
        prossimi = if (accesa) prossimi else emptyList(),
        servePermesso = accesa && !esatta && Build.VERSION.SDK_INT >= 31,
        azioni = AzioniSveglia(
            onIndietro = onIndietro,
            onAccesa = { app.dati.impostaFunzione(Funzione.SVEGLIA, it) },
            onOra = { scegliOra = true },
            onTreno = { scegliTreno = true },
            onMassimo = { app.dati.sveglia = imp.copy(anticipoSciopero = it) },
            onPermesso = {
                runCatching {
                    contesto.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + contesto.packageName)))
                }
                esatta = SvegliaAndroid.puoEsatta(contesto)
            },
        ),
    )

    if (scegliOra) {
        val statoOra = rememberTimePickerState(initialHour = imp.ora, initialMinute = imp.minuto, is24Hour = true)
        AlertDialog(
            onDismissRequest = { scegliOra = false },
            containerColor = colori.superficie,
            confirmButton = {
                TextButton(onClick = {
                    app.dati.sveglia = imp.copy(ora = statoOra.hour, minuto = statoOra.minute)
                    scegliOra = false
                }) { Text(Testi.t(Chiave.OK), style = stile(14, FontWeight.Medium, colori.primario)) }
            },
            dismissButton = {
                TextButton(onClick = { scegliOra = false }) { Text(Testi.t(Chiave.ANNULLA), style = stile(14, FontWeight.Medium, colori.primario)) }
            },
            text = { TimePicker(state = statoOra) },
        )
    }
    if (scegliTreno) {
        ModalBottomSheet(
            onDismissRequest = { scegliTreno = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colori.superficie,
        ) {
            SceltaTrenoMattina(app, imp, tratta) { s ->
                val primo = s.tratte.firstOrNull()
                val d = OraRoma.daEpoch(s.partenzaMs)
                app.dati.sveglia = if (primo?.numero == imp.numero) {
                    imp.copy(numero = null, sigla = "", partenzaMinuti = null)
                } else {
                    imp.copy(numero = primo?.numero, sigla = primo?.nomeTreno ?: "", partenzaMinuti = d.ora * 60 + d.minuto)
                }
                scegliTreno = false
            }
        }
    }
}

/** Il foglio per scegliere i giorni e il treno della mattina (domani, dopo l'ora della sveglia). */
@Composable
private fun SceltaTrenoMattina(app: MioTrenoApp, imp: ImpostazioniSveglia, tratta: Tratta?, onScelta: (Soluzione) -> Unit) {
    val p = colori
    val iniziali = Testi.t(Chiave.GIORNI_BREVI).split(',')
    val minuti = imp.ora * 60 + imp.minuto
    var treni by remember(tratta?.id, minuti) { mutableStateOf<List<Soluzione>?>(null) }
    var errore by remember { mutableStateOf(false) }
    LaunchedEffect(tratta?.id, minuti) {
        if (tratta == null) return@LaunchedEffect
        try {
            val domani = OraRoma.daEpoch(OraRoma.mezzanotte(adessoMs()) + 30 * 3_600_000L)
            val da = OraRoma.aEpoch(domani.anno, domani.mese, domani.giorno, minuti / 60, minuti % 60) + 20 * 60_000L
            val idDa = app.leFrecce.idDi(tratta.da)
            val idA = app.leFrecce.idDi(tratta.a)
            treni = if (idDa == null || idA == null) emptyList() else app.leFrecce.soluzioni(idDa, idA, da).take(6)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TitoloGruppo(Testi.t(Chiave.SVEGLIA_GIORNI))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (g in 1..7) {
                val scelto = imp.giorno(g)
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(if (scelto) p.selezione else p.chip)
                        .toggleable(value = scelto, role = Role.Checkbox) {
                            val giorni = if (scelto) imp.giorni.replace(g.toString(), "") else (imp.giorni + g).toCharArray().sorted().joinToString("")
                            app.dati.sveglia = imp.copy(giorni = giorni)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(iniziali.getOrElse(g - 1) { g.toString() }, style = stile(14, FontWeight.Medium, if (scelto) Color.White else p.suChip))
                }
            }
        }
        TitoloGruppo(Testi.t(Chiave.TRENI_MATTINA), sopra = 6)
        val elenco = treni
        when {
            tratta == null -> Text(Testi.t(Chiave.NESSUNA_TRATTA), style = stile(14, colore = p.testo2))
            elenco == null && errore -> Text(Testi.t(Chiave.ERRORE_RETE), style = stile(14, colore = p.testo2))
            elenco == null -> Attesa()
            else -> {
                TestoTratta(tratta.nome, stile(13, colore = p.testo2))
                GruppoRighe {
                    elenco.forEachIndexed { i, s ->
                        Separatore(i == 0)
                        val numero = s.tratte.firstOrNull()?.numero
                        val selezionato = numero != null && numero == imp.numero
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected = selezionato, role = Role.RadioButton) { onScelta(s) }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(s.partenza, style = stile(17, FontWeight.Bold, p.testo, cifreUguali = true))
                            Text(s.tratte.firstOrNull()?.nomeTreno ?: "", style = stile(14, colore = p.testo), modifier = Modifier.weight(1f))
                            Box(Modifier.size(20.dp).border(2.dp, if (selezionato) p.primario else p.bordo, CircleShape), contentAlignment = Alignment.Center) {
                                if (selezionato) Box(Modifier.size(10.dp).background(p.primario, CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}
