package com.example.cw_thermalpowerstation.ui.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cw_thermalpowerstation.data.local.entity.SessionEntity
import com.example.cw_thermalpowerstation.data.model.ConsoleData
import com.example.cw_thermalpowerstation.data.model.ShiftReportDetails
import com.example.cw_thermalpowerstation.data.remote.ApiResult
import com.example.cw_thermalpowerstation.export.ReportFormat
import com.example.cw_thermalpowerstation.ui.components.description
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ReportViewModel(
    private val data: ConsoleData,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    private val mutable = MutableStateFlow(ReportUiState())
    private var pendingExport: Pair<ReportFormat, ShiftReportDetails>? = null
    val state = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            data.sessions.catch {
                mutable.update { it.copy(loading = false, error = "Не вдалося прочитати сесії.") }
            }.collect { sessions ->
                mutable.update { current ->
                    if (sessions.none { it.id == current.sessionId }) {
                        val first = sessions.firstOrNull()
                        current.copy(sessions = sessions, loading = false).withSession(first)
                    } else current.copy(sessions = sessions, loading = false)
                }
            }
        }
    }

    fun selectSession(id: String) {
        if (state.value.busy) return
        mutable.update { current -> current.withSession(current.sessions.firstOrNull { it.id == id }) }
    }

    fun setFrom(value: String) { edit { it.copy(from = value) } }

    fun setTo(value: String) { edit { it.copy(to = value) } }

    fun useSessionInterval() {
        if (state.value.busy) return
        mutable.update { current -> current.withSession(current.sessions.firstOrNull { it.id == current.sessionId }) }
    }

    fun useLastMinutes(minutes: Long) {
        val current = state.value
        val session = current.sessions.firstOrNull { it.id == current.sessionId } ?: return
        val end = endFor(session)
        edit { it.copy(from = maxOf(session.startedAtUtc, end.minusSeconds(minutes * 60)).toString(), to = end.toString()) }
    }

    fun generate() {
        val current = state.value
        val sessionId = current.sessionId ?: return
        val start = runCatching { Instant.parse(current.from.trim()) }.getOrNull()
        val end = runCatching { Instant.parse(current.to.trim()) }.getOrNull()
        if (start == null || end == null || start >= end) {
            mutable.update { it.copy(error = "Введіть інтервал UTC у форматі 2026-12-09T06:00:00Z. Початок має передувати кінцю.") }
            return
        }
        runOperation("Не вдалося сформувати звіт.") {
            val report = data.report(UUID.randomUUID().toString(), sessionId, start, end, zone)
            mutable.update { it.copy(details = report, receipt = null,
                error = if (report == null) "Сесію не знайдено." else null) }
        }
    }

    fun send() {
        val report = state.value.details?.report ?: return
        runOperation("Не вдалося надіслати звіт.") {
            when (val result = data.submit(report)) {
                is ApiResult.Success -> mutable.update { it.copy(receipt = result.value) }
                is ApiResult.Failure -> mutable.update { it.copy(error = result.error.description()) }
            }
        }
    }

    fun prepareExport(format: ReportFormat): String? {
        val details = state.value.details ?: return null
        pendingExport = format to details
        return "ccgt-${details.report.reportId.take(12)}.${format.name.lowercase()}"
    }

    fun finishExport(write: (suspend (ReportFormat, ShiftReportDetails) -> Unit)?) {
        val (format, details) = pendingExport ?: return
        pendingExport = null
        if (write == null) return
        runOperation("Не вдалося зберегти файл.") {
            write(format, details)
            mutable.update { it.copy(message = "Файл ${format.name} збережено.") }
        }
    }

    private fun ReportUiState.withSession(session: SessionEntity?) = copy(
        sessionId = session?.id,
        from = session?.startedAtUtc?.toString().orEmpty(),
        to = session?.let(::endFor)?.toString().orEmpty(),
        details = null, receipt = null, error = null, message = null,
    )

    private fun endFor(session: SessionEntity) = session.endedAtUtc ?: maxOf(session.startedAtUtc.plusSeconds(1), clock.instant())

    private fun edit(edit: (ReportUiState) -> ReportUiState) {
        if (!state.value.busy) mutable.update { edit(it).copy(details = null, receipt = null, error = null, message = null) }
    }

    private fun runOperation(errorMessage: String, operation: suspend () -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null, message = null) }
        viewModelScope.launch {
            try {
                operation()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                mutable.update { it.copy(error = errorMessage) }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }
}
