package com.jamsell.gethics.finance.presentation.finance_summary

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jamsell.gethics.finance.data.FinancialSummaryResponse
import com.jamsell.gethics.finance.data.FinancialTransactionStatus
import com.jamsell.gethics.finance.data.FinancialTransactionType
import com.jamsell.gethics.finance.data.repository.FinanceRepository
import com.jamsell.gethics.shared.common.Resource
import com.jamsell.gethics.shared.common.UIState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/** "S/ 1,234.50". Mismo formato en cualquier idioma del telefono. */
fun formatMoney(amount: Double): String = String.format(Locale.US, "S/ %,.2f", amount)

/** US-41: rango de fechas elegido a mano. Cuando existe, reemplaza al mes seleccionado. */
data class DateRange(val from: LocalDate, val to: LocalDate)

/** US16: resumen financiero por mes o de todo el historial. US-41: filtros por tipo, estado y rango de fechas. */
class FinanceSummaryViewModel(
    private val repository: FinanceRepository,
    private val ownerId: String
) : ViewModel() {

    private val _actionState = mutableStateOf<String?>(null)
    val actionState: State<String?> get() = _actionState

    // null = todo el historial
    private val _period = mutableStateOf<YearMonth?>(YearMonth.now())
    val period: State<YearMonth?> get() = _period

    // US-41: null = todos los tipos
    private val _type = mutableStateOf<FinancialTransactionType?>(null)
    val type: State<FinancialTransactionType?> get() = _type

    // US-41: ACTIVE (vigentes) es el valor por defecto y equivale a no enviar el filtro al backend
    private val _status = mutableStateOf(FinancialTransactionStatus.ACTIVE)
    val status: State<FinancialTransactionStatus> get() = _status

    // US-41: null = se usa el mes (o todo el historial)
    private val _range = mutableStateOf<DateRange?>(null)
    val range: State<DateRange?> get() = _range

    // data = resumen; data null -> message es el error
    private val _state = mutableStateOf(UIState<FinancialSummaryResponse>())
    val state: State<UIState<FinancialSummaryResponse>> get() = _state

    private var loadJob: Job? = null

    fun previousMonth() = changePeriod { it.minusMonths(1) }

    fun nextMonth() = changePeriod { it.plusMonths(1) }

    /** Alterna entre "un mes" (el actual) y "todo el historial". */
    fun toggleAll() {
        _period.value = if (_period.value == null) YearMonth.now() else null
        load()
    }

    private fun changePeriod(change: (YearMonth) -> YearMonth) {
        val current = _period.value ?: return
        _period.value = change(current)
        load()
    }

    /** US-41: null = todos los tipos. */
    fun selectType(type: FinancialTransactionType?) {
        if (_type.value == type) return
        _type.value = type
        load()
    }

    /** US-41: vigentes (ACTIVE) o anulados (VOIDED). */
    fun selectStatus(status: FinancialTransactionStatus) {
        if (_status.value == status) return
        _status.value = status
        load()
    }

    /** US-41: aplica un rango de fechas. Devuelve false (sin cambiar nada) si la fecha inicial es posterior a la final. */
    fun applyRange(from: LocalDate, to: LocalDate): Boolean {
        if (from.isAfter(to)) return false
        _range.value = DateRange(from, to)
        load()
        return true
    }

    /** US-41: quita el rango y vuelve al mes seleccionado. */
    fun clearRange() {
        if (_range.value == null) return
        _range.value = null
        load()
    }

    /** US-41: quita tipo, estado y rango. */
    fun clearFilters() {
        _type.value = null
        _status.value = FinancialTransactionStatus.ACTIVE
        _range.value = null
        load()
    }

    /** US31: Anula un movimiento financiero por su ID y recarga el resumen */
    fun voidMovement(movementId: Long) {
        viewModelScope.launch {
            _actionState.value = null
            try {
                // Llamamos al repositorio que sí maneja el Resource
                val result = repository.voidFinancialMovement(movementId)

                when (result) {
                    is Resource.Success -> {
                        _actionState.value = "Movimiento financiero anulado exitosamente"
                        // Recargamos el resumen financiero para que refleje el cambio de inmediato
                        load()
                    }
                    is Resource.Error -> {
                        _actionState.value = result.message ?: "Error al anular movimiento"
                    }
                }
            } catch (e: Exception) {
                _actionState.value = "Excepción: ${e.localizedMessage}"
            }
        }
    }

    fun load() {
        loadJob?.cancel() // evita que la respuesta de un filtro anterior pise la del filtro elegido
        val range = _range.value
        val period = _period.value
        val from = range?.from ?: period?.atDay(1)
        val to = range?.to ?: period?.atEndOfMonth()
        val type = _type.value
        val status = _status.value.takeIf { it != FinancialTransactionStatus.ACTIVE }
        _state.value = UIState(isLoading = true)
        loadJob = viewModelScope.launch {
            _state.value = when (val result = repository.getSummary(ownerId, from, to, type, status)) {
                is Resource.Success -> UIState(data = result.data)
                is Resource.Error -> UIState(message = result.message ?: "No se pudo cargar el resumen")
            }
        }
    }
}