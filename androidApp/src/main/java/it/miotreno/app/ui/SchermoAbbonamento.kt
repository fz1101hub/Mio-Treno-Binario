package it.miotreno.app.ui

import kotlinx.coroutines.CancellationException
import it.miotreno.core.schermate.ContoVista
import it.miotreno.core.abbonamento.Conviene
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.layout.widthIn
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.abbonamento.Abbonamento
import it.miotreno.core.abbonamento.BonusAbbonamento
import it.miotreno.core.abbonamento.EsitoPeriodo
import it.miotreno.core.abbonamento.Spese730
import it.miotreno.core.abbonamento.TipoAbbonamento
import it.miotreno.core.regole.IndennizzoTreno
import it.miotreno.core.schermate.Abbonamenti
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi

// --- Formati della tavola -----------------------------------------------------------------------------

/** "lunedì 7 dicembre 2026" (o senza anno). */
internal fun giornoEsteso(ms: Long, conAnno: Boolean): String = Formati.giornoEsteso(ms, conAnno)

/** "8 dicembre". */
internal fun giornoBreve(ms: Long): String = Formati.giornoBreve(ms)

/** 2500 → "25 €", 4750 → "47,50 €". */
internal fun euroBreve(centesimi: Int): String = Formati.euroBreve(centesimi)

@Composable
private fun SchedaScura(etichetta: String, contenuto: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(colori.marchio, RoundedCornerShape(24.dp)).padding(16.dp).semantics(mergeDescendants = true) { },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(etichetta, style = stile(13, FontWeight.Bold, Color(0xFFC9F2E1)).copy(letterSpacing = 1.sp))
        contenuto()
    }
}

// --- Abbonamento -------------------------------------------------------------------------------------

class AzioniAbbonamento(
    val onIndietro: () -> Unit = {},
    val onAnticipo: (Int) -> Unit = {},
    val onPartiDaTratta: (Boolean) -> Unit = {},
    val onSoloValidi: (Boolean) -> Unit = {},
    val onBonus: () -> Unit = {},
    val onSpese: () -> Unit = {},
    val onCerca: () -> Unit = {},
    val onRimuovi: () -> Unit = {},
    val onAggiungi: () -> Unit = {},
    /** «Ti conviene?»: il biglietto, l'abbonamento al mese e i viaggi, come li scrive l'utente. */
    val onConto: (String?, String?, Int?) -> Unit = { _, _, _ -> },
)

/** «Ti conviene l'abbonamento?»: i tre numeri, da correggere, e la risposta. */
@Composable
private fun SchedaConto(c: ContoVista, onConto: (String?, String?, Int?) -> Unit) {
    val p = colori
    TitoloGruppo(Testi.t(Chiave.CONTO_TITOLO), sopra = 4)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.superficie).border(1.dp, p.divisore, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(c.tratta, style = stile(15, FontWeight.Medium, p.testo))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CampoPrezzo(Testi.t(Chiave.CONTO_BIGLIETTO), c.biglietto, c.tratta, Modifier.weight(1f)) { onConto(it, null, null) }
            CampoPrezzo(Testi.t(Chiave.CONTO_MESE), c.mese, c.tratta, Modifier.weight(1f)) { onConto(null, it, null) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(Testi.t(Chiave.CONTO_VIAGGI), style = stile(15, colore = p.testo))
                Text(c.notaViaggi, style = stile(12, colore = p.testo2))
            }
            TastoConto("−", Testi.t(Chiave.CONTO_MENO)) { onConto(null, null, c.viaggi - 1) }
            Text(
                c.viaggi.toString(), style = stile(18, FontWeight.Bold, p.testo, cifreUguali = true), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.widthIn(min = 36.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            TastoConto("+", Testi.t(Chiave.CONTO_PIU)) { onConto(null, null, c.viaggi + 1) }
        }
        val titolo = c.titolo
        if (titolo != null) Column(
            Modifier.fillMaxWidth().background(if (c.conviene) p.tonale else p.neutroSfondo, RoundedCornerShape(12.dp)).padding(12.dp).semantics(mergeDescendants = true) { },
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(titolo, style = stile(16, FontWeight.Bold, if (c.conviene) p.suTonale else p.testo))
            c.testo?.let { Text(it, style = stile(14, colore = p.testo)) }
            c.soglia?.let { Text(it, style = stile(13, colore = p.testo2)) }
        }
        Text(Testi.t(Chiave.CONTO_NOTA), style = stile(12, colore = p.testo2))
    }
}

