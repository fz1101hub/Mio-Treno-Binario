package it.miotreno.app

import it.miotreno.core.fonti.Soluzione
import it.miotreno.core.gita.TrenoInsieme
import it.miotreno.core.linee.Linee
import it.miotreno.core.orario.Orario
import it.miotreno.core.schermate.ConsiglioPosto
import it.miotreno.core.schermate.ConsiglioUscita
import it.miotreno.core.schermate.PaginaFinestrino
import it.miotreno.core.schermate.PaginaInsieme
import it.miotreno.core.schermate.PaginaItalia
import it.miotreno.core.schermate.RigaFinestrino
import it.miotreno.core.schermate.RigaInsieme
import it.miotreno.core.schermate.SchedaItalia
import it.miotreno.core.schermate.TipoRigaFinestrino
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Testi
import it.miotreno.core.tratte.CalcoloSulTelefono
import it.miotreno.core.tratte.ProssimiTreni
import it.miotreno.core.viaggi.Viaggio
import kotlinx.coroutines.runBlocking
import java.io.File

/** I dati finti delle schermate «Dal finestrino», «Stesso treno» e «La tua Italia in treno». */
internal object CampioniFinestrino {
    val posto = ConsiglioPosto(true, "Siediti a destra", "Lago Trasimeno, Monte Amiata. Da quella parte però batte il sole.", "A sinistra: il sole sta a destra per 45 min")
    val uscita = ConsiglioUscita("Sali in testa", "A Foligno ti trovi davanti all'uscita, come hai segnato tu")

    private fun riga(ora: String, titolo: String, sotto: String, tipo: TipoRigaFinestrino, spicca: Boolean = false) = RigaFinestrino(ora, titolo, sotto, tipo, spicca, 0L, 0L)

    val pagina get() = PaginaFinestrino(
        "Regionale 7513", "Terontola-Cortona → Foligno", posto,
        listOf(
            riga("11:46", "Lago Trasimeno", "a destra, per 5 min", TipoRigaFinestrino.ACQUA, true),
            riga("11:58", "Galleria di 1,2 km", "1 min al buio", TipoRigaFinestrino.GALLERIA),
            riga("12:14", "Cattedrale di San Lorenzo", "chiesa · a destra, per 4 min", TipoRigaFinestrino.LUOGO),
            riga("12:31", "Assisi", "borgo in alto · a sinistra, per 4 min", TipoRigaFinestrino.LUOGO, true),
            riga("12:33", "Monte Subasio", "montagna · a sinistra, per 3 min", TipoRigaFinestrino.MONTE),
            riga("12:47", "Spello", "borgo in alto · a sinistra, per 1 min", TipoRigaFinestrino.LUOGO),
        ),
        listOf(Testi.t(Chiave.VERSO_DI_MARCIA), Testi.t(Chiave.FINESTRINO_FONTI)), uscita,
    )

    private val vuota = Soluzione("", "", 0L, 0L, "", "", "", emptyList(), null, "")
    private fun insieme(nome: String, mia: String, altra: String, arrivo: String, quanto: String) = RigaInsieme(TrenoInsieme(nome, vuota, vuota, null, null, 0L, 0L), nome, mia, altra, arrivo, "insieme $quanto", nome)

    val stessoTreno get() = PaginaInsieme(
        "3 treni insieme", "arrivo",
        listOf(
            insieme("Regionale veloce 4096", "Tu: 8:02 da Roma Termini", "Orvieto: sale alle 9:18", "11:43", "2h 25m"),
            insieme("Frecciarossa 9416", "Tu: 9:50 da Roma Termini", "Orvieto: Regionale 18752 alle 9:21, sale a Arezzo", "11:41", "36 min"),
            insieme("Intercity 586", "Tu: 11:26 da Roma Termini", "Orvieto: sale alle 12:24", "14:20", "1h 56m"),
        ),
        null, Testi.t(Chiave.INSIEME_NOTA),
    )

    /** La mappa vera, con le linee dell'app e qualche viaggio finto; null se le linee non ci sono. */
    fun italia(): PaginaItalia? {
        val l = listOf("src/main/assets/orario/linee.bin", "androidApp/src/main/assets/orario/linee.bin").map(::File).firstOrNull { it.exists() }?.let { Linee.leggi(it.readBytes()) } ?: return null
        val prima = ProssimiTreni.calcolo
        ProssimiTreni.calcolo = object : CalcoloSulTelefono {
            override val linee = l
            override val orario: Orario? = null
            override fun soluzioni(da: String, a: String, partenzaMs: Long): List<Soluzione> = emptyList()
        }
        try {
            fun v(id: String, sigla: String, vararg fermate: String) = Viaggio(
                id, "$sigla 1", sigla, "", "", OraRoma.aEpoch(2026, 5, 4, 8, 0), 0, false, arrivoMs = OraRoma.aEpoch(2026, 5, 4, 9, 30), fermate = fermate.toList(),
            )
            // Roma–Firenze–Bologna–Milano, Milano–Torino, Roma–Napoli, Bologna–Ancona, Roma–Orte.
            return runBlocking {
                SchedaItalia.pagina(
                    listOf(
                        v("1", "FR", "S08409", "S06421", "S05043", "S01700"), v("2", "RV", "S01700", "S00219"), v("3", "FR", "S08409", "S09218"), v("4", "IC", "S05043", "S07113"), v("5", "REG", "S08409", "S08217", "S08209"),
                    ),
                    2026,
                )
            }
        } finally {
            ProssimiTreni.calcolo = prima
        }
    }
}
