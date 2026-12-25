package com.example.puntajeburaco20.data.entrenamiento

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import com.example.puntajeburaco20.data.vision.EtiquetasModelo
import com.example.puntajeburaco20.domain.model.FichaDetectada
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Guarda cada foto en la [ColaEnvio] y deja a [EnvioFotosWorker] la tarea de mandarla. */
@Singleton
class WorkManagerEnviadorFotos @Inject constructor(
    @ApplicationContext private val contexto: Context,
) : EnviadorFotos {

    override val disponible: Boolean = DestinoEnvio.configurado != null

    private val cola = EnvioFotosWorker.colaDe(contexto)
    private val limite = LimiteEnvios(MAXIMO_POR_HORA, HORA_MS)
    private val clases by lazy { EtiquetasModelo.leer(contexto) }
    private val version by lazy { versionApp() }

    override fun encolar(foto: Bitmap, detectadas: List<FichaDetectada>, finales: List<FichaDetectada>) {
        if (!disponible) return
        val ahora = System.currentTimeMillis()
        if (!limite.permitir(ahora)) {
            Log.w(ETIQUETA_LOG, "Más de $MAXIMO_POR_HORA fotos en una hora: esta no se envía")
            return
        }
        // La fecha al principio ordena la cola; el resto lo hace único.
        val id = String.format(Locale.ROOT, "%013d-%s", ahora, UUID.randomUUID().toString().take(LARGO_SUFIJO_ID))
        val meta = MetaFoto(
            fechaMs = ahora,
            app = version,
            dispositivo = "${Build.MANUFACTURER} ${Build.MODEL}",
            android = Build.VERSION.SDK_INT,
            ancho = foto.width,
            alto = foto.height,
            corregida = detectadas != finales,
            detectadas = detectadas.map(FichaEnviada::de),
            finales = finales.map(FichaEnviada::de),
        )
        cola.agregar(FotoEnCola(id, FormatoEnvio.etiquetasYolo(finales, clases), meta), comprimir(foto))
        EnvioFotosWorker.programar(contexto)
    }

    /** JPEG de calidad suficiente para entrenar; si queda muy pesado, se baja la calidad. */
    private fun comprimir(foto: Bitmap): ByteArray {
        var jpeg = ByteArray(0)
        for (calidad in CALIDADES_JPEG) {
            jpeg = ByteArrayOutputStream().use { salida ->
                foto.compress(Bitmap.CompressFormat.JPEG, calidad, salida)
                salida.toByteArray()
            }
            if (jpeg.size <= MAXIMO_BYTES_JPEG) break
        }
        return jpeg
    }

    private fun versionApp(): String = try {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            contexto.packageManager.getPackageInfo(contexto.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            contexto.packageManager.getPackageInfo(contexto.packageName, 0)
        }
        info.versionName.orEmpty()
    } catch (_: PackageManager.NameNotFoundException) {
        ""
    }

    private companion object {
        const val ETIQUETA_LOG = "EnvioFotos"
        const val MAXIMO_POR_HORA = 30
        const val HORA_MS = 60 * 60 * 1000L
        const val LARGO_SUFIJO_ID = 8

        /** Debajo del tope del script (5 MB), con margen. */
        const val MAXIMO_BYTES_JPEG = 4 * 1024 * 1024
        val CALIDADES_JPEG = listOf(88, 75, 60)
    }
}
