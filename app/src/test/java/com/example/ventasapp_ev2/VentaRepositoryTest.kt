package com.example.ventasapp_ev2

import com.example.ventasapp_ev2.data.local.HistorialDao
import com.example.ventasapp_ev2.data.local.HistorialEntity
import com.example.ventasapp_ev2.data.local.UsuarioDao
import com.example.ventasapp_ev2.data.local.UsuarioEntity
import com.example.ventasapp_ev2.data.local.VentaDao
import com.example.ventasapp_ev2.data.local.VentaEntity
import com.example.ventasapp_ev2.data.model.EstadoVenta
import com.example.ventasapp_ev2.data.repository.VentaRepository
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest

class VentaRepositoryTest : StringSpec({

    fun venta(id: Long = 0, estado: EstadoVenta) = VentaEntity(
        id = id, vendedorId = 1, tipoServicio = "Plan Dental",
        fechaOperacion = "01/12/2026", cliente = "Cliente Demo", monto = 50000,
        codigoAutorizacion = "ABC123", estado = estado.name,
        fechaCreacion = 1L, fechaActualizacion = 5L
    )

    val vendedor = UsuarioEntity(
        id = 1, nombre = "Vendedor Demo", usuario = "vendedor",
        claveHash = "hash", perfil = "VENDEDOR"
    )

    class Mocks {
        val ventaDao = mockk<VentaDao>()
        val historialDao = mockk<HistorialDao>()
        val usuarioDao = mockk<UsuarioDao>()
        val registro = slot<HistorialEntity>()
        val repo = VentaRepository(ventaDao, historialDao, usuarioDao)
    }

    fun preparar(usuario: UsuarioEntity?): Mocks {
        val m = Mocks()
        coEvery { m.usuarioDao.obtenerPorId(1) } returns usuario
        coEvery { m.historialDao.insertar(capture(m.registro)) } just Runs
        return m
    }

    "guardar una venta nueva enviada registra Venta creada y enviada a revisión" {
        runTest {
            val m = preparar(vendedor)
            coEvery { m.ventaDao.insertar(any()) } returns 7L

            m.repo.guardar(venta(estado = EstadoVenta.RECIBIDA))

            m.registro.captured.ventaId shouldBe 7L
            m.registro.captured.accion shouldBe "Venta creada y enviada a revisión"
            m.registro.captured.estadoAnterior shouldBe "-"
            m.registro.captured.usuarioNombre shouldBe "Vendedor Demo"
        }
    }

    "guardar una venta nueva como borrador registra Venta creada como borrador" {
        runTest {
            val m = preparar(vendedor)
            coEvery { m.ventaDao.insertar(any()) } returns 8L

            m.repo.guardar(venta(estado = EstadoVenta.BORRADOR))

            m.registro.captured.accion shouldBe "Venta creada como borrador"
            m.registro.captured.estadoNuevo shouldBe EstadoVenta.BORRADOR.name
        }
    }

    "reenviar una venta observada registra Corrección enviada" {
        runTest {
            val m = preparar(vendedor)
            coEvery { m.ventaDao.obtenerPorId(3) } returns venta(3, EstadoVenta.OBSERVADA)
            coEvery { m.ventaDao.actualizar(any()) } just Runs

            m.repo.guardar(venta(3, EstadoVenta.RECIBIDA))

            m.registro.captured.accion shouldBe "Corrección enviada"
            m.registro.captured.estadoAnterior shouldBe EstadoVenta.OBSERVADA.name
            coVerify(exactly = 1) { m.ventaDao.actualizar(any()) }
            coVerify(exactly = 0) { m.ventaDao.insertar(any()) }
        }
    }

    "enviar un borrador registra Venta enviada a revisión" {
        runTest {
            val m = preparar(vendedor)
            coEvery { m.ventaDao.obtenerPorId(4) } returns venta(4, EstadoVenta.BORRADOR)
            coEvery { m.ventaDao.actualizar(any()) } just Runs

            m.repo.guardar(venta(4, EstadoVenta.RECIBIDA))

            m.registro.captured.accion shouldBe "Venta enviada a revisión"
        }
    }

    "editar un borrador sin enviarlo registra Venta modificada" {
        runTest {
            val m = preparar(vendedor)
            coEvery { m.ventaDao.obtenerPorId(5) } returns venta(5, EstadoVenta.BORRADOR)
            coEvery { m.ventaDao.actualizar(any()) } just Runs

            m.repo.guardar(venta(5, EstadoVenta.BORRADOR))

            m.registro.captured.accion shouldBe "Venta modificada"
        }
    }

    "si el vendedor no existe el historial usa el nombre Desconocido" {
        runTest {
            val m = preparar(null)
            coEvery { m.ventaDao.insertar(any()) } returns 9L

            m.repo.guardar(venta(estado = EstadoVenta.BORRADOR))

            m.registro.captured.usuarioNombre shouldBe "Desconocido"
        }
    }

    "eliminar borra primero el historial y luego la venta" {
        runTest {
            val ventaDao = mockk<VentaDao>()
            val historialDao = mockk<HistorialDao>()
            val v = venta(6, EstadoVenta.BORRADOR)
            coEvery { historialDao.eliminarDeVenta(6) } just Runs
            coEvery { ventaDao.eliminar(v) } just Runs

            VentaRepository(ventaDao, historialDao, mockk()).eliminar(v)

            coVerifyOrder {
                historialDao.eliminarDeVenta(6)
                ventaDao.eliminar(v)
            }
        }
    }

    "codigoDuplicado es true si ya existe otra venta con el código" {
        runTest {
            val ventaDao = mockk<VentaDao>()
            coEvery { ventaDao.contarCodigo("ABC123", 0) } returns 1
            coEvery { ventaDao.contarCodigo("NUEVO1", 0) } returns 0
            val repo = VentaRepository(ventaDao, mockk(), mockk())

            repo.codigoDuplicado("ABC123", 0) shouldBe true
            repo.codigoDuplicado("NUEVO1", 0) shouldBe false
        }
    }
})
