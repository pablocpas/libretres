package es.libretres.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Genera por separado el arranque (layout del DEX) y los recorridos que ART precompila. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(
        packageName = PACKAGE,
        includeInStartupProfile = true,
        maxIterations = 5,
    ) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.textContains("Mi lista")), 15_000)
        device.waitForIdle()
    }

    /** Portada, directos, Buscar con sus categorías, una categoría, búsqueda, una ficha y el reproductor. */
    @Test
    fun criticalUserJourneys() = rule.collect(
        packageName = PACKAGE,
        includeInStartupProfile = false,
        maxIterations = 5,
    ) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.textContains("Mi lista")), 15_000)
        device.waitForIdle()

        // Portada: recorrer filas.
        repeat(3) {
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 20)
            device.waitForIdle()
        }
        // Directos.
        device.findObject(By.text("Directos"))?.click()
        device.wait(Until.hasObject(By.textContains("Programación")), 15_000)
        device.waitForIdle()
        // Buscar sin texto: canales y categorías (Explorar) y una categoría.
        device.findObject(By.text("Buscar"))?.click()
        device.wait(Until.hasObject(By.textContains("Canales")), 10_000)
        device.findObject(By.textContains("Series"))?.click()
        device.waitForIdle()
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 20)
        device.waitForIdle()
        device.pressBack()
        // Buscar con texto: resultados y sus pestañas.
        device.findObject(By.clazz("android.widget.EditText"))?.text = "voz"
        device.wait(Until.hasObject(By.textContains("Capítulos")), 10_000)
        device.findObject(By.textContains("Capítulos"))?.click()
        device.waitForIdle()
        // Ficha y reproductor mediante un enlace estable: no dependemos del orden
        // cambiante de las tarjetas editoriales.
        device.executeShellCommand(
            "am start -W -a android.intent.action.VIEW -d $PROGRAM_DEEP_LINK $PACKAGE/.ui.mobile.MainActivity",
        )
        device.wait(Until.hasObject(By.textContains("Reproducir")), 15_000)
        device.findObject(By.textContains("Reproducir"))?.click()
        device.wait(Until.hasObject(By.res(PACKAGE, "player_settings")), 15_000)
        Thread.sleep(6_000)
        device.pressBack()
        device.waitForIdle()
    }

    private companion object {
        const val PACKAGE = "es.libretres"
        const val PROGRAM_DEEP_LINK = "https://www.atresplayer.com/programas/"
    }
}
