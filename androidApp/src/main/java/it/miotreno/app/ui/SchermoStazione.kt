package it.miotreno.app.ui

import androidx.compose.ui.unit.sp
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.fonti.TabelloneCompleto
import it.miotreno.core.fonti.MonitorRfi
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.RigaTabellone
import it.miotreno.core.modello.Stazione
import it.miotreno.core.modello.TipoTabellone
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** I tipi di treno del tabellone (filtri della tavola M3-Stazione). */
enum class TipoTreno(val nome: Chiave) {
    TUTTI(Chiave.FILTRO_TUTTI), FRECCE(Chiave.FILTRO_FRECCE), INTERCITY(Chiave.FILTRO_INTERCITY),
    REGIONALI(Chiave.FILTRO_REGIONALI), ITALO(Chiave.FILTRO_ITALO);

    companion object {
        fun di(categoria: String, sigla: String): TipoTreno {
            val c = categoria.trim().uppercase()
            return when {
                c.startsWith("IT") || sigla.uppercase().startsWith("ITALO") -> ITALO
                c in setOf("FR", "FA", "FB", "ES", "ESC", "AV") || c.startsWith("FRECCIA") -> FRECCE
                c in setOf("IC", "ICN", "EC", "EN", "EXP") || c.startsWith("INTERCITY") -> INTERCITY
                else -> REGIONALI
            }
        }
    }
}

data class RigaStazione(
    val chiave: String,
    val ora: String,
    val luogo: String,
    val treno: String,
    val binario: String?,
    val statoBinario: StatoBinario,
    val binarioPrima: String?,
    val ritardo: Int?,
    val storico: Boolean,
    val soppresso: Boolean,
    val nota: String? = null,
    val tipo: TipoTreno,
)

class AzioniStazione(
    val onIndietro: () -> Unit = {},
    val onPreferita: () -> Unit = {},
    val onSalva: () -> Unit = {},
    val onTipo: (Int) -> Unit = {},
    val onFiltro: (TipoTreno) -> Unit = {},
    val onRiga: (String) -> Unit = {},
    val onDintorni: () -> Unit = {},
    val onRiprova: () -> Unit = {},
)

/** Il tabellone di stazione come nella tavola M3-Stazione. */
@Composable
fun ContenutoStazione(
    nome: String,
    preferita: Boolean,
    tipo: Int,
    aggiornato: String?,
    filtro: TipoTreno,
    righe: List<RigaStazione>,
    caricamento: Boolean,
    errore: Boolean,
    azioni: AzioniStazione,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(nome, azioni.onIndietro) {
            PulsanteIcona(
                if (preferita) Icone.StellaPieno else Icone.Stella,
                Testi.t(if (preferita) Chiave.TOGLI_STAZIONE else Chiave.SALVA_STAZIONE),
                azioni.onPreferita,
                tinta = p.primario,
            )
        }
        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Segmentato(
                listOf(Testi.t(Chiave.SCHEDA_PARTENZE), Testi.t(Chiave.SCHEDA_ARRIVI)),
                scelta = tipo,
                descrizione = Testi.t(Chiave.TABELLONE),
                onScegli = azioni.onTipo,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (aggiornato != null) {
                Row(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(30.dp).background(p.tonale, RoundedCornerShape(15.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icone.Ricarica, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(16.dp))
                    Text(aggiornato, style = stile(12, FontWeight.Medium, p.suTonale), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                    .semantics { contentDescription = Testi.t(Chiave.TIPI_TRENO) },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (t in TipoTreno.entries) ChipScelta(Testi.t(t.nome), t == filtro) { azioni.onFiltro(t) }
            }
            val mostrate = if (filtro == TipoTreno.TUTTI) righe else righe.filter { it.tipo == filtro }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    righe.isEmpty() && caricamento -> Attesa()
                    righe.isEmpty() && errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA), azioni.onRiprova)
                    mostrate.isEmpty() -> Text(
                        Testi.t(Chiave.NESSUN_TRENO_TIPO),
                        style = stile(14, colore = p.testo2),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    )
                    else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        items(mostrate, key = { it.chiave }) { r -> RigaTabelloneVista(r) { azioni.onRiga(r.chiave) } }
                    }
                }
            }
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(16.dp)).background(p.barra).clickable(role = Role.Button, onClick = azioni.onDintorni)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icone.Bici, contentDescription = null, tint = p.testo, modifier = Modifier.size(20.dp))
                Text(Testi.t(Chiave.DINTORNI_STAZIONE), style = stile(13, colore = p.testo), modifier = Modifier.weight(1f))
                Icon(Icone.Esterno, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun RigaTabelloneVista(r: RigaStazione, onClick: () -> Unit) {
    val p = colori
    val linea = p.divisore
    val descrizione = listOfNotNull(
        r.ora, r.treno, r.luogo,
        r.binario?.let { if (r.binarioPrima != null) Testi.t(Chiave.BINARIO_ERA, it, r.binarioPrima) else Testi.t(Chiave.BINARIO, it) },
        ritardoAParole(r.ritardo, r.storico, r.soppresso), r.nota,
    ).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 62.dp).height(IntrinsicSize.Min)
            .drawBehind { drawLine(linea, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx()) }
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = descrizione
                role = Role.Button
            },
    ) {
        Row(Modifier.weight(1f).padding(top = 8.dp, bottom = 8.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(r.ora, style = stile(18, FontWeight.Bold, p.testo, cifreUguali = true), modifier = Modifier.widthIn(min = 46.dp).padding(top = 1.dp), maxLines = 1, softWrap = false)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(r.luogo, style = stile(15, FontWeight.Medium, p.testo), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (r.binario != null) RiquadroBinarioPiccolo(r.binario, r.statoBinario, r.binarioPrima)
                }
                Text(r.treno, style = stile(13, colore = p.testo2), maxLines = 1)
                if (r.nota != null) Text(r.nota, style = stile(12, colore = if (r.soppresso) p.errore else p.avviso))
            }
        }
        DivisoreTratteggiato()
        when {
            r.soppresso -> ColonnaRitardo("", Testi.t(Chiave.SOPPRESSO).uppercase(), p.errore, dimensione = 12)
            r.ritardo == null -> ColonnaRitardo(Testi.t(Chiave.VOCE_RITARDO), "–", p.testo2, dimensione = 22)
            else -> ColonnaRitardo(
                Testi.t(if (r.storico) Chiave.VOCE_DI_SOLITO else Chiave.VOCE_RITARDO),
                numeroRitardo(r.ritardo),
                coloreRitardo(p, r.ritardo, r.storico),
                dimensione = 22,
            )
        }
    }
}

