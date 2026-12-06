package it.miotreno.app.ui

import it.miotreno.core.fonti.Lavori
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.miotreno.app.MioTrenoApp
import it.miotreno.app.posizione.PosizioneTelefono
import it.miotreno.core.cambio.CambioOrario
import it.miotreno.core.funzioni.Funzione
import it.miotreno.core.modello.Stazione
import it.miotreno.core.sincro.StatoSincronizzato
import it.miotreno.core.stima.Posizione
import it.miotreno.core.stima.Stima
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta
import it.miotreno.core.vicino.UltimoTreno
import it.miotreno.core.viaggi.Statistiche
import kotlin.math.roundToInt

/** Una riga di Per te: icona nel tondo menta, titolo, sottotitolo, freccia. */
data class VocePerTe(val chiave: String, val icona: ImageVector, val titolo: String, val sotto: String? = null)

/** «Per te» come nella tavola M3-PerTe: le tue stazioni, le tratte salvate, il tuo viaggio. */
@Composable
fun ContenutoPerTe(
    stazioni: List<VocePerTe>,
    tratte: List<VocePerTe>,
    viaggio: List<VocePerTe>,
    onVoce: (String) -> Unit,
    onAggiungiTratta: () -> Unit,
    altro: @Composable () -> Unit = {},
) {
    val p = colori
    Column(Modifier.fillMaxSize().background(p.sfondo)) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            TitoloGrande(Testi.t(Chiave.SCHEDA_PER_TE), Modifier.weight(1f))
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (stazioni.isNotEmpty()) {
                Sezione(Testi.t(Chiave.MIE_STAZIONI)) { ElencoVoci(stazioni, onVoce) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(Testi.t(Chiave.TRATTE_SALVATE), style = stile(16, FontWeight.Medium, p.testo), modifier = Modifier.weight(1f).semantics { heading() })
                    Box(
                        Modifier.height(32.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onAggiungiTratta)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(Testi.t(Chiave.AGGIUNGI_PIU), style = stile(14, FontWeight.Medium, p.primario))
                    }
                }
                if (tratte.isEmpty()) {
                    Text(Testi.t(Chiave.NESSUNA_TRATTA), style = stile(14, colore = p.testo2))
                } else {
                    ElencoVoci(tratte, onVoce)
                }
            }
            Sezione(Testi.t(Chiave.IL_MIO_VIAGGIO)) { ElencoVoci(viaggio, onVoce) }
            altro()
        }
    }
}

@Composable
private fun Sezione(titolo: String, contenuto: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(titolo, style = stile(16, FontWeight.Medium, colori.testo), modifier = Modifier.semantics { heading() })
        contenuto()
    }
}

