package it.miotreno.core.schermate

import it.miotreno.core.agenda.Agenda
import it.miotreno.core.agenda.ViaggioInProgramma
import it.miotreno.core.fonti.Sciopero
import it.miotreno.core.modello.NomiTreni
import it.miotreno.core.modello.Stazione
import it.miotreno.core.sveglia.FasciaGarantita
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.testi.TestoRitardo
import it.miotreno.core.tratte.Tratta

// «Viaggi in programma», uguale su Android e iPhone.

data class RigaAgenda(
    val id: String,
    val parte: String,
    val arriva: String,
    val treno: String,
    val tratta: String,
    /** «Promemoria 1 ora prima», «Nessun promemoria». */
    val promemoria: String,
    val minuti: Int,
    /** Il numero, se il treno è di oggi: si può aprire dal vivo. */
    val numeroOggi: Int?,
)

data class GruppoAgenda(
    /** «Venerdì 4 dicembre». */
    val giorno: String,
    val scioperoTitolo: String?,
    val scioperoTesto: String?,
    val viaggi: List<RigaAgenda>,
)

object SchedaAgenda {
    fun gruppi(viaggi: List<ViaggioInProgramma>, scioperi: List<Sciopero>, ricordaScioperi: Boolean, adessoMs: Long): List<GruppoAgenda> =
        viaggi.filter { it.arrivoMs > adessoMs }.sortedBy { it.partenzaMs }.groupBy { OraRoma.mezzanotte(it.partenzaMs) }.map { (_, delGiorno) ->
            val primo = delGiorno.first()
            val (v, s) = delGiorno.firstNotNullOfOrNull { v -> sciopero(v, scioperi)?.let { v to it } } ?: (null to null)
            GruppoAgenda(
                giorno = Formati.giornoEsteso(primo.partenzaMs, conAnno = false).replaceFirstChar { it.uppercase() },
                scioperoTitolo = s?.let { titolo(it) },
                scioperoTesto = if (v == null || s == null) null else testo(v, s, ricordaScioperi, adessoMs),
                viaggi = delGiorno.map { riga(it, adessoMs) },
            )
        }

    private fun riga(v: ViaggioInProgramma, adessoMs: Long) = RigaAgenda(
        id = v.id, parte = OraRoma.oraMinuti(v.partenzaMs), arriva = if (v.arrivoNoto) OraRoma.oraMinuti(v.arrivoMs) else "", treno = v.treno,
        tratta = listOf(v.da, v.a).filter { it.isNotEmpty() }.joinToString(" → "), promemoria = promemoria(v.promemoria), minuti = v.promemoria,
        numeroOggi = v.numero.takeIf { OraRoma.stessoGiorno(v.partenzaMs, adessoMs) || !Agenda.futuro(v.partenzaMs, adessoMs) },
    )

    /** «Promemoria 1 ora prima». */
    fun promemoria(minuti: Int): String = when {
        minuti <= 0 -> Testi.t(Chiave.AGENDA_SENZA_PROMEMORIA)
        minuti == 60 -> Testi.t(Chiave.AGENDA_PROMEMORIA_ORA)
        minuti % 60 == 0 -> Testi.t(Chiave.AGENDA_PROMEMORIA_ORE, (minuti / 60).toString())
        else -> Testi.t(Chiave.AGENDA_PROMEMORIA_MINUTI, minuti.toString())
    }

    /** Lo sciopero che tocca il viaggio, dall'inizio alla fine. */
    private fun sciopero(v: ViaggioInProgramma, scioperi: List<Sciopero>): Sciopero? {
        val tratta = Tratta("agenda", Stazione("", v.da), Stazione("", v.a))
        return scioperi.firstOrNull { s -> s.tocca(v.partenzaMs, v.arrivoMs) && Avvisi.toccaLeTratte(s, listOf(tratta)) }
    }

    /** «Sciopero dalle 21 di giovedì alle 21 di venerdì». */
    private fun titolo(s: Sciopero): String {
        val inizio = s.inizioMs
        val fine = s.fineMs
        if (inizio == null || fine == null || fine <= inizio || s.senzaOre) return s.titolo
        fun ora(ms: Long) = OraRoma.daEpoch(ms).let { if (it.minuto == 0) it.ora.toString() else OraRoma.oraMinuti(ms) }
        fun giorno(ms: Long) = Formati.nomeGiorno(OraRoma.daEpoch(ms).giornoSettimana)
        return Testi.t(Chiave.AGENDA_SCIOPERO, ora(inizio), giorno(inizio), ora(fine), giorno(fine))
    }

    private fun testo(v: ViaggioInProgramma, s: Sciopero, ricorda: Boolean, adessoMs: Long): String {
        val regionale = (v.sigla.uppercase().isEmpty() || FasciaGarantita.regionale(v.sigla.uppercase()))
        val base = if (regionale) Testi.t(Chiave.AGENDA_SCIOPERO_REGIONALE) else Testi.t(Chiave.AGENDA_SCIOPERO_FRECCE, v.treno)
        val quando = if (ricorda) Avvisi.quandoPromemoria(s, adessoMs) else null
        return if (quando == null) base else base + " " + Testi.t(Chiave.AGENDA_SCIOPERO_RICORDO, Formati.nomeGiorno(OraRoma.daEpoch(quando).giornoSettimana))
    }

    /** «Trovato: Frecciarossa 9530, venerdì 4 dicembre, 8:10 → 9:46». */
    fun trovato(v: ViaggioInProgramma): String {
        val treno = "${NomiTreni.lungo(v.sigla)} ${v.numero}".trim()
        val giorno = Formati.giornoEsteso(v.partenzaMs, conAnno = false)
        val parte = OraRoma.oraMinuti(v.partenzaMs)
        return if (v.arrivoNoto) Testi.t(Chiave.AGENDA_TROVATO, treno, giorno, parte, OraRoma.oraMinuti(v.arrivoMs)) else Testi.t(Chiave.AGENDA_TROVATO_PARTENZA, treno, giorno, parte)
    }

    /** La riga in Per te: «2 viaggi · il prossimo venerdì 4 dicembre». */
    fun sotto(viaggi: List<ViaggioInProgramma>, adessoMs: Long): String {
        val futuri = viaggi.filter { it.arrivoMs > adessoMs }.sortedBy { it.partenzaMs }
        val primo = futuri.firstOrNull() ?: return Testi.t(Chiave.AGENDA_NESSUNO_BREVE)
        val giorno = Formati.giornoEsteso(primo.partenzaMs, conAnno = false)
        return if (futuri.size == 1) Testi.t(Chiave.AGENDA_UN_VIAGGIO, giorno) else Testi.t(Chiave.AGENDA_VIAGGI, futuri.size.toString(), giorno)
    }

    /** Il promemoria: «FR 9530 alle 8:10», «Roma Termini → Firenze S.M.N.». */
    fun notificaTitolo(v: ViaggioInProgramma): String = Testi.t(Chiave.AGENDA_NOTIFICA, v.treno, OraRoma.oraMinuti(v.partenzaMs))

    /** Con il ritardo e il binario se si sanno già: «Roma Termini → Firenze S.M.N. · +5′ · bin. 8». */
    fun notificaTesto(v: ViaggioInProgramma, ritardo: Int?, binario: String?): String = listOfNotNull(
        listOf(v.da, v.a).filter { it.isNotEmpty() }.joinToString(" → ").ifEmpty { null },
        ritardo?.let(TestoRitardo::breve), binario?.let { Testi.t(Chiave.BINARIO, it) },
    ).joinToString(" · ")
}
