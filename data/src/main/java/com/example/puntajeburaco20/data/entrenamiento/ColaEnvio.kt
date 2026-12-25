package com.example.puntajeburaco20.data.entrenamiento

import kotlinx.serialization.SerializationException
import java.io.File
import java.io.IOException

/**
 * Fotos que esperan a ser enviadas, guardadas en [carpeta] para que sobrevivan a que se cierre la
 * app o se apague el teléfono. Cada foto son dos archivos: `<id>.jpg` y `<id>.json` (un
 * [FotoEnCola]). El `.json` se escribe último, así que una foto está completa cuando él existe.
 *
 * Los ids empiezan con la fecha, así que el orden alfabético es el de llegada. Escribe uno solo
 * (el que encola) y lee y borra otro (el que envía); por eso solo [agregar] está sincronizado.
 */
class ColaEnvio(private val carpeta: File, private val maximo: Int = MAXIMO_EN_COLA) {

    /**
     * Guarda una foto. Si ya hay [maximo] esperando, se descartan las más viejas: sin Wi-Fi por
     * mucho tiempo, la cola no puede llenar el teléfono.
     */
    @Synchronized
    fun agregar(datos: FotoEnCola, jpeg: ByteArray) {
        if (!carpeta.isDirectory && !carpeta.mkdirs()) throw IOException("No se pudo crear $carpeta")
        limpiarIncompletas()
        pendientes().dropLast(maximo - 1).forEach(::quitar)

        val imagen = File(carpeta, "${datos.id}$EXTENSION_IMAGEN")
        val meta = File(carpeta, "${datos.id}$EXTENSION_DATOS")
        escribirYRenombrar(imagen) { it.writeBytes(jpeg) }
        escribirYRenombrar(meta) { it.writeText(FormatoEnvio.json.encodeToString(datos)) }
    }

    /** Los ids de las fotos completas, de la más vieja a la más nueva. */
    fun pendientes(): List<String> =
        carpeta.listFiles { archivo -> archivo.name.endsWith(EXTENSION_DATOS) }
            .orEmpty()
            .map { it.name.removeSuffix(EXTENSION_DATOS) }
            .sorted()

    /** Los datos y los bytes de la foto, o `null` si ya no está o quedó ilegible (y entonces se quita). */
    fun leer(id: String): Pair<FotoEnCola, ByteArray>? {
        val imagen = File(carpeta, "$id$EXTENSION_IMAGEN")
        val meta = File(carpeta, "$id$EXTENSION_DATOS")
        return try {
            FormatoEnvio.json.decodeFromString<FotoEnCola>(meta.readText()) to imagen.readBytes()
        } catch (_: IOException) {
            quitar(id)
            null
        } catch (_: SerializationException) {
            quitar(id)
            null
        } catch (_: IllegalArgumentException) {
            quitar(id)
            null
        }
    }

    fun quitar(id: String) {
        // Primero el .json: sin él la foto deja de contar como pendiente aunque el .jpg quede.
        File(carpeta, "$id$EXTENSION_DATOS").delete()
        File(carpeta, "$id$EXTENSION_IMAGEN").delete()
    }

    /** Restos de una escritura cortada (la app se cerró a la mitad): temporales y JPEG sin su .json. */
    private fun limpiarIncompletas() {
        val completas = pendientes().toSet()
        carpeta.listFiles().orEmpty()
            .filter { archivo ->
                archivo.name.endsWith(EXTENSION_TEMPORAL) ||
                    archivo.name.endsWith(EXTENSION_IMAGEN) && archivo.name.removeSuffix(EXTENSION_IMAGEN) !in completas
            }
            .forEach { it.delete() }
    }

    /** Escribe en un temporal y lo renombra: así nunca queda un archivo a medio escribir con el nombre final. */
    private fun escribirYRenombrar(destino: File, escribir: (File) -> Unit) {
        val temporal = File(destino.path + EXTENSION_TEMPORAL)
        escribir(temporal)
        if (!temporal.renameTo(destino)) {
            temporal.delete()
            throw IOException("No se pudo guardar $destino")
        }
    }

    companion object {
        /** Unos 100 MB como mucho, con fotos de 2 MB. */
        const val MAXIMO_EN_COLA = 50

        private const val EXTENSION_IMAGEN = ".jpg"
        private const val EXTENSION_DATOS = ".json"
        private const val EXTENSION_TEMPORAL = ".tmp"
    }
}
