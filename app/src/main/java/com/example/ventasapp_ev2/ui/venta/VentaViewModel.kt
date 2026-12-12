package com.example.ventasapp_ev2.ui.venta

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ventasapp_ev2.data.local.AppDatabase
import com.example.ventasapp_ev2.data.local.VentaEntity
import com.example.ventasapp_ev2.data.model.EstadoVenta
import com.example.ventasapp_ev2.data.repository.VentaRepository
import com.example.ventasapp_ev2.utils.RespaldoUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VentaViewModel @JvmOverloads constructor(
    app: Application,
    // Para las pruebas unitarias
    private val repository: VentaRepository = AppDatabase.getDatabase(app).let { db ->
        VentaRepository(db.ventaDao(), db.historialDao(), db.usuarioDao())
    }
) : AndroidViewModel(app) {
    private val formatoFecha = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

    private val _usuarioId = MutableStateFlow(0L)

    fun iniciarSesionDe(usuarioId: Long) {
        _usuarioId.value = usuarioId
    }

    // Lista de ventas
    @OptIn(ExperimentalCoroutinesApi::class)
    val ventas: StateFlow<List<VentaEntity>> = _usuarioId
        .flatMapLatest { repository.ventasDeVendedor(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    //Estado del formulario
    private val _estado = MutableStateFlow(VentaUiState())
    val estado: StateFlow<VentaUiState> = _estado.asStateFlow()

    // Prepara el formulario para registrar una venta nueva
    fun nuevaVenta() {
        _estado.value = VentaUiState(fechaOperacion = formatoFecha.format(Date()))
    }

    // Carga una venta existente para consultarla o modificarla
    fun cargarVenta(id: Long) {
        _estado.value = VentaUiState()
        viewModelScope.launch {
            val venta = repository.obtenerPorId(id) ?: return@launch
            // un vendedor solo puede abrir sus propias ventas
            if (venta.vendedorId != _usuarioId.value) return@launch
            _estado.value = VentaUiState(
                ventaId = venta.id,
                tipoServicio = venta.tipoServicio,
                fechaOperacion = venta.fechaOperacion,
                cliente = venta.cliente,
                monto = venta.monto.toString(),
                codigoAutorizacion = venta.codigoAutorizacion,
                respaldoUri = venta.respaldoUri,
                estado = venta.estado,
                observaciones = venta.observaciones,
                observacionRevision = venta.observacionRevision,
                // Una venta validada ya no se puede modificar
                editable = venta.estado != EstadoVenta.VALIDADA.name
            )
        }
    }

    //Eventos de los campos
    fun onTipoServicioChange(valor: String) {
        _estado.update { it.copy(tipoServicio = valor, tipoServicioError = null) }
    }

    fun onFechaChange(valor: String) {
        _estado.update { it.copy(fechaOperacion = valor, fechaError = null) }
    }

    fun onClienteChange(valor: String) {
        _estado.update { it.copy(cliente = valor, clienteError = null) }
    }

    fun onMontoChange(valor: String) {
        // Solo se aceptan dígitos
        if (valor.all { it.isDigit() }) {
            _estado.update { it.copy(monto = valor, montoError = null) }
        }
    }

    fun onCodigoChange(valor: String) {
        _estado.update { it.copy(codigoAutorizacion = valor, codigoError = null) }
    }

    fun onObservacionesChange(valor: String) {
        _estado.update { it.copy(observaciones = valor) }
    }

    fun onRespaldoChange(uri: String?) {
        _estado.update { it.copy(respaldoUri = uri, respaldoError = null) }
    }

    fun onRespaldoError(mensaje: String?) {
        _estado.update { it.copy(respaldoError = mensaje) }
    }

    // Respaldo fotográfico: el ViewModel valida y guarda la imagen;
    // la pantalla solo abre la cámara o la galería
    fun crearArchivoRespaldo(): File =
        RespaldoUtils.crearArchivo(getApplication<Application>())

    fun uriParaCamara(archivo: File): Uri =
        RespaldoUtils.uriParaCamara(getApplication<Application>(), archivo)

    // Resultado de la cámara
    fun onFotoTomada(ruta: String?, exito: Boolean) {
        val archivo = ruta?.let { File(it) } ?: return
        if (!exito) {
            archivo.delete()
            return
        }
        val error = RespaldoUtils.validarArchivo(archivo)
        if (error != null) {
            archivo.delete()
            onRespaldoError(error)
        } else {
            onRespaldoChange(Uri.fromFile(archivo).toString())
        }
    }

    // Imagen elegida en la galería
    fun onImagenGaleria(uri: Uri) {
        viewModelScope.launch {
            val resultado = RespaldoUtils.copiarDesdeGaleria(getApplication<Application>(), uri)
            if (resultado.error != null) onRespaldoError(resultado.error)
            else onRespaldoChange(resultado.uri)
        }
    }

    // Eliminar (la D del CRUD): solo ventas propias y no validadas
    fun eliminarVenta(id: Long) {
        viewModelScope.launch {
            val venta = repository.obtenerPorId(id) ?: return@launch
            if (venta.vendedorId != _usuarioId.value) return@launch
            if (venta.estado == EstadoVenta.VALIDADA.name) return@launch
            repository.eliminar(venta)
            RespaldoUtils.eliminarArchivo(venta.respaldoUri)
        }
    }

    //Validaciones
    private fun validarCampos(): Boolean {
        val e = _estado.value

        val tipoError = when {
            e.tipoServicio.isBlank() -> "Ingrese el tipo de convenio o servicio"
            e.tipoServicio.trim().length < 3 -> "Debe tener al menos 3 caracteres"
            e.tipoServicio.trim().length > 50 -> "No puede superar los 50 caracteres"
            else -> null
        }

        val fechaError = when {
            e.fechaOperacion.isBlank() -> "Ingrese la fecha de la operación"
            !esFechaValida(e.fechaOperacion) -> "Use el formato dd/MM/aaaa"
            esFechaFutura(e.fechaOperacion) -> "La fecha no puede ser futura"
            else -> null
        }

        val clienteError = when {
            e.cliente.isBlank() -> "Ingrese el nombre del cliente ficticio"
            e.cliente.trim().length < 3 -> "El nombre debe tener al menos 3 caracteres"
            else -> null
        }

        val monto = e.monto.toIntOrNull()
        val montoError = when {
            e.monto.isBlank() -> "Ingrese el monto"
            monto == null -> "El monto debe ser numérico"
            monto <= 0 -> "El monto debe ser mayor que 0"
            monto > 10_000_000 -> "El monto no puede superar \$10.000.000"
            else -> null
        }

        val codigoError = when {
            e.codigoAutorizacion.isBlank() -> "Ingrese el código de autorización"
            e.codigoAutorizacion.trim().length < 4 -> "El código debe tener al menos 4 caracteres"
            else -> null
        }

        _estado.update {
            it.copy(
                tipoServicioError = tipoError,
                fechaError = fechaError,
                clienteError = clienteError,
                montoError = montoError,
                codigoError = codigoError
            )
        }

        return listOf(tipoError, fechaError, clienteError, montoError, codigoError).all { it == null }
    }

    private fun esFechaValida(texto: String): Boolean {
        if (texto.length != 10) return false
        return try {
            formatoFecha.isLenient = false
            formatoFecha.parse(texto) != null
        } catch (e: ParseException) {
            false
        }
    }

    private fun esFechaFutura(texto: String): Boolean {
        val fecha = formatoFecha.parse(texto) ?: return false
        return fecha.after(Date())
    }

    //Guardar
    fun guardar(enviar: Boolean) {
        if (!_estado.value.editable) return
        if (!validarCampos()) return

        viewModelScope.launch {
            _estado.update { it.copy(guardando = true, errorGeneral = null) }
            val e = _estado.value
            val codigo = e.codigoAutorizacion.trim().uppercase()

            //no se permiten códigos de autorización duplicados
            if (repository.codigoDuplicado(codigo, e.ventaId)) {
                _estado.update {
                    it.copy(guardando = false, codigoError = "Este código de autorización ya está registrado")
                }
                return@launch
            }

            val existente = if (e.ventaId != 0L) repository.obtenerPorId(e.ventaId) else null

            //no modificar ventas ajenas ni ventas ya validadas
            if (existente != null &&
                (existente.vendedorId != _usuarioId.value ||
                        existente.estado == EstadoVenta.VALIDADA.name)
            ) {
                _estado.update {
                    it.copy(guardando = false, errorGeneral = "Esta venta no se puede modificar")
                }
                return@launch
            }

            val ahora = System.currentTimeMillis()
            val venta = VentaEntity(
                id = e.ventaId,
                vendedorId = _usuarioId.value,
                tipoServicio = e.tipoServicio.trim(),
                fechaOperacion = e.fechaOperacion,
                cliente = e.cliente.trim(),
                monto = e.monto.toInt(),
                codigoAutorizacion = codigo,
                respaldoUri = e.respaldoUri,
                estado = if (enviar) EstadoVenta.RECIBIDA.name else EstadoVenta.BORRADOR.name,
                observaciones = e.observaciones.trim(),
                fechaCreacion = existente?.fechaCreacion ?: ahora,
                fechaActualizacion = ahora
            )
            repository.guardar(venta)
            _estado.update { it.copy(guardando = false, guardadoExitosamente = true) }
        }
    }

    fun consumirGuardado() {
        _estado.update { it.copy(guardadoExitosamente = false) }
    }
}