package com.example.ventasapp_ev2

import com.example.ventasapp_ev2.data.local.HistorialDao
import com.example.ventasapp_ev2.data.local.HistorialEntity
import com.example.ventasapp_ev2.data.local.UsuarioDao
import com.example.ventasapp_ev2.data.local.UsuarioEntity
import com.example.ventasapp_ev2.data.local.VentaDao
import com.example.ventasapp_ev2.data.local.VentaEntity
import com.example.ventasapp_ev2.data.model.EstadoVenta
import com.example.ventasapp_ev2.data.repository.ReglaNegocioException
import com.example.ventasapp_ev2.data.repository.RevisionRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest

class RevisionRepositoryTest : StringSpec({

    val vendedor = UsuarioEntity(
        id = 1, nombre = "Vendedor Demo", usuario = "vendedor",
        claveHash = "hash", perfil = "VENDEDOR"
    )
    val encargado = UsuarioEntity(
        id = 2, nombre = "Encargado Demo", usuario = "encargado",
        claveHash = "hash", perfil = "ENCARGADO"
    )

    fun venta(
        vendedorId: Long = 1,
        estado: EstadoVenta = EstadoVenta.RECIBIDA
    ) = VentaEntity(
        id = 10, vendedorId = vendedorId, tipoServicio = "Plan Dental",
        fechaOperacion = "01/12/2026", cliente = "Cliente Demo", monto = 50000,
        codigoAutorizacion = "ABC123", estado = estado.name,
        fechaCreacion = 1L, fechaActualizacion = 1L
    )

    "un vendedor no puede validar una venta" {

        runTest {

            val ventaDao = mockk<VentaDao>()
            val usuarioDao = mockk<UsuarioDao>()
            val historialDao = mockk<HistorialDao>()

            coEvery { usuarioDao.obtenerPorId(1) } returns vendedor

            val repository = RevisionRepository(ventaDao, usuarioDao, historialDao)

            val error = shouldThrow<ReglaNegocioException> {
                repository.cambiarEstado(
                    ventaId = 10,
                    nuevoEstado = EstadoVenta.VALIDADA,
                    responsableId = 1,
                    observacion = null
                )
            }

            error.message shouldBe "Solo el encargado puede revisar ventas"

            coVerify(exactly = 0) { ventaDao.actualizar(any()) }
        }
    }

    "cambiarEstado falla si el usuario responsable no existe" {
        runTest {
            val ventaDao = mockk<VentaDao>()
            val usuarioDao = mockk<UsuarioDao>()
            val historialDao = mockk<HistorialDao>()
            coEvery { usuarioDao.obtenerPorId(99) } returns null

            val error = shouldThrow<ReglaNegocioException> {
                RevisionRepository(ventaDao, usuarioDao, historialDao)
                    .cambiarEstado(10, EstadoVenta.VALIDADA, 99, null)
            }

            error.message shouldBe "Usuario no válido"
        }
    }

    "cambiarEstado falla si la venta no existe" {
        runTest {
            val ventaDao = mockk<VentaDao>()
            val usuarioDao = mockk<UsuarioDao>()
            val historialDao = mockk<HistorialDao>()
            coEvery { usuarioDao.obtenerPorId(2) } returns encargado
            coEvery { ventaDao.obtenerPorId(10) } returns null

            val error = shouldThrow<ReglaNegocioException> {
                RevisionRepository(ventaDao, usuarioDao, historialDao)
                    .cambiarEstado(10, EstadoVenta.VALIDADA, 2, null)
            }

            error.message shouldBe "La venta no existe"
        }
    }

    "el encargado no puede revisar una venta propia" {
        runTest {
            val ventaDao = mockk<VentaDao>()
            val usuarioDao = mockk<UsuarioDao>()
            val historialDao = mockk<HistorialDao>()
            coEvery { usuarioDao.obtenerPorId(2) } returns encargado
            coEvery { ventaDao.obtenerPorId(10) } returns venta(vendedorId = 2)

            val error = shouldThrow<ReglaNegocioException> {
                RevisionRepository(ventaDao, usuarioDao, historialDao)
                    .cambiarEstado(10, EstadoVenta.VALIDADA, 2, null)
            }

            error.message shouldBe "No puedes revisar tus propias ventas"
            coVerify(exactly = 0) { ventaDao.actualizar(any()) }
        }
    }

    "solo se pueden revisar ventas en estado Recibida" {
        runTest {
            val ventaDao = mockk<VentaDao>()
            val usuarioDao = mockk<UsuarioDao>()
            val historialDao = mockk<HistorialDao>()
            coEvery { usuarioDao.obtenerPorId(2) } returns encargado
            coEvery { ventaDao.obtenerPorId(10) } returns venta(estado = EstadoVenta.VALIDADA)

            val error = shouldThrow<ReglaNegocioException> {
                RevisionRepository(ventaDao, usuarioDao, historialDao)
                    .cambiarEstado(10, EstadoVenta.RECHAZADA, 2, "motivo")
            }

            error.message shouldBe "Solo se pueden revisar ventas en estado Recibida"
        }
    }

    "rechazar o pedir corrección sin observación lanza error" {
        runTest {
            val ventaDao = mockk<VentaDao>()
            val usuarioDao = mockk<UsuarioDao>()
            val historialDao = mockk<HistorialDao>()
            coEvery { usuarioDao.obtenerPorId(2) } returns encargado
            coEvery { ventaDao.obtenerPorId(10) } returns venta()

            val error = shouldThrow<ReglaNegocioException> {
                RevisionRepository(ventaDao, usuarioDao, historialDao)
                    .cambiarEstado(10, EstadoVenta.RECHAZADA, 2, "   ")
            }

            error.message shouldBe "Debes indicar el motivo o la observación"
            coVerify(exactly = 0) { ventaDao.actualizar(any()) }
        }
    }

    "el encargado valida una venta recibida y se registra en el historial" {
        runTest {
            val ventaDao = mockk<VentaDao>()
            val usuarioDao = mockk<UsuarioDao>()
            val historialDao = mockk<HistorialDao>()
            val ventaGuardada = slot<VentaEntity>()
            val registro = slot<HistorialEntity>()
            coEvery { usuarioDao.obtenerPorId(2) } returns encargado
            coEvery { ventaDao.obtenerPorId(10) } returns venta()
            coEvery { ventaDao.actualizar(capture(ventaGuardada)) } just Runs
            coEvery { historialDao.insertar(capture(registro)) } just Runs

            RevisionRepository(ventaDao, usuarioDao, historialDao)
                .cambiarEstado(10, EstadoVenta.VALIDADA, 2, null)

            ventaGuardada.captured.estado shouldBe EstadoVenta.VALIDADA.name
            ventaGuardada.captured.revisadoPorId shouldBe 2L
            ventaGuardada.captured.observacionRevision shouldBe null
            registro.captured.accion shouldBe "Venta validada"
            registro.captured.estadoAnterior shouldBe EstadoVenta.RECIBIDA.name
            registro.captured.estadoNuevo shouldBe EstadoVenta.VALIDADA.name
            registro.captured.usuarioNombre shouldBe "Encargado Demo"
        }
    }

    "el encargado rechaza una venta con motivo y queda guardado" {
        runTest {
            val ventaDao = mockk<VentaDao>()
            val usuarioDao = mockk<UsuarioDao>()
            val historialDao = mockk<HistorialDao>()
            val ventaGuardada = slot<VentaEntity>()
            val registro = slot<HistorialEntity>()
            coEvery { usuarioDao.obtenerPorId(2) } returns encargado
            coEvery { ventaDao.obtenerPorId(10) } returns venta()
            coEvery { ventaDao.actualizar(capture(ventaGuardada)) } just Runs
            coEvery { historialDao.insertar(capture(registro)) } just Runs

            RevisionRepository(ventaDao, usuarioDao, historialDao)
                .cambiarEstado(10, EstadoVenta.RECHAZADA, 2, "  Monto inconsistente  ")

            ventaGuardada.captured.estado shouldBe EstadoVenta.RECHAZADA.name
            ventaGuardada.captured.observacionRevision shouldBe "Monto inconsistente"
            registro.captured.accion shouldBe "Venta rechazada"
            registro.captured.observacion shouldBe "Monto inconsistente"
        }
    }

    "pedir corrección deja la acción Corrección solicitada en el historial" {
        runTest {
            val ventaDao = mockk<VentaDao>()
            val usuarioDao = mockk<UsuarioDao>()
            val historialDao = mockk<HistorialDao>()
            val registro = slot<HistorialEntity>()
            coEvery { usuarioDao.obtenerPorId(2) } returns encargado
            coEvery { ventaDao.obtenerPorId(10) } returns venta()
            coEvery { ventaDao.actualizar(any()) } just Runs
            coEvery { historialDao.insertar(capture(registro)) } just Runs

            RevisionRepository(ventaDao, usuarioDao, historialDao)
                .cambiarEstado(10, EstadoVenta.OBSERVADA, 2, "Falta respaldo")

            registro.captured.accion shouldBe "Corrección solicitada"
            registro.captured.estadoNuevo shouldBe EstadoVenta.OBSERVADA.name
        }
    }

    "nombreUsuario devuelve Desconocido si el usuario no existe" {
        runTest {
            val usuarioDao = mockk<UsuarioDao>()
            coEvery { usuarioDao.obtenerPorId(77) } returns null
            coEvery { usuarioDao.obtenerPorId(1) } returns vendedor
            val repo = RevisionRepository(mockk(), usuarioDao, mockk())

            repo.nombreUsuario(77) shouldBe "Desconocido"
            repo.nombreUsuario(1) shouldBe "Vendedor Demo"
        }
    }
})
