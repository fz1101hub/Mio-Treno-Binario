package it.miotreno.app.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.modello.Andamento
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.risultati.SoluzioneViva
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.seguito.TrattoSeguente
import it.miotreno.core.stima.Stima
import it.miotreno.core.seguito.TrenoSeguito
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

/** Il riquadro tra due treni, con l'alternativa se la coincidenza è a rischio o persa. */
data class CambioViaggio(val fascia: FasciaCambio, val seLaPerdi: String?)

class AzioniViaggio(
    val onIndietro: () -> Unit = {},
    val onCondividi: () -> Unit = {},
    val onSeLaPerdi: (Int) -> Unit = {},
    val onPoi: () -> Unit = {},
    val onSegui: () -> Unit = {},
    val onSalva: () -> Unit = {},
)

/** «Viaggio con cambio» come nella tavola M3-Viaggio. */
@Composable
fun ContenutoViaggio(
    titolo: String,
    sottotitolo: String,
    tratti: List<TrattoScheda>,
    cambi: List<CambioViaggio>,
    azioni: AzioniViaggio,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.VIAGGIO_CON_CAMBIO), azioni.onIndietro) {
            PulsanteIcona(Icone.Condividi, Testi.t(Chiave.CONDIVIDI_DESCRIZIONE), azioni.onCondividi, tinta = p.testo)
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                TestoTratta(titolo, stile(20, FontWeight.Bold, p.testo))
                Text(sottotitolo, style = stile(13, colore = p.testo2))
            }
            tratti.forEachIndexed { i, t ->
                if (i > 0) cambi.getOrNull(i - 1)?.let { RiquadroCambio(it) { azioni.onSeLaPerdi(i - 1) } }
                Column(Modifier.fillMaxWidth().scheda(p, 20.dp)) { RigaTrattoScheda(t, conLinea = false) }
            }
            Column(
                Modifier.fillMaxWidth().scheda(p, 16.dp).clickable(role = Role.Button, onClick = azioni.onPoi)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(Testi.t(Chiave.POI_FINO_DESTINAZIONE), style = stile(12, colore = p.testo2))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icone.Luogo, contentDescription = null, tint = p.testo, modifier = Modifier.size(18.dp))
                    Text(Testi.t(Chiave.POI_GOOGLE_MAPS), style = stile(14, colore = p.testo), modifier = Modifier.weight(1f))
                    Icon(Icone.Esterno, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(p.primario)
                        .clickable(role = Role.Button, onClick = azioni.onSegui),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Testi.t(Chiave.SEGUI_IL_VIAGGIO), style = stile(15, FontWeight.Medium, p.suPrimario))
                }
                PulsanteContorno(Testi.t(Chiave.SALVA_ORARIO), null, azioni.onSalva, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RiquadroCambio(c: CambioViaggio, onSeLaPerdi: () -> Unit) {
    val p = colori
    val (sfondo, bordo, testo) = when (c.fascia.stato) {
        StatoCoincidenza.REGGE -> Triple(p.reggeSfondo, p.reggeBordo, p.suTonale)
        StatoCoincidenza.RISCHIO -> Triple(p.avvisoSfondo, p.avvisoBordo, p.avviso)
        StatoCoincidenza.PERSA -> Triple(p.erroreSfondo, p.erroreBordo, p.erroreTesto)
        StatoCoincidenza.ORARIO -> Triple(p.neutroSfondo, p.divisore, p.testo2)
    }
    val allarme = c.fascia.stato == StatoCoincidenza.RISCHIO || c.fascia.stato == StatoCoincidenza.PERSA
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(sfondo).border(1.dp, bordo, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(if (allarme) Icone.Allarme else Icone.Inverti, contentDescription = null, tint = testo, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.fascia.titolo, style = stile(14, FontWeight.Bold, testo))
            if (c.fascia.sotto.isNotEmpty()) Text(c.fascia.sotto + ".", style = stile(13, colore = testo))
            if (c.fascia.storico != null) {
                Text(c.fascia.storico + " " + Testi.t(Chiave.STATISTICHE_NON_UFFICIALI) + ".", style = stile(12, colore = testo))
            }
            if (c.seLaPerdi != null) {
                Text(
                    c.seLaPerdi,
                    style = stile(13, FontWeight.Bold, testo).copy(textDecoration = TextDecoration.Underline),
                    modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button, onClick = onSeLaPerdi),
                )
            }
        }
    }
}

