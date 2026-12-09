package com.sweetcode.viby.playback

import com.sweetcode.viby.playback.IdsAuto.Destino
import com.sweetcode.viby.playback.IdsAuto.TipoLista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdsAutoTest {

    private val cancionSaf =
        "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FBad%20Bunny%2Fa.mp3"

    @Test
    fun `una cancion dentro de una lista vuelve con su lista`() {
        val pl = IdsAuto.lista(TipoLista.PLAYLIST, "3f2a-uuid")
        val id = IdsAuto.cancion(pl, cancionSaf)
        assertEquals(Destino.Cancion(pl, cancionSaf), IdsAuto.leer(id))
    }

    @Test
    fun `listas fijas y con clave`() {
        assertEquals(Destino.DeLista(IdsAuto.Lista(TipoLista.TODAS)), IdsAuto.leer(IdsAuto.lista(TipoLista.TODAS).id))
        assertEquals(Destino.DeLista(IdsAuto.Lista(TipoLista.TOP)), IdsAuto.leer("lista:top"))
        assertEquals(Destino.DeLista(IdsAuto.Lista(TipoLista.ARTISTA, "badbunny")), IdsAuto.leer("lista:ar:badbunny"))
        assertEquals(Destino.DeLista(IdsAuto.Lista(TipoLista.MEZCLA, "diaria")), IdsAuto.leer("lista:mz:diaria"))
        // "lista:todasx" no es "todas".
        assertEquals(Destino.Suelto("lista:todasx"), IdsAuto.leer("lista:todasx"))
    }

    @Test
    fun `aleatorio, estacion, carpetas y sueltos`() {
        val fav = IdsAuto.lista(TipoLista.FAVORITOS)
        assertEquals(Destino.Aleatorio(fav), IdsAuto.leer(IdsAuto.aleatorio(fav)))
        assertEquals(Destino.Estacion("pantano-pop"), IdsAuto.leer(IdsAuto.estacion("pantano-pop")))
        assertEquals(Destino.TodoAleatorio, IdsAuto.leer(IdsAuto.TODO_ALEATORIO))
        assertEquals(Destino.Carpeta(IdsAuto.CAIMAN), IdsAuto.leer(IdsAuto.CAIMAN))
        assertEquals(Destino.Suelto(cancionSaf), IdsAuto.leer(cancionSaf))
    }

    @Test
    fun `lo buscado no puede romper el id`() {
        val bq = IdsAuto.lista(TipoLista.BUSQUEDA, "rock | pop")
        val id = IdsAuto.cancion(bq, cancionSaf)
        assertEquals(Destino.Cancion(IdsAuto.Lista(TipoLista.BUSQUEDA, "rock   pop"), cancionSaf), IdsAuto.leer(id))
    }

    @Test
    fun `busqueda sin acentos ni mayusculas`() {
        assertEquals("rosalia", IdsAuto.normalizar("¡Rosalía!"))
        assertTrue(IdsAuto.coincide("rosalia despecha", "DESPECHÁ", "Rosalía"))
        assertFalse(IdsAuto.coincide("rosalia motomami", "Despechá", "Rosalía"))
        assertFalse(IdsAuto.coincide("   ", "lo que sea"))
        assertTrue(IdsAuto.mismoNombre("bad bunny", "Bad Bunny"))
        assertFalse(IdsAuto.mismoNombre("bad", "Bad Bunny"))
    }
}
