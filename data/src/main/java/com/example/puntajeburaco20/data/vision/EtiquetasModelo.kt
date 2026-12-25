package com.example.puntajeburaco20.data.vision

import android.content.Context

/**
 * Los nombres de las clases del modelo, uno por línea en `assets/` y en el mismo orden que el
 * modelo. Los usan el detector y el envío de fotos, que escribe las etiquetas en formato YOLO (con
 * el número de clase, no el nombre).
 */
internal object EtiquetasModelo {

    const val ARCHIVO = "labels.txt"

    fun leer(context: Context): List<String> =
        context.assets.open(ARCHIVO).bufferedReader().useLines { lineas ->
            lineas.map { it.trim() }.takeWhile { it.isNotEmpty() }.toList()
        }
}
