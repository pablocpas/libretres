package es.libretres.data

import android.os.Build

/**
 * Cómo se identifica la app oficial de atresplayer para Android en cada tipo de
 * petición, sacado de su APK. LibreTres manda exactamente lo mismo para no
 * distinguirse de ella. Al imitar otra versión hay que revisar las tres cabeceras.
 */
object OfficialClient {
    /**
     * Versión de la app oficial con la que se compiló LibreTres. La que se presenta es
     * [version]: esta, salvo que atresplayer la deje por debajo de su mínima (ver
     * [OfficialVersionCheck]).
     */
    const val VERSION = "5.33.1"

    /** Media3 del reproductor oficial (sacado del APK 5.32.2). */
    const val MEDIA3_VERSION = "1.8.0"

    /**
     * La comprobación de versión de la app oficial (`VersionControlManager`) va con un
     * OkHttp propio sin interceptores: lleva el User-Agent por defecto de su OkHttp.
     */
    const val VERSION_CHECK_USER_AGENT = "okhttp/4.10.0"

    /**
     * La versión que se presenta. Empieza en [VERSION] y solo sube: una LibreTres que
     * nadie actualiza no puede quedarse anunciando una versión que la app oficial ya
     * obliga a actualizar.
     */
    @Volatile
    var version: String = VERSION
        private set

    /** Adopta [candidate] si es una versión válida y no anterior a la compilada. */
    fun adopt(candidate: String?) {
        if (candidate == null || !isVersion(candidate)) return
        if (compareVersions(candidate, VERSION) >= 0) version = candidate
    }

    /**
     * API y cuentas. `UserAgentInterceptor` pone en todas las peticiones el recurso
     * `user_agent_constant` («atresplayer-native-android-») seguido de la versión.
     */
    val apiUserAgent: String
        get() = "atresplayer-native-android-$version"

    /**
     * Manifiestos y segmentos de vídeo. El reproductor oficial (ExoMedia) los pide con
     * `Util.getUserAgent(context, "PlayerTransversalA3Media")` de su Media3, que
     * añade la versión de la app y la de Android.
     */
    val playerUserAgent: String
        get() = "PlayerTransversalA3Media/$version (Linux;Android ${Build.VERSION.RELEASE}) AndroidXMedia3/$MEDIA3_VERSION"

    /**
     * Imágenes. Glide, sin configurar en la app oficial, manda el `http.agent` del
     * sistema (`Dalvik/2.1.0 (Linux; U; Android …)`).
     */
    val imageUserAgent: String?
        get() = System.getProperty("http.agent")?.takeIf { it.isNotBlank() }

    /** Solo números separados por puntos: lo que acaba en una cabecera no admite otra cosa. */
    internal fun isVersion(value: String): Boolean = VERSION_PATTERN.matches(value)

    /** Compara `5.33.1` con `5.4`, número a número. */
    internal fun compareVersions(a: String, b: String): Int {
        val left = a.split('.').map { it.toIntOrNull() ?: 0 }
        val right = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(left.size, right.size)) {
            val diff = left.getOrElse(i) { 0 } - right.getOrElse(i) { 0 }
            if (diff != 0) return diff
        }
        return 0
    }

    private val VERSION_PATTERN = Regex("""\d{1,3}(\.\d{1,4}){1,3}""")
}
