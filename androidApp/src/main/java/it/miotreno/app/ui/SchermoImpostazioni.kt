package it.miotreno.app.ui

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.ChiaroScuro
import it.miotreno.app.LinguaApp
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.calendario.LettoreCalendario
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.schermate.PaginaFunzioni
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.funzioni.GruppoFunzioni
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi

// --- Pezzi comuni delle due tavole -------------------------------------------------------------

@Composable
internal fun TitoloGruppo(testo: String, sopra: Int = 0) {
    Text(testo, style = stile(13, FontWeight.Bold, colori.testo2), modifier = Modifier.padding(top = sopra.dp))
}

/** Una scheda con righe separate da una linea, come i gruppi delle tavole. */
@Composable
internal fun GruppoRighe(contenuto: @Composable () -> Unit) {
    val p = colori
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.superficie).border(1.dp, p.divisore, RoundedCornerShape(16.dp))) {
        contenuto()
    }
}

@Composable
internal fun Separatore(primo: Boolean) {
    if (!primo) Box(Modifier.fillMaxWidth().height(1.dp).background(colori.divisore))
}

@Composable
internal fun RigaInterruttoreImpostazioni(nome: String, nota: String, acceso: Boolean, primo: Boolean, onCambia: (Boolean) -> Unit) {
    val p = colori
    Separatore(primo)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nome, style = stile(15, FontWeight.Medium, p.testo))
            Text(nota, style = stile(12, colore = p.testo2))
        }
        Interruttore(acceso, nome, onCambia)
    }
}

@Composable
internal fun RigaVoce(
    nome: String,
    nota: String?,
    primo: Boolean,
    valore: String? = null,
    coloreNota: Color = colori.testo2,
    altezza: Int = 56,
    onClick: (() -> Unit)?,
) {
    val p = colori
    Separatore(primo)
    Row(
        Modifier.fillMaxWidth().heightIn(min = altezza.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nome, style = stile(15, FontWeight.Medium, p.testo))
            if (nota != null) Text(nota, style = stile(12, colore = coloreNota))
        }
        if (valore != null) Text(valore, style = stile(14, colore = p.testo2))
        if (onClick != null) Icon(Icone.Avanti, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SchedaIcona(icona: ImageVector, sfondoIcona: Color, titolo: String, nota: String, onClick: () -> Unit) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp)).background(p.superficie)
            .border(1.dp, p.divisore, RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(32.dp).background(sfondoIcona, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icona, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titolo, style = stile(15, FontWeight.Medium, p.testo))
            Text(nota, style = stile(12, colore = p.testo2))
        }
        Icon(Icone.Avanti, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
    }
}

// --- Impostazioni --------------------------------------------------------------------------------

/** Una voce con stato e collegamento («Abbonamento · scade tra 6 giorni»). */
data class VoceImpostazione(val nome: String, val stato: String?, val coloreAvviso: Boolean = false, val onClick: (() -> Unit)?)

class StatoImpostazioni(
    val funzioniAttive: Int,
    val funzioniTotali: Int,
    val ritorno: Boolean,
    val meteo: Boolean,
    val viaggi: List<VoceImpostazione>,
    val chiaroScuro: ChiaroScuro,
    val googleMaps: Boolean,
    val avvisi: Boolean,
    val silenzio: Boolean,
    val collegamenti: List<VoceImpostazione>,
    val altro: List<VoceImpostazione>,
    /** La lingua scelta per l'app («English»); null = come il telefono. */
    val lingua: String? = null,
)

class AzioniImpostazioni(
    val onIndietro: () -> Unit = {},
    val onSincro: () -> Unit = {},
    val onFunzioni: () -> Unit = {},
    val onRitorno: (Boolean) -> Unit = {},
    val onMeteo: (Boolean) -> Unit = {},
    val onChiaroScuro: (ChiaroScuro) -> Unit = {},
    /** Da Android 13 si sceglie nelle impostazioni di sistema, prima in un foglio dell'app (vedi LinguaApp). */
    val onLingua: (() -> Unit)? = null,
    val onMappe: () -> Unit = {},
    val onAvvisi: (Boolean) -> Unit = {},
    val onSilenzio: (Boolean) -> Unit = {},
)

