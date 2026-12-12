package com.example.ventasapp_ev2

import com.example.ventasapp_ev2.utils.RespaldoUtils
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.io.RandomAccessFile

class RespaldoUtilsTest : StringSpec({

    fun archivoTemporal(): File =
        File.createTempFile("respaldo_test", ".jpg").apply { deleteOnExit() }

    "validarArchivo rechaza un archivo que no existe" {
        val inexistente = File("ruta/que/no/existe.jpg")

        RespaldoUtils.validarArchivo(inexistente) shouldBe "No se pudo guardar la imagen"
    }

    "validarArchivo rechaza un archivo vacío" {
        val archivo = archivoTemporal()

        RespaldoUtils.validarArchivo(archivo) shouldBe "No se pudo guardar la imagen"
    }

    "validarArchivo acepta una imagen dentro del límite de 8 MB" {
        val archivo = archivoTemporal()
        archivo.writeBytes(ByteArray(1024) { 1 })

        RespaldoUtils.validarArchivo(archivo) shouldBe null
    }

    "validarArchivo rechaza una imagen que supera los 8 MB" {
        val archivo = archivoTemporal()
        RandomAccessFile(archivo, "rw").use { it.setLength(RespaldoUtils.MAX_BYTES + 1) }

        RespaldoUtils.validarArchivo(archivo) shouldBe "La imagen supera el máximo de 8 MB"
    }

    "el límite máximo de respaldo es de 8 MB" {
        RespaldoUtils.MAX_BYTES shouldBe 8L * 1024 * 1024
    }

    "eliminarArchivo con uri nula no lanza error" {
        RespaldoUtils.eliminarArchivo(null)
    }
})
