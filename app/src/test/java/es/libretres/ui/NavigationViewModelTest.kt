package es.libretres.ui

import androidx.lifecycle.SavedStateHandle
import es.libretres.domain.BlockReason
import es.libretres.domain.CatalogItem
import es.libretres.domain.ContentKind
import es.libretres.domain.ImageCrop
import es.libretres.domain.RowLayout
import es.libretres.domain.RowSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationViewModelTest {
    private val navigation = NavigationViewModel(SavedStateHandle())
    private val state get() = navigation.state.value

    private val sampleModule = Destination.Module("https://api.atresplayer.com/row/1", "Uno", RowLayout.POSTER, RowSize.M)
    private val samplePortada = Destination.Portada("https://api.atresplayer.com/page/cat/1", "Series")

    @Test
    fun `arranca en Inicio sin pila`() {
        assertEquals(Tab.HOME, state.tab)
        assertNull(state.current)
        assertFalse(state.canGoBack)
        assertEquals("HOME/root", state.currentKey)
    }

    @Test
    fun `apilar y desapilar mantiene la pila por pestaña`() {
        navigation.push(sampleModule)
        assertEquals(sampleModule, state.current)
        assertTrue(state.canGoBack)

        navigation.selectTab(Tab.SEARCH)
        assertNull("cada pestaña tiene su propia pila", state.current)

        navigation.selectTab(Tab.HOME)
        assertEquals(sampleModule, state.current)

        navigation.pop()
        assertNull(state.current)
    }

    @Test
    fun `repetir la pestaña activa vuelve a su raiz`() {
        navigation.push(sampleModule)
        navigation.push(samplePortada)
        navigation.selectTab(Tab.HOME)
        assertNull(state.current)
        assertTrue(state.stack.isEmpty())
    }

    @Test
    fun `pop sobre una pila vacia no hace nada`() {
        navigation.pop()
        assertNull(state.current)
    }

    @Test
    fun `ajustes es una pantalla global y no vive en la pestaña`() {
        navigation.selectTab(Tab.EXPLORE)
        navigation.push(samplePortada)
        navigation.openGlobal(GlobalDestination.Settings)

        assertEquals(GlobalDestination.Settings, state.current)
        assertEquals(GlobalDestination.Settings, state.global)
        assertEquals("global/settings", state.currentKey)
        assertEquals(listOf(samplePortada), state.stack)

        // Al cambiar de pestaña, Ajustes se cierra; Explorar conserva su pila intacta.
        navigation.selectTab(Tab.LIVE)
        assertNull(state.global)
        assertNull(state.current)
        navigation.selectTab(Tab.EXPLORE)
        assertEquals(samplePortada, state.current)
    }

    @Test
    fun `repetir la pestaña activa con ajustes abierto cierra ajustes sin borrar la pila`() {
        navigation.selectTab(Tab.EXPLORE)
        navigation.push(samplePortada)
        navigation.openGlobal(GlobalDestination.Settings)

        navigation.selectTab(Tab.EXPLORE)

        assertNull(state.global)
        assertEquals(samplePortada, state.current)
    }

    @Test
    fun `apilar mientras ajustes esta abierto cierra ajustes`() {
        navigation.openGlobal(GlobalDestination.Settings)
        navigation.push(sampleModule)

        assertNull(state.global)
        assertEquals(sampleModule, state.current)
    }

    @Test
    fun `atras cierra ajustes antes que nada y devuelve al destino exacto`() {
        navigation.push(sampleModule)
        navigation.openGlobal(GlobalDestination.Settings)
        val settingsStore = navigation.storeOwner(state.currentKey)

        assertTrue(navigation.back())
        assertNull(state.global)
        assertEquals(sampleModule, state.current)
        assertNotSame(settingsStore, navigation.storeOwner(globalEntryKey(GlobalDestination.Settings)))
    }

    @Test
    fun `atras desde otra pestaña vuelve a Inicio en vez de salir`() {
        navigation.selectTab(Tab.SEARCH)
        assertTrue("desde Buscar, Atrás tiene algo que hacer", state.canGoBack)

        assertTrue(navigation.back())
        assertEquals(Tab.HOME, state.tab)
    }

    @Test
    fun `en la raiz de Inicio atras no tiene nada que hacer`() {
        assertFalse(state.canGoBack)
        assertFalse(navigation.back())
    }

    @Test
    fun `atras desapila antes de volver a Inicio`() {
        navigation.selectTab(Tab.SEARCH)
        navigation.push(sampleModule)

        assertTrue(navigation.back())

        assertEquals(Tab.SEARCH, state.tab)
        assertNull(state.current)
    }

    @Test
    fun `un deep link crea una pila sintetica desde Inicio y limpia lo anterior`() {
        navigation.selectTab(Tab.EXPLORE)
        navigation.push(samplePortada)
        navigation.openGlobal(GlobalDestination.Settings)
        val deep = Destination.Video(CatalogItem(id = "ep-1", title = "Episodio", kind = ContentKind.EPISODE))

        navigation.openDeepLink(deep)

        assertEquals(Tab.HOME, state.tab)
        assertEquals(listOf(deep), state.stack)
        assertNull(state.global)
        assertEquals(deep, state.current)
        assertTrue(state.stacks.getValue(Tab.EXPLORE).isEmpty())

        assertTrue(navigation.back())
        assertNull("atrás vuelve a la raíz de Inicio", state.current)
    }

    @Test
    fun `las pilas y ajustes sobreviven a la muerte del proceso`() {
        val savedState = SavedStateHandle()
        val original = NavigationViewModel(savedState)
        val program = Destination.Program(
            CatalogItem(
                id = "item-1",
                resourceId = "fmt-1",
                title = "El Hormiguero",
                kind = ContentKind.FORMAT,
                pageHref = "https://api.atresplayer.com/client/v1/page/format/fmt-1",
                webPath = "/canal1/programas/el-hormiguero/",
                images = mapOf(ImageCrop.HORIZONTAL to "https://imagenes.atresplayer.com/atp/h/"),
            ),
        )
        val video = Destination.Video(
            CatalogItem(
                id = "ep-1",
                title = "Capítulo 1",
                kind = ContentKind.EPISODE,
                pageHref = "https://api.atresplayer.com/client/v1/page/episode/ep-1",
                playerHref = "https://api.atresplayer.com/player/v1/episode/ep-1",
                formatId = "fmt-1",
                formatTitle = "El Hormiguero",
                isAudio = true,
                isVertical = true,
            ),
        )
        val programming = Destination.Programming("canal1", "Canal 1")

        original.push(program)
        original.push(video)
        original.selectTab(Tab.LIVE)
        original.push(programming)
        original.selectTab(Tab.EXPLORE)
        original.push(samplePortada)
        original.push(sampleModule)
        original.openGlobal(GlobalDestination.Settings)

        val restored = NavigationViewModel(savedState)
        assertEquals(Tab.EXPLORE, restored.state.value.tab)
        assertEquals(GlobalDestination.Settings, restored.state.value.current)
        assertEquals(listOf(program, video), restored.state.value.stacks.getValue(Tab.HOME))
        assertEquals(listOf(programming), restored.state.value.stacks.getValue(Tab.LIVE))
        assertEquals(listOf(samplePortada, sampleModule), restored.state.value.stacks.getValue(Tab.EXPLORE))

        restored.pop()
        assertEquals(sampleModule, restored.state.value.current)
    }

    @Test
    fun `los mensajes se muestran una vez y se descartan`() {
        navigation.show(UiMessage.Blocked(BlockReason.SUBSCRIPTION_REQUIRED))
        assertEquals(UiMessage.Blocked(BlockReason.SUBSCRIPTION_REQUIRED), state.message)
        navigation.dismissMessage()
        assertNull(state.message)
    }

    @Test
    fun `liveKeys refleja las entradas vivas de todas las pestañas`() {
        navigation.push(sampleModule)
        navigation.selectTab(Tab.LIVE)
        navigation.push(Destination.Programming("ch", "Canal 1"))
        navigation.openGlobal(GlobalDestination.Settings)

        val keys = state.liveKeys
        assertTrue(keys.contains("HOME/0"))
        assertTrue(keys.contains("LIVE/0"))
        assertTrue(keys.contains("HOME/root"))
        assertTrue(keys.contains("EXPLORE/root"))
        assertTrue(keys.contains("global/settings"))
    }

    @Test
    fun `el dueño de una entrada es estable y se libera al salir`() {
        navigation.push(sampleModule)
        val first = navigation.storeOwner("HOME/0")
        assertSame(first, navigation.storeOwner("HOME/0"))

        navigation.pop()
        val second = navigation.storeOwner("HOME/0")
        assertNotSame("pop libera el ViewModelStore de la entrada", first, second)
    }

    @Test
    fun `solo repetir una sección pide su acción y cada sección lleva su cuenta`() {
        assertEquals(0, state.rootRequests.getValue(Tab.HOME))
        navigation.selectTab(Tab.HOME)
        assertEquals(1, state.rootRequests.getValue(Tab.HOME))
        navigation.selectTab(Tab.SEARCH)
        assertEquals(0, state.rootRequests.getValue(Tab.SEARCH))
        navigation.selectTab(Tab.SEARCH)
        assertEquals(1, state.rootRequests.getValue(Tab.SEARCH))
        navigation.selectTab(Tab.HOME)
        assertEquals(1, state.rootRequests.getValue(Tab.HOME))
    }

    @Test
    fun `las peticiones sobreviven a la recreación y no se repiten al volver`() {
        val saved = SavedStateHandle()
        NavigationViewModel(saved).selectTab(Tab.HOME)
        val restored = NavigationViewModel(saved)
        assertEquals(1, restored.state.value.rootRequests.getValue(Tab.HOME))
        restored.selectTab(Tab.MY_LIST)
        restored.selectTab(Tab.HOME)
        assertEquals(1, restored.state.value.rootRequests.getValue(Tab.HOME))
    }

    @Test
    fun `un enlace externo cambia de generación y la ficha nueva no hereda la clave de la anterior`() {
        navigation.push(sampleModule)
        val before = state.currentKey
        navigation.openDeepLink(samplePortada)
        assertEquals(1, state.generation)
        assertFalse(before == state.currentKey)
        assertEquals(1, NavigationViewModel(SavedStateHandle().also { handle ->
            NavigationViewModel(handle).openDeepLink(samplePortada)
        }).state.value.generation)
    }

    @Test
    fun `descartar un mensaje concreto respeta uno más nuevo`() {
        navigation.show(UiMessage.OpeningLink)
        navigation.show(UiMessage.LinkNotFound)
        navigation.dismissMessage(UiMessage.OpeningLink)
        assertEquals(UiMessage.LinkNotFound, state.message)
        navigation.dismissMessage(UiMessage.LinkNotFound)
        assertNull(state.message)
    }
}
