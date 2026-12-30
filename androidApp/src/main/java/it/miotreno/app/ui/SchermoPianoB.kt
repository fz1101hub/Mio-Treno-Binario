package it.miotreno.app.ui

import androidx.compose.foundation.layout.heightIn
import android.content.Intent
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.schermate.Mattino
import it.miotreno.core.schermate.OpzionePianoB
import it.miotreno.core.schermate.PaginaPianoB
import it.miotreno.core.schermate.SchedaPianoB
import it.miotreno.core.schermate.chiaveSoluzione
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.ProssimoTreno
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class AzioniPianoB(
    val onIndietro: () -> Unit = {},
    val onScegli: (String) -> Unit = {},
    val onSegui: () -> Unit = {},
    val onMappe: () -> Unit = {},
    val onAvvisa: () -> Unit = {},
    val onRiepilogo: () -> Unit = {},
    val onRiprova: () -> Unit = {},
)

/** «Piano B» come nella tavola M3-PianoB. [v] null: ancora in arrivo, o il treno è tornato regolare. */
@Composable
fun ContenutoPianoB(v: PaginaPianoB?, scelta: String?, caricamento: Boolean, errore: Boolean, segui: String?, azioni: AzioniPianoB) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.PIANO_TITOLO), azioni.onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (v == null) {
                when {
                    errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE), Testi.t(Chiave.RIPROVA), azioni.onRiprova)
                    caricamento -> Attesa()
                    else -> Text(Testi.t(Chiave.PIANO_REGOLARE), style = stile(15, colore = p.testo2))
                }
                return@Column
            }
            Row(
                Modifier.fillMaxWidth().background(p.erroreSfondo, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
                    .semantics(mergeDescendants = true) { },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(36.dp).background(p.errore, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(if (v.soppresso) Icone.Chiudi else Icone.Allarme, contentDescription = null, tint = p.erroreSfondo, modifier = Modifier.size(18.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(v.titolo, style = stile(17, FontWeight.Bold, p.errore).copy(lineHeight = 22.sp))
                    Text(v.sotto, style = stile(13, colore = p.testo2))
                }
            }
            TitoloGruppo(v.verso, sopra = 4)
            if (v.opzioni.isEmpty()) {
                Text(
                    Testi.t(Chiave.PIANO_NESSUNA), style = stile(14, colore = p.testo2),
                    modifier = Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                )
            } else {
                for (o in v.opzioni) SchedaOpzione(o, o.chiave == scelta) { azioni.onScegli(o.chiave) }
                v.nota?.let { Text(it, style = stile(14, colore = p.testo), modifier = Modifier.padding(horizontal = 2.dp)) }
                if (segui != null) PulsantePienoLargo(segui, azioni.onSegui)
            }
            if (v.diritti.isNotEmpty()) Diritti(v.diritti)
            GruppoRighe { RigaVoce(Testi.t(Chiave.PIANO_MAPPE), Testi.t(Chiave.PIANO_MAPPE_NOTA), true, onClick = azioni.onMappe) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PulsanteContorno(Testi.t(Chiave.PIANO_AVVISA), null, azioni.onAvvisa, Modifier.weight(1f))
                PulsanteContorno(Testi.t(Chiave.PIANO_RIEPILOGO), null, azioni.onRiepilogo, Modifier.weight(1f))
            }
            Text(Testi.t(Chiave.PIANO_PIEDE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp), modifier = Modifier.padding(horizontal = 2.dp))
        }
    }
}

/** «I tuoi diritti»: rimborso, un altro treno, indennizzo, e a chi chiedere. */
@Composable
private fun Diritti(righe: List<String>) {
    val p = colori
    TitoloGruppo(Testi.t(Chiave.DIRITTI_TITOLO), sopra = 4)
    Column(Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        righe.forEachIndexed { i, r ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(if (i == righe.lastIndex) Icone.Info else Icone.Spunta, contentDescription = null, tint = p.primario, modifier = Modifier.size(20.dp))
                Text(r, style = stile(14, colore = p.testo), modifier = Modifier.weight(1f))
            }
        }
        Text(Testi.t(Chiave.INDENNIZZO_REGOLA), style = stile(12, colore = p.testo2))
    }
}

/** Un'alternativa: una scheda ciascuna, con il bordo verde su quella scelta. */
@Composable
private fun SchedaOpzione(o: OpzionePianoB, scelta: Boolean, onClick: () -> Unit) {
    val p = colori
    val valido = o.valido
    val forma = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().clip(forma).background(p.superficie).border(if (scelta) 2.dp else 1.dp, if (scelta) p.primario else p.divisore, forma)
            .selectable(selected = scelta, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TestoTratta(o.orari, stile(20, FontWeight.Bold, p.testo, cifreUguali = true), Modifier.weight(1f))
            Text(o.sulPrevisto, style = stile(13, FontWeight.Medium, p.avviso))
        }
        Text(o.mezzo, style = stile(14, FontWeight.Medium, p.testo))
        if (valido != null) {
            Box(
                Modifier.heightIn(min = 24.dp).background(if (o.vale) p.tonale else p.avvisoSfondo, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(valido, style = stile(12, FontWeight.Bold, if (o.vale) p.suTonale else p.avviso)) }
        }
    }
}