/** Da una riga di ViaggiaTreno (o Italo) alla riga della tavola; «di solito» per i treni non ancora partiti. */
fun rigaStazione(r: RigaTabellone, diSolito: Int?): RigaStazione {
    val effettivo = r.binarioEffettivo
    val programmato = r.binarioProgrammato
    val cambiato = effettivo != null && programmato != null && effettivo != programmato
    val lontano = r.orarioMs > adessoMs() + MINUTI_DI_SOLITO * 60_000L
    val storico = r.ritardo == 0 && !r.inStazione && effettivo == null && lontano && diSolito != null
    return RigaStazione(
        chiave = "${r.codiceOrigine}/${r.numero}/${r.dataPartenzaMs}",
        ora = r.orario,
        luogo = NomiStazioni.bello(r.luogo),
        treno = r.impresa?.let { "${impresaBella(it)} · ${r.sigla}" } ?: r.sigla,
        binario = effettivo ?: programmato,
        statoBinario = when {
            cambiato -> StatoBinario.CAMBIATO
            effettivo != null -> StatoBinario.CONFERMATO
            else -> StatoBinario.PREVISTO
        },
        binarioPrima = if (cambiato) programmato else null,
        ritardo = if (storico) diSolito else r.ritardo,
        storico = storico,
        soppresso = r.soppresso,
        tipo = TipoTreno.di(r.categoria, r.sigla),
    )
}

