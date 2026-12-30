package it.miotreno.app.ui

import it.miotreno.core.schermate.SchedePrimoUltimo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.primoultimo.PrimoUltimo
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import kotlinx.coroutines.CancellationException

/** «Primo e ultimo treno» come nella tavola M3-PrimoUltimo. */
@Composable
fun ContenutoPrimoUltimo(
    verso: Int,
    tratta: String,
    giorni: List<String>,
    giorno: Int,
    schede: List<SchedaEstremo>,
    caricamento: Boolean,
    errore: String?,
    onVerso: (Int) -> Unit,
    onGiorno: (Int) -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.PRIMO_ULTIMO_TITOLO), onIndietro)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Segmentato(
                listOf(Testi.t(Chiave.ANDATA_MINUSCOLO), Testi.t(Chiave.RITORNO_MINUSCOLO)), verso, Testi.t(Chiave.TRATTA_PAROLA), onVerso,
            )
            TestoTratta(tratta, stile(14, colore = p.testo2))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                giorni.forEachIndexed { i, g -> ChipScelta(g, i == giorno) { onGiorno(i) } }
            }
            when {
                caricamento && schede.isEmpty() -> Attesa()
                errore != null && schede.isEmpty() -> Text(errore, style = stile(14, colore = p.testo2), modifier = Modifier.padding(vertical = 8.dp))
                else -> schede.forEach { SchedaEstremoVista(it) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icone.Info, contentDescription = null, tint = p.testo2, modifier = Modifier.size(18.dp))
                Text(Testi.t(Chiave.INFO_PRIMO_ULTIMO), style = stile(13, colore = p.testo2))
            }
        }
    }
}

@Composable
private fun SchedaEstremoVista(s: SchedaEstremo) {
    val binarioOra = s.binario
    val altroOra = s.altro
    val p = colori
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).scheda(p, 20.dp)) {
        Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(s.titolo, style = stile(14, FontWeight.Medium, p.testo2))
            Text(s.ora, style = stile(40, FontWeight.Bold, p.testo, cifreUguali = true).copy(lineHeight = 44.sp))
            Text(s.treno, style = stile(15, FontWeight.Medium, p.testo))
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(p.divisore))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.weight(1f).clearAndSetSemantics { contentDescription = binarioOra?.let { Testi.t(Chiave.BINARIO_NUMERO, it) } ?: "" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (binarioOra != null) {
                        Text(Testi.t(Chiave.BINARIO_PAROLA), style = stile(14, colore = p.testo2))
                        RiquadroBinarioPiccolo(binarioOra, StatoBinario.PREVISTO)
                    }
                }
                if (altroOra != null) Text(altroOra, style = stile(13, colore = p.testo2))
            }
        }
        DivisoreTratteggiato(14.dp)
        val r = s.ritardo
        when (s.colonna) {
            ColonnaEstremo.PARTITO -> ColonnaRitardo("", Testi.t(Chiave.VOCE_PARTITO), p.testo2, larghezza = 92.dp, dimensione = 13, nota = s.nota)
            ColonnaEstremo.SOPPRESSO -> ColonnaRitardo("", Testi.t(Chiave.SOPPRESSO).uppercase(), p.errore, larghezza = 92.dp, dimensione = 13)
            ColonnaEstremo.ADESSO -> ColonnaRitardo(
                Testi.t(Chiave.VOCE_RITARDO), if (r != null) numeroRitardo(r) else "–", if (r != null) coloreRitardo(p, r) else p.testo2,
                larghezza = 92.dp, dimensione = 28, nota = s.nota,
            )
            ColonnaEstremo.DI_SOLITO -> ColonnaRitardo(
                Testi.t(Chiave.VOCE_DI_SOLITO), if (r != null) numeroRitardo(r) else "–", if (r != null) coloreRitardo(p, r, true) else p.testo2,
                larghezza = 92.dp, dimensione = 28, nota = s.nota,
            )
            ColonnaEstremo.NIENTE -> ColonnaRitardo(Testi.t(Chiave.VOCE_DI_SOLITO), "–", p.testo2, larghezza = 92.dp, dimensione = 28)
        }
    }
}

/** Primo e ultimo treno collegata ai dati: orario di lefrecce.it, «di solito» dalle statistiche, ritardo di adesso. */
@Composable
fun SchermataPrimoUltimo(app: MioTrenoApp, trattaId: String?, onIndietro: () -> Unit) {
    val tratte = remember { app.dati.tratte() }
    val tratta = tratte.firstOrNull { it.id == trattaId?.let { id -> Tratta.idSalvata(id) } } ?: tratte.firstOrNull()
    var verso by rememberSaveable { mutableIntStateOf(1) }
    var giorno by rememberSaveable { mutableIntStateOf(0) }
    val adesso = remember { adessoMs() }
    val offset = remember(adesso) { SchedePrimoUltimo.giorni(adesso) }
    var schede by remember { mutableStateOf<List<SchedaEstremo>>(emptyList()) }
    var caricamento by remember { mutableStateOf(true) }
    var errore by remember { mutableStateOf<String?>(null) }

    if (tratta == null) {
        Column(Modifier.fillMaxSize().background(colori.sfondo)) {
            TestataIndietro(Testi.t(Chiave.PRIMO_ULTIMO_TITOLO), onIndietro)
            Messaggio(Testi.t(Chiave.NESSUNA_TRATTA))
        }
        return
    }
    val (da, a) = if (verso == 0) tratta.da to tratta.a else tratta.a to tratta.da

    LaunchedEffect(tratta.id, verso, giorno) {
        caricamento = true
        errore = null
        schede = emptyList()
        try {
            schede = SchedePrimoUltimo.carica(app.leFrecce, app.viaggiaTreno, app.puntualita(), da, a, offset.getOrElse(giorno) { 0 }, adessoMs())
            if (schede.isEmpty()) errore = Testi.t(Chiave.NESSUN_TRENO_GIORNO)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = Testi.t(Chiave.ERRORE_RETE)
        }
        caricamento = false
    }

    ContenutoPrimoUltimo(
        verso = verso,
        tratta = "${da.nomeBello} → ${a.nomeBello}",
        giorni = offset.map { SchedePrimoUltimo.nomeGiorno(it, adesso) },
        giorno = giorno,
        schede = schede,
        caricamento = caricamento,
        errore = errore,
        onVerso = { verso = it },
        onGiorno = { giorno = it },
        onIndietro = onIndietro,
    )
}
