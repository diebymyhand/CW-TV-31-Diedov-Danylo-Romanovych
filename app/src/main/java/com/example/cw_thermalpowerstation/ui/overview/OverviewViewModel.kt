package com.example.cw_thermalpowerstation.ui.overview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cw_thermalpowerstation.data.model.ConsoleData
import com.example.cw_thermalpowerstation.data.remote.ApiResult
import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.SimulationScenario
import com.example.cw_thermalpowerstation.ui.components.command
import com.example.cw_thermalpowerstation.ui.components.description
import com.example.cw_thermalpowerstation.ui.components.feedback
import com.example.cw_thermalpowerstation.ui.components.observerMessage
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class OverviewViewModel(private val data: ConsoleData, private val clock: Clock = Clock.systemUTC()) : ViewModel() {
    private val mutable = MutableStateFlow(OverviewUiState(role = data.role.value))
    val state = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            data.unit.catch { loadError() }.collect { unit -> mutable.update { it.copy(unit = unit, loading = unit == null) } }
        }
        viewModelScope.launch {
            data.sessions.map { it.firstOrNull() }.distinctUntilChanged()
                .flatMapLatest { session ->
                    if (session == null) flowOf(session to emptyMap())
                    else data.readings(session.id).onStart {
                        if (state.value.session?.id != session.id) emit(emptyMap())
                    }.map { session to it }
                }
                .catch { loadError() }.collect { (session, readings) ->
                    mutable.update { it.copy(session = session, readings = readings) }
                }
        }
        viewModelScope.launch {
            data.sessions.map { rows -> rows.firstOrNull()?.let { it.id to it.unitId } }.distinctUntilChanged()
                .catch { loadError() }.collectLatest { key ->
                    mutable.update { it.copy(weather = null, weatherError = null) }
                    if (key != null) {
                        when (val reply = data.ambient(key.second)) {
                            is ApiResult.Success -> if (reply.value.sessionId == key.first) {
                                mutable.update { it.copy(weather = reply.value) }
                            }
                            is ApiResult.Failure -> mutable.update { it.copy(weatherError = reply.error.description()) }
                        }
                    }
                }
        }
        viewModelScope.launch { data.live.collect { value -> mutable.update { it.copy(snapshot = value) } } }
        viewModelScope.launch {
            data.alarms.catch { loadError() }.collect { rows ->
                mutable.update { it.copy(activeAlarmCount = rows.count { row -> row.isActive }) }
            }
        }
        viewModelScope.launch { data.role.collect { value -> mutable.update { it.copy(role = value) } } }
    }

    fun selectRole(role: DispatcherRole) { data.role.value = role }

    fun startSession(seedText: String) {
        val seed = seedText.trim().toLongOrNull()
        if (seed == null) mutable.update { it.copy(feedback = "Введіть ціле число для seed.", feedbackForFault = false) }
        else submit(DispatchAction.StartSession(SimulationScenario("Навчальна ПГУ"), seed))
    }

    fun setLoad(input: String, startup: Boolean) {
        val mw = input.trim().replace(',', '.').toDoubleOrNull()?.takeIf(Double::isFinite)
        if (mw == null || mw !in 77.88..649.0) {
            mutable.update { it.copy(feedback = "Введіть потужність від 77,88 до 649 МВт.", feedbackForFault = false) }
        } else submit(if (startup) DispatchAction.Start(mw) else DispatchAction.SetLoad(mw))
    }

    fun submit(action: DispatchAction) {
        val forFault = action is DispatchAction.InjectFault
        if (data.role.value != DispatcherRole.DISPATCHER) {
            mutable.update { it.copy(feedback = observerMessage, feedbackForFault = forFault) }
            return
        }
        val shown = state.value
        val unit = shown.unit ?: return
        if (shown.busy) return
        val request = command(unit, data.role.value, action, clock.instant())
        mutable.update { it.copy(busy = true, feedback = null, feedbackForFault = forFault) }
        viewModelScope.launch {
            try {
                val result = data.execute(request)
                mutable.update { it.copy(feedback = result.feedback()) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutable.update { it.copy(feedback = "Не вдалося зберегти результат команди.") }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }

    private fun loadError() { mutable.update { it.copy(loading = false, error = "Не вдалося прочитати дані блока.") } }
}
