package it.miotreno.core.schermate

import it.miotreno.core.fonti.GuastoRfi
import it.miotreno.core.fonti.InterpreteAccessibilita
import it.miotreno.core.fonti.SchedaAccessibilita
import it.miotreno.core.fonti.ViaggiaTreno
import it.miotreno.core.modello.Stazione
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.Tratta

// «Accessibilità e Sala Blu», uguale su Android e iPhone.

/** Una stazione nei chip: [guasto] accende il pallino arancione; null se RFI non ha risposto e non si sa. */
data class StazioneAccessibile(val nome: String, val guasto: Boolean?)

/** Un avviso della tavola: «Ascensore per i binari 7 e 8 fermo». */
data class AvvisoAscensore(val titolo: String, val testo: String)

/** Come sta un modo di arrivare ai binari. */
enum class StatoAccesso { SI, NO, IN_PARTE }

/** Una riga di «Come si arriva ai binari». */
data class RigaAccesso(val nome: String, val valore: String, val stato: StatoAccesso)

object Accessibilita {
    /** Le stazioni preferite e quelle delle tratte, al massimo sei; le altre ferrovie non sono fra quelle di RFI. */
    fun stazioni(preferite: List<Stazione>, tratte: List<Tratta>): List<Stazione> =
        (preferite + tratte.flatMap { listOf(it.da, it.a) }).distinctBy { it.codice }.filter { ViaggiaTreno.conosce(it.codice) }.take(6)

    fun chip(stazioni: List<Stazione>, guasti: List<GuastoRfi>?): List<StazioneAccessibile> =
        nomiCorti(stazioni).zip(stazioni) { nome, s -> StazioneAccessibile(nome, guasti?.let { InterpreteAccessibilita.di(it, s.nome).isNotEmpty() }) }

    fun guastiDi(guasti: List<GuastoRfi>, s: Stazione): List<GuastoRfi> = InterpreteAccessibilita.di(guasti, s.nome)

    fun pagina(s: Stazione): String? = InterpreteAccessibilita.indirizzo(s.nome)

    /** «Ostiense», «Tiburtina» per le stazioni della stessa città, come nei chip della tavola. */
    private fun nomiCorti(stazioni: List<Stazione>): List<String> {
        val nomi = stazioni.map { it.nomeBello }
        val citta = nomi.map { it.substringBefore(' ') }.distinct()
        return if (citta.size == 1 && nomi.all { ' ' in it }) nomi.map { it.substringAfter(' ') } else nomi
    }

    private fun elenco(binari: List<String>): String =
        if (binari.size <= 1) binari.joinToString() else Testi.t(Chiave.ELENCO_E, binari.dropLast(1).joinToString(", "), binari.last())

    /** Gli avvisi della tavola dai guasti di RFI. */
    fun avvisi(guasti: List<GuastoRfi>): List<AvvisoAscensore> = guasti.map { g ->
        val titolo = when {
            g.tipo.equals("ascensore", ignoreCase = true) && g.binari.size == 1 -> Testi.t(Chiave.ASCENSORE_FERMO_UNO, g.binari.first())
            g.tipo.equals("ascensore", ignoreCase = true) -> Testi.t(Chiave.ASCENSORE_FERMO, elenco(g.binari))
            else -> Testi.t(Chiave.ACCESSO_FERMO, elenco(g.binari))
        }
        val p = g.fino.split('/').mapNotNull { it.toIntOrNull() }
        val quando = if (p.size == 3) Formati.giornoEsteso(OraRoma.aEpoch(p[2], p[1], p[0], 12, 0), conAnno = false) else g.fino
        AvvisoAscensore(titolo, Testi.t(Chiave.RIPARAZIONE_ENTRO, quando))
    }

    /** Le righe di «Come si arriva ai binari» dalla scheda di RFI e dai guasti di adesso; [guasti] null: non si sa come stanno gli ascensori. */
    fun righe(s: SchedaAccessibilita, guasti: List<GuastoRfi>?): List<RigaAccesso> {
        val si = Testi.t(Chiave.VALORE_SI)
        val no = Testi.t(Chiave.VALORE_NO)
        fun riga(chiave: Chiave, binari: List<String>) =
            RigaAccesso(Testi.t(chiave), if (binari.isEmpty()) no else si, if (binari.isEmpty()) StatoAccesso.NO else StatoAccesso.SI)
        val fermi = guasti.orEmpty().flatMap { it.binari }.toSet()
        val ascensore = if (guasti == null && s.ascensore.isNotEmpty()) {
            RigaAccesso(Testi.t(Chiave.PERCORSO_ASCENSORE), Testi.t(Chiave.DA_VERIFICARE), StatoAccesso.IN_PARTE)
        } else if (s.ascensore.any { it in fermi }) {
            RigaAccesso(Testi.t(Chiave.PERCORSO_ASCENSORE), Testi.t(Chiave.IN_PARTE_FERMO), StatoAccesso.IN_PARTE)
        } else {
            riga(Chiave.PERCORSO_ASCENSORE, s.ascensore)
        }
        return listOfNotNull(
            riga(Chiave.PERCORSO_SENZA_GRADINI, s.senzaBarriere),
            ascensore,
            riga(Chiave.PERCORSO_TATTILE, s.tattile),
            riga(Chiave.MARCIAPIEDE_ALTO, s.marciapiede),
            s.salaBlu?.let { RigaAccesso(Testi.t(Chiave.SALA_BLU_RIFERIMENTO), it, StatoAccesso.SI) },
        )
    }
}
