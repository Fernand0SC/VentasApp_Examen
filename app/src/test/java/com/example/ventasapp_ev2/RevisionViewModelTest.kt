package com.example.ventasapp_ev2

import android.app.Application
import com.example.ventasapp_ev2.data.local.VentaEntity
import com.example.ventasapp_ev2.data.model.EstadoVenta
import com.example.ventasapp_ev2.data.repository.ReglaNegocioException
import com.example.ventasapp_ev2.data.repository.RevisionRepository
import com.example.ventasapp_ev2.ui.revision.RevisionViewModel
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class RevisionViewModelTest : StringSpec({

    val dispatcher = StandardTestDispatcher()

    beforeSpec { Dispatchers.setMain(dispatcher) }
    afterSpec { Dispatchers.resetMain() }

    fun venta(id: Long, vendedorId: Long, codigo: String, estado: EstadoVenta, fecha: String) =
        VentaEntity(
            id = id, vendedorId = vendedorId, tipoServicio = "Plan Dental",
            fechaOperacion = fecha, cliente = "Cliente Demo", monto = 50000,
            codigoAutorizacion = codigo, estado = estado.name,
            fechaCreacion = 1L, fechaActualizacion = 1L
        )

    val v1 = venta(1, 1, "AAA111", EstadoVenta.RECIBIDA, "01/12/2026")
    val v2 = venta(2, 2, "BBB222", EstadoVenta.VALIDADA, "05/11/2026")
    val v3 = venta(3, 1, "AAA999", EstadoVenta.OBSERVADA, "02/12/2026")
    val todas = listOf(v1, v2, v3)

    // El repositorio se mockea: así se prueba solo la lógica del ViewModel, sin base de datos
    fun repoCon(lista: List<VentaEntity> = todas): RevisionRepository {
        val repo = mockk<RevisionRepository>()
        every { repo.ventasParaRevision() } returns flowOf(lista)
        every { repo.vendedores() } returns flowOf(emptyList())
        return repo
    }

    fun crearVm(repo: RevisionRepository, encargadoId: Long = 10L): RevisionViewModel {
        val vm = RevisionViewModel(mockk<Application>(relaxed = true), repo)
        vm.iniciarSesionDe(encargadoId)
        return vm
    }

    // Deja cargada en el detalle la venta v1 (del vendedor 1)
    fun RevisionRepository.conDetalleDeV1(): RevisionRepository {
        every { observarVenta(1L) } returns flowOf(v1)
        coEvery { nombreUsuario(1L) } returns "Vendedor Demo"
        return this
    }

    "sin filtros la lista muestra todas las ventas enviadas" {
        runTest(dispatcher) {
            val vm = crearVm(repoCon())
            backgroundScope.launch { vm.ventas.collect { } }
            advanceUntilIdle()

            vm.ventas.value.map { it.id } shouldBe listOf(1L, 2L, 3L)
        }
    }

    "el filtro por código ignora mayúsculas y minúsculas" {
        runTest(dispatcher) {
            val vm = crearVm(repoCon())
            backgroundScope.launch { vm.ventas.collect { } }

            vm.onCodigoFiltroChange("aaa")
            advanceUntilIdle()

            vm.ventas.value.map { it.id } shouldBe listOf(1L, 3L)
        }
    }

    "el filtro por estado deja solo las ventas con ese estado" {
        runTest(dispatcher) {
            val vm = crearVm(repoCon())
            backgroundScope.launch { vm.ventas.collect { } }

            vm.onEstadoFiltroChange(EstadoVenta.VALIDADA)
            advanceUntilIdle()

            vm.ventas.value.map { it.id } shouldBe listOf(2L)
        }
    }

    "el filtro por vendedor deja solo las ventas de ese vendedor" {
        runTest(dispatcher) {
            val vm = crearVm(repoCon())
            backgroundScope.launch { vm.ventas.collect { } }

            vm.onVendedorFiltroChange(2L)
            advanceUntilIdle()

            vm.ventas.value.map { it.id } shouldBe listOf(2L)
        }
    }

    "el filtro por fecha busca dentro de la fecha de la operación" {
        runTest(dispatcher) {
            val vm = crearVm(repoCon())
            backgroundScope.launch { vm.ventas.collect { } }

            vm.onFechaFiltroChange("/11/")
            advanceUntilIdle()

            vm.ventas.value.map { it.id } shouldBe listOf(2L)
        }
    }

    "los filtros se combinan y pueden dejar la lista vacía" {
        runTest(dispatcher) {
            val vm = crearVm(repoCon())
            backgroundScope.launch { vm.ventas.collect { } }

            vm.onCodigoFiltroChange("AAA")
            vm.onEstadoFiltroChange(EstadoVenta.VALIDADA)
            advanceUntilIdle()

            vm.ventas.value shouldBe emptyList()
        }
    }

    "cargarDetalle muestra la venta y el nombre del vendedor" {
        runTest(dispatcher) {
            val vm = crearVm(repoCon().conDetalleDeV1(), encargadoId = 10)

            vm.cargarDetalle(1L)
            advanceUntilIdle()

            vm.detalle.value.cargando shouldBe false
            vm.detalle.value.venta shouldBe v1
            vm.detalle.value.vendedorNombre shouldBe "Vendedor Demo"
            vm.detalle.value.esPropia shouldBe false
        }
    }

    "cargarDetalle marca la venta como propia si el vendedor es el usuario actual" {
        runTest(dispatcher) {
            val vm = crearVm(repoCon().conDetalleDeV1(), encargadoId = 1)

            vm.cargarDetalle(1L)
            advanceUntilIdle()

            vm.detalle.value.esPropia shouldBe true
        }
    }

    "cargarDetalle con una venta inexistente deja el detalle sin venta" {
        runTest(dispatcher) {
            val repo = repoCon()
            every { repo.observarVenta(99L) } returns flowOf(null)
            val vm = crearVm(repo)

            vm.cargarDetalle(99L)
            advanceUntilIdle()

            vm.detalle.value.cargando shouldBe false
            vm.detalle.value.venta shouldBe null
        }
    }

    "el encargado no puede validar una venta propia" {
        runTest(dispatcher) {
            val repo = repoCon().conDetalleDeV1()
            val vm = crearVm(repo, encargadoId = 1)
            vm.cargarDetalle(1L)
            advanceUntilIdle()

            vm.validar()
            advanceUntilIdle()

            vm.detalle.value.errorGeneral shouldBe "No puedes revisar tus propias ventas"
            coVerify(exactly = 0) { repo.cambiarEstado(any(), any(), any(), any()) }
        }
    }

    "rechazar sin observación muestra error y no llama al repositorio" {
        runTest(dispatcher) {
            val repo = repoCon().conDetalleDeV1()
            val vm = crearVm(repo)
            vm.cargarDetalle(1L)
            advanceUntilIdle()

            vm.rechazar()
            advanceUntilIdle()

            vm.detalle.value.observacionError shouldBe "Indica el motivo (mínimo 5 caracteres)"
            vm.detalle.value.mensajeExito shouldBe null
            coVerify(exactly = 0) { repo.cambiarEstado(any(), any(), any(), any()) }
        }
    }

    "solicitar corrección con una observación de menos de 5 caracteres muestra error" {
        runTest(dispatcher) {
            val repo = repoCon().conDetalleDeV1()
            val vm = crearVm(repo)
            vm.cargarDetalle(1L)
            advanceUntilIdle()

            vm.onObservacionChange("abc")
            vm.solicitarCorreccion()
            advanceUntilIdle()

            vm.detalle.value.observacionError shouldBe "Indica el motivo (mínimo 5 caracteres)"
        }
    }

    "validar una venta no exige observación y muestra el mensaje de éxito" {
        runTest(dispatcher) {
            val repo = repoCon().conDetalleDeV1()
            coEvery { repo.cambiarEstado(any(), any(), any(), any()) } just Runs
            val vm = crearVm(repo, encargadoId = 10)
            vm.cargarDetalle(1L)
            advanceUntilIdle()

            vm.validar()
            advanceUntilIdle()

            vm.detalle.value.mensajeExito shouldBe "Venta validada correctamente"
            vm.detalle.value.procesando shouldBe false
            coVerify(exactly = 1) {
                repo.cambiarEstado(1L, EstadoVenta.VALIDADA, 10L, "")
            }
        }
    }

    "rechazar con motivo llama al repositorio y limpia la observación" {
        runTest(dispatcher) {
            val repo = repoCon().conDetalleDeV1()
            coEvery { repo.cambiarEstado(any(), any(), any(), any()) } just Runs
            val vm = crearVm(repo, encargadoId = 10)
            vm.cargarDetalle(1L)
            advanceUntilIdle()

            vm.onObservacionChange("Monto inconsistente")
            vm.rechazar()
            advanceUntilIdle()

            vm.detalle.value.mensajeExito shouldBe "Venta rechazada"
            vm.detalle.value.observacion shouldBe ""
            coVerify {
                repo.cambiarEstado(1L, EstadoVenta.RECHAZADA, 10L, "Monto inconsistente")
            }
        }
    }

    "solicitar corrección con motivo informa que se pidió al vendedor" {
        runTest(dispatcher) {
            val repo = repoCon().conDetalleDeV1()
            coEvery { repo.cambiarEstado(any(), any(), any(), any()) } just Runs
            val vm = crearVm(repo, encargadoId = 10)
            vm.cargarDetalle(1L)
            advanceUntilIdle()

            vm.onObservacionChange("Falta el respaldo")
            vm.solicitarCorreccion()
            advanceUntilIdle()

            vm.detalle.value.mensajeExito shouldBe "Corrección solicitada al vendedor"
        }
    }

    "si el repositorio lanza ReglaNegocioException el detalle muestra el mensaje" {
        runTest(dispatcher) {
            val repo = repoCon().conDetalleDeV1()
            coEvery {
                repo.cambiarEstado(any(), any(), any(), any())
            } throws ReglaNegocioException("Solo se pueden revisar ventas en estado Recibida")
            val vm = crearVm(repo, encargadoId = 10)
            vm.cargarDetalle(1L)
            advanceUntilIdle()

            vm.validar()
            advanceUntilIdle()

            vm.detalle.value.errorGeneral shouldBe "Solo se pueden revisar ventas en estado Recibida"
            vm.detalle.value.procesando shouldBe false
            vm.detalle.value.mensajeExito shouldBe null
        }
    }

    "consumirMensaje borra el mensaje de éxito" {
        runTest(dispatcher) {
            val repo = repoCon().conDetalleDeV1()
            coEvery { repo.cambiarEstado(any(), any(), any(), any()) } just Runs
            val vm = crearVm(repo, encargadoId = 10)
            vm.cargarDetalle(1L)
            advanceUntilIdle()
            vm.validar()
            advanceUntilIdle()
            vm.detalle.value.mensajeExito shouldBe "Venta validada correctamente"

            vm.consumirMensaje()

            vm.detalle.value.mensajeExito shouldBe null
        }
    }

    "escribir una observación limpia los errores del detalle" {
        runTest(dispatcher) {
            val repo = repoCon().conDetalleDeV1()
            val vm = crearVm(repo)
            vm.cargarDetalle(1L)
            advanceUntilIdle()
            vm.rechazar()
            vm.detalle.value.observacionError shouldBe "Indica el motivo (mínimo 5 caracteres)"

            vm.onObservacionChange("Motivo válido")

            vm.detalle.value.observacionError shouldBe null
            vm.detalle.value.observacion shouldBe "Motivo válido"
        }
    }
})
