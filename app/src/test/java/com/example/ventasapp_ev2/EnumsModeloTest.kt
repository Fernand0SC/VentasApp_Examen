package com.example.ventasapp_ev2

import com.example.ventasapp_ev2.data.model.EstadoVenta
import com.example.ventasapp_ev2.data.model.Perfil
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

class EnumsModeloTest : StringSpec({

    "EstadoVenta.desde devuelve el estado que corresponde al nombre" {
        EstadoVenta.desde("RECIBIDA") shouldBe EstadoVenta.RECIBIDA
        EstadoVenta.desde("VALIDADA") shouldBe EstadoVenta.VALIDADA
    }

    "EstadoVenta.desde devuelve BORRADOR si el valor no existe" {
        EstadoVenta.desde("XYZ") shouldBe EstadoVenta.BORRADOR
    }

    "EstadoVenta tiene las etiquetas visibles esperadas" {
        EstadoVenta.OBSERVADA.etiqueta shouldBe "Observada"
        EstadoVenta.RECHAZADA.etiqueta shouldBe "Rechazada"
    }

    "Perfil.desde devuelve ENCARGADO cuando corresponde" {
        Perfil.desde("ENCARGADO") shouldBe Perfil.ENCARGADO
    }

    "Perfil.desde devuelve VENDEDOR si el valor no existe" {
        Perfil.desde("OTRO") shouldBe Perfil.VENDEDOR
    }
})
