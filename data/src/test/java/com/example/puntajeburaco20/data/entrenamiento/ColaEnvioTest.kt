package com.example.puntajeburaco20.data.entrenamiento

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ColaEnvioTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private fun datos(id: String) = FotoEnCola(
        id = id,
        etiquetas = "8 0.5 0.5 0.1 0.2",
        meta = MetaFoto(
            fechaMs = 0,
            app = "1.0",
            dispositivo = "Prueba",
            android = 34,
            ancho = 4,
            alto = 3,
            corregida = false,
            detectadas = emptyList(),
            finales = emptyList(),
        ),
    )

    @Test
    fun `lo que se agrega se lee igual, en orden de llegada, hasta que se quita`() {
        val cola = ColaEnvio(carpeta.root)
        cola.agregar(datos("0002-b"), byteArrayOf(2))
        cola.agregar(datos("0001-a"), byteArrayOf(1))

        assertEquals(listOf("0001-a", "0002-b"), cola.pendientes())
        val (leidos, jpeg) = checkNotNull(cola.leer("0002-b"))
        assertEquals(datos("0002-b"), leidos)
        assertArrayEquals(byteArrayOf(2), jpeg)

        cola.quitar("0001-a")
        assertEquals(listOf("0002-b"), cola.pendientes())
    }

    @Test
    fun `con la cola llena se descartan las mas viejas`() {
        val cola = ColaEnvio(carpeta.root, maximo = 2)

        listOf("0001", "0002", "0003").forEach { cola.agregar(datos(it), byteArrayOf(0)) }

        assertEquals(listOf("0002", "0003"), cola.pendientes())
        assertEquals(4, carpeta.root.listFiles()!!.size)
    }

    @Test
    fun `una foto escrita a medias no cuenta y se limpia al agregar otra`() {
        val cola = ColaEnvio(carpeta.root)
        File(carpeta.root, "0001.jpg").writeBytes(byteArrayOf(1))
        File(carpeta.root, "0001.json.tmp").writeText("{")

        assertEquals(emptyList<String>(), cola.pendientes())
        cola.agregar(datos("0002"), byteArrayOf(2))

        assertEquals(setOf("0002.jpg", "0002.json"), carpeta.root.list()!!.toSet())
    }

    @Test
    fun `una foto ilegible se quita al leerla`() {
        val cola = ColaEnvio(carpeta.root)
        File(carpeta.root, "0001.json").writeText("no es json")

        assertNull(cola.leer("0001"))
        assertEquals(emptyList<String>(), cola.pendientes())
    }
}
