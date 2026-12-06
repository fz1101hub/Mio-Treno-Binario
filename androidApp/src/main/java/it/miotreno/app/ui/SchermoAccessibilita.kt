package it.miotreno.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import it.miotreno.core.accessibilita.SalaBlu
import it.miotreno.core.fonti.GuastoRfi
import it.miotreno.core.fonti.InterpreteAccessibilita
import it.miotreno.core.fonti.SchedaAccessibilita
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

/** Una stazione nei chip: [guasto] accende il pallino arancione. */
data class StazioneAccessibile(val nome: String, val guasto: Boolean)

/** Un avviso della tavola: «Ascensore per i binari 7 e 8 fermo». */
data class AvvisoAscensore(val titolo: String, val testo: String)

/** Una riga di «Come si arriva ai binari»: [stato] true = sì, false = no, null = in parte fermo. */
data class RigaAccesso(val nome: String, val valore: String, val stato: Boolean?)

/** «Accessibilità e Sala Blu» come nella tavola M3-Accessibilita. */
@Composable
fun ContenutoAccessibilita(
    sotto: String?,
    stazioni: List<StazioneAccessibile>,
    scelta: Int,
    avvisi: List<AvvisoAscensore>,
    righe: List<RigaAccesso>?,
    messaggio: String?,
    ricorda: Boolean,
    onScegli: (Int) -> Unit,
    onPagina: () -> Unit,
    onRicorda: (Boolean) -> Unit,
    onChiama: () -> Unit,
    onVerde: () -> Unit,
    onOnline: () -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.SALA_BLU_TITOLO), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (sotto != null) Text(sotto, style = stile(13, colore = p.testo2).copy(lineHeight = 18.sp), modifier = Modifier.padding(horizontal = 2.dp))
            if (stazioni.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    stazioni.forEachIndexed { i, s -> ChipStazione(s, i == scelta) { onScegli(i) } }
                }
            }
            avvisi.forEach { a ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.avvisoSfondo)
                        .border(2.dp, p.avvisoBordo, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
                        .semantics(mergeDescendants = true) { },
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(a.titolo, style = stile(16, FontWeight.Bold, p.avviso))
                    Text(a.testo, style = stile(14, colore = p.testo).copy(lineHeight = 20.sp))
                }
            }
            when {
                righe == null && messaggio == null -> Attesa()
                righe == null -> Text(
                    messaggio.orEmpty(), style = stile(14, colore = p.testo2),
                    modifier = Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                )
                else -> {
                    TitoloGruppo(Testi.t(Chiave.COME_SI_ARRIVA), sopra = 4)
                    GruppoRighe {
                        righe.forEachIndexed { i, r ->
                            Separatore(i == 0)
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 6.dp)
                                    .semantics(mergeDescendants = true) { },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val (sfondo, colore) = when (r.stato) {
                                    true -> p.tonale to p.suTonale
                                    null -> p.avvisoSfondo to p.avviso
                                    false -> p.chip to p.testo2
                                }
                                Box(Modifier.size(22.dp).background(sfondo, CircleShape), contentAlignment = Alignment.Center) {
                                    when (r.stato) {
                                        true -> Icon(Icone.Spunta, contentDescription = null, tint = colore, modifier = Modifier.size(14.dp))
                                        null -> Text("!", style = stile(13, FontWeight.Bold, colore))
                                        false -> Icon(Icone.Chiudi, contentDescription = null, tint = colore, modifier = Modifier.size(12.dp))
                                    }
                                }
                                Text(r.nome, style = stile(15, colore = p.testo), modifier = Modifier.weight(1f))
                                Text(r.valore, style = stile(13, FontWeight.Medium, colore))
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).background(p.barra)
                    .clickable(role = Role.Button, onClick = onPagina).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(Testi.t(Chiave.APRI_PAGINA_RFI), style = stile(14, FontWeight.Medium, p.suTonale), modifier = Modifier.weight(1f))
                Icon(Icone.Esterno, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
            }
            GruppoRighe {
                RigaInterruttoreImpostazioni(Testi.t(Chiave.RICORDA_SALA_BLU), Testi.t(Chiave.RICORDA_SALA_BLU_SOTTO), ricorda, true, onRicorda)
            }
            TitoloGruppo(Testi.t(Chiave.PRENOTA_ASSISTENZA), sopra = 4)
            GruppoRighe {
                RigaVoce(Testi.t(Chiave.SALA_BLU_CHIAMA, SalaBlu.TELEFONO), null, true, onClick = onChiama)
                RigaVoce(Testi.t(Chiave.SALA_BLU_VERDE, SalaBlu.NUMERO_VERDE), null, false, onClick = onVerde)
                RigaVoce(Testi.t(Chiave.SALA_BLU_ONLINE), null, false, onClick = onOnline)
            }
            Text(
                Testi.t(Chiave.ACCESSIBILITA_PIEDE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp),
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun ChipStazione(s: StazioneAccessibile, scelto: Boolean, onClick: () -> Unit) {
    val p = colori
    val forma = RoundedCornerShape(20.dp)
    Row(
        Modifier.height(40.dp).clip(forma)
            .then(if (scelto) Modifier.background(p.selezione) else Modifier.border(1.dp, p.bordo, forma))
            .selectable(selected = scelto, role = Role.Tab, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).background(if (s.guasto) p.avvisoBordo else p.ok.copy(alpha = 0.7f), CircleShape))
        Text(s.nome, style = stile(15, FontWeight.Medium, if (scelto) p.suSelezione else p.testo))
    }
}

private fun elenco(binari: List<String>): String =
    if (binari.size <= 1) binari.joinToString() else Testi.t(Chiave.ELENCO_E, binari.dropLast(1).joinToString(", "), binari.last())

/** Gli avvisi della tavola dai guasti di RFI. */
fun avvisiAscensori(guasti: List<GuastoRfi>): List<AvvisoAscensore> = guasti.map { g ->
    val titolo = when {
        g.tipo.equals("ascensore", ignoreCase = true) && g.binari.size == 1 -> Testi.t(Chiave.ASCENSORE_FERMO_UNO, g.binari.first())
        g.tipo.equals("ascensore", ignoreCase = true) -> Testi.t(Chiave.ASCENSORE_FERMO, elenco(g.binari))
        else -> Testi.t(Chiave.ACCESSO_FERMO, elenco(g.binari))
    }
    val p = g.fino.split('/').mapNotNull { it.toIntOrNull() }
    val quando = if (p.size == 3) giornoEsteso(OraRoma.aEpoch(p[2], p[1], p[0], 12, 0), conAnno = false) else g.fino
    AvvisoAscensore(titolo, Testi.t(Chiave.RIPARAZIONE_ENTRO, quando))
}

/** Le righe di «Come si arriva ai binari» dalla scheda di RFI e dai guasti di adesso. */
fun righeAccesso(s: SchedaAccessibilita, guasti: List<GuastoRfi>): List<RigaAccesso> {
    val si = Testi.t(Chiave.VALORE_SI)
    val no = Testi.t(Chiave.VALORE_NO)
    fun riga(chiave: Chiave, binari: List<String>) = RigaAccesso(Testi.t(chiave), if (binari.isEmpty()) no else si, binari.isNotEmpty())
    val fermi = guasti.flatMap { it.binari }.toSet()
    val ascensore = if (s.ascensore.isNotEmpty() && s.ascensore.any { it in fermi }) {
        RigaAccesso(Testi.t(Chiave.PERCORSO_ASCENSORE), Testi.t(Chiave.IN_PARTE_FERMO), null)
    } else {
        riga(Chiave.PERCORSO_ASCENSORE, s.ascensore)
    }
    return listOfNotNull(
        riga(Chiave.PERCORSO_SENZA_GRADINI, s.senzaBarriere),
        ascensore,
        riga(Chiave.PERCORSO_TATTILE, s.tattile),
        riga(Chiave.MARCIAPIEDE_ALTO, s.marciapiede),
        s.salaBlu?.let { RigaAccesso(Testi.t(Chiave.SALA_BLU_RIFERIMENTO), it, true) },
    )
}

/** Funzioni › Accessibilità e Sala Blu: le stazioni salvate e quelle delle tratte. */
@Composable
fun SchermataAccessibilita(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    val stazioni = remember(stato) {
        (app.dati.stazioniPreferiteDa(stato) + app.dati.tratteDa(stato).flatMap { listOf(it.da, it.a) }).distinctBy { it.codice }.take(6)
    }
    var scelta by remember { mutableIntStateOf(0) }
    var guasti by remember { mutableStateOf<List<GuastoRfi>?>(null) }
    var controllato by remember { mutableStateOf<Long?>(null) }
    var schede by remember { mutableStateOf<Map<String, SchedaAccessibilita?>>(emptyMap()) }
    var errore by remember { mutableStateOf(false) }
    var ricorda by remember { mutableStateOf(app.dati.attiva(Funzione.SALA_BLU)) }
    LaunchedEffect(Unit) {
        try {
            guasti = app.accessibilitaRfi.guasti()
            controllato = adessoMs()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            guasti = emptyList()
            errore = true
        }
    }
    val corrente: Stazione? = stazioni.getOrNull(scelta)
    LaunchedEffect(corrente) {
        val s = corrente ?: return@LaunchedEffect
        if (schede.containsKey(s.codice)) return@LaunchedEffect
        val scheda = try {
            app.accessibilitaRfi.scheda(s)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        schede = schede + (s.codice to scheda)
    }
    val tutti = guasti.orEmpty()
    val delle = corrente?.let { InterpreteAccessibilita.di(tutti, it.nome) }.orEmpty()
    val apri = { url: String -> runCatching { contesto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    ContenutoAccessibilita(
        sotto = controllato?.let { Testi.t(Chiave.ACCESSIBILITA_SOTTO, OraRoma.oraMinuti(it)) },
        stazioni = nomiCorti(stazioni).zip(stazioni) { nome, s -> StazioneAccessibile(nome, InterpreteAccessibilita.di(tutti, s.nome).isNotEmpty()) },
        scelta = scelta,
        avvisi = avvisiAscensori(delle),
        righe = corrente?.let { s -> if (schede.containsKey(s.codice)) schede[s.codice]?.let { righeAccesso(it, delle) } else null },
        messaggio = when {
            corrente == null -> Testi.t(Chiave.ACCESSIBILITA_SENZA_STAZIONI)
            schede.containsKey(corrente.codice) && schede[corrente.codice] == null -> Testi.t(Chiave.SCHEDA_NON_LETTA)
            errore && guasti == null -> Testi.t(Chiave.ERRORE_RETE)
            else -> null
        },
        ricorda = ricorda,
        onScegli = { scelta = it },
        onPagina = { apri(corrente?.let { InterpreteAccessibilita.indirizzo(it.nome) } ?: SalaBlu.ASCENSORI) },
        onRicorda = {
            ricorda = it
            app.dati.impostaFunzione(Funzione.SALA_BLU, it)
        },
        onChiama = { apri(SalaBlu.uriTelefono) },
        onVerde = { apri(SalaBlu.uriNumeroVerde) },
        onOnline = { apri(SalaBlu.ONLINE) },
        onIndietro = onIndietro,
    )
}

/** «Ostiense», «Tiburtina» per le stazioni della stessa città, come nei chip della tavola. */
private fun nomiCorti(stazioni: List<Stazione>): List<String> {
    val nomi = stazioni.map { it.nomeBello }
    val citta = nomi.map { it.substringBefore(' ') }.distinct()
    return if (citta.size == 1 && nomi.all { ' ' in it }) nomi.map { it.substringAfter(' ') } else nomi
}
