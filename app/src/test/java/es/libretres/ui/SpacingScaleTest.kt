package es.libretres.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La escala de espaciado, vigilada.
 *
 * Material 3 usa una retícula de 4dp: márgenes, huecos y separaciones son múltiplos
 * de 4 (4, 8, 12, 16, 24…). Los valores sueltos (6, 10, 14, 18) hacen que unas cosas
 * queden pegadas y otras sueltas sin que se note por qué, y eso es lo que se colaba.
 *
 * Se revisan las llamadas de **espaciado** (`padding`, `spacedBy`, `Spacer`), no los
 * tamaños de los componentes, que los define cada pieza.
 */
class SpacingScaleTest {
    private val raiz = listOf("app/src/main/java/es/libretres/ui", "src/main/java/es/libretres/ui")
        .map(::File).firstOrNull { it.isDirectory }
        ?: error("no encuentro las fuentes de la interfaz; sin ellas este test no comprueba nada")

    /** Llamadas cuyo valor es una separación y por tanto va en la retícula de 4dp. */
    private val llamadas = Regex("""(padding|spacedBy)\(([^)]*)\)|Spacer\(Modifier\.(?:height|width)\(([^)]*)\)""")

    @Test
    fun `los espacios son multiplos de 4dp`() {
        val archivos = raiz.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("no hay fuentes que revisar en ${raiz.path}", archivos.size > 5)

        val fuera = mutableListOf<String>()
        var revisados = 0
        for (archivo in archivos) {
            archivo.readLines().forEachIndexed { indice, linea ->
                for (coincidencia in llamadas.findAll(linea)) {
                    val texto = coincidencia.value
                    for (valor in Regex("""(\d+(?:\.\d+)?)\.dp""").findAll(texto).map { it.groupValues[1] }) {
                        revisados++
                        val numero = valor.toDouble()
                        if (numero % 4.0 != 0.0) {
                            fuera += "${archivo.name}:${indice + 1}  $valor.dp  →  ${texto.trim()} (usa múltiplos de 4)"
                        }
                    }
                }
            }
        }
        assertTrue("apenas se revisaron espacios ($revisados): ¿se han movido las fuentes?", revisados > 100)
        assertTrue("hay espacios fuera de la retícula de 4dp:\n" + fuera.joinToString("\n"), fuera.isEmpty())
    }

    @Test
    fun `el margen de la retícula es el de Material 3 en pantallas compactas`() {
        val componentes = File(raiz, "mobile/Components.kt")
        assertTrue("no encuentro Components.kt", componentes.isFile)
        assertTrue(
            "el margen lateral tiene que ser 16dp",
            componentes.readText().contains("internal val ScreenPadding = 16.dp"),
        )
    }
}
