package it.miotreno.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.Saver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * Come LaunchedEffect, ma solo con la schermata davvero visibile: con l'app in background (o lo schermo spento) si ferma,
 * e al ritorno riparte subito con i dati di adesso. Per le schermate che si aggiornano da sole.
 */
@Composable
fun MentreSiVede(vararg chiavi: Any?, blocco: suspend CoroutineScope.() -> Unit) {
    val ciclo = LocalLifecycleOwner.current
    LaunchedEffect(ciclo, *chiavi) { ciclo.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED, blocco) }
}

/** Ricorda un valore anche quando Android ricrea la schermata: telefono girato, tema cambiato, app chiusa in background. */
fun <T : Any> ricordo(formato: KSerializer<T>): Saver<T?, String> = Saver(
    save = { valore -> valore?.let { Json.encodeToString(formato, it) } },
    restore = { testo -> runCatching { Json.decodeFromString(formato, testo) }.getOrNull() },
)
