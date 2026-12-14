package com.example.cw_thermalpowerstation.ui.trends

import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.example.cw_thermalpowerstation.data.model.localText
import com.example.cw_thermalpowerstation.data.model.title
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.ui.components.StationCard
import com.example.cw_thermalpowerstation.ui.components.StationPage
import com.example.cw_thermalpowerstation.ui.components.StatusText
import com.example.cw_thermalpowerstation.ui.components.TimeWindow
import com.example.cw_thermalpowerstation.ui.components.TrendChart
import com.example.cw_thermalpowerstation.ui.components.findGaps

@Composable
internal fun TrendsScreen(state: TrendsUiState) {
    val session = state.session
    StationPage {
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { StatusText(it, MaterialTheme.colorScheme.error) }
        if (session == null) {
            if (!state.loading) StationCard("Історія телеметрії") { Text("Запустіть сесію на екрані «Огляд блока».") }
            return@StationPage
        }
        val rawPower = state.history[Signal.NET_POWER].orEmpty()
        val end = maxOf(session.startedAtUtc.plusSeconds(1),
            state.liveTime ?: session.endedAtUtc ?: rawPower.lastOrNull()?.measuredAtUtc ?: session.startedAtUtc)
        val start = maxOf(session.startedAtUtc, end.minusSeconds(15 * 60))
        val window = remember(start, end) { TimeWindow(start, end) }
        val gaps = remember(rawPower, window) { findGaps(rawPower, window) }
        StationCard("Часова шкала") {
            Text("${start.localText()} — ${end.localText()}")
            Text(if (gaps.isEmpty()) "Прогалин у вікні не виявлено" else "Прогалин у вікні · ${gaps.size}")
            if (state.gapActive) StatusText("Телеметрія перервана · показано останні доступні дані")
        }
        state.planError?.let { StatusText("План · $it", MaterialTheme.colorScheme.error) }
        trendSignals.forEach { signal ->
            StationCard(signal.title) {
                TrendChart(signal, state.history[signal].orEmpty(),
                    if (signal == Signal.NET_POWER) state.plan else emptyList(), window, gaps)
            }
        }
    }
}
