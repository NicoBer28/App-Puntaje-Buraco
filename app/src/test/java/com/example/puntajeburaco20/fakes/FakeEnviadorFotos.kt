package com.example.puntajeburaco20.fakes

import android.graphics.Bitmap
import com.example.puntajeburaco20.data.entrenamiento.EnviadorFotos
import com.example.puntajeburaco20.domain.model.FichaDetectada

/** Anota lo que se encola en lugar de enviarlo. */
class FakeEnviadorFotos(override val disponible: Boolean = true) : EnviadorFotos {

    data class Encolada(val foto: Bitmap, val detectadas: List<FichaDetectada>, val finales: List<FichaDetectada>)

    val encoladas = mutableListOf<Encolada>()

    override fun encolar(foto: Bitmap, detectadas: List<FichaDetectada>, finales: List<FichaDetectada>) {
        encoladas += Encolada(foto, detectadas, finales)
    }
}
