package es.libretres.testing

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Respuestas reales de la API guardadas en `src/test/resources/api`.
 *
 * Son una foto de un momento: sirven para comprobar que el modelo **traduce** lo que
 * la API publica, no para fijar títulos ni identificadores concretos. Los tests que
 * las usan afirman propiedades ("todo recorte publicado se sabe pintar"), así que
 * refrescar las capturas no los rompe.
 */
object ApiFixtures {
    private val candidates = listOf(
        "src/test/resources/api",
        "app/src/test/resources/api",
        "../app/src/test/resources/api",
    )

    private val directory: File by lazy {
        candidates.map(::File).firstOrNull { it.isDirectory }
            ?: error("no encuentro las capturas de la API; sin ellas los tests no comprueban nada")
    }

    fun names(): List<String> = directory.listFiles { file: File -> file.name.endsWith(".json") }
        ?.map { it.name }
        ?.sorted()
        ?: emptyList()

    fun text(name: String): String = File(directory, name).readText()

    /** `null` si la respuesta no es un objeto (por ejemplo, una lista de canales). */
    fun json(name: String): JsonObject? = Json.parseToJsonElement(text(name)) as? JsonObject

    fun pages(): List<String> = names().filter { json(it)?.get("pageType") != null }

    fun rows(): List<String> = names().filter { text(it).contains("\"itemRows\"") }

    /** Una fila pide ocultar el texto de sus tarjetas (`useHideTextRow`). */
    fun rowHidesText(name: String): Boolean = HidesText.find(text(name)) != null

    private val HidesText = Regex("\"useHideTextRow\"\\s*:\\s*true")
}

fun JsonObject?.string(key: String): String? =
    (this?.get(key) as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

fun JsonArray.strings(): List<String> =
    mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { text -> text.isNotBlank() } }
