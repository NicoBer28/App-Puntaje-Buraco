package com.example.puntajeburaco20.data.entrenamiento

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.puntajeburaco20.data.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Manda al script las fotos de la [ColaEnvio], de la más vieja a la más nueva. Corre solo con
 * Wi-Fi; si algo falla, WorkManager lo vuelve a intentar más tarde (cada vez espera más).
 */
class EnvioFotosWorker(contexto: Context, parametros: WorkerParameters) : CoroutineWorker(contexto, parametros) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val destino = DestinoEnvio.configurado ?: return@withContext Result.success()
        val cola = colaDe(applicationContext)
        for (id in cola.pendientes()) {
            val (datos, jpeg) = cola.leer(id) ?: continue
            val pedido = PedidoEnvio(
                clave = destino.clave,
                id = datos.id,
                imagen = Base64.encodeToString(jpeg, Base64.NO_WRAP),
                etiquetas = datos.etiquetas,
                meta = datos.meta,
            )
            val respuesta = try {
                publicar(destino.url, FormatoEnvio.json.encodeToString(pedido).toByteArray())
            } catch (e: IOException) {
                Log.i(ETIQUETA_LOG, "No se pudo enviar la foto $id", e)
                null
            }
            when (FormatoEnvio.interpretar(respuesta)) {
                ResultadoEnvio.ENVIADA -> cola.quitar(id)
                ResultadoEnvio.RECHAZADA -> {
                    Log.w(ETIQUETA_LOG, "El script rechazó la foto $id: $respuesta")
                    cola.quitar(id)
                }
                ResultadoEnvio.REINTENTAR -> {
                    Log.i(ETIQUETA_LOG, "Foto $id sin enviar, se reintenta más tarde: $respuesta")
                    return@withContext Result.retry()
                }
            }
        }
        Result.success()
    }

    /**
     * Hace el POST y devuelve el cuerpo de la respuesta, o `null` si no fue un 200. Apps Script
     * contesta un POST con una redirección a otra dirección donde está la respuesta: se sigue a
     * mano, con GET, porque HttpURLConnection no siempre sigue redirecciones a otro dominio.
     */
    private fun publicar(url: String, cuerpo: ByteArray): String? {
        var conexion = abrir(URL(url)).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setFixedLengthStreamingMode(cuerpo.size)
        }
        try {
            conexion.outputStream.use { it.write(cuerpo) }
            var redirecciones = 0
            while (conexion.responseCode in 300..399 && redirecciones++ < MAXIMO_REDIRECCIONES) {
                val siguiente = URL(conexion.url, conexion.getHeaderField("Location") ?: return null)
                if (siguiente.protocol != "https") return null
                conexion.disconnect()
                conexion = abrir(siguiente)
            }
            if (conexion.responseCode != HttpURLConnection.HTTP_OK) return null
            return conexion.inputStream.bufferedReader().use { it.readText().take(MAXIMO_RESPUESTA) }
        } finally {
            conexion.disconnect()
        }
    }

    private fun abrir(url: URL) = (url.openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = TIEMPO_CONEXION_MS
        readTimeout = TIEMPO_LECTURA_MS
    }

    companion object {
        private const val ETIQUETA_LOG = "EnvioFotos"
        private const val NOMBRE_TRABAJO = "envioFotos"
        private const val CARPETA_COLA = "envio_fotos"
        private const val MAXIMO_REDIRECCIONES = 5
        private const val MAXIMO_RESPUESTA = 2_000
        private const val TIEMPO_CONEXION_MS = 30_000
        private const val TIEMPO_LECTURA_MS = 90_000
        private const val ESPERA_INICIAL_REINTENTO_MIN = 15L

        fun colaDe(contexto: Context) = ColaEnvio(File(contexto.filesDir, CARPETA_COLA))

        /**
         * Pide enviar lo que haya en la cola apenas haya Wi-Fi. Si ya hay un envío en curso, este
         * queda a continuación: así no se pierde una foto que llegó mientras el otro terminaba.
         */
        fun programar(contexto: Context) {
            val pedido = OneTimeWorkRequestBuilder<EnvioFotosWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, ESPERA_INICIAL_REINTENTO_MIN, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(contexto)
                .enqueueUniqueWork(NOMBRE_TRABAJO, ExistingWorkPolicy.APPEND_OR_REPLACE, pedido)
        }
    }
}

/** Adónde se envían las fotos. Viene de local.properties al compilar (ver data/build.gradle.kts). */
internal data class DestinoEnvio(val url: String, val clave: String) {
    companion object {
        val configurado: DestinoEnvio? = run {
            val url = BuildConfig.URL_ENVIO_FOTOS?.takeIf { it.startsWith("https://") }
            val clave = BuildConfig.CLAVE_ENVIO_FOTOS?.takeIf { it.isNotBlank() }
            if (url != null && clave != null) DestinoEnvio(url, clave) else null
        }
    }
}
