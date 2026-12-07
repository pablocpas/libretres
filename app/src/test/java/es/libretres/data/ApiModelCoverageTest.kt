package es.libretres.data

import es.libretres.domain.ContentKind
import es.libretres.domain.ImageCrop
import es.libretres.domain.PlaybackSourcePolicy
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Revisión del **modelo** contra los datos reales de la API.
 *
 * Los fallos que más duelen no han sido excepciones, sino valores que caían en un
 * "por defecto" silencioso: un tipo de fila que se pintaba como póster por
 * casualidad, un recorte de imagen que se ignoraba, un tipo de fuente que Media3 no
 * entendía, un campo con significado que nadie leía. Ninguno da error; todos se ven
 * como algo peor de lo que debería.
 *
 * Esta prueba recorre todas las respuestas guardadas en `src/test/resources/api` y
 * exige que **todo lo que la API publica esté representado en el modelo**: si
 * la API añade un tipo de fila, un recorte o un campo, esto falla y hay que
 * decidir qué hacer con él, en vez de degradarlo sin enterarse.
 */
class ApiModelCoverageTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val parser = AtresplayerJsonParser()

    /**
     * Gradle puede ejecutar los tests con el directorio del módulo o el de la raíz
     * como directorio de trabajo, así que se buscan las fixtures en los dos sitios.
     * Si no se encuentran, la prueba **falla**: un guardián vacío es peor que ninguno.
     */
    private val fixturesDir: File = listOf(
        "src/test/resources/api",
        "app/src/test/resources/api",
        "../app/src/test/resources/api",
    ).map(::File).firstOrNull { it.isDirectory }
        ?: error("no se encuentran las fixtures de la API; el test no comprobaría nada")

    private val fixtures: List<JsonObject> = fixturesDir
        .listFiles()
        .orEmpty()
        .filter { it.extension == "json" }
        .mapNotNull { file -> runCatching { json.parseToJsonElement(file.readText()) as? JsonObject }.getOrNull() }

    /**
     * Tipos de fila **declarados** en las portadas (`rows[]`). Ahí están todos los
     * que la API publica, aunque sus ítems se pidan aparte; son los que la app tiene
     * que saber presentar.
     */
    private fun declaredRowTypes(): Set<String> {
        val types = mutableSetOf<String>()
        fun walk(node: JsonObject) {
            (node["rows"] as? JsonArray)?.forEach { row ->
                (row as? JsonObject)?.get("type")?.toString()?.unquoted()?.let { types += it.uppercase() }
            }
            node.values.forEach { value ->
                when (value) {
                    is JsonObject -> walk(value)
                    is JsonArray -> value.forEach { (it as? JsonObject)?.let(::walk) }
                    else -> Unit
                }
            }
        }
        fixtures.forEach(::walk)
        return types
    }

    /** Todos los objetos con `itemRows` de las fixtures, con su tipo de fila. */
    private fun rows(): List<Pair<String?, List<JsonObject>>> {
        val found = mutableListOf<Pair<String?, List<JsonObject>>>()
        fun walk(node: JsonObject) {
            (node["itemRows"] as? JsonArray)?.let { items ->
                found += (node["type"]?.toString()?.trim('"')) to items.mapNotNull { it as? JsonObject }
            }
            node.values.forEach { value ->
                when (value) {
                    is JsonObject -> walk(value)
                    is JsonArray -> value.forEach { (it as? JsonObject)?.let(::walk) }
                    else -> Unit
                }
            }
        }
        fixtures.forEach(::walk)
        return found
    }

    private fun String?.unquoted(): String? = this?.trim('"')?.takeIf { it.isNotBlank() }

    /**
     * Campos que la API publica y que la app ignora **a propósito**. Si aparece uno
     * nuevo, el test falla: o se representa o se añade aquí con su motivo.
     */
    /**
     * Campos de **fila** (`rows[]`) que la app no representa. Aquí se colaron
     * `useHideTextRow` y `hideTitle`, que sí tienen significado: el primero decide
     * con el del ítem si se escribe el texto de la tarjeta, y el segundo si la fila
     * lleva rótulo. Por eso ahora también se vigilan.
     */
    private val rowFieldsIgnoredOnPurpose = setOf(
        // No se pintan pre-títulos de fila.
        "hidePretitle",
        // Marca de fila recomendada: el orden y los «Recomendados» de una categoría
        // se leen de `defaultSortType` y `hrefRecommended`.
        "recommended",
    )

    /**
     * Campos del **nivel de página** que la app no representa. Por aquí se colaba
     * `format` —el programa de un episodio—, `currentSeason` y `genres`, que sí
     * cambian lo que se ve en la ficha.
     */
    private val pageFieldsIgnoredOnPurpose = setOf(
        // Publicidad.
        "advGoogle",
        // Listas y enlaces a otras secciones: se llega a ellas por Explorar, por el
        // buscador o desde las filas de la propia ficha.
        "categories", "channels", "newsChannels", "search", "shorts", "menuU7Ds",
        "packages", "categoryLink", "genreLink", "linkClips", "linkLive", "linkNews",
        "linkPremium", "linkProgramming", "linkU7D", "linkVertical",
        "rowLive", "recommendedFormats", "continueWatching",
        // Metadatos de servidor, SEO y accesibilidad que no se pintan.
        "inverseOrder", "lastModifiedDate", "metricType", "transcodeProfiled",
        "seoTitle", "seoDescription", "officialSite", "rrss",
        "urlAudioDescription", "urlNextRecording", "startOver",
        // Marca de tráiler: no se ha visto ningún caso con valor en las capturas.
        "isTrailer",
        // La marca de descarga: no hay descargas en la app.
        "notDownloadable",
    )

    private val ignoredOnPurpose = setOf(
        // No hay descargas en la app.
        "notDownloadable",
        // Metadatos de emisión: la app no emite nada.
        "rightsBroadcast",
        // Solo lo publican las noticias, y las noticias no se abren en la app
        // (únicamente traen una URL web).
        "leadIn", "pretitle",
        // Textos, enlaces y formatos de imagen para las cáscaras de la app oficial.
        // Nuestros componentes no tienen ese hueco, y `fixedTextSmartTV` es
        // literalmente el texto de un error suyo.
        "buttonText", "captionText", "customTextSmartTV", "lowercaseText",
        "linkSmartTV", "fixedTextSmartTV", "imageFormat",
    )

    @Test
    fun `todo tipo de fila publicado se sabe pintar`() {
        val observed = declaredRowTypes() + rows().mapNotNull { it.first?.uppercase() }
        val unknown = observed - parser.KNOWN_ROW_TYPES
        assertTrue(
            "La API publica tipos de fila que la app no conoce y pintaría por defecto: $unknown",
            unknown.isEmpty(),
        )
    }

    @Test
    fun `todo tipo de item y de enlace se sabe interpretar`() {
        val unknown = mutableSetOf<String>()
        rows().forEach { (_, items) ->
            items.forEach { item ->
                val type = item["type"]?.toString()?.unquoted()?.uppercase()
                if (type != null && ContentKind.fromPageType(type) == ContentKind.UNKNOWN) unknown += "type=$type"
                val pageType = (item["link"] as? JsonObject)?.get("pageType")?.toString()?.unquoted()?.uppercase()
                if (pageType != null && ContentKind.fromPageType(pageType) == ContentKind.UNKNOWN) {
                    unknown += "pageType=$pageType"
                }
            }
        }
        assertTrue(
            "La API publica tipos que la app no sabe a qué llevar: $unknown",
            unknown.isEmpty(),
        )
    }

    @Test
    fun `todo recorte de imagen publicado esta en el modelo`() {
        val observed = mutableSetOf<String>()
        rows().forEach { (_, items) ->
            items.forEach { item ->
                ((item["image"] as? JsonObject)?.get("images") as? JsonObject)?.keys?.forEach { observed += it.uppercase() }
            }
        }
        val unknown = observed - ImageCrop.API_NAMES
        assertTrue("Recortes de imagen que el modelo no conoce: $unknown", unknown.isEmpty())
    }

    @Test
    fun `todo tipo de fuente se traduce a algo que Media3 entiende`() {
        val unknown = mutableSetOf<String>()
        fixtures.forEach { doc ->
            listOf("sources", "sourcesLive", "sourcesStartOver").forEach { key ->
                (doc[key] as? JsonArray)?.forEach { source ->
                    val type = (source as? JsonObject)?.get("type")?.toString()?.unquoted() ?: return@forEach
                    if (PlaybackSourcePolicy.media3MimeType(type) == null) unknown += type
                }
            }
        }
        assertTrue("Tipos de fuente que Media3 no reconocería: $unknown", unknown.isEmpty())
    }

    @Test
    fun `no hay campos de item con significado sin leer`() {
        // Qué lee el parser se saca de su propio código, así que añadir una lectura
        // no obliga a tocar el test; lo que obliga es un campo nuevo de la API.
        val source = listOf(
            "src/main/java/es/libretres/data/AtresplayerJsonParser.kt",
            "app/src/main/java/es/libretres/data/AtresplayerJsonParser.kt",
        ).map(::File).firstOrNull { it.isFile }
        assumeTrue("sin el fuente del parser no se puede comprobar", source != null)

        val read = Regex("""\.(?:str|long|int|double|bool|obj|arr)\("([A-Za-z0-9_]+)"\)""")
            .findAll(source!!.readText())
            .map { it.groupValues[1] }
            .toSet()

        val published = mutableSetOf<String>()
        rows().forEach { (_, items) -> items.forEach { published += it.keys } }

        val unread = published - read - ignoredOnPurpose
        assertTrue(
            "La API publica campos de item que el modelo no representa: $unread " +
                "(represéntalos o añádelos a `ignoredOnPurpose` con su motivo)",
            unread.isEmpty(),
        )
    }

    @Test
    fun `no hay campos de fila con significado sin leer`() {
        val source = listOf(
            "src/main/java/es/libretres/data/AtresplayerJsonParser.kt",
            "app/src/main/java/es/libretres/data/AtresplayerJsonParser.kt",
        ).map(::File).firstOrNull { it.isFile }
        assumeTrue("sin el fuente del parser no se puede comprobar", source != null)

        val read = Regex("""\.(?:str|long|int|double|bool|obj|arr)\("([A-Za-z0-9_]+)"\)""")
            .findAll(source!!.readText())
            .map { it.groupValues[1] }
            .toSet()

        val published = mutableSetOf<String>()
        fun walk(node: JsonObject) {
            (node["rows"] as? JsonArray)?.forEach { row -> (row as? JsonObject)?.let { published += it.keys } }
            node.values.forEach { value ->
                when (value) {
                    is JsonObject -> walk(value)
                    is JsonArray -> value.forEach { (it as? JsonObject)?.let(::walk) }
                    else -> Unit
                }
            }
        }
        fixtures.forEach(::walk)

        val unread = published - read - rowFieldsIgnoredOnPurpose
        assertTrue(
            "La API publica campos de fila que el modelo no representa: $unread " +
                "(represéntalos o añádelos a `rowFieldsIgnoredOnPurpose` con su motivo)",
            unread.isEmpty(),
        )
    }

    @Test
    fun `no hay campos de pagina con significado sin leer`() {
        val source = listOf(
            "src/main/java/es/libretres/data/AtresplayerJsonParser.kt",
            "app/src/main/java/es/libretres/data/AtresplayerJsonParser.kt",
        ).map(::File).firstOrNull { it.isFile }
        assumeTrue("sin el fuente del parser no se puede comprobar", source != null)

        val read = Regex("""\.(?:str|long|int|double|bool|obj|arr)\("([A-Za-z0-9_]+)"\)""")
            .findAll(source!!.readText())
            .map { it.groupValues[1] }
            .toSet()

        val published = mutableSetOf<String>()
        fixtures.forEach { document -> if (document["pageType"] != null) published += document.keys }

        val unread = published - read - pageFieldsIgnoredOnPurpose
        assertTrue(
            "La API publica campos de página que el modelo no representa: $unread " +
                "(represéntalos o añádelos a `pageFieldsIgnoredOnPurpose` con su motivo)",
            unread.isEmpty(),
        )
    }

    @Test
    fun `las capturas cubren lo que el test vigila`() {
        // Si alguien borra las capturas, las pruebas de arriba pasarían sin comprobar
        // nada. Esto lo impide, pero sin fijar qué tipos usa hoy el catálogo: se pide
        // variedad, no nombres concretos.
        val layouts = declaredRowTypes().map { parser.layoutFor(it) }.toSet()
        assertTrue("pocos tipos de fila analizados (${declaredRowTypes().size})", declaredRowTypes().size > 10)
        assertTrue("las capturas no cubren suficientes presentaciones distintas: $layouts", layouts.size >= 4)
        assertTrue("faltan capturas (${fixtures.size})", fixtures.size > 10)
        assertTrue("faltan filas con ítems (${rows().size})", rows().size >= 8)
    }
}
