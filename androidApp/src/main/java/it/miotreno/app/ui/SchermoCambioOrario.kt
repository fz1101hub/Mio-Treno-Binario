package it.miotreno.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.miotreno.app.MioTrenoApp
import it.miotreno.core.cambio.CambioTuoi
import it.miotreno.core.cambio.EsitoCambio
import it.miotreno.core.schermate.CambioDeiTuoi
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

/** «Cambio orario» come nella tavola M3-CambioOrario. */
@Composable
fun ContenutoCambioOrario(
    da: String,
    titolo: String?,
    sotto: String?,
    righe: List<RigaCambio>?,
    errore: Boolean,
    pulsante: Boolean,
    notaPulsante: String?,
    fatto: Boolean,
    onAggiorna: () -> Unit,
    onIndietro: () -> Unit,
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        TestataIndietro(Testi.t(Chiave.CAMBIO_SCHERMATA), onIndietro, altezza = 60.dp)
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().background(p.marchio, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 14.dp)
                    .semantics(mergeDescendants = true) { },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(da.uppercase(), style = stile(12, FontWeight.Bold, Color(0xFFC9F2E1)).copy(letterSpacing = 1.sp))
                if (titolo != null) Text(titolo, style = stile(22, FontWeight.Bold, Color.White))
                if (sotto != null) Text(sotto, style = stile(14, colore = Color(0xFFC9F2E1)))
            }
            when {
                righe == null && errore -> Messaggio(Testi.t(Chiave.ERRORE_RETE))
                righe == null -> Attesa()
                righe.isEmpty() -> Text(
                    Testi.t(Chiave.CAMBIO_NESSUN_TRENO), style = stile(14, colore = p.testo2),
                    modifier = Modifier.fillMaxWidth().scheda(p, 16.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                )
                else -> GruppoRighe {
                    righe.forEachIndexed { i, r ->
                        Separatore(i == 0)
                        RigaCambioVista(r)
                    }
                }
            }
            if (pulsante) {
                PulsantePieno(Testi.t(Chiave.AGGIORNA_SVEGLIA_PREFERITI), onAggiorna, abilitato = notaPulsante == null && !fatto, icona = null)
                Text(
                    if (fatto) Testi.t(Chiave.CAMBIO_AGGIORNATI) else notaPulsante ?: Testi.t(Chiave.CAMBIO_AGGIORNA_NOTA),
                    style = stile(13, colore = if (fatto) p.suTonale else p.testo2).copy(lineHeight = 18.sp),
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
            Text(
                Testi.t(Chiave.CAMBIO_PIEDE), style = stile(12, colore = p.testo2).copy(lineHeight = 17.4.sp),
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun RigaCambioVista(r: RigaCambio) {
    val p = colori
    val cambia = r.esito == EsitoCambio.CAMBIA || r.esito == EsitoCambio.SPARITO
    Column(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 14.dp).semantics(mergeDescendants = true) { },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TestoTratta(r.etichetta.uppercase(), stile(12, FontWeight.Bold, p.testo2), Modifier.weight(1f))
            val (sfondo, colore) = when (r.esito) {
                EsitoCambio.UGUALE -> p.tonale to p.suTonale
                EsitoCambio.CAMBIA -> p.avvisoSfondo to p.avviso
                EsitoCambio.SPARITO -> p.erroreSfondo to p.erroreTesto
                EsitoCambio.NON_SI_SA -> p.chip to p.suChip
            }
            Box(Modifier.height(24.dp).background(sfondo, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                Text(
                    r.esitoTesto,
                    style = stile(12, FontWeight.Bold, colore),
                )
            }
        }
        TestoTratta(r.treno, stile(15, FontWeight.Medium, p.testo), righe = 2)
        Text(r.testo, style = stile(13, colore = if (cambia) p.avviso else p.testo2).copy(lineHeight = 19.sp))
    }
}

/** Per te › Cambio orario: i treni della sveglia e i preferiti, con l'orario nuovo. */
@Composable
fun SchermataCambioOrario(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    val adesso = remember { adessoMs() }
    val cambioMs = remember { CambioDeiTuoi.cambioMs(adesso) }
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    val imp = remember(stato) { app.dati.svegliaDa(stato) }
    val preferiti = remember(stato) { app.dati.treniPreferitiDa(stato) }
    val tuoi = remember(tratte, imp, preferiti) { CambioDeiTuoi.treni(tratte, imp, preferiti) }
    var risultato by remember { mutableStateOf<CambioTuoi?>(null) }
    var controllato by remember { mutableStateOf<Long?>(null) }
    var errore by remember { mutableStateOf(false) }
    var fatto by remember { mutableStateOf(false) }
    LaunchedEffect(tuoi) {
        try {
            risultato = CambioDeiTuoi.controlla(app.leFrecce, tuoi, cambioMs)
            controllato = adessoMs()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        }
    }
    val r = risultato
    val v = CambioDeiTuoi.pagina(r, tuoi, imp.orario, controllato, cambioMs, adessoMs())
    ContenutoCambioOrario(
        da = v.da,
        titolo = v.titolo,
        sotto = v.sotto,
        righe = v.righe,
        errore = errore,
        pulsante = v.pulsante,
        notaPulsante = v.notaPulsante,
        fatto = fatto,
        onAggiorna = {
            r?.let { CambioDeiTuoi.aggiorna(app.dati, it) }
            fatto = true
        },
        onIndietro = onIndietro,
    )
}
