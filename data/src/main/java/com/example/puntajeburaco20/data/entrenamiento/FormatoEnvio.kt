package com.example.puntajeburaco20.data.entrenamiento

import com.example.puntajeburaco20.domain.model.FichaDetectada
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

/** Una ficha tal como se envía: lo que dice, con qué confianza y dónde está (de 0 a 1). */
@Serializable
data class FichaEnviada(
    val etiqueta: String,
    val confianza: Float,
    val izquierda: Float,
    val arriba: Float,
    val derecha: Float,
    val abajo: Float,
) {
    companion object {
        fun de(ficha: FichaDetectada) = FichaEnviada(
            etiqueta = ficha.etiqueta,
            confianza = ficha.confianza,
            izquierda = ficha.caja.izquierda,
            arriba = ficha.caja.arriba,
            derecha = ficha.caja.derecha,
            abajo = ficha.caja.abajo,
        )
    }
}

/**
 * Lo que acompaña a cada foto, para entender los errores del detector. No lleva nada de quién la
 * sacó: ni la cuenta ni los nombres de los jugadores.
 */
@Serializable
data class MetaFoto(
    val version: Int = FormatoEnvio.VERSION,
    val fechaMs: Long,
    val app: String,
    val dispositivo: String,
    val android: Int,
    val ancho: Int,
    val alto: Int,
    /** Si se corrigió algo a mano: esas son las fotos que más le enseñan al modelo. */
    val corregida: Boolean,
    /** Lo que vio el detector. */
    val detectadas: List<FichaEnviada>,
    /** Lo que quedó después de corregir: lo que vale como etiqueta. */
    val finales: List<FichaEnviada>,
)

/** Lo que queda en la cola por cada foto, al lado del JPEG. */
@Serializable
data class FotoEnCola(val id: String, val etiquetas: String, val meta: MetaFoto)

/** El cuerpo del pedido al script (ver scripts/envio-fotos/Codigo.gs). [imagen] es el JPEG en base64. */
@Serializable
data class PedidoEnvio(
    val clave: String,
    val id: String,
    val imagen: String,
    val etiquetas: String,
    val meta: MetaFoto,
)

@Serializable
private data class RespuestaEnvio(val ok: Boolean = false, val error: String? = null)

/** Qué hacer con una foto después de intentar enviarla. */
enum class ResultadoEnvio {
    /** Llegó: se saca de la cola. */
    ENVIADA,

    /** El script la rechazó por su contenido: reintentar no cambia nada, se saca de la cola. */
    RECHAZADA,

    /** Sin conexión, script caído o lleno, límite alcanzado: queda en la cola para más tarde. */
    REINTENTAR,
}

object FormatoEnvio {

    /** Sube cuando cambia el formato, para que los scripts de entrenamiento sepan qué leen. */
    const val VERSION = 1

    val json = Json { ignoreUnknownKeys = true }

    /**
     * Una línea por ficha en el formato de etiquetas de YOLO: `clase cx cy ancho alto`, con la clase
     * como su posición en [clases] (el orden de labels.txt) y el resto relativo a la imagen. Una
     * etiqueta que no está en [clases] se omite. Las cajas se recortan a la imagen (una agregada a
     * mano puede salirse un poco), y las que quedan sin ancho o sin alto se omiten.
     */
    fun etiquetasYolo(fichas: List<FichaDetectada>, clases: List<String>): String =
        fichas.mapNotNull { ficha ->
            val clase = clases.indexOf(ficha.etiqueta).takeIf { it >= 0 } ?: return@mapNotNull null
            val izquierda = ficha.caja.izquierda.enLaImagen()
            val arriba = ficha.caja.arriba.enLaImagen()
            val derecha = ficha.caja.derecha.enLaImagen()
            val abajo = ficha.caja.abajo.enLaImagen()
            if (derecha <= izquierda || abajo <= arriba) return@mapNotNull null
            String.format(
                Locale.ROOT,
                "%d %.6f %.6f %.6f %.6f",
                clase,
                (izquierda + derecha) / 2f,
                (arriba + abajo) / 2f,
                derecha - izquierda,
                abajo - arriba,
            )
        }.joinToString("\n")

    /** Entre 0 y 1. Sumar 0 convierte -0.0 en 0.0, que si no se escribiría «-0.000000». */
    private fun Float.enLaImagen(): Float = coerceIn(0f, 1f) + 0f

    /** Lee la respuesta del script; `null` es que no hubo respuesta (sin conexión, error HTTP). */
    fun interpretar(respuesta: String?): ResultadoEnvio {
        if (respuesta == null) return ResultadoEnvio.REINTENTAR
        val leida = try {
            json.decodeFromString<RespuestaEnvio>(respuesta)
        } catch (_: SerializationException) {
            // Google devuelve una página HTML si el script no existe o no está publicado para todos.
            return ResultadoEnvio.REINTENTAR
        } catch (_: IllegalArgumentException) {
            return ResultadoEnvio.REINTENTAR
        }
        return when {
            leida.ok -> ResultadoEnvio.ENVIADA
            leida.error == ERROR_INVALIDO -> ResultadoEnvio.RECHAZADA
            // "clave", "limite", "lleno" o uno desconocido: puede arreglarse del lado del script.
            else -> ResultadoEnvio.REINTENTAR
        }
    }

    private const val ERROR_INVALIDO = "invalido"
}

/**
 * Cuántas fotos se aceptan por [ventanaMs]. Es un resguardo por si un error de la app intenta
 * mandar fotos sin parar: el límite que importa es el del script, que no depende del teléfono.
 */
class LimiteEnvios(private val maximo: Int, private val ventanaMs: Long) {

    private val aceptadas = java.util.ArrayDeque<Long>()

    /** Si se puede enviar una foto [ahora] (en ms). Si se puede, la cuenta. */
    @Synchronized
    fun permitir(ahora: Long): Boolean {
        while ((aceptadas.peekFirst() ?: Long.MAX_VALUE) <= ahora - ventanaMs) aceptadas.pollFirst()
        if (aceptadas.size >= maximo) return false
        aceptadas.addLast(ahora)
        return true
    }
}
