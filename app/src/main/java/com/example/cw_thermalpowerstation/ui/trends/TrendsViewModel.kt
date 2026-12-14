package com.example.cw_thermalpowerstation.ui.trends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cw_thermalpowerstation.data.model.ConsoleData
import com.example.cw_thermalpowerstation.data.remote.ApiResult
import com.example.cw_thermalpowerstation.ui.components.description
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class TrendsViewModel(private val data: ConsoleData) : ViewModel() {
    private val mutable = MutableStateFlow(TrendsUiState())
    val state = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            data.sessions.map { it.firstOrNull() }.distinctUntilChanged().flatMapLatest { session ->
                if (session == null) flowOf(session to emptyMap()) else {
                    combine(trendSignals.map { signal -> data.history(session.id, signal) }) { rows ->
                        session to trendSignals.zip(rows.map { it.asReversed() }).toMap()
                    }.onStart {
                        if (state.value.session?.id != session.id) emit(session to emptyMap())
                    }
                }
            }.catch { showError() }.collect { (session, history) ->
                mutable.update { it.copy(session = session, history = history, loading = false) }
            }
        }
        viewModelScope.launch {
            data.sessions.map { it.firstOrNull() }.distinctUntilChanged().catch { showError() }.collectLatest { session ->
                mutable.update { it.copy(plan = emptyList(), planError = null) }
                if (session != null) when (val response = data.schedule(session.unitId)) {
                    is ApiResult.Success -> if (response.value.sessionId == session.id) {
                        mutable.update { it.copy(plan = response.value.points) }
                    }
                    is ApiResult.Failure -> mutable.update { it.copy(planError = response.error.description()) }
                }
            }
        }
        viewModelScope.launch {
            data.live.collect { snapshot ->
                mutable.update { it.copy(
                    liveTime = snapshot?.now,
                    gapActive = snapshot?.faults?.contains(com.example.cw_thermalpowerstation.simulator.model.Fault.TELEMETRY_GAP) == true,
                ) }
            }
        }
    }

    private fun showError() { mutable.update { it.copy(loading = false, error = "Не вдалося прочитати ряди телеметрії.") } }
}