/** «Impostazioni» come nella tavola M3-Impostazioni. */
@Composable
fun ContenutoImpostazioni(s: StatoImpostazioni, azioni: AzioniImpostazioni) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.SCHEDA_IMPOSTAZIONI), azioni.onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TitoloGruppo(Testi.t(Chiave.SEZ_SINCRO))
            SchedaIcona(Icone.Ricarica, p.tonale, Testi.t(Chiave.SINCRO_SOLO_QUI), Testi.t(Chiave.SINCRO_SOLO_QUI_NOTA), azioni.onSincro)
            SchedaIcona(
                Icone.Interruttore, p.chip, Testi.t(Chiave.FUNZIONI_TITOLO),
                Testi.t(Chiave.FUNZIONI_SCEGLI, s.funzioniAttive.toString(), s.funzioniTotali.toString()), azioni.onFunzioni,
            )
            TitoloGruppo(Testi.t(Chiave.SEZ_ALLINEA), sopra = 4)
            GruppoRighe {
                RigaInterruttoreImpostazioni(Testi.t(Chiave.RITORNO_TITOLO), Testi.t(Chiave.RITORNO_NOTA), s.ritorno, true, azioni.onRitorno)
                RigaInterruttoreImpostazioni(Testi.t(Chiave.METEO_TITOLO), Testi.t(Chiave.METEO_NOTA), s.meteo, false, azioni.onMeteo)
                s.viaggi.forEach { v ->
                    RigaVoce(v.nome, v.stato, false, coloreNota = if (v.coloreAvviso) p.avviso else p.testo2, onClick = v.onClick)
                }
            }
            TitoloGruppo(Testi.t(Chiave.SEZ_QUI), sopra = 4)
            GruppoRighe {
                RigaVoce(Testi.t(Chiave.TEMA), Testi.t(Chiave.TEMI_IN_ARRIVO_BREVE), true, valore = Testi.t(Chiave.TEMA_BINARIO), onClick = null)
                Separatore(false)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val titolo = Testi.t(Chiave.CHIARO_SCURO)
                    Text(titolo, style = stile(15, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f))
                    Row(
                        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, p.bordo, RoundedCornerShape(18.dp))
                            .selectableGroup().semantics { contentDescription = titolo },
                    ) {
                        ChiaroScuro.entries.forEachIndexed { i, voce ->
                            val scelto = voce == s.chiaroScuro
                            if (i > 0) Box(Modifier.size(width = 1.dp, height = 36.dp).background(p.bordo))
                            Box(
                                Modifier.height(36.dp).widthIn(min = 64.dp).background(if (scelto) p.selezione else p.superficie)
                                    .selectable(selected = scelto, role = Role.RadioButton) { azioni.onChiaroScuro(voce) }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                val nome = when (voce) {
                                    ChiaroScuro.SISTEMA -> Testi.t(Chiave.SISTEMA)
                                    ChiaroScuro.CHIARO -> Testi.t(Chiave.CHIARO)
                                    ChiaroScuro.SCURO -> Testi.t(Chiave.SCURO)
                                }
                                Text(nome, style = stile(13, FontWeight.Medium, if (scelto) p.suSelezione else p.testo))
                            }
                        }
                    }
                }
                Separatore(false)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .then(if (azioni.onLingua != null) Modifier.clickable(role = Role.Button, onClick = azioni.onLingua) else Modifier)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(Testi.t(Chiave.LINGUA), style = stile(15, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f))
                    Text(stato.lingua ?: Testi.t(Chiave.LINGUA_VALORE), style = stile(14, colore = p.testo2))
                }
                Separatore(false)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = azioni.onMappe)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(Testi.t(Chiave.COME_ARRIVO_STAZIONE), style = stile(15, FontWeight.Medium, p.testo))
                        Text(Testi.t(if (s.googleMaps) Chiave.COME_ARRIVO_GOOGLE else Chiave.COME_ARRIVO_ALTRA), style = stile(12, colore = p.testo2))
                    }
                    Text(Testi.t(if (s.googleMaps) Chiave.GOOGLE_MAPS else Chiave.ALTRA_APP), style = stile(14, colore = p.testo2))
                }
                RigaInterruttoreImpostazioni(Testi.t(Chiave.AVVISI_QUI), Testi.t(Chiave.AVVISI_QUI_NOTA), s.avvisi, false, azioni.onAvvisi)
                RigaInterruttoreImpostazioni(Testi.t(Chiave.SILENZIO_TITOLO), Testi.t(Chiave.SILENZIO_NOTA), s.silenzio, false, azioni.onSilenzio)
            }
            if (s.collegamenti.isNotEmpty()) {
                TitoloGruppo(Testi.t(Chiave.SEZ_SCORCIATOIE), sopra = 4)
                GruppoRighe {
                    s.collegamenti.forEachIndexed { i, v ->
                        Separatore(i == 0)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .then(if (v.onClick != null) Modifier.clickable(role = Role.Button, onClick = v.onClick) else Modifier)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(v.nome, style = stile(15, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f))
                            if (v.stato != null) Text(v.stato, style = stile(13, colore = if (v.coloreAvviso) p.suTonale else p.testo2))
                            if (v.onClick != null) Icon(Icone.Avanti, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            TitoloGruppo(Testi.t(Chiave.GRUPPO_ALTRO), sopra = 4)
            GruppoRighe {
                s.altro.forEachIndexed { i, v -> RigaVoce(v.nome, v.stato, i == 0, onClick = v.onClick) }
            }
        }
    }
}


/** Android 12 e precedenti: la lingua di Mio Treno, o quella del telefono. */
@Composable
internal fun FoglioLingua(scelta: String?, onChiudi: () -> Unit, onScelta: (String?) -> Unit) {
    val p = colori
    AlertDialog(
        onDismissRequest = onChiudi,
        containerColor = p.superficie,
        title = { Text(Testi.t(Chiave.LINGUA), style = stile(20, FontWeight.Bold, p.testo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                for (codice in listOf<String?>(null) + Lingua.entries.map { it.codice }) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(codice == scelta, role = Role.RadioButton) { onScelta(codice) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(codice == scelta, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = p.primario, unselectedColor = p.testo2))
                        Text(codice?.let { Testi.nomeLingua(Lingua.daCodice(it)) } ?: Testi.t(Chiave.LINGUA_COME), style = stile(16, colore = p.testo))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onChiudi) { Text(Testi.t(Chiave.ANNULLA), style = stile(14, FontWeight.Medium, p.primario)) } },
    )
}

/** Impostazioni collegate ai dati. */
@Composable
fun SchermataImpostazioni(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    onSincro: () -> Unit,
    onFunzioni: () -> Unit,
    onAbbonamento: () -> Unit,
    onMese: () -> Unit,
    onBonus: () -> Unit,
    onSpese: () -> Unit,
    onInformazioni: () -> Unit,
    onAssistente: () -> Unit,
    onIndennizzo: () -> Unit,
    onWidget: () -> Unit,
    onIndietro: () -> Unit,
) {
    val contesto = LocalContext.current
    val chiaroScuro by app.locali.chiaroScuro.collectAsStateWithLifecycle()
    var scegliLingua by remember { mutableStateOf(false) }
    if (scegliLingua) {
        FoglioLingua(LinguaApp.scelta(contesto), onChiudi = { scegliLingua = false }) { codice ->
            scegliLingua = false
            LinguaApp.scegli(contesto, codice)
            app.linguaCambiata()
            // Le schermate già disegnate si rifanno nella lingua nuova.
            generateSequence(contesto) { (it as? ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? Activity }?.recreate()
        }
    }
    var locali by remember { mutableStateOf(Triple(app.locali.googleMaps, app.locali.avvisi, app.locali.silenzio)) }
    val adesso = remember(stato) { adessoMs() }
    val abbonamento = remember(stato) { app.dati.abbonamentoAttuale(adesso) ?: app.dati.abbonamenti().maxByOrNull { it.scadenzaMs } }
    val viaggi = buildList {
        add(
            VoceImpostazione(
                Testi.t(Chiave.ABBONAMENTO_TITOLO),
                abbonamento?.let { "${it.da.nomeBello} ↔ ${it.a.nomeBello} · ${it.stato(adesso).replaceFirstChar { c -> c.lowercase() }}" }
                    ?: Testi.t(Chiave.NESSUN_ABBONAMENTO),
                coloreAvviso = abbonamento != null && abbonamento.giorniAllaScadenza(adesso) <= 7,
                onClick = onAbbonamento,
            ),
        )
        if (app.dati.attiva(Funzione.BONUS)) add(VoceImpostazione(Testi.t(Chiave.FUNZIONE_BONUS), Testi.t(Chiave.FUNZIONE_BONUS_NOTA), onClick = onBonus))
        if (app.dati.attiva(Funzione.SPESE)) add(VoceImpostazione(Testi.t(Chiave.FUNZIONE_SPESE), Testi.t(Chiave.FUNZIONE_SPESE_NOTA), onClick = onSpese))
        if (app.dati.attiva(Funzione.MESE)) add(VoceImpostazione(Testi.t(Chiave.FUNZIONE_MESE), Testi.t(Chiave.FUNZIONE_MESE_NOTA), onClick = onMese))
    }
    ContenutoImpostazioni(
        StatoImpostazioni(
            funzioniAttive = remember(stato) { app.dati.numeroFunzioniAttive() },
            funzioniTotali = Funzione.entries.size,
            ritorno = app.dati.ritornoDalle13Da(stato),
            meteo = app.dati.meteoRiepilogoDa(stato),
            viaggi = viaggi,
            chiaroScuro = chiaroScuro,
            googleMaps = locali.first,
            avvisi = locali.second,
            silenzio = locali.third,
            collegamenti = listOf(
                VoceImpostazione(Testi.t(Chiave.OROLOGIO), Testi.t(Chiave.OROLOGIO_STATO), onClick = null),
                VoceImpostazione(Testi.t(Chiave.WIDGET_VOCE), Testi.t(Chiave.WIDGET_PERSONALIZZA), onClick = onWidget),
                VoceImpostazione(Testi.t(Chiave.ASSISTENTE_TITOLO), Testi.t(Chiave.ASSISTENTE_STATO), onClick = onAssistente),
            ),
            altro = listOf(
                VoceImpostazione(Testi.t(Chiave.INDENNIZZI_ASSISTENZA), Testi.t(Chiave.INDENNIZZI_NOTA), onClick = onIndennizzo),
                VoceImpostazione(Testi.t(Chiave.INFORMAZIONI_CONTRIBUISCI), Testi.t(Chiave.INFORMAZIONI_NOTA), onClick = onInformazioni),
            ),
            lingua = LinguaApp.scelta(contesto)?.let { Testi.nomeLingua(Lingua.daCodice(it)) },
        ),
        AzioniImpostazioni(
            onIndietro = onIndietro,
            onSincro = onSincro,
            onFunzioni = onFunzioni,
            onRitorno = { app.dati.ritornoDalle13 = it },
            onMeteo = { app.dati.meteoRiepilogo = it },
            onChiaroScuro = { app.locali.impostaChiaroScuro(it) },
            onLingua = {
                if (LinguaApp.dalSistema) {
                    runCatching {
                        contesto.startActivity(
                            Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:" + contesto.packageName)),
                        )
                    }
                } else {
                    scegliLingua = true
                }
            },
            onMappe = {
                app.locali.googleMaps = !app.locali.googleMaps
                locali = locali.copy(first = app.locali.googleMaps)
            },
            onAvvisi = {
                app.locali.avvisi = it
                locali = locali.copy(second = it)
            },
            onSilenzio = {
                app.locali.silenzio = it
                locali = locali.copy(third = it)
            },
        ),
    )
}

// --- Funzioni ---------------------------------------------------------------------------------------

/** Una riga della tavola M3-Funzioni. */
data class VoceFunzione(
    val funzione: Funzione,
    val nome: String,
    val nota: String,
    /** «SOLO SU QUESTO TELEFONO» o «SU TUTTI I TUOI DISPOSITIVI». */
    val dove: String,
    val soloQui: Boolean,
    val accesa: Boolean,
    val disponibile: Boolean,
    val conLink: Boolean,
)

/** «Funzioni» come nella tavola M3-Funzioni. */
@Composable
fun ContenutoFunzioni(
    gruppi: List<Pair<String, List<VoceFunzione>>>,
    conteggio: String,
    sveglia: String?,
    onCambia: (Funzione, Boolean) -> Unit,
    onVedi: (Funzione) -> Unit,
    onSveglia: () -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.FUNZIONI_TITOLO), onIndietro, altezza = 60.dp) {
            Text(conteggio, style = stile(13, colore = p.testo2), modifier = Modifier.padding(end = 8.dp))
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                Testi.t(Chiave.FUNZIONI_SPIEGAZIONE), style = stile(14, colore = p.testo2).copy(lineHeight = 19.6.sp),
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 4.dp),
            )
            gruppi.forEach { (titolo, voci) ->
                TitoloGruppo(titolo, sopra = 6)
                GruppoRighe {
                    voci.forEachIndexed { i, v ->
                        Separatore(i == 0)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(v.nome, style = stile(15, FontWeight.Medium, if (v.disponibile) p.testo else p.testo2))
                                Text(v.nota, style = stile(12, colore = p.testo2).copy(lineHeight = 16.2.sp))
                                Text(
                                    if (v.disponibile) v.dove else Testi.t(Chiave.IN_ARRIVO).uppercase(),
                                    style = stile(11, FontWeight.Bold, if (v.soloQui || !v.disponibile) p.testo2 else p.suTonale),
                                )
                                if (v.conLink && v.disponibile) {
                                    Box(
                                        Modifier.heightIn(min = 24.dp).clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button) { onVedi(v.funzione) },
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Text(Testi.t(Chiave.VEDI_COME), style = stile(12, FontWeight.Medium, p.primario))
                                    }
                                }
                            }
                            if (v.disponibile) {
                                Interruttore(v.accesa, v.nome) { onCambia(v.funzione, it) }
                            } else {
                                Box(Modifier.size(width = 52.dp, height = 32.dp).background(p.divisore, RoundedCornerShape(16.dp)))
                            }
                        }
                    }
                }
            }
            if (sveglia != null) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(p.tonale)
                        .clickable(role = Role.Button, onClick = onSveglia).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(Testi.t(Chiave.IMPOSTA_SVEGLIA), style = stile(15, FontWeight.Medium, p.suTonale))
                        Text(sveglia, style = stile(12, colore = p.suChip))
                    }
                    Icon(Icone.Avanti, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
                }
            }
            Text(
                Testi.t(Chiave.FUNZIONI_NOTA), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp),
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 4.dp),
            )
        }
    }
}