/** Il Piano B collegato ai dati: per una tratta salvata, o per il treno [numero] che seguivi. */
@Composable
fun SchermataPianoB(
    app: MioTrenoApp,
    tratta: Tratta?,
    numero: Int?,
    onIndietro: () -> Unit,
    onRiepilogo: (Int) -> Unit,
    onAnteprima: (it.miotreno.core.seguito.TrenoSeguito) -> Unit,
) {
    val contesto = LocalContext.current
    val ambito = rememberCoroutineScope()
    var treni by remember { mutableStateOf<List<ProssimoTreno>?>(null) }
    var inCitta by remember { mutableStateOf<List<Soluzione>>(emptyList()) }
    var errore by remember { mutableStateOf(false) }
    var giro by remember { mutableIntStateOf(0) }
    var scelta by remember { mutableStateOf<String?>(null) }
    var richiesta by remember { mutableStateOf<RichiestaSegui?>(null) }
    LaunchedEffect(tratta?.id, numero, giro) {
        if (tratta == null) {
            treni = emptyList()
            return@LaunchedEffect
        }
        errore = false
        try {
            val trovati = SchedaPianoB.carica(app.leFrecce, app.viaggiaTreno, tratta, numero)
            treni = trovati
            inCitta = SchedaPianoB.inCitta(trovati, tratta, app.dati, adessoMs())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        }
    }
    val elenco = treni
    val v = if (elenco != null && tratta != null) SchedaPianoB.pagina(elenco, tratta, app.dati, adessoMs(), inCitta) else null
    val chiave = scelta ?: v?.opzioni?.firstOrNull()?.chiave
    val alternativa = elenco?.firstOrNull { chiaveSoluzione(it.soluzione) == chiave }
    // Metro e bus non si seguono: il percorso si apre nelle mappe, come nella tavola.
    val conMezzi = v?.opzioni?.firstOrNull { it.chiave == chiave }?.inCitta == true
    val apriMappa: () -> Unit = { if (tratta != null) apriPercorso(contesto, tratta.da.nomeBello, tratta.a.nomeBello) }

    richiesta?.let { r ->
        FoglioAvvisami(app, r, onChiudi = { richiesta = null }) { t ->
            richiesta = null
            onAnteprima(t)
        }
    }
    ContenutoPianoB(
        v = v, scelta = chiave, caricamento = elenco == null, errore = errore,
        segui = if (conMezzi) Testi.t(Chiave.PIANO_MAPPE_NOTA) else alternativa?.soluzione?.tratte?.firstOrNull()?.let { Testi.t(Chiave.SEGUI_IL_TRENO, "${it.categoria} ${it.numero ?: ""}".trim()) },
        azioni = AzioniPianoB(
            onIndietro = onIndietro,
            onScegli = { scelta = it },
            onSegui = segui@{
                if (conMezzi) return@segui apriMappa()
                val t = alternativa ?: return@segui
                val tappa = t.soluzione.tratte.firstOrNull() ?: return@segui
                ambito.launch {
                    val a = try {
                        app.viaggiaTreno.daSeguire(tappa)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Toast.makeText(contesto, Testi.t(Chiave.ERRORE_RETE), Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    if (a == null) Toast.makeText(contesto, Testi.t(Chiave.TRENO_OGGI_NO), Toast.LENGTH_SHORT).show() else richiesta = Mattino.richiesta(t, tratta, a)
                }
            },
            onMappe = apriMappa,
            onAvvisa = {
                val invio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, v?.messaggio.orEmpty())
                runCatching { contesto.startActivity(Intent.createChooser(invio, null)) }
            },
            onRiepilogo = { elenco?.firstOrNull()?.soluzione?.tratte?.firstOrNull()?.numero?.let(onRiepilogo) },
            onRiprova = { giro++ },
        ),
    )
}

/** L'invito nelle Partenze e in «In viaggio»: «Regionale 3214 soppresso · Vedi il Piano B». */
@Composable
fun InvitoPianoB(testo: String, onClick: () -> Unit) {
    val p = colori
    val forma = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(forma).background(p.avvisoSfondo).border(1.dp, p.avvisoBordo, forma)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icone.Allarme, contentDescription = null, tint = p.avviso, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(testo, style = stile(14, FontWeight.Bold, p.avviso))
            Text(Testi.t(Chiave.PIANO_APRI), style = stile(13, FontWeight.Medium, p.testo))
        }
        Icon(Icone.Avanti, contentDescription = null, tint = p.avviso, modifier = Modifier.size(18.dp))
    }
}
