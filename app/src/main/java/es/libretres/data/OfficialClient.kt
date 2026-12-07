package es.libretres.data

import android.os.Build

/**
 * Cómo se identifica la app oficial de atresplayer para Android en cada tipo de
 * petición, sacado de su APK. LibreTres manda exactamente lo mismo para no
 * distinguirse de ella. Al imitar otra versión hay que revisar las tres cabeceras.
 */
object OfficialClient {
    /** Versión de la app oficial que se imita. */
    const val VERSION = "5.32.2"

    /**
     * API y cuentas. `UserAgentInterceptor` pone en todas las peticiones el recurso
     * `user_agent_constant` («atresplayer-native-android-») seguido de la versión.
     */
    const val API_USER_AGENT = "atresplayer-native-android-$VERSION"

    /**
     * Manifiestos y segmentos de vídeo. El reproductor oficial (ExoMedia) los pide con
     * `Util.getUserAgent(context, "PlayerTransversalA3Media")` de su Media3 1.8.0, que
     * añade la versión de la app y la de Android.
     */
    val playerUserAgent: String
        get() = "PlayerTransversalA3Media/$VERSION (Linux;Android ${Build.VERSION.RELEASE}) AndroidXMedia3/1.8.0"

    /**
     * Imágenes. Glide, sin configurar en la app oficial, manda el `http.agent` del
     * sistema (`Dalvik/2.1.0 (Linux; U; Android …)`).
     */
    val imageUserAgent: String?
        get() = System.getProperty("http.agent")?.takeIf { it.isNotBlank() }
}