/** Il tabellone collegato ai dati: si aggiorna da solo ogni minuto. */
@Composable
fun SchermataStazione(
    app: MioTrenoApp,
    stazione: Stazione,
    onIndietro: () -> Unit,
    onTreno: (RigaTabellone) -> Unit,
) {
    val contesto = LocalContext.current
    val stato by app.stato.collectAsStateWithLifecycle()
    val preferita = remember(stato, stazione.codice) { app.dati.preferita(stazione.codice) }
    var tipo by rememberSaveable { mutableIntStateOf(0) }
    var filtro by rememberSaveable { mutableStateOf(TipoTreno.TUTTI) }
    var righe by remember(stazione.codice, tipo) { mutableStateOf<List<RigaTabellone>>(emptyList()) }
    var diSolito by remember(stazione.codice, tipo) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var quando by remember { mutableStateOf<Long?>(null) }
    var errore by remember { mutableStateOf(false) }
    var giro by remember { mutableIntStateOf(0) }
    var dalMonitor by remember { mutableStateOf<RigaTabellone?>(null) }
    val tipoTabellone = if (tipo == 0) TipoTabellone.PARTENZE else TipoTabellone.ARRIVI

    LaunchedEffect(stazione.codice, tipo, giro) {
        while (true) {
            try {
                righe = TabelloneCompleto.carica(app.viaggiaTreno, app.monitorRfi, tipoTabellone, stazione, adessoMs())
                quando = adessoMs()
                errore = false
                val statistiche = app.puntualita()
                if (statistiche != null) {
                    diSolito = righe.mapNotNull { r -> statistiche.fermata(r.numero, stazione.codice)?.let { r.numero to it.second.ritardoSolito } }.toMap()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errore = true
            }
            delay(AGGIORNA_TABELLONE_MS)
        }
    }

    ContenutoStazione(
        nome = stazione.nomeBello,
        preferita = preferita,
        tipo = tipo,
        aggiornato = quando?.let { Testi.t(Chiave.SI_AGGIORNA_DA_SOLO, OraRoma.oraMinuti(it)) },
        filtro = filtro,
        righe = righe.map { rigaStazione(it, diSolito[it.numero]) },
        caricamento = quando == null,
        errore = errore,
        azioni = AzioniStazione(
            onIndietro = onIndietro,
            onPreferita = { if (preferita) app.dati.togliPreferita(stazione.codice) else app.dati.aggiungiPreferita(stazione) },
            onSalva = {
                if (righe.isNotEmpty()) {
                    app.orari.salvaTabellone(stazione, tipoTabellone, righe, adessoMs())
                    Toast.makeText(contesto, Testi.t(Chiave.ORARIO_SALVATO), Toast.LENGTH_SHORT).show()
                }
            },
            onTipo = { tipo = it },
            onFiltro = { filtro = it },
            onRiga = { chiave ->
                righe.firstOrNull { "${it.codiceOrigine}/${it.numero}/${it.dataPartenzaMs}" == chiave }?.let { r ->
                    if (r.codiceOrigine == MonitorRfi.ORIGINE) dalMonitor = r else onTreno(r)
                }
            },
            onDintorni = {
                apriMappe(contesto, stazione.nomeBello + " stazione", Percorso.CERCA)
            },
            onRiprova = { giro++ },
        ),
    )
    dalMonitor?.let { FoglioCorsaMonitor(it, tipoTabellone) { dalMonitor = null } }
}

private const val AGGIORNA_TABELLONE_MS = 60_000L

/** «ARENAWAYS» → «Arenaways». */
internal fun impresaBella(impresa: String): String =
    impresa.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }

/** Le fermate del monitor: «FERMA A: MANTA (09:38) - VERZUOLO (09:42)» → «Manta 9:38», «Verzuolo 9:42». */
internal fun fermateMonitor(testo: String?): List<Pair<String, String>> {
    val corpo = testo?.substringAfter(':', "")?.trim().orEmpty()
    val voce = Regex("""(.+?)\s*\((\d{1,2}):(\d{2})\)""")
    return corpo.split(" - ").mapNotNull { pezzo ->
        voce.find(pezzo.trim())?.let { m -> NomiStazioni.bello(m.groupValues[1].trim()) to "${m.groupValues[2].toInt()}:${m.groupValues[3]}" }
    }
}

/** Un treno preso dal monitor di RFI: orario, ritardo, binario e fermate viste da questa stazione. */
@Composable
internal fun FoglioCorsaMonitor(r: RigaTabellone, tipo: TipoTabellone, onChiudi: () -> Unit) {
    val p = colori
    val nome = listOfNotNull(r.impresa?.let(::impresaBella), "${NomiTreni.lungo(r.categoria)} ${r.numero}".trim()).joinToString(" · ")
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onChiudi,
        containerColor = p.superficie,
        title = { Text(nome, style = stile(20, FontWeight.Bold, p.testo)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val dove = Testi.t(if (tipo == TipoTabellone.PARTENZE) Chiave.PER_LUOGO else Chiave.DA_LUOGO, NomiStazioni.bello(r.luogo))
                val parti = listOfNotNull(
                    dove.replaceFirstChar { it.uppercase() },
                    r.orario,
                    r.binario?.let { Testi.t(Chiave.BINARIO_NUMERO, it) },
                    when {
                        r.soppresso -> Testi.t(Chiave.SOPPRESSO)
                        r.ritardo > 0 -> Testi.t(Chiave.RITARDO_MINUTI, r.ritardo.toString())
                        else -> null
                    },
                )
                Text(parti.joinToString(" · "), style = stile(15, FontWeight.Medium, p.testo))
                val fermate = fermateMonitor(r.fermate)
                if (fermate.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().background(p.barra, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                        fermate.forEach { (stazione, ora) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text(stazione, style = stile(14, colore = p.testo), modifier = Modifier.weight(1f))
                                Text(ora, style = stile(14, FontWeight.Medium, p.testo2, cifreUguali = true))
                            }
                        }
                    }
                }
                Text(Testi.t(Chiave.CORSA_MONITOR_NOTA), style = stile(12, colore = p.testo2).copy(lineHeight = 17.sp))
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onChiudi) {
                Text(Testi.t(Chiave.CHIUDI), style = stile(14, FontWeight.Medium, p.primario))
            }
        },
    )
}

/** Oltre quanti minuti da adesso un treno con ritardo zero mostra «di solito». */
private const val MINUTI_DI_SOLITO = 10