@Composable
private fun ElencoVoci(voci: List<VocePerTe>, onVoce: (String) -> Unit) {
    val p = colori
    ElencoUnito {
        for (v in voci) {
            Row(
                // Nella tavola min-height 50 più 4 + 4 di margine: 58.
                Modifier.fillMaxWidth().heightIn(min = 58.dp).background(p.superficie)
                    .clickable(role = Role.Button) { onVoce(v.chiave) }
                    .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(34.dp).background(p.tonale, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(v.icona, contentDescription = null, tint = p.suTonale, modifier = Modifier.size(18.dp))
                }
                Column(Modifier.weight(1f)) {
                    TestoTratta(v.titolo, stile(15, FontWeight.Medium, p.testo))
                    if (!v.sotto.isNullOrEmpty()) Text(v.sotto, style = stile(12, colore = p.testo2), maxLines = 2)
                }
                Icon(Icone.Avanti, contentDescription = null, tint = p.testo, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Minuti a piedi dalla posizione alla stazione: linea d'aria allungata del 30%, al passo delle preferenze. */
fun minutiAPiedi(tu: Posizione, stazione: Posizione, metriAlMinuto: Int = 60): Int =
    (Stima.distanzaKm(tu, stazione) * 1000 * 1.3 / metriAlMinuto).roundToInt().coerceAtLeast(1)

/** Per te collegata ai dati. Le voci compaiono quando la loro schermata c'è e la funzione è accesa. */
@Composable
fun SchermataPerTe(
    app: MioTrenoApp,
    stato: StatoSincronizzato,
    onApri: (Stazione) -> Unit,
    onApriTratta: (Tratta) -> Unit,
    onAggiungiTratta: () -> Unit,
    onTreniPreferiti: () -> Unit,
    onAbbonamento: () -> Unit,
    onOrariSalvati: () -> Unit,
    onRiepilogo: (annuale: Boolean) -> Unit,
    onViaggiLavoro: () -> Unit,
    onLavori: () -> Unit,
    onSeguito: (Int?) -> Unit,
    onMattino: () -> Unit,
    onPuntualita: () -> Unit,
    onAccessibilita: () -> Unit,
    onCambioOrario: () -> Unit,
    onSveglia: () -> Unit,
    onImpostazioni: () -> Unit,
) {
    val contesto = LocalContext.current
    val orari by app.orariSalvati.collectAsStateWithLifecycle()
    val viaggi by app.viaggi.collectAsStateWithLifecycle()
    val preferite = remember(stato) { app.dati.stazioniPreferiteDa(stato) }
    val tratte = remember(stato) { app.dati.tratteDa(stato) }
    val treni = remember(stato) { app.dati.treniPreferitiDa(stato) }
    val oggi = remember { OraRoma.daEpoch(adessoMs()) }
    var aPiedi by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    LaunchedEffect(preferite.map { it.codice }) {
        if (!PosizioneTelefono.permesso(contesto)) return@LaunchedEffect
        val tu = PosizioneTelefono.attuale(contesto) ?: return@LaunchedEffect
        aPiedi = preferite.mapNotNull { s ->
            runCatching { app.viaggiaTreno.posizioneStazione(s.codice) }.getOrNull()
                ?.let { s.codice to minutiAPiedi(tu, it, app.dati.preferenzeViaggio.passo.metriAlMinuto) }
        }.filter { it.second <= MASSIMO_A_PIEDI }.toMap()
    }

    val stazioni = preferite.map { s ->
        VocePerTe("stazione:" + s.codice, Icone.Stazione, s.nomeBello, aPiedi[s.codice]?.let { Testi.t(Chiave.A_PIEDI_MIN, it.toString()) })
    }
    val voceTratte = tratte.map { t -> VocePerTe("tratta:" + t.id, Icone.Percorso, t.nomeBreve, Testi.t(Chiave.TRATTA_GIRA_SOLA)) }
    val viaggio = buildList {
        add(VocePerTe("preferiti", Icone.Stella, Testi.t(Chiave.TRENI_PREFERITI), Testi.t(Chiave.TRENI_PREFERITI_SOTTO, treni.size.toString())))
        val seguito = app.dati.trenoSeguito(adessoMs())
        val sottoSeguito = if (seguito == null) {
            Testi.t(Chiave.NESSUN_SEGUITO_PER_TE)
        } else {
            val o = seguito.opzioni
            val accese = listOfNotNull(
                Testi.t(Chiave.SEG_PRIMA).takeIf { o.primaDellaPartenza },
                Testi.t(Chiave.SEG_USCIRE).takeIf { o.uscire },
                Testi.t(Chiave.SEG_ARRIVO).takeIf { o.arrivoA },
                Testi.t(Chiave.SEG_RITARDO).takeIf { o.ritardo },
            ).take(2)
            Testi.t(Chiave.UN_TRENO_SEGUITO, accese.joinToString(", ").ifEmpty { seguito.sigla })
        }
        add(VocePerTe("seguito", Icone.Campanella, Testi.t(Chiave.PROMEMORIA_AVVISI), sottoSeguito))
        if (app.dati.attiva(Funzione.RIEPILOGO)) {
            add(VocePerTe("mattino", Icone.Sole, Testi.t(Chiave.RIEPILOGO_MATTINO), Testi.t(Chiave.RIEPILOGO_OGNI)))
        }
        if (tratte.isNotEmpty()) {
            add(VocePerTe("puntualita", Icone.Grafico, Testi.t(Chiave.PUNTUALITA_TRATTE), Testi.t(Chiave.PUNTUALITA_VOCE)))
        }
        if (app.dati.attiva(Funzione.MESE)) {
            val r = Statistiche.mese(viaggi, oggi.anno, oggi.mese)
            val nome = Formati.nomeMese(oggi.mese).replaceFirstChar { it.uppercase() }
            add(
                VocePerTe(
                    "mese", Icone.CalendarioNota, Testi.t(Chiave.MESE_IN_TRENO, Formati.nomeMese(oggi.mese)),
                    if (r.viaggi > 0) Testi.t(Chiave.MESE_SOTTO, nome, r.viaggi.toString(), r.minutiPersi.toString()) else null,
                ),
            )
        }
        if (app.dati.attiva(Funzione.ANNO)) {
            val r = Statistiche.anno(viaggi, oggi.anno)
            add(
                VocePerTe(
                    "anno", Icone.Stella, Testi.t(Chiave.ANNO_IN_TRENO, oggi.anno.toString()),
                    if (r.viaggi > 0) Testi.t(Chiave.ANNO_SOTTO, r.viaggi.toString()) else null,
                ),
            )
        }
        if (app.dati.attiva(Funzione.LAVORI) && tratte.isNotEmpty()) {
            val avvisi = app.ultimiAvvisi?.second
            val sotto = avvisi?.let { Lavori.regionali(it, tratte, adessoMs()).second }
                ?.let { v -> Testi.t(Chiave.LAVORI_VOCE, v.size.toString(), v.count { it.tocca }.toString()) }
            add(VocePerTe("lavori", Icone.Avviso, Testi.t(Chiave.LAVORI_SCHERMATA), sotto))
        }
        val cambio = if (app.dati.attiva(Funzione.CAMBIO_ORARIO)) CambioOrario.inEvidenza(adessoMs()) else null
        if (cambio != null && tratte.isNotEmpty()) {
            add(VocePerTe("cambio", Icone.Calendario, Testi.t(Chiave.CAMBIO_TITOLO, giornoEsteso(cambio, conAnno = false).substringAfter(' ')), null))
        }
        if (app.dati.attiva(Funzione.SALA_BLU)) {
            add(VocePerTe("accessibilita", Icone.Sedia, Testi.t(Chiave.SALA_BLU_TITOLO), Testi.t(Chiave.SALA_BLU_LINK)))
        }
        add(VocePerTe("orari", Icone.Segnalibro, Testi.t(Chiave.ORARI_SALVATI), Testi.t(Chiave.ORARI_SALVATI_SOTTO, orari.size.toString())))
        add(VocePerTe("impostazioni", Icone.Sole, Testi.t(Chiave.SCHEDA_IMPOSTAZIONI), Testi.t(Chiave.IMPOSTAZIONI_SOTTO)))
    }

    ContenutoPerTe(
        stazioni = stazioni,
        tratte = voceTratte,
        viaggio = viaggio,
        onVoce = { chiave ->
            when {
                chiave.startsWith("stazione:") -> preferite.firstOrNull { "stazione:" + it.codice == chiave }?.let(onApri)
                chiave.startsWith("tratta:") -> tratte.firstOrNull { "tratta:" + it.id == chiave }?.let(onApriTratta)
                chiave == "preferiti" -> onTreniPreferiti()
                chiave == "mese" -> onRiepilogo(false)
                chiave == "anno" -> onRiepilogo(true)
                chiave == "orari" -> onOrariSalvati()
                chiave == "abbonamento" -> onAbbonamento()
                chiave == "sveglia" -> onSveglia()
                chiave == "lavoro" -> onViaggiLavoro()
                chiave == "lavori" -> onLavori()
                chiave == "seguito" -> onSeguito(app.dati.trenoSeguito(adessoMs())?.numero)
                chiave == "mattino" -> onMattino()
                chiave == "puntualita" -> onPuntualita()
                chiave == "accessibilita" -> onAccessibilita()
                chiave == "cambio" -> onCambioOrario()
                chiave == "impostazioni" -> onImpostazioni()
            }
        },
        onAggiungiTratta = onAggiungiTratta,
        altro = {
            // Le funzioni che hanno ancora la loro scheda qui, finché non arrivano le schermate delle tavole.
            val adesso = adessoMs()
            if (app.dati.attiva(Funzione.ULTIMO) && tratte.isNotEmpty() && UltimoTreno.daMostrare(adesso)) {
                Sezione(Testi.t(Chiave.ULTIMO_TITOLO)) { SchedaUltimo(app, tratte.first()) }
            }
            if (app.dati.attiva(Funzione.CALENDARIO)) {
                Sezione(Testi.t(Chiave.CALENDARIO_TITOLO)) { SchedaCalendario(app, tratte.firstOrNull()?.da) }
            }
        },
    )
}

/** Oltre questi minuti a piedi non si scrive (la stazione è lontana da dove sei adesso). */
private const val MASSIMO_A_PIEDI = 45
