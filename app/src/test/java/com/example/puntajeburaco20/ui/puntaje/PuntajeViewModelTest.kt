package com.example.puntajeburaco20.ui.puntaje

import android.graphics.Bitmap
import com.example.puntajeburaco20.R
import com.example.puntajeburaco20.domain.model.CajaNormalizada
import com.example.puntajeburaco20.domain.model.FichaDetectada
import com.example.puntajeburaco20.domain.model.Jugador
import com.example.puntajeburaco20.domain.model.LadoEquipo
import com.example.puntajeburaco20.domain.model.LimitePuntos
import com.example.puntajeburaco20.domain.model.Partida
import com.example.puntajeburaco20.domain.model.PuntajeRonda
import com.example.puntajeburaco20.domain.service.CalculadoraPuntosFichas
import com.example.puntajeburaco20.domain.usecase.RegistrarResultadoPartidaUseCase
import com.example.puntajeburaco20.fakes.FakeDetectorFichas
import com.example.puntajeburaco20.fakes.FakeEnviadorFotos
import com.example.puntajeburaco20.fakes.FakePartidaEnCursoRepository
import com.example.puntajeburaco20.fakes.FakePartidasJugadasRepository
import com.example.puntajeburaco20.fakes.FakePreferenciasRepository
import com.example.puntajeburaco20.fakes.MainDispatcherRule
import com.example.puntajeburaco20.fakes.jugador
import com.example.puntajeburaco20.ui.common.UiText
import com.example.puntajeburaco20.ui.puntaje.PuntajeViewModel.Evento
import com.example.puntajeburaco20.ui.puntaje.PuntajeViewModel.RondaIngresada
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PuntajeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val ana = jugador("Ana")
    private val beto = jugador("Beto")
    private val repositorio = FakePartidaEnCursoRepository(Partida.nueva(listOf(ana, beto)))
    private val partidasJugadas = FakePartidasJugadasRepository()
    private val detector = FakeDetectorFichas()
    private val preferencias = FakePreferenciasRepository()
    private val enviador = FakeEnviadorFotos()

    private fun crearViewModel() = PuntajeViewModel(
        partidaEnCurso = repositorio,
        preferencias = preferencias,
        registrarResultado = RegistrarResultadoPartidaUseCase(partidasJugadas),
        calculadora = CalculadoraPuntosFichas(),
        detector = detector,
        enviadorFotos = enviador,
        io = mainDispatcherRule.dispatcher,
    )

    private fun TestScope.eventosDe(viewModel: PuntajeViewModel): List<Evento> {
        val eventos = mutableListOf<Evento>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.eventos.toList(eventos) }
        return eventos
    }

    private fun comienza(jugador: Jugador) = Evento.AvisarQuienEmpieza(jugador)

    @Test
    fun `al entrar se carga la partida guardada y se avisa quien empieza`() = runTest {
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)

        assertEquals(repositorio.partida, viewModel.partida.value)
        assertEquals(listOf(comienza(ana)), eventos)
    }

    @Test
    fun `si no hay partida guardada se sale de la pantalla`() = runTest {
        repositorio.partida = null
        val viewModel = crearViewModel()

        assertEquals(listOf(Evento.Salir), eventosDe(viewModel))
    }

    @Test
    fun `sumar una ronda completa actualiza, guarda y limpia los campos`() = runTest {
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)

        viewModel.sumarRonda(RondaIngresada("100", "30", "-50", " 20 "))

        val partida = viewModel.partida.value!!
        assertEquals(130, partida.totalUno)
        assertEquals(-30, partida.totalDos)
        assertEquals(PuntajeRonda(-50, 20), partida.ultimaRonda.equipoDos)
        assertEquals(partida, repositorio.partida)
        assertEquals(listOf(comienza(ana), Evento.LimpiarRonda, comienza(beto)), eventos)
    }

    @Test
    fun `una ronda incompleta o invalida no se suma`() = runTest {
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)
        val completeCampos = Evento.Mensaje(UiText.de(R.string.error_complete_campos))

        viewModel.sumarRonda(RondaIngresada("100", "", "0", "0"))
        viewModel.sumarRonda(RondaIngresada("100", "-", "0", "0"))

        assertEquals(0, viewModel.partida.value!!.totalUno)
        assertEquals(listOf(comienza(ana), completeCampos, completeCampos), eventos)
    }

    @Test
    fun `una ronda vacia solo recuerda quien empieza`() = runTest {
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)

        viewModel.sumarRonda(RondaIngresada("", "", "", ""))

        assertEquals(listOf(comienza(ana), comienza(ana)), eventos)
    }

    @Test
    fun `deshacer la ultima ronda la quita, guarda y avisa quien empieza`() = runTest {
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)
        viewModel.sumarRonda(RondaIngresada("100", "30", "0", "0"))

        viewModel.deshacerRonda()

        val partida = viewModel.partida.value!!
        assertEquals(0, partida.totalUno)
        assertTrue(partida.rondas.isEmpty())
        assertEquals(partida, repositorio.partida)
        assertEquals(
            listOf(Evento.Mensaje(UiText.de(R.string.mensaje_ronda_deshecha)), comienza(ana)),
            eventos.takeLast(2),
        )
    }

    @Test
    fun `sin rondas no hay nada que deshacer`() = runTest {
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)

        viewModel.deshacerRonda()

        assertEquals(listOf(comienza(ana)), eventos)
    }

    @Test
    fun `finalizar guarda la partida terminada en el historial`() = runTest {
        val viewModel = crearViewModel()

        viewModel.finalizar(LadoEquipo.UNO)

        assertTrue(viewModel.partida.value!!.terminada)
        assertTrue(repositorio.partida!!.terminada)
        assertEquals(LadoEquipo.UNO, partidasJugadas.guardadas.single().partida.ganador)
        assertEquals(viewModel.partida.value, partidasJugadas.guardadas.single().partida)
    }

    @Test
    fun `si no se puede registrar el resultado se avisa pero la partida queda terminada`() = runTest {
        partidasJugadas.error = IllegalStateException("sin conexión")
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)

        viewModel.finalizar(LadoEquipo.DOS)

        assertTrue(viewModel.partida.value!!.terminada)
        assertEquals(
            Evento.Mensaje(UiText.de(R.string.error_guardar_resultado, "sin conexión")),
            eventos.last(),
        )
    }

    @Test
    fun `una partida terminada no acepta rondas al volver a abrirla`() = runTest {
        repositorio.partida = repositorio.partida!!.finalizar(LadoEquipo.UNO)
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)

        viewModel.sumarRonda(RondaIngresada("1", "1", "1", "1"))

        assertEquals(0, viewModel.partida.value!!.totalUno)
        assertTrue(eventos.isEmpty())
    }

    @Test
    fun `con el limite activo, al llegar se pide confirmar antes de anotar la ronda`() = runTest {
        preferencias.limitePuntos.value = LimitePuntos(puntos = 3000, activo = true)
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)

        viewModel.sumarRonda(RondaIngresada("3000", "50", "1000", "0"))

        val pendiente = viewModel.ganadorPorLimite.value!!
        assertEquals(LadoEquipo.UNO, pendiente.lado)
        assertEquals(3050, pendiente.partida.totalUno)
        assertEquals(3000, pendiente.limite)
        // Todavía no pasó nada: ni la ronda anotada, ni los campos limpios, ni el resultado guardado.
        assertTrue(viewModel.partida.value!!.rondas.isEmpty())
        assertEquals(listOf(comienza(ana)), eventos)
        assertTrue(partidasJugadas.guardadas.isEmpty())
    }

    @Test
    fun `confirmar al ganador anota la ronda, termina la partida y registra el resultado`() = runTest {
        preferencias.limitePuntos.value = LimitePuntos(puntos = 3000, activo = true)
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)
        viewModel.sumarRonda(RondaIngresada("1000", "0", "3000", "200"))

        viewModel.confirmarGanador()

        val partida = viewModel.partida.value!!
        assertNull(viewModel.ganadorPorLimite.value)
        assertEquals(LadoEquipo.DOS, partida.ganador)
        assertEquals(3200, partida.totalDos)
        assertEquals(Evento.LimpiarRonda, eventos.last())
        assertEquals(partida, repositorio.partida)
        assertEquals(partida, partidasJugadas.guardadas.single().partida)
    }

    @Test
    fun `corregir la ronda no anota nada y deja seguir jugando`() = runTest {
        preferencias.limitePuntos.value = LimitePuntos(puntos = 3000, activo = true)
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)
        viewModel.sumarRonda(RondaIngresada("3000", "0", "100", "0"))

        viewModel.corregirRonda()

        assertNull(viewModel.ganadorPorLimite.value)
        assertTrue(viewModel.partida.value!!.rondas.isEmpty())
        assertEquals(listOf(comienza(ana)), eventos)

        // Era 300 y no 3000: la ronda corregida se anota como cualquier otra.
        viewModel.sumarRonda(RondaIngresada("300", "0", "100", "0"))
        assertNull(viewModel.ganadorPorLimite.value)
        assertEquals(300, viewModel.partida.value!!.totalUno)
        assertFalse(viewModel.partida.value!!.terminada)
    }

    @Test
    fun `sin el limite activo, o llegando empatados, la ronda se anota y se sigue jugando`() = runTest {
        val viewModel = crearViewModel()

        viewModel.sumarRonda(RondaIngresada("3000", "0", "100", "0"))
        assertNull(viewModel.ganadorPorLimite.value)
        assertEquals(3000, viewModel.partida.value!!.totalUno)

        // El límite que vale es el de la configuración al sumar la ronda: se puede activar a mitad de partida.
        preferencias.limitePuntos.value = LimitePuntos(puntos = 3000, activo = true)
        viewModel.sumarRonda(RondaIngresada("0", "0", "2900", "0"))
        assertNull(viewModel.ganadorPorLimite.value)
        assertEquals(2, viewModel.partida.value!!.rondas.size)
        assertFalse(viewModel.partida.value!!.terminada)

        viewModel.sumarRonda(RondaIngresada("0", "0", "50", "0"))
        assertEquals(LadoEquipo.DOS, viewModel.ganadorPorLimite.value?.lado)
    }

    @Test
    fun `la pantalla queda encendida solo si se eligio en la configuracion`() = runTest {
        val viewModel = crearViewModel()
        assertFalse(viewModel.pantallaEncendida.value)

        preferencias.pantallaEncendida.value = true

        assertTrue(viewModel.pantallaEncendida.value)
    }

    @Test
    fun `salir descarta la partida`() = runTest {
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)

        viewModel.salir()

        assertNull(repositorio.partida)
        assertEquals(Evento.Salir, eventos.last())
    }

    @Test
    fun `la camara se abre solo si el detector esta disponible`() = runTest {
        detector.disponible = false
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)

        viewModel.abrirCamara()
        assertFalse(viewModel.camaraActiva.value)
        assertTrue((eventos.last() as Evento.Mensaje).texto.let {
            it is UiText.Recurso && it.id == R.string.error_detector_no_disponible
        })

        detector.disponible = true
        viewModel.abrirCamara()
        assertTrue(viewModel.camaraActiva.value)
    }

    @Test
    fun `sumar fichas sin detecciones cierra la camara y avisa`() = runTest {
        val viewModel = crearViewModel()
        val eventos = eventosDe(viewModel)
        viewModel.abrirCamara()

        viewModel.sumarFichasDetectadas(LadoEquipo.UNO, restar = false)

        assertFalse(viewModel.camaraActiva.value)
        assertEquals(Evento.Mensaje(UiText.de(R.string.mensaje_sin_detecciones)), eventos.last())
    }

    // --- Envío de fotos para reentrenar ------------------------------------------------------

    private val caja = CajaNormalizada(0.1f, 0.1f, 0.2f, 0.3f)
    private val cinco = FichaDetectada("5", 0.9f, caja)

    /** Bitmap no se puede construir en la JVM: alcanza con una instancia para comparar identidad. */
    private fun bitmapDePrueba(): Bitmap {
        val clase = Class.forName("sun.misc.Unsafe")
        val unsafe = clase.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        return clase.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Bitmap::class.java) as Bitmap
    }

    @Test
    fun `al sumar una foto corregida se encola con lo detectado y lo corregido`() = runTest {
        detector.fichas = listOf(cinco)
        val viewModel = crearViewModel()
        val foto = bitmapDePrueba()
        viewModel.abrirCamara()
        viewModel.analizarFoto(foto)

        viewModel.corregirFicha(0, "3")
        viewModel.sumarFichasDetectadas(LadoEquipo.UNO, restar = false)

        val encolada = enviador.encoladas.single()
        assertTrue(encolada.foto === foto)
        assertEquals(listOf(cinco), encolada.detectadas)
        assertEquals(listOf("3"), encolada.finales.map { it.etiqueta })
    }

    @Test
    fun `una foto en la que se quitaron todas las fichas tambien se encola`() = runTest {
        detector.fichas = listOf(cinco)
        val viewModel = crearViewModel()
        viewModel.abrirCamara()
        viewModel.analizarFoto(bitmapDePrueba())

        viewModel.corregirFicha(0, null)
        viewModel.sumarFichasDetectadas(LadoEquipo.UNO, restar = false)

        assertEquals(emptyList<FichaDetectada>(), enviador.encoladas.single().finales)
    }

    @Test
    fun `si se eligio no enviar fotos no se encola nada`() = runTest {
        preferencias.enviarFotos.value = false
        detector.fichas = listOf(cinco)
        val viewModel = crearViewModel()
        viewModel.abrirCamara()
        viewModel.analizarFoto(bitmapDePrueba())

        viewModel.sumarFichasDetectadas(LadoEquipo.UNO, restar = false)

        assertTrue(enviador.encoladas.isEmpty())
    }

    @Test
    fun `lo que se suma desde la vista en vivo, o una foto descartada, no se encola`() = runTest {
        detector.fichas = listOf(cinco)
        val viewModel = crearViewModel()
        viewModel.abrirCamara()
        viewModel.analizarFoto(bitmapDePrueba())
        viewModel.descartarFoto()
        viewModel.analizarImagen(bitmapDePrueba(), rotacion = 0)

        viewModel.sumarFichasDetectadas(LadoEquipo.UNO, restar = false)

        assertTrue(enviador.encoladas.isEmpty())
    }
}
