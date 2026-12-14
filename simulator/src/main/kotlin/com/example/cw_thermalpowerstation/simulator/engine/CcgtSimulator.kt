package com.example.cw_thermalpowerstation.simulator.engine

import com.example.cw_thermalpowerstation.simulator.analytics.DeviationMonitor
import com.example.cw_thermalpowerstation.simulator.model.Alarm
import com.example.cw_thermalpowerstation.simulator.model.ControlProfile
import com.example.cw_thermalpowerstation.simulator.model.DeviationAssessment
import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.Fault
import com.example.cw_thermalpowerstation.simulator.model.Measurement
import com.example.cw_thermalpowerstation.simulator.model.MeasurementOrigin
import com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.PowerUnit
import com.example.cw_thermalpowerstation.simulator.model.ScenarioAction
import com.example.cw_thermalpowerstation.simulator.model.SessionStatus
import com.example.cw_thermalpowerstation.simulator.model.Severity
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.model.SimulationEvent
import com.example.cw_thermalpowerstation.simulator.model.SimulationRecord
import com.example.cw_thermalpowerstation.simulator.model.SimulationSession
import com.example.cw_thermalpowerstation.simulator.model.SimulationSnapshot
import com.example.cw_thermalpowerstation.simulator.physics.SyntheticPlant
import java.time.Duration
import java.time.Instant
import kotlin.random.Random
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/** Call advance once per virtual tick and collect records in a single archival consumer. */
class CcgtSimulator(
    session: SimulationSession,
    private val clock: VirtualClock = VirtualClock(),
    initialUnit: PowerUnit = PowerUnit(),
) {
    init {
        require(session.status == SessionStatus.ACTIVE)
        require(initialUnit.mode == OperatingMode.STOPPED)
    }

    private val schedule = session.scenario.actions.groupBy({ it.tick }, { it.action })
    private val random = Random(session.seed)
    private val queue = Channel<SimulationRecord>(Channel.UNLIMITED)
    private val mutableState = MutableStateFlow(SimulationSnapshot(session, initialUnit, clock.now))
    private val monitors = Signal.entries.associateWith { DeviationMonitor() }
    private val latest = mutableMapOf<Signal, Measurement>()
    private val alarms = mutableMapOf<Signal, Alarm>()
    private val faults = mutableSetOf<Fault>()
    private val queuedFaults = mutableListOf<ScenarioAction.Inject>()
    private var unit = initialUnit
    private var tick = 0L
    private var sequence = 0L
    private var phaseStartedAt = clock.now
    private var trajectoryMw = 0.0
    private var correlatedDeviationActive = false

    val records: Flow<SimulationRecord> = queue.receiveAsFlow()
    val state: StateFlow<SimulationSnapshot> = mutableState.asStateFlow()

    @Synchronized
    fun advance() {
        check(state.value.session.status == SessionStatus.ACTIVE)
        val now = clock.advance()
        tick++

        val hadGap = Fault.TELEMETRY_GAP in faults
        val actions = schedule[tick].orEmpty() + queuedFaults
        queuedFaults.clear()
        val (trips, ordinaryActions) = actions.partition {
            it is ScenarioAction.Inject && it.fault == Fault.TRIP && it.enabled
        }
        ordinaryActions.forEach { applyAction(it, now) }
        if (trips.isNotEmpty()) applyAction(trips.first(), now)
        val gap = Fault.TELEMETRY_GAP in faults
        if (gap != hadGap) publish(SimulationEvent.TelemetryGap(gap))

        advanceUnit(now)
        val values = if (gap) emptyMap() else SyntheticPlant.values(trajectoryMw, unit.mode, faults, random)
        val assessments = Signal.entries.associateWith { signal ->
            val profile = SyntheticPlant.profile(signal, trajectoryMw, values[Signal.NET_POWER], unit.mode)
            val sample = if (gap) null else measure(signal, values[signal], now, profile)
            val assessment = monitors.getValue(signal).assess(sample, profile, now)
            if (assessment.transitioned && profile != null) updateAlarm(profile, assessment, now)
            assessment
        }
        updateCorrelatedDeviation(assessments)
        mutableState.value = state.value.copy(
            unit = unit,
            now = now,
            latest = latest.toMap(),
            assessments = assessments,
            activeAlarms = alarms.toMap(),
            faults = faults.toSet(),
            lastSequence = sequence,
        )
    }

    @Synchronized
    fun interrupt() = close(SessionStatus.INTERRUPTED, SimulationEvent.SessionInterrupted)

    @Synchronized
    fun complete() = close(SessionStatus.COMPLETED, SimulationEvent.SessionCompleted)

    private fun close(status: SessionStatus, event: SimulationEvent) {
        if (state.value.session.status != SessionStatus.ACTIVE) return
        publish(event)
        mutableState.value = state.value.copy(
            session = state.value.session.copy(status = status),
            lastSequence = sequence,
        )
        queue.close()
    }

    /** Schedules a committed operator fault at the next virtual tick. */
    @Synchronized
    fun queueFault(action: DispatchAction.InjectFault) {
        check(state.value.session.status == SessionStatus.ACTIVE)
        queuedFaults.add(ScenarioAction.Inject(action.fault, action.enabled))
    }

    /** Applies a unit transition that the caller has already committed to its archive. */
    @Synchronized
    fun applyCommittedUnit(next: PowerUnit) {
        check(state.value.session.status == SessionStatus.ACTIVE)
        require(next.id == unit.id && next.stateVersion == unit.stateVersion + 1)
        if (unit.mode != next.mode) phaseStartedAt = clock.now
        unit = next
        mutableState.value = state.value.copy(unit = unit)
    }

    private fun applyAction(action: ScenarioAction, now: Instant) {
        when (action) {
            is ScenarioAction.Start -> applyScenarioTransition(DispatchAction.Start(action.targetMw), now)
            is ScenarioAction.SetLoad -> applyScenarioTransition(DispatchAction.SetLoad(action.targetMw), now)
            ScenarioAction.Stop -> applyScenarioTransition(DispatchAction.Stop, now)
            ScenarioAction.ResetTrip -> applyScenarioTransition(DispatchAction.ResetTrip, now)
            is ScenarioAction.Inject -> inject(action)
        }
    }

    private fun inject(action: ScenarioAction.Inject) {
        if (action.fault != Fault.TRIP) {
            if (action.enabled) faults.add(action.fault) else faults.remove(action.fault)
        } else if (action.enabled && unit.mode != OperatingMode.TRIPPED) {
            trajectoryMw = 0.0
            publish(SimulationEvent.Trip(incidentId()))
            changeUnit(OperatingMode.TRIPPED, 0.0, clock.now)
        }
    }

    private fun applyScenarioTransition(action: DispatchAction, now: Instant) {
        val next = unit.planTransition(action) ?: return
        changeUnit(next.mode, next.targetNetPowerMw, now)
    }

    private fun advanceUnit(now: Instant) {
        val elapsed = Duration.between(phaseStartedAt, now)
        if (unit.mode == OperatingMode.STARTING && elapsed >= Duration.ofSeconds(3)) {
            changeUnit(OperatingMode.ON_LOAD, unit.targetNetPowerMw, now)
        }
        if (unit.mode == OperatingMode.ON_LOAD || unit.mode == OperatingMode.STOPPING) {
            val seconds = clock.tickDuration.seconds + clock.tickDuration.nano / 1_000_000_000.0
            val ramp = 100.0 * seconds
            trajectoryMw += (unit.targetNetPowerMw - trajectoryMw).coerceIn(-ramp, ramp)
        }
        if (unit.mode == OperatingMode.STOPPING && elapsed >= Duration.ofSeconds(2) && trajectoryMw == 0.0) {
            changeUnit(OperatingMode.STOPPED, 0.0, now)
        }
    }

    private fun changeUnit(mode: OperatingMode, targetMw: Double, now: Instant) {
        if (mode == unit.mode && targetMw == unit.targetNetPowerMw) return
        if (mode != unit.mode) phaseStartedAt = now
        unit = unit.copy(mode = mode, targetNetPowerMw = targetMw, stateVersion = unit.stateVersion + 1)
        publish(SimulationEvent.UnitChanged(unit))
    }

    private fun measure(
        signal: Signal, value: Double?, now: Instant, profile: ControlProfile?,
    ): Measurement {
        val sample = Measurement(
            sessionId = state.value.session.id,
            unitId = unit.id,
            signal = signal,
            value = value,
            physicalUnit = signal.unit,
            basis = signal.basis,
            measuredAt = now,
            receivedAt = now,
            quality = if (value == null) MeasurementQuality.NOT_APPLICABLE else MeasurementQuality.GOOD,
            origin = if (signal == Signal.NET_LHV_EFFICIENCY) MeasurementOrigin.CALCULATED
                else MeasurementOrigin.SIMULATED,
            sequence = sequence + 1,
            emission = SyntheticPlant.emission(signal, value, clock.tickDuration),
            controlProfile = profile,
        )
        latest[signal] = sample
        publish(SimulationEvent.Sample(sample))
        return sample
    }

    private fun updateAlarm(profile: ControlProfile, assessment: DeviationAssessment, now: Instant) {
        val signal = profile.signal
        val current = alarms[signal]
        val priority = assessment.severity
        if (priority == Severity.N && current != null) {
            alarms.remove(signal)
            publish(SimulationEvent.AlarmChanged(current.copy(active = false, normalizedAt = now)))
        } else if (priority != Severity.N) {
            val reason = "D=${assessment.deviation}, profile=${profile.source}"
            val updated = current?.copy(priority = priority, reason = reason) ?: Alarm(
                incidentId(), profile.version, signal, reason, priority, now,
            )
            alarms[signal] = updated
            publish(SimulationEvent.AlarmChanged(updated))
        }
    }

    private fun updateCorrelatedDeviation(assessments: Map<Signal, DeviationAssessment>) {
        val group = setOf(Signal.GAS_FLOW, Signal.NET_POWER, Signal.GT_EXHAUST_TEMPERATURE)
        val residuals = group.mapNotNull { signal ->
            assessments.getValue(signal).smoothedResidual?.let { signal to signal.riskDirection.deviation(it) }
        }
        if (residuals.size != group.size) return
        val supporting = residuals.filter { it.second > 2.0 }.map { it.first }.toSet()
        if (supporting.size >= 2 && !correlatedDeviationActive) {
            publish(SimulationEvent.CorrelatedDeviation(supporting))
        }
        correlatedDeviationActive = supporting.size >= 2
    }

    private fun incidentId() = "${state.value.session.id}:${sequence + 1}"

    private fun publish(event: SimulationEvent) {
        queue.trySend(SimulationRecord(state.value.session.id, ++sequence, clock.now, event)).getOrThrow()
    }
}