/** Un prezzo che si può correggere; quello trovato da solo arriva finché non si scrive. */
@Composable
private fun CampoPrezzo(etichetta: String, valore: String, tratta: String, modifier: Modifier, onScritto: (String) -> Unit) {
    val p = colori
    var testo by remember(tratta) { mutableStateOf(valore) }
    var toccato by remember(tratta) { mutableStateOf(false) }
    if (!toccato && testo != valore) testo = valore
    OutlinedTextField(
        value = testo,
        onValueChange = { nuovo ->
            toccato = true
            testo = nuovo.filter { it.isDigit() || it == ',' || it == '.' }.take(7)
            onScritto(testo)
        },
        label = { Text(etichetta, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        suffix = { Text("€") },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = p.bordo, focusedBorderColor = p.primario),
        modifier = modifier,
    )
}

@Composable
private fun TastoConto(segno: String, descrizione: String, onClick: () -> Unit) {
    val p = colori
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background(p.tonale).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = descrizione },
        contentAlignment = Alignment.Center,
    ) { Text(segno, style = stile(20, FontWeight.Medium, p.suTonale)) }
}

/** Abbonamento come nella tavola M3-Abbonamento (con [a] null: nessun abbonamento ancora). */
@Composable
fun ContenutoAbbonamento(
    a: Abbonamento?,
    adessoMs: Long,
    anticipo: Int,
    notaPromemoria: String?,
    partiDaTratta: Boolean,
    soloValidi: Boolean,
    statoBonus: String?,
    bonusBuono: Boolean,
    statoSpese: String?,
    azioni: AzioniAbbonamento,
    conto: ContoVista? = null,
) {
    val p = colori
    var conferma by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.ABBONAMENTO_TITOLO), azioni.onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (a == null) {
                Text(Testi.t(Chiave.ABBONAMENTO_NESSUNO), style = stile(15, colore = p.testo2), modifier = Modifier.padding(vertical = 8.dp))
                PulsantePienoLargo(Testi.t(Chiave.ABBONAMENTO_AGGIUNGI), azioni.onAggiungi)
                if (conto != null) SchedaConto(conto, azioni.onConto)
                return@Column
            }
            val giorni = a.giorniAllaScadenza(adessoMs)
            Column(
                Modifier.fillMaxWidth().background(p.marchio, RoundedCornerShape(24.dp)).padding(16.dp)
                    .semantics(mergeDescendants = true) { },
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        Testi.t(Chiave.ABBONAMENTO_REGIONALE, Testi.t(a.tipoAbbonamento.nome)).uppercase(),
                        style = stile(13, FontWeight.Bold, Color(0xFFC9F2E1)).copy(letterSpacing = 1.sp), modifier = Modifier.weight(1f),
                    )
                    val (sfondo, testo) = when {
                        giorni < 0 -> p.erroreSfondo to p.errore
                        giorni <= 7 -> p.avvisoSfondo to p.avviso
                        else -> p.tonale to p.suTonale
                    }
                    Box(Modifier.height(26.dp).background(sfondo, RoundedCornerShape(13.dp)).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                        Text(a.stato(adessoMs), style = stile(13, FontWeight.Bold, testo))
                    }
                }
                Text(a.nome, style = stile(22, FontWeight.Medium, Color.White))
                Text(Testi.t(Chiave.VALIDO_FINO_A, giornoEsteso(a.scadenzaMs, conAnno = true)), style = stile(15, colore = Color(0xFFC9F2E1)))
            }

            TitoloGruppo(Testi.t(Chiave.PROMEMORIA_RINNOVO), sopra = 4)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.superficie).border(1.dp, p.divisore, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (g in listOf(1, 3, 7)) {
                        val scelto = g == anticipo
                        Box(
                            Modifier.weight(1f).heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).background(if (scelto) p.selezione else p.chip)
                                .selectable(selected = scelto, role = Role.RadioButton) { azioni.onAnticipo(if (scelto) 0 else g) }
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (g == 1) Testi.t(Chiave.UN_GIORNO_PRIMA) else Testi.t(Chiave.GIORNI_PRIMA, g.toString()),
                                style = stile(13, FontWeight.Medium, if (scelto) p.suSelezione else p.suChip),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
                if (notaPromemoria != null) Text(notaPromemoria, style = stile(12, colore = p.testo2).copy(lineHeight = 16.8.sp))
            }

            TitoloGruppo(Testi.t(Chiave.NELLE_RICERCHE), sopra = 4)
            GruppoRighe {
                RigaInterruttoreImpostazioni(
                    Testi.t(Chiave.PARTI_DA_TRATTA), Testi.t(Chiave.PARTI_DA_TRATTA_NOTA, a.da.nomeBello, a.a.nomeBello), partiDaTratta, true,
                    azioni.onPartiDaTratta,
                )
                RigaInterruttoreImpostazioni(Testi.t(Chiave.SOLO_VALIDI), Testi.t(Chiave.SOLO_VALIDI_NOTA), soloValidi, false, azioni.onSoloValidi)
            }

            if (statoBonus != null || statoSpese != null) {
                TitoloGruppo(Testi.t(Chiave.SOLDI), sopra = 4)
                GruppoRighe {
                    if (statoBonus != null) {
                        RigaVoce(Testi.t(Chiave.FUNZIONE_BONUS), statoBonus, true, coloreNota = if (bonusBuono) p.suTonale else p.testo2, onClick = azioni.onBonus)
                    }
                    if (statoSpese != null) RigaVoce(Testi.t(Chiave.FUNZIONE_SPESE), statoSpese, statoBonus == null, onClick = azioni.onSpese)
                }
            }

            if (conto != null) SchedaConto(conto, azioni.onConto)

            Text(Testi.t(Chiave.ABBONAMENTO_RINNOVA_NOTA), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PulsanteContorno(Testi.t(Chiave.CERCA_UN_TRENO), null, azioni.onCerca, Modifier.weight(1f))
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button) {
                            if (conferma) azioni.onRimuovi() else conferma = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(Testi.t(if (conferma) Chiave.TOCCA_CONFERMARE else Chiave.RIMUOVI), style = stile(15, FontWeight.Medium, p.errore))
                }
            }
        }
    }
}

