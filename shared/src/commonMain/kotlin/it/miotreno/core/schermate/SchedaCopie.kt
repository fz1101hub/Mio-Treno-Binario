package it.miotreno.core.schermate

import it.miotreno.core.dati.DatiUtente
import it.miotreno.core.sincro.CopiaSicurezza
import it.miotreno.core.sincro.EsitoUnione
import it.miotreno.core.sincro.TipoCopia
import it.miotreno.core.tempo.OraRoma
import it.miotreno.core.testi.Chiave
import it.miotreno.core.testi.Formati
import it.miotreno.core.testi.Testi

// «Copie di sicurezza» e «Allinea», uguali su Android e iPhone.

/** «Oggi, mercoledì 2 dicembre · alle 7:00 · 6 tratte, 9 preferiti». */
data class RigaCopia(val id: String, val nome: String, val nota: String)

object SchedaCopie {
    fun righe(copie: List<CopiaSicurezza>, adessoMs: Long): List<RigaCopia> = copie.map { c ->
        val giorno = Formati.giornoEsteso(c.quandoMs, conAnno = false)
        val ora = OraRoma.oraMinuti(c.quandoMs)
        val contenuto = contenuto(c)
        when (c.tipo) {
            TipoCopia.GIORNO -> RigaCopia(
                c.id,
                if (OraRoma.stessoGiorno(c.quandoMs, adessoMs)) "${Testi.t(Chiave.OGGI)}, $giorno" else giorno.replaceFirstChar { it.uppercase() },
                "${Testi.t(Chiave.COPIA_ALLE, ora)} · $contenuto",
            )
            else -> RigaCopia(
                c.id,
                Testi.t(
                    when (c.tipo) {
                        TipoCopia.PRIMA_CODICE -> Chiave.COPIA_PRIMA_CODICE
                        TipoCopia.PRIMA_FILE -> Chiave.COPIA_PRIMA_FILE
                        else -> Chiave.COPIA_PRIMA_RIPRISTINO
                    },
                ),
                "$giorno, $ora · $contenuto",
            )
        }
    }

    private fun contenuto(c: CopiaSicurezza): String {
        val tratte = c.stato.chiavi(DatiUtente.TRATTA).size
        val preferiti = c.stato.chiavi(DatiUtente.STAZIONE).size + c.stato.chiavi(DatiUtente.TRENO_PREFERITO).size
        return (if (tratte == 1) Testi.t(Chiave.COPIA_TRATTA) else Testi.t(Chiave.COPIA_TRATTE, tratte.toString())) + ", " +
            if (preferiti == 1) Testi.t(Chiave.COPIA_PREFERITO) else Testi.t(Chiave.COPIA_PREFERITI, preferiti.toString())
    }

    /** «Ripristinata la copia: Martedì 1 dicembre». */
    fun ripristinata(riga: RigaCopia): String = Testi.t(Chiave.COPIA_RIPRISTINATA, riga.nome)

    fun esito(e: EsitoUnione, daCodice: Boolean): String = Testi.t(
        when (e) {
            EsitoUnione.UNITI -> Chiave.DATI_UNITI
            EsitoUnione.UGUALI -> Chiave.DATI_GIA_UGUALI
            EsitoUnione.NON_VALIDO -> if (daCodice) Chiave.CODICE_NON_VALIDO else Chiave.FILE_NON_VALIDO
        },
    )

    /** «Contiene preferiti, stazioni, tratte, abbonamenti e preferenze · 2,1 KB.» */
    fun contieneCodice(byte: Int): String {
        val decimi = maxOf(1, (byte + 51) / 102)
        val virgola = if (Testi.lingua.codice == "en") "." else ","
        return Testi.t(Chiave.CODICE_CONTIENE, "${decimi / 10}$virgola${decimi % 10} KB")
    }
}
