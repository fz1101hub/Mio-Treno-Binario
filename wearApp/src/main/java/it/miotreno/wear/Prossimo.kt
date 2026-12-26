package it.miotreno.wear

import it.miotreno.core.schermate.GravitaRitardo
import it.miotreno.core.schermate.PaginaPolso
import it.miotreno.core.schermate.Polso
import it.miotreno.core.tempo.adessoMs
import it.miotreno.core.testi.Lingua
import it.miotreno.core.testi.Testi
import java.util.Locale

/** I prossimi treni della prima tratta nel verso del momento (o della stazione): li usano tile e complicazione. */
suspend fun prossimiAlPolso(app: MioTrenoWear, quanti: Int): PaginaPolso {
    Testi.lingua = Lingua.daCodice(Locale.getDefault().language)
    Testi.unisciNumeri = true
    val tratta = app.dati.tratte().firstOrNull()?.versoDelMomento(adessoMs(), app.dati.ritornoDalle13)
    if (tratta != null) app.dalTelefono(tratta, quanti)?.let { return Polso.pagina(tratta, it) }
    return Polso.carica(
        app.leFrecce, app.viaggiaTreno,
        tratta = tratta,
        stazione = app.dati.ultimaStazione ?: app.dati.stazioniPreferite().firstOrNull(),
        quanti = quanti,
    )
}

/** Colore ARGB del ritardo: verde, arancione fino a 9 minuti, rosso oltre o se soppresso. */
val GravitaRitardo.argb: Int
    get() = when (this) {
        GravitaRitardo.MOLTO -> 0xFFFFB4AB.toInt()
        GravitaRitardo.POCO -> 0xFFFFB86B.toInt()
        GravitaRitardo.IN_ORARIO -> 0xFF7EE2B0.toInt()
        GravitaRitardo.NON_SI_SA -> 0xFFB9C9C1.toInt()
    }