@Composable
internal fun PulsantePienoLargo(testo: String, onClick: () -> Unit, icona: androidx.compose.ui.graphics.vector.ImageVector? = null, abilitato: Boolean = true) {
    val p = colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(if (abilitato) p.primario else p.primario.copy(alpha = 0.38f))
            .clickable(enabled = abilitato, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(testo, style = stile(16, FontWeight.Medium, p.suPrimario))
        if (icona != null) {
            Icon(icona, contentDescription = null, tint = p.suPrimario, modifier = Modifier.padding(start = 8.dp).size(20.dp))
        }
    }
}

@Composable
fun SchermataAbbonamento(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    onBonus: () -> Unit,
    onSpese: () -> Unit,
    onCerca: (Abbonamento) -> Unit,
    onAggiungi: () -> Unit,
    onIndietro: () -> Unit,
) {
    val contesto = LocalContext.current
    val dati = app.dati
    val viaggi by app.viaggi.collectAsStateWithLifecycle()
    val adesso = remember(stato) { adessoMs() }
    val abbonamenti = remember(stato) { dati.abbonamentiDa(stato) }
    val a = Abbonamenti.attuale(abbonamenti, adesso)
    val v = remember(stato, viaggi) { Abbonamenti.pagina(dati, abbonamenti, viaggi, adesso) }
    val anticipo = remember(stato) { dati.anticipoRinnovo }
    val permesso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // «Ti conviene?»: il biglietto di domani su lefrecce.it, se non l'ha già scritto l'utente.
    var trovato by remember { mutableStateOf<Int?>(null) }
    val conto = remember(stato, viaggi, trovato) { Abbonamenti.conto(dati, stato, viaggi, trovato, adesso) }
    LaunchedEffect(conto?.tratta) {
        if (conto == null || conto.biglietto.isNotEmpty()) return@LaunchedEffect
        trovato = try {
            Conviene.biglietto(app.leFrecce, conto.da, conto.a, conto.veloce, adessoMs())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    ContenutoAbbonamento(
        conto = conto,
        a = a,
        adessoMs = adesso,
        anticipo = anticipo,
        notaPromemoria = v?.notaPromemoria,
        partiDaTratta = remember(stato) { dati.partiDaAbbonamento },
        soloValidi = remember(stato) { dati.soloTreniValidi },
        statoBonus = v?.statoBonus,
        bonusBuono = v?.bonusBuono == true,
        statoSpese = v?.statoSpese,
        azioni = AzioniAbbonamento(
            onIndietro = onIndietro,
            onAnticipo = { giorni ->
                if (giorni > 0 && Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(contesto, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    permesso.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                dati.anticipoRinnovo = giorni
            },
            onPartiDaTratta = { dati.partiDaAbbonamento = it },
            onSoloValidi = { dati.soloTreniValidi = it },
            onBonus = onBonus,
            onSpese = onSpese,
            onCerca = { a?.let(onCerca) },
            onRimuovi = { a?.let { dati.togliAbbonamento(it.id) } },
            onAggiungi = onAggiungi,
            onConto = { biglietto, mese, quanti -> conto?.let { Abbonamenti.scriviConto(dati, it, biglietto, mese, quanti) } },
        ),
    )
}

// --- Indennizzo dell'abbonamento ------------------------------------------------------------------------

/** «Indennizzo dell'abbonamento» come nella tavola M3-Bonus. */
@Composable
fun ContenutoBonus(
    etichetta: String,
    e: EsitoPeriodo,
    prezzoCentesimi: Int?,
    ricorda: Boolean,
    onRicorda: (Boolean) -> Unit,
    onSito: () -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.FUNZIONE_BONUS), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SchedaScura(etichetta) {
                Text(
                    Testi.t(
                        when {
                            !e.stimabile -> Chiave.BONUS_TITOLO_POCHI
                            e.spetta -> Chiave.BONUS_TITOLO_SPETTA
                            else -> Chiave.BONUS_TITOLO_SOTTO
                        },
                    ),
                    style = stile(26, FontWeight.Bold, Color.White).copy(lineHeight = 30.sp),
                )
                when {
                    !e.stimabile -> Text(Testi.t(Chiave.BONUS_STATO_POCHI, BonusAbbonamento.MINIMO_VIAGGI.toString()), style = stile(15, colore = Color(0xFFC9F2E1)))
                    e.spetta -> {
                        val importo = e.importoCentesimi
                        if (importo != null && prezzoCentesimi != null) {
                            Text(Testi.t(Chiave.BONUS_CIRCA, euroBreve(importo), euroBreve(prezzoCentesimi)), style = stile(16, colore = Color(0xFFC9F2E1)))
                        }
                        Text(Testi.t(Chiave.BONUS_CHIEDI_DA, giornoEsteso(e.chiedibileDaMs, conAnno = false)), style = stile(14, colore = Color(0xFFC9F2E1)))
                    }
                    else -> {}
                }
            }
            if (e.viaggi > 0) {
                val massimo = maxOf(20, e.mesi.maxOfOrNull { it.percentuale } ?: 0)
                Column(
                    Modifier.fillMaxWidth().scheda(p, 20.dp).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Testi.t(Chiave.BONUS_OLTRE15), style = stile(15, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f))
                        Text(Abbonamenti.percentuale(e.millesimi), style = stile(22, FontWeight.Bold, if (e.spetta) p.avviso else p.suTonale))
                    }
                    Text(Testi.t(Chiave.BONUS_SU_VIAGGI, Formati.migliaia(e.disservizi), Formati.migliaia(e.viaggi)), style = stile(12, colore = p.testo2))
                    Box(
                        Modifier.fillMaxWidth().height(120.dp).padding(top = 8.dp).clearAndSetSemantics {
                            contentDescription = e.mesi.joinToString(", ") { "${Formati.nomeMese(it.mese)} ${it.percentuale}%" }
                        },
                    ) {
                        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                            e.mesi.forEach { m ->
                                Box(
                                    Modifier.weight(1f).fillMaxHeight((m.percentuale.toFloat() / massimo).coerceIn(0.02f, 1f))
                                        .background(if (m.percentuale >= BonusAbbonamento.SOGLIA_PERCENTUALE) p.avviso else p.linea, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                                )
                            }
                        }
                        // La soglia del 10%, tratteggiata.
                        val soglia = 1f - BonusAbbonamento.SOGLIA_PERCENTUALE.toFloat() / massimo
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(soglia.coerceAtLeast(0.01f)))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                                Text(
                                    Testi.t(Chiave.BONUS_SOGLIA), style = stile(11, FontWeight.Bold, p.testo),
                                    modifier = Modifier.background(p.superficie).padding(horizontal = 4.dp),
                                )
                            }
                            DivisoreOrizzontaleTratteggiato()
                            Box(Modifier.weight((1f - soglia).coerceAtLeast(0.01f)))
                        }
                    }
                    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val iniziali = Testi.t(Chiave.INIZI_MESI).split(',')
                        e.mesi.forEach { m ->
                            Text(iniziali.getOrElse(m.mese - 1) { "" }, style = stile(11, colore = p.testo2), modifier = Modifier.weight(1f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
            }
            TitoloGruppo(Testi.t(Chiave.COME_SI_CHIEDE), sopra = 4)
            GruppoRighe {
                PassoNumerato(1, Testi.t(Chiave.BONUS_PASSO1), true)
                PassoNumerato(2, Testi.t(Chiave.BONUS_PASSO2), false)
                Separatore(false)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text("3", style = stile(16, FontWeight.Bold, p.primario))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(Testi.t(Chiave.RICORDAMI_IL, giornoBreve(e.chiedibileDaMs)), style = stile(15, FontWeight.Medium, p.testo))
                        Text(Testi.t(Chiave.CON_UNA_NOTIFICA), style = stile(12, colore = p.testo2))
                    }
                    Interruttore(ricorda, Testi.t(Chiave.RICORDAMI_IL, giornoBreve(e.chiedibileDaMs)), onRicorda)
                }
            }
            PulsantePienoLargo(Testi.t(Chiave.APRI_SITO_TRENITALIA), onSito, Icone.Esterno)
            Text(Testi.t(Chiave.BONUS_REGOLA), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

@Composable
private fun DivisoreOrizzontaleTratteggiato() {
    val colore = colori.testo
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        drawLine(
            colore, start = androidx.compose.ui.geometry.Offset(0f, size.height / 2), end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2),
            strokeWidth = 2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
        )
    }
}

