package it.miotreno.core.schermate

import it.miotreno.core.citta.PortaAPorta
import it.miotreno.core.citta.RischioStrada
import it.miotreno.core.citta.TrattoUrbano
import it.miotreno.core.fonti.LeFrecce
import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Andamento
import it.miotreno.core.modello.NomiStazioni
import it.miotreno.core.puntualita.StatistichePuntualita
import it.miotreno.core.risultati.Risultati
import it.miotreno.core.risultati.SoluzioneViva
import it.miotreno.core.risultati.StatoCoincidenza
import it.miotreno.core.seguito.TrattoSeguente
import it.miotreno.core.stima.Stima
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.AltroTreno
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

// Il viaggio con cambio, uguale su Android e iPhone.

/** Il riquadro tra due treni, con l'alternativa se la coincidenza è a rischio o persa. */
data class CambioViaggio(val fascia: FasciaCambio, val seLaPerdi: String?)

data class SchedaViaggio(
    val titolo: String,
    val sottotitolo: String,
    val tratti: List<TrattoScheda>,
    /** Il cambio tra il treno i e il treno i + 1. */
    val cambi: List<CambioViaggio>,
    /** «Porta a porta»: la strada fino alla stazione e quella dopo il treno. */
    val urbano: StradaUrbana? = null,
)

/** Il viaggio con i dati di adesso; [alternative]: per ogni cambio a rischio, il primo treno dopo. */
data class ViaggioScaricato(
    val viva: SoluzioneViva,
    val andamenti: List<Andamento?>,
    val alternative: Map<Int, Soluzione>,
    val co2: String?,
    /** Un mezzo in ritardo fa rischiare il treno: che cosa si può fare. */
    val rischio: RischioStrada? = null,
)

object ViaggioConCambio {
    private const val FATTORE_PERCORSO = 1.2
    private const val CO2_TRENO_KM = 0.03
    private const val CO2_AUTO_KM = 0.16

    /** Senza dati: solo l'orario. */
    fun soloOrario(s: Soluzione): SoluzioneViva = SoluzioneViva(s, s.tratte.map { Risultati.tratto(it, null, false, null) }, emptyList())

    @Throws(Exception::class)
    suspend fun scarica(leFrecce: LeFrecce, viaggiaTreno: ViaggiaTreno, statistiche: StatistichePuntualita?, s: Soluzione): ViaggioScaricato? {
        val trovati = s.tratte.map { t -> if (t.numero == null) null else provaONull { viaggiaTreno.andamentoDellaTappa(t) } }
        // Da seguire e da guardare fuori: solo le corse di quel giorno.
        val andamenti = trovati.mapIndexed { i, a -> a?.takeIf { ViaggiaTreno.diQuestaCorsa(it, s.tratte[i]) } }
        val oggi = adessoMs()
        val tratti = s.tratte.mapIndexed { i, t -> Risultati.tratto(t, trovati[i], andamenti[i] != null, statistiche) }
        val senzaMezzi = Risultati.conRitardo(SoluzioneViva(s, tratti, Risultati.coincidenze(s, tratti)))
        val strada = provaONull { PortaAPorta.viva(senzaMezzi.soluzione, oggi) }
        val v = if (strada == null) senzaMezzi else senzaMezzi.copy(soluzione = strada.soluzione)
        val co2 = if (tratti.isEmpty()) null else provaONull {
            val pa = tratti.first().codicePartenza?.let { viaggiaTreno.posizioneStazione(it) }
            val pb = tratti.last().codiceArrivo?.let { viaggiaTreno.posizioneStazione(it) }
            if (pa == null || pb == null) null else {
                val km = Stima.distanzaKm(pa, pb) * FATTORE_PERCORSO
                Testi.t(Chiave.CO2_BREVE, (km * CO2_TRENO_KM).roundToInt().toString(), (km * CO2_AUTO_KM).roundToInt().toString())
            }
        }
        // «Se la perdi»: il primo treno su cui si può salire dopo quello del cambio, dalla stazione del cambio alla destinazione.
        val alternative = mutableMapOf<Int, Soluzione>()
        v.coincidenze.forEachIndexed { i, c ->
            if (c.stato == StatoCoincidenza.RISCHIO || c.stato == StatoCoincidenza.PERSA) {
                // Dopo quello perso, e dopo che si è arrivati davvero, con il tempo per cambiare.
                val arrivo = s.tratte[i].arrivoMs + (v.tratti[i].ritardoArrivo ?: 0) * 60_000L
                val dopo = maxOf(s.tratte[i + 1].partenzaMs + 60_000L, arrivo + c.servono * 60_000L)
                provaONull {
                    val idDa = leFrecce.cercaLocalita(c.stazione).firstOrNull()?.id
                    val idA = leFrecce.cercaLocalita(s.tratte.last().destinazione).firstOrNull()?.id
                    if (idDa == null || idA == null) null
                    else leFrecce.soluzioni(idDa, idA, dopo).firstOrNull { it.partenzaMs >= dopo && AltroTreno.vale(listOf(s.tratte[i + 1]), it.tratte) }
                }?.let { alternative[i] = it }
            }
        }
        return ViaggioScaricato(v, andamenti, alternative, co2, strada?.rischio)
    }

