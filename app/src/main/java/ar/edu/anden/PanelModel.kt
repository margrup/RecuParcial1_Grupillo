package ar.edu.anden

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOW_BATTERY = 30

/**
 * Fuente de verdad: fleet, onlyLow, selectedId, inspected.
 * Derivado: rows (vista filtrada) y detail (ficha), siempre calculados desde fleet.
 */
data class PanelState(
    val fleet: List<Robot> = emptyList(),
    val onlyLow: Boolean = false,
    val selectedId: String? = null,
    val inspected: Set<String> = emptySet(),
    val busy: Boolean = false,
    val status: String = ""
) {
    val rows: List<Robot> get() = if (onlyLow) fleet.filter { it.battery < LOW_BATTERY } else fleet
    val detail: Robot? get() = fleet.firstOrNull { it.id == selectedId }
}

class PanelModel(app: Application) : AndroidViewModel(app) {
    private val repo = FleetRepository(app)
    private val current = MutableStateFlow(PanelState())
    val state = current.asStateFlow()

    init { load(false) }

    fun inspect(robot: Robot) = current.update { it.copy(selectedId = robot.id) }

    fun closeDetail() = current.update { it.copy(selectedId = null) }

    fun setOnlyLow(enabled: Boolean) = current.update { it.copy(onlyLow = enabled) }

    fun markReviewed(id: String) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repo.markInspected(id) }
                current.update { it.copy(inspected = it.inspected + id) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                current.update { it.copy(status = "No se pudo guardar la revisión.") }
            }
        }
    }

    fun load(remote: Boolean) {
        if (current.value.busy) return
        current.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val (rows, reviewed) = withContext(Dispatchers.IO) {
                    val fleet = if (remote) repo.refresh() else repo.local()
                    fleet to repo.inspected()
                }
                current.update { s ->
                    s.copy(
                        fleet = rows,
                        inspected = s.inspected + reviewed,
                        // si la unidad seleccionada ya no existe, se cierra la ficha
                        selectedId = s.selectedId?.takeIf { id -> rows.any { it.id == id } },
                        status = if (remote) "Actualización recibida" else "Copia local"
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (rejected: InvalidRoundException) {
                current.update {
                    it.copy(status = "Ronda rechazada: ${rejected.reason}. Se conserva la última copia válida.")
                }
            } catch (error: Exception) {
                current.update { it.copy(status = "Lectura fallida. Podés reintentar.") }
            } finally {
                current.update { it.copy(busy = false) }
            }
        }
    }

    override fun onCleared() { repo.close() }
}
