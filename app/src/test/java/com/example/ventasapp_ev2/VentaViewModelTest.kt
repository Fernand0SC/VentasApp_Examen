package com.example.ventasapp_ev2

import android.app.Application
import com.example.ventasapp_ev2.data.local.VentaEntity
import com.example.ventasapp_ev2.data.model.EstadoVenta
import com.example.ventasapp_ev2.data.repository.VentaRepository
import com.example.ventasapp_ev2.ui.venta.VentaViewModel
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class VentaViewModelTest : StringSpec({

    val dispatcher = StandardTestDispatcher()

    beforeSpec { Dispatchers.setMain(dispatcher) }
    afterSpec { Dispatchers.resetMain() }

    val formato = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
    val dosDiasDespues = 2L * 24 * 60 * 60 * 1000

    // El repositorio se mockea: así se prueba solo la lógica del ViewModel, sin base de datos
    fun crearVm(repo: VentaRepository, usuarioId: Long = 1L): VentaViewModel {
        val vm = VentaViewModel(mockk<Application>(relaxed = true), repo)
        vm.iniciarSesionDe(usuarioId)
        return vm
    }

    fun VentaViewModel.llenarFormularioValido() {
        onTipoServicioChange("Plan Dental")
        onFechaChange("15/01/2025")
        onClienteChange("Juan Perez")
        onMontoChange("50000")
        onCodigoChange("abc123")
    }

    fun ventaGuardada(
        id: Long = 5,
        vendedorId: Long = 1,
        estado: EstadoVenta = EstadoVenta.BORRADOR
    ) = VentaEntity(
        id = id, vendedorId = vendedorId, tipoServicio = "Plan Dental",
        fechaOperacion = "15/01/2025", cliente = "Juan Perez", monto = 50000,
        codigoAutorizacion = "ABC123", estado = estado.name,
        observacionRevision = "Falta detalle",
        fechaCreacion = 1L, fechaActualizacion = 1L
    )

    "nuevaVenta prepara el formulario con la fecha de hoy y estado borrador" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())

            vm.nuevaVenta()

            vm.estado.value.fechaOperacion shouldBe formato.format(Date())
            vm.estado.value.estado shouldBe EstadoVenta.BORRADOR.name
            vm.estado.value.ventaId shouldBe 0L
        }
    }

    "el monto solo acepta dígitos" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())

            vm.onMontoChange("123")
            vm.onMontoChange("12a")
            vm.onMontoChange("1.5")

            vm.estado.value.monto shouldBe "123"
        }
    }

    "guardar con el formulario vacío marca todos los campos obligatorios" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            val vm = crearVm(repo)

            vm.guardar(enviar = false)
            advanceUntilIdle()

            vm.estado.value.tipoServicioError shouldBe "Ingrese el tipo de convenio o servicio"
            vm.estado.value.fechaError shouldBe "Ingrese la fecha de la operación"
            vm.estado.value.clienteError shouldBe "Ingrese el nombre del cliente ficticio"
            vm.estado.value.montoError shouldBe "Ingrese el monto"
            vm.estado.value.codigoError shouldBe "Ingrese el código de autorización"
            vm.estado.value.guardadoExitosamente shouldBe false
            coVerify(exactly = 0) { repo.guardar(any()) }
        }
    }

    "el tipo de servicio debe tener al menos 3 caracteres" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())
            vm.llenarFormularioValido()
            vm.onTipoServicioChange("ab")

            vm.guardar(enviar = false)

            vm.estado.value.tipoServicioError shouldBe "Debe tener al menos 3 caracteres"
        }
    }

    "el tipo de servicio no puede superar 50 caracteres" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())
            vm.llenarFormularioValido()
            vm.onTipoServicioChange("a".repeat(51))

            vm.guardar(enviar = false)

            vm.estado.value.tipoServicioError shouldBe "No puede superar los 50 caracteres"
        }
    }

    "una fecha con formato inválido muestra error de formato" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())
            vm.llenarFormularioValido()
            vm.onFechaChange("31/02/2025")

            vm.guardar(enviar = false)

            vm.estado.value.fechaError shouldBe "Use el formato dd/MM/aaaa"
        }
    }

    "una fecha futura no es válida" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())
            vm.llenarFormularioValido()
            vm.onFechaChange(formato.format(Date(System.currentTimeMillis() + dosDiasDespues)))

            vm.guardar(enviar = false)

            vm.estado.value.fechaError shouldBe "La fecha no puede ser futura"
        }
    }

    "el nombre del cliente debe tener al menos 3 caracteres" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())
            vm.llenarFormularioValido()
            vm.onClienteChange("Jo")

            vm.guardar(enviar = false)

            vm.estado.value.clienteError shouldBe "El nombre debe tener al menos 3 caracteres"
        }
    }

    "el monto debe ser mayor que cero" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())
            vm.llenarFormularioValido()
            vm.onMontoChange("0")

            vm.guardar(enviar = false)

            vm.estado.value.montoError shouldBe "El monto debe ser mayor que 0"
        }
    }

    "el monto no puede superar 10 millones" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())
            vm.llenarFormularioValido()
            vm.onMontoChange("10000001")

            vm.guardar(enviar = false)

            vm.estado.value.montoError shouldBe "El monto no puede superar \$10.000.000"
        }
    }

    "el código de autorización debe tener al menos 4 caracteres" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())
            vm.llenarFormularioValido()
            vm.onCodigoChange("abc")

            vm.guardar(enviar = false)

            vm.estado.value.codigoError shouldBe "El código debe tener al menos 4 caracteres"
        }
    }

    "guardar como borrador con datos válidos guarda la venta en estado Borrador" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            val capturada = slot<VentaEntity>()
            coEvery { repo.codigoDuplicado(any(), any()) } returns false
            coEvery { repo.guardar(capture(capturada)) } just Runs
            val vm = crearVm(repo, usuarioId = 7)
            vm.llenarFormularioValido()

            vm.guardar(enviar = false)
            advanceUntilIdle()

            capturada.captured.estado shouldBe EstadoVenta.BORRADOR.name
            capturada.captured.vendedorId shouldBe 7L
            capturada.captured.codigoAutorizacion shouldBe "ABC123"
            capturada.captured.monto shouldBe 50000
            vm.estado.value.guardadoExitosamente shouldBe true
            vm.estado.value.guardando shouldBe false
        }
    }

    "guardar con enviar = true deja la venta en estado Recibida" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            val capturada = slot<VentaEntity>()
            coEvery { repo.codigoDuplicado(any(), any()) } returns false
            coEvery { repo.guardar(capture(capturada)) } just Runs
            val vm = crearVm(repo)
            vm.llenarFormularioValido()

            vm.guardar(enviar = true)
            advanceUntilIdle()

            capturada.captured.estado shouldBe EstadoVenta.RECIBIDA.name
        }
    }

    "no se permite guardar un código de autorización duplicado" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            coEvery { repo.codigoDuplicado("ABC123", 0L) } returns true
            val vm = crearVm(repo)
            vm.llenarFormularioValido()

            vm.guardar(enviar = true)
            advanceUntilIdle()

            vm.estado.value.codigoError shouldBe "Este código de autorización ya está registrado"
            vm.estado.value.guardadoExitosamente shouldBe false
            vm.estado.value.guardando shouldBe false
            coVerify(exactly = 0) { repo.guardar(any()) }
        }
    }

    "consumirGuardado apaga la marca de guardado exitoso" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            coEvery { repo.codigoDuplicado(any(), any()) } returns false
            coEvery { repo.guardar(any()) } just Runs
            val vm = crearVm(repo)
            vm.llenarFormularioValido()
            vm.guardar(enviar = false)
            advanceUntilIdle()
            vm.estado.value.guardadoExitosamente shouldBe true

            vm.consumirGuardado()

            vm.estado.value.guardadoExitosamente shouldBe false
        }
    }

    "cargarVenta carga los datos de una venta propia y la deja editable" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            coEvery { repo.obtenerPorId(5L) } returns ventaGuardada(estado = EstadoVenta.OBSERVADA)
            val vm = crearVm(repo, usuarioId = 1)

            vm.cargarVenta(5L)
            advanceUntilIdle()

            vm.estado.value.ventaId shouldBe 5L
            vm.estado.value.cliente shouldBe "Juan Perez"
            vm.estado.value.monto shouldBe "50000"
            vm.estado.value.observacionRevision shouldBe "Falta detalle"
            vm.estado.value.editable shouldBe true
        }
    }

    "una venta validada se carga pero no es editable ni se puede volver a guardar" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            coEvery { repo.obtenerPorId(5L) } returns ventaGuardada(estado = EstadoVenta.VALIDADA)
            val vm = crearVm(repo, usuarioId = 1)

            vm.cargarVenta(5L)
            advanceUntilIdle()
            vm.estado.value.editable shouldBe false

            vm.guardar(enviar = true)
            advanceUntilIdle()

            coVerify(exactly = 0) { repo.guardar(any()) }
        }
    }

    "un vendedor no puede abrir la venta de otro vendedor" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            coEvery { repo.obtenerPorId(5L) } returns ventaGuardada(vendedorId = 99)
            val vm = crearVm(repo, usuarioId = 1)

            vm.cargarVenta(5L)
            advanceUntilIdle()

            vm.estado.value.ventaId shouldBe 0L
            vm.estado.value.cliente shouldBe ""
        }
    }

    "eliminarVenta borra una venta propia que no está validada" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            val venta = ventaGuardada(estado = EstadoVenta.BORRADOR)
            coEvery { repo.obtenerPorId(5L) } returns venta
            coEvery { repo.eliminar(venta) } just Runs
            val vm = crearVm(repo, usuarioId = 1)

            vm.eliminarVenta(5L)
            advanceUntilIdle()

            coVerify(exactly = 1) { repo.eliminar(venta) }
        }
    }

    "eliminarVenta no borra una venta validada" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            coEvery { repo.obtenerPorId(5L) } returns ventaGuardada(estado = EstadoVenta.VALIDADA)
            val vm = crearVm(repo, usuarioId = 1)

            vm.eliminarVenta(5L)
            advanceUntilIdle()

            coVerify(exactly = 0) { repo.eliminar(any()) }
        }
    }

    "eliminarVenta no borra la venta de otro vendedor" {
        runTest(dispatcher) {
            val repo = mockk<VentaRepository>()
            coEvery { repo.obtenerPorId(5L) } returns ventaGuardada(vendedorId = 99)
            val vm = crearVm(repo, usuarioId = 1)

            vm.eliminarVenta(5L)
            advanceUntilIdle()

            coVerify(exactly = 0) { repo.eliminar(any()) }
        }
    }

    "al corregir un campo se limpia su error" {
        runTest(dispatcher) {
            val vm = crearVm(mockk())
            vm.guardar(enviar = false)
            vm.estado.value.clienteError shouldNotBe null

            vm.onClienteChange("Pedro")

            vm.estado.value.clienteError shouldBe null
        }
    }
})
