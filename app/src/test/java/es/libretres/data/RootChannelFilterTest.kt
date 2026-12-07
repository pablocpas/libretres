package es.libretres.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "atresplayer" es el canal raíz del catálogo: sale en las listas de canales pero no
 * emite, así que no tiene sentido ofrecerlo como si se pudiera ver.
 */
class RootChannelFilterTest {
    private val parser = AtresplayerJsonParser()

    @Test
    fun `el canal raiz no aparece en el menu de canales`() {
        val channels = parser.parseChannels(
            """
            [{"id":"5a6b32667ed1a834493ec03b","title":"atresplayer",
              "link":{"url":"/","href":"https://api.atresplayer.com/client/v1/page/channel/5a6b32667ed1a834493ec03b","pageType":"CHANNEL"}},
             {"id":"5a6a165a7ed1a834493ebf6a","title":"Canal 1",
              "link":{"url":"/canal1/","href":"https://api.atresplayer.com/client/v1/page/channel/5a6a165a7ed1a834493ebf6a","pageType":"CHANNEL"}}]
            """.trimIndent(),
        )
        assertTrue(channels.none { it.id == "5a6b32667ed1a834493ec03b" })
        assertTrue(channels.any { it.title == "Canal 1" })
    }

    @Test
    fun `el canal raiz tampoco aparece en una fila de canales`() {
        val module = parser.parseModule(
            """
            {"type":"CHANNELS","title":"Canales","itemRows":[
              {"title":"atresplayer","type":"CHANNEL","contentId":"5a6b32667ed1a834493ec03b",
               "link":{"href":"https://api.atresplayer.com/client/v1/page/channel/5a6b32667ed1a834493ec03b","pageType":"CHANNEL"}},
              {"title":"laSexta","type":"CHANNEL","contentId":"5a6a172c7ed1a834493ebf6b",
               "link":{"href":"https://api.atresplayer.com/client/v1/page/channel/5a6a172c7ed1a834493ebf6b","pageType":"CHANNEL"}}
            ]}
            """.trimIndent(),
        )
        assertFalse(module.items.any { it.id == "5a6b32667ed1a834493ec03b" })
        assertTrue(module.items.any { it.title == "laSexta" })
    }
}
