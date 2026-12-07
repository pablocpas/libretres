package es.libretres.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import es.libretres.domain.AtresplayerUrls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Qué versión de la app oficial presentar, decidido en cada arranque y no al compilar.
 *
 * Como la app oficial al abrirse, se consulta `checkVersion.androidPhone` (o
 * `.androidTablet`), que publica la versión vigente (`actual`) y la mínima (`min`).
 * Si la versión compilada sigue admitida, se usa esa: mucha gente sigue en la anterior
 * durante semanas. Si ha quedado por debajo de la mínima, se presenta la vigente, que es
 * la que Google Play pone a quien la app oficial obliga a actualizar. Así, una LibreTres
 * antigua no se delata con una versión que ya no usa nadie.
 *
 * Solo cambia el número de versión: si un día la app oficial cambia sus cabeceras o cómo
 * pide el vídeo, eso sí exige actualizar LibreTres.
 *
 * El resultado se guarda: las primeras peticiones del siguiente arranque ya salen con él.
 */
class OfficialVersionCheck(
    context: Context,
    okHttpClient: OkHttpClient,
    private val device: DeviceProfile,
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Como el de la librería oficial: sin cookies ni interceptores de la app. */
    private val client = okHttpClient.newBuilder().cookieJar(CookieJar.NO_COOKIES).build()

    init {
        OfficialClient.adopt(prefs.getString(KEY_VERSION, null))
    }

    /** Consulta la propiedad y adopta la versión que toque. Un fallo deja la que había. */
    suspend fun refresh() {
        val raw = try {
            runInterruptible(Dispatchers.IO) {
                val request = Request.Builder()
                    .url(AtresplayerUrls.property("checkVersion.${device.versionCheckKey}"))
                    .header("User-Agent", OfficialClient.VERSION_CHECK_USER_AGENT)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) response.body.string() else null
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return
        val info = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return
        val chosen = chooseVersion(
            compiled = OfficialClient.VERSION,
            minimum = (info["min"] as? JsonPrimitive)?.contentOrNull,
            actual = (info["actual"] as? JsonPrimitive)?.contentOrNull,
        )
        OfficialClient.adopt(chosen)
        prefs.edit { putString(KEY_VERSION, chosen) }
    }

    companion object {
        private const val PREFS_NAME = "official_client"
        private const val KEY_VERSION = "version"

        /**
         * La compilada mientras siga admitida; si queda por debajo de la mínima, la
         * vigente. Nunca una anterior a la compilada ni un valor que no sea una versión.
         */
        fun chooseVersion(compiled: String, minimum: String?, actual: String?): String {
            val valid = { value: String? -> value?.takeIf(OfficialClient::isVersion) }
            val min = valid(minimum) ?: return compiled
            if (OfficialClient.compareVersions(compiled, min) >= 0) return compiled
            val current = valid(actual)?.takeIf { OfficialClient.compareVersions(it, min) >= 0 } ?: min
            return current
        }
    }
}