/**
 * Il viaggio con cambio collegato ai dati: ritardi e coincidenze di adesso (ViaggiaTreno), statistiche di Binario,
 * il treno dopo se la coincidenza salta (lefrecce.it), CO₂, Segui e Salva orario.
 */
@Composable
fun SchermataViaggio(
    app: MioTrenoApp,
    soluzione: Soluzione,
    da: Stazione?,
    a: Stazione?,
    onAlternativa: (Soluzione) -> Unit,
    onAnteprima: (TrenoSeguito) -> Unit,
    onIndietro: () -> Unit,
) {
    val contesto = LocalContext.current
    var viva by remember { mutableStateOf<SoluzioneViva?>(null) }
    var andamenti by remember { mutableStateOf<List<Andamento?>>(emptyList()) }
    var alternative by remember { mutableStateOf<Map<Int, Soluzione>>(emptyMap()) }
    var co2 by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(soluzione) {
        try {
            val statistiche = app.puntualita()
            val oggi = adessoMs()
            val trovati = soluzione.tratte.map { t -> t.numero?.let { andamentoOppureNiente(app, it) } }
            andamenti = trovati
            val tratti = soluzione.tratte.mapIndexed { i, t -> Risultati.tratto(t, trovati[i], OraRoma.stessoGiorno(t.partenzaMs, oggi), statistiche) }
            val v = SoluzioneViva(soluzione, tratti, tratti.zipWithNext { x, y -> Risultati.coincidenza(x, y) })
            viva = v
            val primo = tratti.first().codicePartenza
            val ultimo = tratti.last().codiceArrivo
            if (primo != null && ultimo != null) {
                val pa = app.viaggiaTreno.posizioneStazione(primo)
                val pb = app.viaggiaTreno.posizioneStazione(ultimo)
                if (pa != null && pb != null) {
                    val km = Stima.distanzaKm(pa, pb) * FATTORE_PERCORSO_VIAGGIO
                    co2 = Testi.t(Chiave.CO2_BREVE, (km * CO2_TRENO).roundToInt().toString(), (km * CO2_AUTO).roundToInt().toString())
                }
            }
            // «Se la perdi»: il primo treno dopo quello del cambio, dalla stazione del cambio alla destinazione.
            val nuove = mutableMapOf<Int, Soluzione>()
            v.coincidenze.forEachIndexed { i, c ->
                if (c.stato == StatoCoincidenza.RISCHIO || c.stato == StatoCoincidenza.PERSA) {
                    val idDa = app.leFrecce.cercaLocalita(c.stazione).firstOrNull()?.id
                    val idA = app.leFrecce.cercaLocalita(soluzione.destinazione).firstOrNull()?.id
                    val dopo = soluzione.tratte[i + 1].partenzaMs
                    if (idDa != null && idA != null) {
                        app.leFrecce.soluzioni(idDa, idA, dopo + 60_000L).firstOrNull { it.partenzaMs > dopo }?.let { nuove[i] = it }
                    }
                }
            }
            alternative = nuove
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Senza ViaggiaTreno o lefrecce.it si vede l'orario della soluzione.
        }
    }

    val v = viva ?: SoluzioneViva(
        soluzione,
        soluzione.tratte.map { Risultati.tratto(it, null, false, null) },
        emptyList(),
    )
    val scheda = schedaDa(v, false, app.dati.preferenzeViaggio.bici)
    val giorno = if (OraRoma.stessoGiorno(soluzione.partenzaMs, adessoMs())) Testi.t(Chiave.OGGI) else OraRoma.data(soluzione.partenzaMs)
    val primo = andamenti.firstOrNull()
    var richiesta by remember { mutableStateOf<RichiestaSegui?>(null) }
    richiesta?.let { r ->
        FoglioAvvisami(app, r, onChiudi = { richiesta = null }) { t ->
            richiesta = null
            onAnteprima(t)
        }
    }

    ContenutoViaggio(
        titolo = "${NomiStazioni.bello(soluzione.origine)} → ${NomiStazioni.bello(soluzione.destinazione)}",
        sottotitolo = listOfNotNull(giorno, Formati.durata(soluzione.durataMinuti), Formati.cambi(soluzione.cambi), co2).joinToString(" · "),
        tratti = scheda.tratti.map { it.copy(cambio = null) },
        cambi = scheda.tratti.drop(1).mapIndexed { i, t ->
            CambioViaggio(
                t.cambio ?: FasciaCambio(StatoCoincidenza.ORARIO, Testi.t(Chiave.CAMBIO_A, NomiStazioni.bello(soluzione.tratte[i].destinazione)), "", null),
                alternative[i]?.let { alt -> Testi.t(Chiave.SE_LA_PERDI, nomeTrenoLungo(alt), alt.partenza) },
            )
        },
        azioni = AzioniViaggio(
            onIndietro = onIndietro,
            onCondividi = {
                val ultima = soluzione.tratte.lastOrNull()
                val testo = Testi.t(
                    Chiave.TESTO_CONDIVISIONE, ultima?.nomeTreno ?: "", soluzione.arrivo,
                    NomiStazioni.bello(soluzione.destinazione), (ultima?.numero ?: 0).toString(),
                )
                val invio = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, testo)
                runCatching { contesto.startActivity(Intent.createChooser(invio, null)) }
            },
            onSeLaPerdi = { i -> alternative[i]?.let(onAlternativa) },
            onPoi = {
                val dove = Uri.encode(NomiStazioni.bello(soluzione.destinazione) + " stazione")
                val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&origin=$dove&travelmode=transit")
                runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            },
            onSegui = {
                val tratti = v.tratti
                if (primo == null) {
                    Toast.makeText(contesto, Testi.t(Chiave.TRENO_NON_TROVATO), Toast.LENGTH_SHORT).show()
                } else {
                    // Si segue il primo treno; sceso al cambio, il servizio passa da solo a quello dopo.
                    richiesta = RichiestaSegui(
                        titolo = Testi.t(Chiave.SEGUI_IL_VIAGGIO),
                        sottotitolo = "${NomiStazioni.bello(soluzione.origine)} ${soluzione.partenza} → " +
                            "${NomiStazioni.bello(soluzione.destinazione)} ${soluzione.arrivo}",
                        andamento = primo,
                        sali = tratti.first().codicePartenza,
                        scendi = tratti.first().codiceArrivo,
                        attesoA = tratti.first().codiceArrivo,
                        seguenti = tratti.drop(1).mapNotNull { t ->
                            val n = t.tappa.numero ?: return@mapNotNull null
                            TrattoSeguente(n, t.tappa.nomeTreno, t.tappa.partenzaMs, t.codicePartenza, t.codiceArrivo)
                        },
                    )
                }
            },
            onSalva = {
                if (da != null && a != null) {
                    app.orari.salvaSoluzioni(da, a, listOf(soluzione), adessoMs())
                    Toast.makeText(contesto, Testi.t(Chiave.ORARIO_SALVATO), Toast.LENGTH_SHORT).show()
                }
            },
        ),
    )
}

private suspend fun andamentoOppureNiente(app: MioTrenoApp, numero: Int): Andamento? = try {
    app.viaggiaTreno.andamentoDiOggi(numero)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

/** «Regionale veloce 2029»: il primo treno di una soluzione, per esteso. */
private fun nomeTrenoLungo(s: Soluzione): String {
    val t = s.tratte.firstOrNull() ?: return ""
    val nome = t.categoria.ifBlank { t.sigla }
    return if (t.numero != null) "$nome ${t.numero}" else nome
}

private const val FATTORE_PERCORSO_VIAGGIO = 1.2
private const val CO2_TRENO = 0.03
private const val CO2_AUTO = 0.16
