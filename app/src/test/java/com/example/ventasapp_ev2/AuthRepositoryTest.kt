package com.example.ventasapp_ev2

import com.example.ventasapp_ev2.data.local.UsuarioDao
import com.example.ventasapp_ev2.data.local.UsuarioEntity
import com.example.ventasapp_ev2.data.repository.AuthRepository
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest

class AuthRepositoryTest : StringSpec({

    // SHA-256 de "1234"
    val hash1234 = "03ac674216f3e15c761ee1a5e255f067953623c8b388b4459e13f978d7c846f4"

    fun usuario(activo: Boolean = true) = UsuarioEntity(
        id = 1, nombre = "Vendedor Demo", usuario = "vendedor",
        claveHash = hash1234, perfil = "VENDEDOR", activo = activo
    )

    "sembrarUsuariosDePrueba inserta vendedor y encargado si la tabla está vacía" {
        runTest {
            val dao = mockk<UsuarioDao>()
            coEvery { dao.contar() } returns 0
            coEvery { dao.insertar(any()) } returns 1L

            AuthRepository(dao).sembrarUsuariosDePrueba()

            coVerify(exactly = 2) { dao.insertar(any()) }
        }
    }

    "sembrarUsuariosDePrueba no inserta nada si ya existen usuarios" {
        runTest {
            val dao = mockk<UsuarioDao>()
            coEvery { dao.contar() } returns 2

            AuthRepository(dao).sembrarUsuariosDePrueba()

            coVerify(exactly = 0) { dao.insertar(any()) }
        }
    }

    "sembrarUsuariosDePrueba guarda la clave como hash y no en texto plano" {
        runTest {
            val dao = mockk<UsuarioDao>()
            val capturado = mutableListOf<UsuarioEntity>()
            coEvery { dao.contar() } returns 0
            coEvery { dao.insertar(capture(capturado)) } returns 1L

            AuthRepository(dao).sembrarUsuariosDePrueba()

            capturado.map { it.claveHash }.forEach { it shouldBe hash1234 }
            capturado.map { it.perfil } shouldBe listOf("VENDEDOR", "ENCARGADO")
        }
    }

    "iniciarSesion con credenciales correctas devuelve el usuario" {
        runTest {
            val dao = mockk<UsuarioDao>()
            coEvery { dao.buscarPorUsuario("vendedor") } returns usuario()

            AuthRepository(dao).iniciarSesion("vendedor", "1234") shouldBe usuario()
        }
    }

    "iniciarSesion con clave incorrecta devuelve null" {
        runTest {
            val dao = mockk<UsuarioDao>()
            coEvery { dao.buscarPorUsuario("vendedor") } returns usuario()

            AuthRepository(dao).iniciarSesion("vendedor", "9999") shouldBe null
        }
    }

    "iniciarSesion con usuario inexistente devuelve null" {
        runTest {
            val dao = mockk<UsuarioDao>()
            coEvery { dao.buscarPorUsuario("fantasma") } returns null

            AuthRepository(dao).iniciarSesion("fantasma", "1234") shouldBe null
        }
    }

    "iniciarSesion con usuario desactivado devuelve null" {
        runTest {
            val dao = mockk<UsuarioDao>()
            coEvery { dao.buscarPorUsuario("vendedor") } returns usuario(activo = false)

            AuthRepository(dao).iniciarSesion("vendedor", "1234") shouldBe null
        }
    }

    "iniciarSesion ignora los espacios alrededor del nombre de usuario" {
        runTest {
            val dao = mockk<UsuarioDao>()
            val buscado = slot<String>()
            coEvery { dao.buscarPorUsuario(capture(buscado)) } returns usuario()

            AuthRepository(dao).iniciarSesion("  vendedor  ", "1234") shouldBe usuario()
            buscado.captured shouldBe "vendedor"
        }
    }
})
