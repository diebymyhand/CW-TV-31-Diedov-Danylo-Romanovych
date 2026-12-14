package com.example.cw_thermalpowerstation.ui.alarms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cw_thermalpowerstation.data.model.ConsoleData
import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.ui.components.command
import com.example.cw_thermalpowerstation.ui.components.feedback
import com.example.cw_thermalpowerstation.ui.components.observerMessage
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AlarmsViewModel(
    private val data: ConsoleData,
    private val incidentId: String? = null,
    private val clock: Clock = Clock.systemUTC(),
) : ViewModel() {
    private val mutable = MutableStateFlow(AlarmsUiState(role = data.role.value))
    val state = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            if (incidentId == null) data.alarms.catch { loadError() }.collect { alarms ->
                mutable.update { it.copy(entries = alarms, loading = false) }
            } else data.incident(incidentId).catch { loadError() }.collect { entry ->
                mutable.update { it.copy(incident = entry, loading = false) }
            }
        }
        viewModelScope.launch { data.role.collect { role -> mutable.update { it.copy(role = role) } } }
    }

    fun acknowledge() {
        val incident = state.value.incident ?: return
        val role = data.role.value
        if (role != DispatcherRole.DISPATCHER) {
            mutable.update { it.copy(feedback = observerMessage) }
            return
        }
        if (state.value.busy || incident.isAcknowledged) return
        mutable.update { it.copy(busy = true, feedback = null) }
        viewModelScope.launch {
            try {
                val unit = data.unit.first { it?.id == incident.unitId }
                val result = data.execute(command(checkNotNull(unit), role,
                    DispatchAction.Acknowledge(incident.incidentId), clock.instant()))
                mutable.update { it.copy(feedback = result.feedback()) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutable.update { it.copy(feedback = "Не вдалося зберегти квитування.") }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }

    private fun loadError() { mutable.update { it.copy(error = "Не вдалося прочитати журнал тривог.", loading = false) } }
}
