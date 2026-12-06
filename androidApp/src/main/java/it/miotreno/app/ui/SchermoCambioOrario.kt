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
import it.miotreno.core.cambio.CambioOrario
import it.miotreno.core.cambio.CambioTreno
import it.miotreno.core.cambio.CambioTuoi
import it.miotreno.core.cambio.EsitoCambio
import it.miotreno.core.cambio.TuoTreno
import it.miotreno.core.dati.TrenoPreferito
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import kotlinx.coroutines.CancellationException

/** Una riga della tavola M3-CambioOrario. */
data class RigaCambio(val etichetta: String, val treno: String, val esito: EsitoCambio, val testo: String)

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
                    Testi.t(
                        when (r.esito) {
                            EsitoCambio.UGUALE -> Chiave.ESITO_UGUALE
                            EsitoCambio.CAMBIA -> Chiave.ESITO_CAMBIA
                            EsitoCambio.SPARITO -> Chiave.ESITO_SPARITO
                            EsitoCambio.NON_SI_SA -> Chiave.ESITO_DA_VEDERE
                        },
                    ),
                    style = stile(12, FontWeight.Bold, colore),
                )
            }
        }
        TestoTratta(r.treno, stile(15, FontWeight.Medium, p.testo), righe = 2)
        Text(r.testo, style = stile(13, colore = if (cambia) p.avviso else p.testo2).copy(lineHeight = 19.sp))
    }
}

private fun orario(minuti: Int): String = "${minuti / 60}:${(minuti % 60).toString().padStart(2, '0')}"

private fun nomeTreno(nome: String): String {
    val numero = nome.substringAfterLast(' ', "")
    return "${NomiTreni.lungo(nome.substringBeforeLast(' ', nome))} $numero".trim()
}

/** La riga per un tuo treno. */
fun rigaCambio(c: CambioTreno, sveglia: String?): RigaCambio {
    val t = c.tuo
    val n = c.nuovo
    val testo = when (c.esito) {
        EsitoCambio.UGUALE -> if (t.sveglia && sveglia != null) Testi.t(Chiave.CAMBIO_STESSO_SVEGLIA, sveglia) else Testi.t(Chiave.CAMBIO_STESSO)
        EsitoCambio.CAMBIA -> if (n != null && n.numero != t.numero) {
            Testi.t(Chiave.CAMBIO_DIVENTA, nomeTreno(n.treno), n.orario)
        } else {
            Testi.t(Chiave.CAMBIO_PARTE, n?.orario ?: "", orario(t.partenzaMinuti))
        }
        EsitoCambio.SPARITO -> Testi.t(Chiave.CAMBIO_SPARITO_TUO)
        EsitoCambio.NON_SI_SA -> Testi.t(Chiave.CAMBIO_NON_SI_SA)
    }
    return RigaCambio(t.etichetta, Testi.t(Chiave.SVEGLIA_TRENO, nomeTreno(t.nome), orario(t.partenzaMinuti)), c.esito, testo)
}

/** Per te › Cambio orario: i treni della sveglia e i preferiti, con l'orario nuovo. */
@Composable
fun SchermataCambioOrario(app: MioTrenoApp, stato: StatoSincronizzato, onIndietro: () -> Unit) {
    val adesso = remember { adessoMs() }
    val cambioMs = remember { CambioOrario.inEvidenza(adesso) ?: CambioOrario.data(OraRoma.daEpoch(adesso).anno, 12) }
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    val imp = remember(stato) { app.dati.svegliaDa(stato) }
    val preferiti = remember(stato) { app.dati.treniPreferitiDa(stato) }
    val tuoi = remember(tratte, imp, preferiti) {
        buildList {
            val prima = tratte.firstOrNull()
            val numero = imp.numero
            val partenza = imp.partenzaMinuti
            if (prima != null && numero != null && partenza != null) {
                add(TuoTreno("${prima.da.nomeBello} → ${prima.a.nomeBello}", numero, imp.sigla, partenza, prima, ritorno = false, sveglia = true))
            }
            for (t in preferiti) {
                if (t.numero == numero) continue
                val parti = t.partenza.split(':')
                val ore = parti.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
                val minuti = ore * 60 + (parti.getOrNull(1)?.trim()?.toIntOrNull() ?: 0)
                val (tratta, ritorno) = tratte.firstNotNullOfOrNull { tr ->
                    when {
                        t.da?.codice == tr.da.codice && t.a?.codice == tr.a.codice -> tr to false
                        t.da?.codice == tr.a.codice && t.a?.codice == tr.da.codice -> tr to true
                        else -> null
                    }
                } ?: continue
                val etichetta = if (ritorno) "${tratta.a.nomeBello} → ${tratta.da.nomeBello}" else "${tratta.da.nomeBello} → ${tratta.a.nomeBello}"
                add(TuoTreno(etichetta, t.numero, t.nome, minuti, tratta, ritorno))
            }
        }
    }
    var risultato by remember { mutableStateOf<CambioTuoi?>(null) }
    var controllato by remember { mutableStateOf<Long?>(null) }
    var errore by remember { mutableStateOf(false) }
    var fatto by remember { mutableStateOf(false) }
    LaunchedEffect(tuoi) {
        try {
            risultato = CambioOrario.tuoi(app.leFrecce, tuoi, cambioMs)
            controllato = adessoMs()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errore = true
        }
    }
    val r = risultato
    val giornoCambio = giornoEsteso(cambioMs, conAnno = false)
    val attivoDa = cambioMs - 86_400_000L
    ContenutoCambioOrario(
        da = Testi.t(Chiave.CAMBIO_DA, giornoCambio),
        titolo = r?.let {
            when (it.cambiano) {
                0 -> Testi.t(Chiave.TUOI_UGUALI)
                1 -> Testi.t(Chiave.CAMBIA_UNO_TUOI)
                else -> Testi.t(Chiave.CAMBIANO_TUOI, it.cambiano.toString())
            }
        },
        sotto = when {
            r == null -> null
            !r.pronto && tuoi.isNotEmpty() -> Testi.t(Chiave.CAMBIO_NON_ANCORA)
            else -> controllato?.let { Testi.t(Chiave.CAMBIO_CONTROLLATO, OraRoma.oraMinuti(it)) }
        },
        righe = r?.treni?.map { rigaCambio(it, imp.orario) },
        errore = errore,
        pulsante = r != null && r.treni.any { it.esito == EsitoCambio.CAMBIA && it.nuovo != null },
        notaPulsante = if (adessoMs() < attivoDa) Testi.t(Chiave.CAMBIO_PULSANTE_DAL, giornoEsteso(attivoDa, conAnno = false)) else null,
        fatto = fatto,
        onAggiorna = {
            r?.treni?.filter { it.esito == EsitoCambio.CAMBIA }?.forEach { c ->
                val n = c.nuovo ?: return@forEach
                val numero = n.numero ?: return@forEach
                if (c.tuo.sveglia) {
                    app.dati.sveglia = app.dati.sveglia.copy(numero = numero, sigla = n.treno, partenzaMinuti = n.minuti)
                }
                val vecchio = preferiti.firstOrNull { it.numero == c.tuo.numero }
                if (vecchio != null) {
                    app.dati.togliTrenoPreferito(vecchio.numero)
                    app.dati.aggiungiTrenoPreferito(TrenoPreferito(numero, n.treno, n.orario, vecchio.da, vecchio.a))
                }
            }
            fatto = true
        },
        onIndietro = onIndietro,
    )
}
