package it.miotreno.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import it.miotreno.app.app

/** Che cosa chiedere alla app di mappe. */
enum class Percorso { ARRIVA_A, PARTI_DA, CERCA }

/**
 * Apre le mappe secondo «Come arrivo in stazione» (Impostazioni): Google Maps con bus e metro, oppure la app di
 * mappe che sceglie Android (un indirizzo geo:, che ogni app di mappe capisce).
 */
fun apriMappe(contesto: Context, luogo: String, percorso: Percorso) {
    val dove = Uri.encode(luogo)
    val uri = if (contesto.app.locali.googleMaps) {
        when (percorso) {
            Percorso.ARRIVA_A -> Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$dove&travelmode=transit")
            Percorso.PARTI_DA -> Uri.parse("https://www.google.com/maps/dir/?api=1&origin=$dove&travelmode=transit")
            Percorso.CERCA -> Uri.parse("https://www.google.com/maps/search/?api=1&query=$dove")
        }
    } else {
        Uri.parse("geo:0,0?q=$dove")
    }
    val intento = Intent(Intent.ACTION_VIEW, uri)
    runCatching {
        contesto.startActivity(if (contesto.app.locali.googleMaps) intento else Intent.createChooser(intento, null))
    }
}
