package es.libretres.data

import es.libretres.domain.CatalogItem
import es.libretres.domain.ContentKind
import es.libretres.domain.ImageCrop
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Lo que se guarda de un item en los ficheros locales ("Seguir viendo", "Mi
 * lista"): lo justo para pintar su tarjeta y volver a abrir su ficha. Las claves
 * de siempre (`imageUrl`, `posterUrl`) se mantienen para leer ficheros antiguos;
 * `images` guarda los recortes tal cual para pedir cada uno a su medida.
 */
internal fun JsonObjectBuilder.putCatalogItem(item: CatalogItem) {
    put("id", item.id)
    put("resourceId", item.key)
    put("title", item.title)
    item.subtitle?.let { put("subtitle", it) }
    item.imageUrl?.let { put("imageUrl", it) }
    item.posterUrl?.let { put("posterUrl", it) }
    if (item.images.isNotEmpty()) {
        putJsonObject("images") { item.images.forEach { (crop, url) -> put(crop.name, url) } }
    }
    put("kind", item.kind.name)
    item.formatId?.let { put("formatId", it) }
    item.formatTitle?.let { put("formatTitle", it) }
    item.seasonTitle?.let { put("seasonTitle", it) }
    item.episodeNumber?.let { put("episodeNumber", it) }
    item.pageHref?.let { put("pageHref", it) }
    item.webPath?.let { put("webPath", it) }
    item.playerHref?.let { put("playerHref", it) }
    item.channelId?.let { put("channelId", it) }
    if (item.monoChapter) put("monoChapter", true)
    if (item.isAudio) put("isAudio", true)
    if (item.isVertical) put("isVertical", true)
}

internal fun JsonObject.toCatalogItem(): CatalogItem? {
    fun text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
    fun flag(key: String) = (get(key) as? JsonPrimitive)?.booleanOrNull == true
    val id = text("id") ?: return null
    val stored = (get("images") as? JsonObject)?.mapNotNull { (key, value) ->
        val crop = runCatching { ImageCrop.valueOf(key) }.getOrNull() ?: return@mapNotNull null
        val url = (value as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
        crop to url
    }?.toMap()
    return CatalogItem(
        id = id,
        resourceId = text("resourceId") ?: id,
        title = text("title") ?: return null,
        subtitle = text("subtitle"),
        kind = runCatching { ContentKind.valueOf(text("kind").orEmpty()) }.getOrDefault(ContentKind.VIDEO),
        pageHref = text("pageHref"),
        webPath = text("webPath"),
        playerHref = text("playerHref"),
        images = stored?.takeIf { it.isNotEmpty() } ?: buildMap {
            text("imageUrl")?.let { put(ImageCrop.HORIZONTAL, it) }
            text("posterUrl")?.let { put(ImageCrop.VERTICAL, it) }
        },
        formatId = text("formatId"),
        formatTitle = text("formatTitle"),
        seasonTitle = text("seasonTitle"),
        episodeNumber = (get("episodeNumber") as? JsonPrimitive)?.longOrNull?.toInt(),
        channelId = text("channelId"),
        monoChapter = flag("monoChapter"),
        isAudio = flag("isAudio"),
        isVertical = flag("isVertical"),
    )
}
