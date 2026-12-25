package com.example.puntajeburaco20.data.entrenamiento

import com.example.puntajeburaco20.domain.model.CajaNormalizada
import com.example.puntajeburaco20.domain.model.FichaDetectada
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatoEnvioTest {

    private val clases = listOf("1", "10", "11", "12", "13", "2", "3", "4", "5", "6", "7", "8", "9", "C")

    private fun ficha(etiqueta: String, izquierda: Float, arriba: Float, derecha: Float, abajo: Float) =
        FichaDetectada(etiqueta, 1f, CajaNormalizada(izquierda, arriba, derecha, abajo))

    @Test
    fun `las etiquetas YOLO usan el numero de clase de labels txt y el centro y tamano de la caja`() {
        val etiquetas = FormatoEnvio.etiquetasYolo(
            listOf(ficha("5", 0.1f, 0.2f, 0.3f, 0.6f), ficha("C", 0.5f, 0.5f, 0.75f, 1f)),
            clases,
        )

        assertEquals("8 0.200000 0.400000 0.200000 0.400000\n13 0.625000 0.750000 0.250000 0.500000", etiquetas)
    }

    @Test
    fun `una etiqueta que no es del modelo se omite`() {
        assertEquals("", FormatoEnvio.etiquetasYolo(listOf(ficha("99", 0f, 0f, 1f, 1f)), clases))
    }

    @Test
    fun `una caja que se sale de la foto se recorta, y una sin ancho se omite`() {
        val etiquetas = FormatoEnvio.etiquetasYolo(
            listOf(ficha("1", -0.1f, -0f, 0.3f, 0.5f), ficha("2", 1.1f, 0f, 1.2f, 1f)),
            clases,
        )

        assertEquals("0 0.150000 0.250000 0.300000 0.500000", etiquetas)
    }

    @Test
    fun `las etiquetas usan punto decimal aunque el telefono este en castellano`() {
        val anterior = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("es-AR"))
        try {
            val etiquetas = FormatoEnvio.etiquetasYolo(listOf(ficha("1", 0f, 0f, 0.5f, 0.5f)), clases)
            assertFalse(etiquetas.contains(','))
        } finally {
            java.util.Locale.setDefault(anterior)
        }
    }

    @Test
    fun `la respuesta del script decide si la foto sale de la cola`() {
        assertEquals(ResultadoEnvio.ENVIADA, FormatoEnvio.interpretar("""{"ok":true}"""))
        assertEquals(ResultadoEnvio.RECHAZADA, FormatoEnvio.interpretar("""{"ok":false,"error":"invalido"}"""))
        assertEquals(ResultadoEnvio.REINTENTAR, FormatoEnvio.interpretar("""{"ok":false,"error":"limite"}"""))
        assertEquals(ResultadoEnvio.REINTENTAR, FormatoEnvio.interpretar("""{"ok":false,"error":"clave"}"""))
        assertEquals(ResultadoEnvio.REINTENTAR, FormatoEnvio.interpretar("""{"ok":false,"error":"lleno"}"""))
    }

    @Test
    fun `sin respuesta, o con una pagina de error de Google, se reintenta`() {
        assertEquals(ResultadoEnvio.REINTENTAR, FormatoEnvio.interpretar(null))
        assertEquals(ResultadoEnvio.REINTENTAR, FormatoEnvio.interpretar("<!DOCTYPE html><html>Error</html>"))
    }

    @Test
    fun `el limite acepta hasta el maximo por ventana y vuelve a aceptar cuando pasa`() {
        val limite = LimiteEnvios(maximo = 2, ventanaMs = 1_000)

        assertTrue(limite.permitir(0))
        assertTrue(limite.permitir(100))
        assertFalse(limite.permitir(900))
        assertTrue(limite.permitir(1_000))
        assertFalse(limite.permitir(1_050))
        assertTrue(limite.permitir(1_100))
    }
}