@Composable
private fun PassoNumerato(n: Int, testo: String, primo: Boolean) {
    val p = colori
    Separatore(primo)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(n.toString(), style = stile(16, FontWeight.Bold, p.primario))
        Text(testo, style = stile(15, colore = p.testo).copy(lineHeight = 20.sp))
    }
}

@Composable
fun SchermataBonus(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val viaggi by app.viaggi.collectAsStateWithLifecycle()
    val adesso = remember(stato) { adessoMs() }
    val abbonamenti = remember(stato) { app.dati.abbonamentiDa(stato) }
    val a = Abbonamenti.attuale(abbonamenti, adesso)
    if (a == null) {
        Column(Modifier.fillMaxSize().background(colori.sfondo)) {
            TestataIndietro(Testi.t(Chiave.FUNZIONE_BONUS), onIndietro, altezza = 60.dp)
            Messaggio(Testi.t(Chiave.ABBONAMENTO_NESSUNO))
        }
        return
    }
    val e = BonusAbbonamento.periodo(viaggi, a)
    val ricorda = remember(stato) { app.dati.ricordaIndennizzo }
    ContenutoBonus(
        etichetta = "${Testi.t(a.tipoAbbonamento.nome)} · ${Abbonamenti.trattaSenzaCitta(a)}".uppercase(),
        e = e,
        prezzoCentesimi = a.prezzoCentesimi,
        ricorda = ricorda,
        onRicorda = { app.dati.ricordaIndennizzo = it },
        onSito = { runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(IndennizzoTreno.TRENITALIA))) } },
        onIndietro = onIndietro,
    )
}


