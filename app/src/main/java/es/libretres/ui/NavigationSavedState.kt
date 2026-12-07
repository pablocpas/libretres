package es.libretres.ui

import androidx.lifecycle.SavedStateHandle
import es.libretres.domain.CatalogItem
import es.libretres.domain.ContentKind
import es.libretres.domain.ImageCrop
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val SAVED_TAB = "navigation.tab"
private const val SAVED_GLOBAL = "navigation.global"
private const val SAVED_GENERATION = "navigation.generation"
private const val SETTINGS_DESTINATION = "settings"
private val navigationJson = Json { ignoreUnknownKeys = true }

private fun savedStack(tab: Tab) = "navigation.stack.${tab.name.lowercase()}"
private fun savedRootRequest(tab: Tab) = "navigation.rootRequest.${tab.name.lowercase()}"

/**
 * Guarda solo la ruta necesaria para reconstruir cada pantalla. El contenido
 * completo vuelve a cargarse desde el repositorio y no ocupa el Bundle de
 * estado guardado.
 */
private fun Destination.encodeRoute(): String = buildJsonObject {
    when (this@encodeRoute) {
        is Destination.Portada -> {
            put("type", "portada")
            put("url", url)
            put("title", title)
        }
        is Destination.Module -> {
            put("type", "module")
            put("url", url)
            put("title", title)
            put("layout", layout.name)
            put("size", size.name)
        }
        is Destination.Programming -> {
            put("type", "programming")
            put("channelId", channelId)
            put("title", title)
        }
        is Destination.Program -> {
            put("type", "program")
            putItemRoute(item)
        }
        is Destination.Video -> {
            put("type", "video")
            putItemRoute(item)
        }
    }
}.toString()

private fun JsonObjectBuilder.putItemRoute(item: CatalogItem) {
    put("id", item.id)
    if (item.resourceId != item.id) put("resourceId", item.resourceId)
    put("title", item.title)
    put("kind", item.kind.name)
    item.pageHref?.let { put("pageHref", it) }
    item.webPath?.let { put("webPath", it) }
    item.playerHref?.let { put("playerHref", it) }
    item.formatId?.let { put("formatId", it) }
    item.formatTitle?.let { put("formatTitle", it) }
    item.channelId?.let { put("channelId", it) }
    if (item.isAudio) put("isAudio", true)
    if (item.isVertical) put("isVertical", true)
    if (item.images.isNotEmpty()) {
        putJsonObject("images") {
            item.images.forEach { (crop, url) -> put(crop.name, url) }
        }
    }
}

private fun decodeRoute(raw: String): Destination? = runCatching {
    val route = navigationJson.parseToJsonElement(raw).jsonObject
    when (route.text("type")) {
        "portada" -> Destination.Portada(
            url = route.requiredText("url"),
            title = route.requiredText("title"),
        )
        "module" -> Destination.Module(
            url = route.requiredText("url"),
            title = route.requiredText("title"),
            layout = route.text("layout")?.let { runCatching { RowLayout.valueOf(it) }.getOrNull() }
                ?: RowLayout.LANDSCAPE,
            size = route.text("size")?.let { runCatching { RowSize.valueOf(it) }.getOrNull() }
                ?: RowSize.L,
        )
        "programming" -> Destination.Programming(
            channelId = route.requiredText("channelId"),
            title = route.requiredText("title"),
        )
        "program", "video" -> {
            val id = route.requiredText("id")
            val kind = route.text("kind")?.let { runCatching { ContentKind.valueOf(it) }.getOrNull() }
                ?: ContentKind.UNKNOWN
            val images = buildMap {
                route["images"]?.jsonObject?.forEach { (key, value) ->
                    val crop = runCatching { ImageCrop.valueOf(key) }.getOrNull() ?: return@forEach
                    val url = value.jsonPrimitive.contentOrNull ?: return@forEach
                    put(crop, url)
                }
            }
            val item = CatalogItem(
                id = id,
                resourceId = route.text("resourceId") ?: id,
                title = route.requiredText("title"),
                kind = kind,
                pageHref = route.text("pageHref"),
                webPath = route.text("webPath"),
                playerHref = route.text("playerHref"),
                formatId = route.text("formatId"),
                formatTitle = route.text("formatTitle"),
                channelId = route.text("channelId"),
                isAudio = route.flag("isAudio"),
                isVertical = route.flag("isVertical"),
                images = images,
            )
            if (route.text("type") == "program") Destination.Program(item) else Destination.Video(item)
        }
        else -> null
    }
}.getOrNull()

private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

private fun JsonObject.requiredText(key: String): String = requireNotNull(text(key)) { "Missing $key" }

private fun JsonObject.flag(key: String): Boolean = this[key]?.jsonPrimitive?.booleanOrNull == true

internal fun SavedStateHandle.restoreNavigationState(): NavigationState {
    val tab = get<String>(SAVED_TAB)?.let { runCatching { Tab.valueOf(it) }.getOrNull() } ?: Tab.HOME
    val stacks = Tab.entries.associateWith { currentTab ->
        get<ArrayList<String>>(savedStack(currentTab)).orEmpty().mapNotNull(::decodeRoute)
    }
    val global = GlobalDestination.Settings.takeIf { get<String>(SAVED_GLOBAL) == SETTINGS_DESTINATION }
    return NavigationState(
        tab = tab, stacks = stacks, global = global, generation = get<Int>(SAVED_GENERATION) ?: 0,
        rootRequests = Tab.entries.associateWith { get<Int>(savedRootRequest(it)) ?: 0 },
    )
}

internal fun SavedStateHandle.saveNavigationState(state: NavigationState) {
    this[SAVED_TAB] = state.tab.name
    this[SAVED_GENERATION] = state.generation
    Tab.entries.forEach { tab ->
        this[savedStack(tab)] = ArrayList(state.stacks.getValue(tab).map(Destination::encodeRoute))
        this[savedRootRequest(tab)] = state.rootRequests.getValue(tab)
    }
    if (state.global == GlobalDestination.Settings) {
        this[SAVED_GLOBAL] = SETTINGS_DESTINATION
    } else {
        remove<String>(SAVED_GLOBAL)
    }
}
