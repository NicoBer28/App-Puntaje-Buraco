package com.example.puntajeburaco20.data.entrenamiento

import android.graphics.Bitmap
import com.example.puntajeburaco20.domain.model.FichaDetectada

/**
 * Junta fotos de fichas, con lo que se corrigió a mano, para reentrenar el detector (ver
 * scripts/envio-fotos/README.md).
 */
interface EnviadorFotos {

    /** Si este build tiene adónde enviar. Si no, [encolar] no hace nada. */
    val disponible: Boolean

    /**
     * Guarda la [foto] para enviarla cuando haya Wi-Fi, aunque la app se cierre antes. [detectadas]
     * es lo que vio el detector y [finales] lo que quedó después de corregir. Comprime la foto: es
     * lento, llamar fuera del hilo principal.
     */
    fun encolar(foto: Bitmap, detectadas: List<FichaDetectada>, finales: List<FichaDetectada>)
}
