package it.miotreno.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Due classi pubbliche con lo stesso nome in pacchetti diversi: su iPhone una delle due diventa «Nome_» e le schermate che la usano non si compilano.
 * Lo si scopre qui, in un minuto, invece che in mezz'ora di compilazione per iPhone.
 */
class NomiPerSwiftTest {
    /** Quelle di sempre: Swift usa solo quella di [it.miotreno.core.modello]. */
    private val note = setOf("Fermata")
    private val dichiara = Regex("""^(?:(?:public|data|enum|sealed|abstract|open|fun|value|expect|actual) )*(?:class|interface|object) (\w+)""")

    @Test
    fun nessunDoppione() {
        val radice = listOf("src", "shared/src").map(::File).firstOrNull { File(it, "commonMain").isDirectory } ?: return
        val dove = HashMap<String, MutableSet<String>>()
        for (parte in listOf("commonMain", "appleMain")) File(radice, "$parte/kotlin").walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            f.forEachLine { riga -> dichiara.find(riga)?.let { dove.getOrPut(it.groupValues[1]) { sortedSetOf() }.add(f.parentFile.name) } }
        }
        val doppi = dove.filter { (nome, pacchetti) -> pacchetti.size > 1 && nome !in note }
        assertTrue(doppi.isEmpty(), "Stesso nome in due pacchetti: $doppi")
    }
}