// --- Spese per il 730 -----------------------------------------------------------------------------------

/** «Spese per il 730» come nella tavola M3-Spese730. */
@Composable
fun ContenutoSpese730(
    anni: List<Int>,
    anno: Int,
    detrazione: String,
    sotto: String,
    voci: List<VoceSpesa>,
    ricorda: Boolean,
    onAnno: (Int) -> Unit,
    onAggiungi: () -> Unit,
    onRicorda: (Boolean) -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.FUNZIONE_SPESE), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Segmentato(anni.map { it.toString() }, anni.indexOf(anno), Testi.t(Chiave.FUNZIONE_SPESE), { onAnno(anni[it]) })
            SchedaScura(Testi.t(Chiave.SPESE_ETICHETTA, anno.toString(), (anno + 1).toString())) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontSize = 40.sp, fontWeight = FontWeight.Bold)) { append(detrazione) }
                        append("  ")
                        withStyle(SpanStyle(fontSize = 18.sp, color = Color(0xFFC9F2E1))) { append(Testi.t(Chiave.DI_DETRAZIONE)) }
                    },
                    style = stile(18, colore = Color.White).copy(lineHeight = 46.sp),
                )
                Text(sotto, style = stile(16, colore = Color.White))
            }
            TitoloGruppo(Testi.t(Chiave.ABBONAMENTI_ANNO), sopra = 4)
            GruppoRighe {
                voci.forEachIndexed { i, v ->
                    Separatore(i == 0)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(v.nome, style = stile(16, FontWeight.Medium, p.testo))
                            Text(v.nota, style = stile(13, colore = if (v.avviso) p.avviso else p.testo2))
                        }
                        val prezzoOra = v.prezzo
                        if (prezzoOra != null) Text(prezzoOra, style = stile(16, FontWeight.Medium, p.testo))
                    }
                }
                Separatore(voci.isEmpty())
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onAggiungi).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icone.Piu, contentDescription = null, tint = p.primario, modifier = Modifier.size(20.dp))
                    Text(Testi.t(Chiave.ABBONAMENTO_AGGIUNGI), style = stile(15, FontWeight.Medium, p.primario))
                }
            }
            GruppoRighe {
                RigaInterruttoreImpostazioni(Testi.t(Chiave.RICORDAMI_PRIMAVERA), Testi.t(Chiave.RICORDAMI_PRIMAVERA_NOTA), ricorda, true, onRicorda)
            }
            Column(
                Modifier.fillMaxWidth().background(p.barra, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for ((titolo, testo) in listOf(Chiave.SE_MANCA to Chiave.SE_MANCA_TESTO, Chiave.CONSERVA_RICEVUTE to Chiave.CONSERVA_RICEVUTE_TESTO)) {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(Testi.t(titolo)) }
                            append(" ")
                            append(Testi.t(testo))
                        },
                        style = stile(14, colore = p.testo).copy(lineHeight = 19.6.sp),
                    )
                }
            }
            Text(Testi.t(Chiave.SPESE_REGOLA), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

@Composable
fun SchermataSpese730(app: MioTrenoApp, stato: StatoSincronizzato, onAggiungi: () -> Unit, onIndietro: () -> Unit) {
    val adesso = remember(stato) { adessoMs() }
    val annoOggi = OraRoma.daEpoch(adesso).anno
    var anno by remember { mutableStateOf(annoOggi) }
    val abbonamenti = remember(stato) { app.dati.abbonamentiDa(stato) }
    val v = Abbonamenti.spese(abbonamenti, anno)
    val ricorda = remember(stato) { app.dati.ricorda730 }
    ContenutoSpese730(
        anni = listOf(annoOggi, annoOggi - 1),
        anno = anno,
        detrazione = v.detrazione,
        sotto = v.sotto,
        voci = v.voci,
        ricorda = ricorda,
        onAnno = { anno = it },
        onAggiungi = onAggiungi,
        onRicorda = { app.dati.ricorda730 = it },
        onIndietro = onIndietro,
    )
}

// --- Nuovo abbonamento ----------------------------------------------------------------------------------

/** Aggiungere un abbonamento: tipo, tratta, inizio e prezzo (con gli stessi pezzi delle tavole). */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SchermataNuovoAbbonamento(app: MioTrenoApp, stato: StatoSincronizzato, onFatto: () -> Unit, onIndietro: () -> Unit, onAggiungiTratta: () -> Unit = {}) {
    val p = colori
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    var tipo by rememberSaveable { mutableStateOf(TipoAbbonamento.MENSILE) }
    var veloce by rememberSaveable { mutableStateOf(false) }
    var idTratta by rememberSaveable { mutableStateOf<String?>(null) }
    val tratta = tratte.firstOrNull { it.id == idTratta } ?: tratte.firstOrNull()
    var inizio by rememberSaveable { mutableLongStateOf(OraRoma.mezzanotte(adessoMs())) }
    var prezzo by rememberSaveable { mutableStateOf("") }
    var scegliData by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.NUOVO_ABBONAMENTO), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TitoloGruppo(Testi.t(Chiave.ABBONAMENTO_TIPO))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in TipoAbbonamento.entries) ChipScelta(Testi.t(t.nome), tipo == t) { tipo = t }
            }
            // Su quali treni vale: i risultati, il piano B e l'indennizzo dipendono da questo.
            TitoloGruppo(Testi.t(Chiave.VALE_SU), sopra = 4)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipScelta(Testi.t(Chiave.VALE_SU_REGIONALI), !veloce) { veloce = false }
                ChipScelta(Testi.t(Chiave.VALE_SU_VELOCI), veloce) { veloce = true }
            }
            TitoloGruppo(Testi.t(Chiave.ABBONAMENTO_SCEGLI_TRATTA), sopra = 4)
            if (tratte.isNotEmpty()) {
                GruppoRighe {
                    tratte.forEachIndexed { i, t ->
                        Separatore(i == 0)
                        val scelta = tratta == t
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected = scelta, role = Role.RadioButton) { idTratta = t.id }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TestoTratta(t.nome, stile(15, FontWeight.Medium, p.testo), Modifier.weight(1f))
                            Box(Modifier.size(20.dp).border(2.dp, if (scelta) p.primario else p.bordo, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                                if (scelta) Box(Modifier.size(10.dp).background(p.primario, androidx.compose.foundation.shape.CircleShape))
                            }
                        }
                    }
                }
            }
            LinkFreccia(Testi.t(Chiave.AGGIUNGI_TRATTA), onAggiungiTratta)
            CampoTendina(Testi.t(Chiave.ABBONAMENTO_INIZIO), giornoEsteso(inizio, conAnno = true), { scegliData = true }, Modifier.padding(top = 4.dp))
            OutlinedTextField(
                value = prezzo,
                onValueChange = { nuovo -> prezzo = nuovo.filter { it.isDigit() || it == ',' || it == '.' }.take(8) },
                label = { Text(Testi.t(Chiave.ABBONAMENTO_PREZZO)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            val scelta = tratta
            Box(Modifier.padding(top = 6.dp)) {
                PulsantePienoLargo(Testi.t(Chiave.SALVA), abilitato = scelta != null, onClick = {
                    if (scelta != null) {
                        app.dati.salvaAbbonamento(Abbonamento.nuovo(tipo, scelta.da, scelta.a, inizio, centesimi(prezzo), veloce))
                        onFatto()
                    }
                })
            }
        }
    }
    if (scegliData) {
        val d = OraRoma.daEpoch(inizio)
        val statoData = rememberDatePickerState(initialSelectedDateMillis = OraRoma.giorniDaData(d.anno, d.mese, d.giorno) * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { scegliData = false },
            confirmButton = {
                TextButton(onClick = {
                    // Il selettore restituisce la mezzanotte UTC del giorno scelto.
                    statoData.selectedDateMillis?.let { utc ->
                        val (anno, mese, giorno) = OraRoma.daGiorni(utc / 86_400_000L)
                        inizio = OraRoma.aEpoch(anno, mese, giorno, 0, 0)
                    }
                    scegliData = false
                }) { Text(Testi.t(Chiave.OK)) }
            },
            dismissButton = { TextButton(onClick = { scegliData = false }) { Text(Testi.t(Chiave.ANNULLA)) } },
        ) {
            DatePicker(state = statoData)
        }
    }
}

/** "35", "35,50", "35.5" → centesimi; vuoto o non valido → null. */
private fun centesimi(testo: String): Int? {
    val pulito = testo.trim().replace(',', '.')
    if (pulito.isEmpty()) return null
    val valore = pulito.toDoubleOrNull() ?: return null
    return (valore * 100 + 0.5).toInt().takeIf { it > 0 }
}

