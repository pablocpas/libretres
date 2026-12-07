package es.libretres.data

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** El aparato, en los términos con los que la app oficial elige sus propiedades. */
data class DeviceProfile(
    val isTv: Boolean,
    val isTablet: Boolean = false,
    val isAmazon: Boolean = false,
    val model: String = "",
) {
    /** Clave de `dynamicPatternDevices.*` (`DeviceType` de la app oficial). */
    val patternKey: String
        get() = when {
            isTv && isAmazon -> "androidTvAmazon"
            isTv -> "androidTv"
            isTablet -> "androidTablet"
            else -> "androidPhone"
        }

    /**
     * Clave de `checkVersion.*`: la oficial elige tableta por su recurso `is_tablet`
     * (`values-sw600dp`), el mismo criterio que [isTablet].
     */
    val versionCheckKey: String get() = if (isTablet) "androidTablet" else "androidPhone"

    /** Rama de `uspDisable`. */
    val uspKey: String get() = if (isTv) "androidTv" else "androidMobile"

    companion object {
        fun of(context: Context): DeviceProfile {
            val configuration = context.resources.configuration
            val isTv = configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION ||
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
            return DeviceProfile(
                isTv = isTv,
                isTablet = configuration.smallestScreenWidthDp >= 600,
                isAmazon = Build.MANUFACTURER.equals("Amazon", ignoreCase = true),
                model = Build.MODEL.orEmpty(),
            )
        }
    }
}

/**
 * Los parámetros que la app oficial añade a la URL del reproductor, calculados igual
 * que ella a partir de sus propiedades remotas. Sin ellos, cada reproducción nos
 * distinguía de la oficial en los registros de la API.
 *
 * - `NODRM=true` si el DRM está desactivado: `drm.android` → `mobile` (la oficial
 *   pregunta siempre por `mobile`), salvo modelos excluidos en
 *   `drm.excludedDRMAndroidDevices.model`. Si la propiedad falla, sin DRM.
 * - `usp`: `true` salvo que `uspDisable` liste la versión imitada.
 * - `device`: `dynamicPatternDevices.<aparato>` (`mobile`, `smarttv`…); vacío si falla.
 *
 * El orden es el de Retrofit en la oficial: `NODRM`, `usp`, `device`.
 */
class OfficialPlayerQuery(
    private val catalog: CatalogRepository,
    private val device: DeviceProfile,
    /** La versión que se presenta en ese momento (ver [OfficialVersionCheck]). */
    private val version: () -> String = { OfficialClient.version },
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
) {
    suspend fun appendTo(href: String): String {
        val params = buildList {
            if (!drmEnabled()) add("NODRM=true")
            add("usp=${!uspDisabled()}")
            add("device=${patternDevice()}")
        }
        val separator = if ('?' in href) '&' else '?'
        return href + separator + params.joinToString("&")
    }

    private suspend fun drmEnabled(): Boolean {
        val enabled = property("drm.android") { raw ->
            ((json.parseToJsonElement(raw) as? JsonObject)?.get("mobile") as? JsonPrimitive)?.booleanOrNull
        } ?: false
        if (!enabled) return false
        val excluded = property("drm.excludedDRMAndroidDevices.model") { raw ->
            (json.parseToJsonElement(raw) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        }.orEmpty()
        return excluded.none { it.equals(device.model, ignoreCase = true) }
    }

    private suspend fun uspDisabled(): Boolean {
        val versions = property("uspDisable") { raw ->
            val branch = (json.parseToJsonElement(raw) as? JsonObject)?.get(device.uspKey) as? JsonObject
            (branch?.get("versionApp") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        }.orEmpty()
        val current = version()
        return versions.any { current.startsWith(it) }
    }

    private suspend fun patternDevice(): String =
        property("dynamicPatternDevices.${device.patternKey}") { raw ->
            // Llega como texto suelto (`mobile`) o como cadena JSON.
            raw.trim().removeSurrounding("\"").takeIf { it.isNotEmpty() }
        }.orEmpty()

    private suspend fun <T> property(key: String, read: (String) -> T?): T? = try {
        read(catalog.loadProperty(key))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
