package com.example.ventasapp_ev2

import android.app.Application
import com.example.ventasapp_ev2.data.local.UsuarioEntity
import com.example.ventasapp_ev2.data.repository.AuthRepository
import com.example.ventasapp_ev2.ui.login.LoginViewModel
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest : StringSpec({

    val dispatcher = StandardTestDispatcher()

    beforeSpec {
        Dispatchers.setMain(dispatcher)
    }

    afterSpec {
        Dispatchers.resetMain()
    }

    "iniciarSesion con credenciales incorrectas debe mostrar el mensaje de error" {

        runTest(dispatcher) {

            val fakeRepository = mockk<AuthRepository>()

            coEvery { fakeRepository.sembrarUsuariosDePrueba() } just Runs
            coEvery { fakeRepository.iniciarSesion("vendedor", "0000") } returns null

            val testViewModel = LoginViewModel(mockk<Application>(relaxed = true), fakeRepository)

            testViewModel.onUsuarioChange("vendedor")
            testViewModel.onClaveChange("0000")
            testViewModel.iniciarSesion { }

            advanceUntilIdle()

            testViewModel.estado.value.errorGeneral shouldBe "Usuario o contraseña incorrectos"
            testViewModel.estado.value.cargando shouldBe false
        }
    }

    "iniciarSesion con credenciales correctas entrega el usuario a onExito" {
        runTest(dispatcher) {
            val repo = mockk<AuthRepository>()
            val usuario = UsuarioEntity(
                id = 1, nombre = "Vendedor Demo", usuario = "vendedor",
                claveHash = "hash", perfil = "VENDEDOR"
            )
            coEvery { repo.sembrarUsuariosDePrueba() } just Runs
            coEvery { repo.iniciarSesion("vendedor", "1234") } returns usuario

            val vm = LoginViewModel(mockk<Application>(relaxed = true), repo)
            var recibido: UsuarioEntity? = null

            vm.onUsuarioChange("vendedor")
            vm.onClaveChange("1234")
            vm.iniciarSesion { recibido = it }
            advanceUntilIdle()

            recibido shouldBe usuario
            vm.estado.value.errorGeneral shouldBe null
            vm.estado.value.cargando shouldBe false
        }
    }

    "iniciarSesion con usuario vacío muestra error y no consulta el repositorio" {
        runTest(dispatcher) {
            val repo = mockk<AuthRepository>()
            val vm = LoginViewModel(mockk<Application>(relaxed = true), repo)

            vm.onClaveChange("1234")
            vm.iniciarSesion { }
            advanceUntilIdle()

            vm.estado.value.usuarioError shouldBe "Ingrese su usuario"
            vm.estado.value.claveError shouldBe null
            coVerify(exactly = 0) { repo.iniciarSesion(any(), any()) }
        }
    }

    "iniciarSesion con clave vacía muestra el error de contraseña" {
        runTest(dispatcher) {
            val repo = mockk<AuthRepository>()
            val vm = LoginViewModel(mockk<Application>(relaxed = true), repo)

            vm.onUsuarioChange("vendedor")
            vm.iniciarSesion { }
            advanceUntilIdle()

            vm.estado.value.claveError shouldBe "Ingrese su contraseña"
            coVerify(exactly = 0) { repo.iniciarSesion(any(), any()) }
        }
    }

    "iniciarSesion con clave de menos de 4 caracteres muestra error de largo" {
        runTest(dispatcher) {
            val repo = mockk<AuthRepository>()
            val vm = LoginViewModel(mockk<Application>(relaxed = true), repo)

            vm.onUsuarioChange("vendedor")
            vm.onClaveChange("12")
            vm.iniciarSesion { }
            advanceUntilIdle()

            vm.estado.value.claveError shouldBe "La contraseña debe tener al menos 4 caracteres"
        }
    }

    "al escribir en los campos se limpian los errores anteriores" {
        runTest(dispatcher) {
            val repo = mockk<AuthRepository>()
            val vm = LoginViewModel(mockk<Application>(relaxed = true), repo)

            vm.iniciarSesion { }
            vm.estado.value.usuarioError shouldBe "Ingrese su usuario"

            vm.onUsuarioChange("v")
            vm.onClaveChange("1")

            vm.estado.value.usuarioError shouldBe null
            vm.estado.value.claveError shouldBe null
            vm.estado.value.usuario shouldBe "v"
            vm.estado.value.clave shouldBe "1"
        }
    }
})