    fun scheda(v: SoluzioneViva, alternative: Map<Int, Soluzione>, co2: String?, bici: Boolean, adessoMs: Long): SchedaViaggio {
        val s = v.soluzione
        val tratti = schedaDa(v, false, bici).tratti
        val giorno = if (OraRoma.stessoGiorno(s.partenzaMs, adessoMs)) Testi.t(Chiave.OGGI) else OraRoma.data(s.partenzaMs)
        return SchedaViaggio(
            titolo = "${nomePorta(s.origine, s.prima)} → ${nomePorta(s.destinazione, s.dopo.ifEmpty { if (s.tratte.isEmpty()) s.prima else emptyList() })}",
            sottotitolo = listOfNotNull(
                giorno, Formati.durata(s.durataMinuti), if (s.tratte.isEmpty()) cambiInCitta(s) else PassandoPer.cambi(s, Formati.cambi(s.cambi)), co2,
                if ((s.prima + s.dopo).any { it.fonte != null }) Testi.t(Chiave.AGGIORNATO_ALLE, OraRoma.oraMinuti(adessoMs)) else null,
            ).joinToString(" · "),
            tratti = tratti.mapIndexed { i, t ->
                val solito = v.tratti[i].statistichePartenza?.diSolitoAlBinario?.breve.takeIf { t.binarioDa == null && !t.soppresso }
                t.copy(cambio = null, nota = listOfNotNull(t.nota, solito).joinToString(" · ").ifEmpty { null })
            },
            urbano = SchedaUrbana.strada(s, adessoMs),
            cambi = tratti.drop(1).mapIndexed { i, t ->
                CambioViaggio(
                    t.cambio ?: FasciaCambio(StatoCoincidenza.ORARIO, Testi.t(Chiave.CAMBIO_A, NomiStazioni.bello(s.tratte[i].destinazione)), "", null),
                    alternative[i]?.let { alt -> AltroTreno.seLaPerdi(s.tratte[i], s.tratte[i + 1], s.sosta == i + 1, alt) },
                )
            },
        )
    }

    /** Il viaggio con l'altra strada fino alla stazione, quando un mezzo in ritardo fa rischiare il treno. */
    fun conStrada(s: Soluzione, altra: List<TrattoUrbano>): Soluzione {
        val parte = altra.first().partenzaMs
        return s.copy(prima = altra, partenzaMs = parte, partenza = OraRoma.oraMinuti(parte), durata = Formati.durata(((s.arrivoMs - parte) / 60_000L).toInt()))
    }

    /** Un indirizzo resta com'è scritto; una stazione prende il nome bello. */
    private fun nomePorta(nome: String, strada: List<TrattoUrbano>): String = if (strada.isEmpty()) NomiStazioni.bello(nome) else nome

    fun testoCondivisione(s: Soluzione): String {
        val ultima = s.tratte.lastOrNull() ?: return Testi.t(Chiave.PIANO_MESSAGGIO, SchedaUrbana.mezzi(s.prima), s.arrivo)
        // Con «Porta a porta» si dice la stazione, mai l'indirizzo.
        val arrivo = if (s.dopo.isEmpty()) s.arrivo to s.destinazione else ultima.arrivo to ultima.destinazione
        return Testi.t(Chiave.TESTO_CONDIVISIONE, ultima.nomeTreno, arrivo.first, NomiStazioni.bello(arrivo.second), (ultima.numero ?: 0).toString())
    }

    /** Si segue il primo treno ([primo]); sceso al cambio, l'app passa da sola a quello dopo. */
    fun richiesta(v: SoluzioneViva, primo: Andamento): RichiestaSegui {
        val s = v.soluzione
        val tratti = v.tratti
        return RichiestaSegui(
            titolo = Testi.t(Chiave.SEGUI_IL_VIAGGIO),
            sottotitolo = "${NomiStazioni.bello(s.origine)} ${s.partenza} → ${NomiStazioni.bello(s.destinazione)} ${s.arrivo}",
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

    /** «Regionale veloce 2029»: il primo treno di una soluzione, per esteso. */
    private fun nomeTreno(s: Soluzione): String {
        val t = s.tratte.firstOrNull() ?: return ""
        val nome = t.categoria.ifBlank { t.sigla }
        return if (t.numero != null) "$nome ${t.numero}" else nome
    }

    private suspend fun <T> provaONull(blocco: suspend () -> T?): T? = try {
        blocco()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