@Composable
fun SchermataFunzioni(app: MioTrenoApp, stato: StatoSincronizzato, onVedi: (Funzione) -> Unit, onSveglia: () -> Unit, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val conNotifiche = rememberConNotifiche()
    var giro by remember { mutableIntStateOf(0) }
    val permessoCalendario = rememberPermesso(android.Manifest.permission.READ_CALENDAR) { giro++ }
    val permessoPosizione = rememberPermesso(*PERMESSI_POSIZIONE) { giro++ }
    fun mancaPosizione(f: Funzione) = (f == Funzione.STAZIONE || f == Funzione.STIMA) && !PosizioneTelefono.permesso(contesto)
    fun mancaCalendario(f: Funzione) = f == Funzione.CALENDARIO && !LettoreCalendario.permesso(contesto)
    val accendi: (Funzione, Boolean) -> Unit = { funzione, accesa ->
        if (accesa && mancaPosizione(funzione)) permessoPosizione()
        if (accesa && mancaCalendario(funzione)) permessoCalendario()
        if (accesa && PaginaFunzioni.vuoleTratta(funzione) && app.dati.tratte().isEmpty()) {
            Toast.makeText(contesto, Testi.t(Chiave.FUNZIONE_SENZA_TRATTA), Toast.LENGTH_LONG).show()
        }
        if (accesa && PaginaFunzioni.conNotifiche(funzione)) {
            conNotifiche {
                app.dati.impostaFunzione(funzione, true)
                // Prima di suonare la sveglia mostra a che ora, e chiede il permesso che manca.
                if (funzione == Funzione.SVEGLIA) onSveglia()
            }
        } else {
            app.dati.impostaFunzione(funzione, accesa)
        }
    }
    val alRientro = alRitorno { mancaPosizione(Funzione.STAZIONE) to mancaCalendario(Funzione.CALENDARIO) }
    val gruppi = remember(stato, giro, alRientro) {
        GruppoFunzioni.entries.map { g ->
            Testi.t(g.titolo) to Funzione.perGruppo(g).map { f ->
                VoceFunzione(
                    funzione = f,
                    nome = Testi.t(f.nome),
                    nota = if (app.dati.attiva(f) && (mancaPosizione(f) || mancaCalendario(f))) Testi.t(Chiave.PERMESSO_NEGATO) else Testi.t(f.nota),
                    dove = Testi.t(if (PaginaFunzioni.soloQui(f)) Chiave.DOVE_QUI else Chiave.DOVE_TUTTI),
                    soloQui = PaginaFunzioni.soloQui(f),
                    accesa = f.disponibile && app.dati.attiva(f),
                    disponibile = f.disponibile,
                    conLink = PaginaFunzioni.conSchermata(f),
                )
            }
        }
    }
    val sveglia = remember(stato) { PaginaFunzioni.sveglia(app.dati) }
    ContenutoFunzioni(
        gruppi = gruppi,
        conteggio = Testi.t(Chiave.FUNZIONI_ATTIVE, app.dati.numeroFunzioniAttive().toString(), Funzione.entries.size.toString()),
        sveglia = sveglia,
        onCambia = accendi,
        onVedi = onVedi,
        onSveglia = onSveglia,
        onIndietro = onIndietro,
    )
}
