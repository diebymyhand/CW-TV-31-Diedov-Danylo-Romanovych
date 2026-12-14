package com.example.cw_thermalpowerstation.data.repository

import androidx.room.withTransaction
import com.example.cw_thermalpowerstation.data.local.CcgtDatabase
import com.example.cw_thermalpowerstation.data.local.entity.CommandEntity
import com.example.cw_thermalpowerstation.data.local.entity.PowerUnitEntity
import com.example.cw_thermalpowerstation.data.local.entity.SessionEntity
import com.example.cw_thermalpowerstation.data.local.entity.StoredSessionStatus
import com.example.cw_thermalpowerstation.data.model.toEntity
import com.example.cw_thermalpowerstation.data.remote.dto.LoadPoint
import com.example.cw_thermalpowerstation.simulator.engine.CcgtSimulator
import com.example.cw_thermalpowerstation.simulator.engine.VirtualClock
import com.example.cw_thermalpowerstation.simulator.engine.planTransition
import com.example.cw_thermalpowerstation.simulator.model.CommandStatus
import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.DispatcherCommand
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.PowerUnit
import com.example.cw_thermalpowerstation.simulator.model.ScenarioAction
import com.example.cw_thermalpowerstation.simulator.model.Signal
import com.example.cw_thermalpowerstation.simulator.model.SimulationEvent
import com.example.cw_thermalpowerstation.simulator.model.SimulationRecord
import com.example.cw_thermalpowerstation.simulator.model.SimulationSession
import com.example.cw_thermalpowerstation.simulator.model.SimulationSnapshot
import com.google.gson.Gson
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Owns the only producer and archival consumer for a live session. */
class DispatchRepository(
    private val database: CcgtDatabase,
    private val telemetry: TelemetryRepository,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.systemUTC(),
    private val initialUnit: PowerUnit = PowerUnit(),
    private val gson: Gson = Gson(),
) {
    private val dao = database.ccgt()
    private val mutex = Mutex()
    private val liveState = MutableStateFlow<SimulationSnapshot?>(null)
    private var initialized = false
    private var running: RunningSession? = null
    private var pendingRecords = emptyList<SimulationRecord>()

    val snapshot = liveState.asStateFlow()

    fun observeUnit(unitId: String = initialUnit.id) = dao.observeUnit(unitId)
    fun observeSessions(unitId: String = initialUnit.id) = dao.observeSessions(unitId)
    fun observeAudit(unitId: String = initialUnit.id) = dao.observeCommands(unitId)

    suspend fun recoverAfterRestart() = mutex.withLock { initialize() }

    private suspend fun initialize() {
        if (initialized) return
        database.withTransaction {
            if (dao.unit(initialUnit.id) == null) dao.putUnit(PowerUnitEntity.from(initialUnit))
            val recoveredAt = clock.instant().truncatedTo(ChronoUnit.MILLIS)
            dao.unitsWithActiveSessions().forEach { id ->
                val unit = checkNotNull(dao.unit(id))
                // The forced STOPPED state ends the trip lifecycle just like an explicit reset.
                if (unit.mode == OperatingMode.TRIPPED.name) dao.normalizeTrips(id, recoveredAt)
                dao.putUnit(unit.copy(
                    mode = OperatingMode.STOPPED.name, stateVersion = unit.stateVersion + 1, targetNetPowerMw = 0.0,
                ))
            }
            dao.interruptActiveSessions(clock.instant())
        }
        initialized = true
    }

    suspend fun advance() = mutex.withLock {
        initialize()
        val live = running ?: return@withLock
        flush(live)
        withContext(NonCancellable) {
            live.simulator.advance()
            val end = live.simulator.state.value.lastSequence
            val records = buildList {
                while (live.consumedSequence < end) {
                    val next = live.records.receive()
                    check(next.sequence == live.consumedSequence + 1)
                    add(next)
                    live.consumedSequence = next.sequence
                }
            }
            pendingRecords = records
        }
        flush(live)
    }

    private suspend fun flush(live: RunningSession) = withContext(NonCancellable) {
        if (pendingRecords.isNotEmpty()) {
            telemetry.archive(pendingRecords)
            pendingRecords = emptyList()
        }
        liveState.value = live.simulator.state.value
    }

    suspend fun execute(command: DispatcherCommand): CommandEntity = mutex.withLock {
        require(command.id.isNotBlank() && command.idempotencyKey.isNotBlank())
        initialize()
        running?.let { flush(it) }
        withContext(NonCancellable) {
            val decision = database.withTransaction { decide(command) }
            decision.apply?.invoke()
            decision.result
        }
    }

    private suspend fun decide(command: DispatcherCommand): Decision {
        val (type, parameters) = command.action.auditFields()
        val now = clock.instant().truncatedTo(ChronoUnit.MILLIS)
        val proposal = CommandEntity(
            command.id, command.unitId, command.role.name, command.author, type, gson.toJson(parameters),
            command.expectedStateVersion, command.idempotencyKey, CommandStatus.REJECTED.name,
            command.issuedAt, now, null,
            (command.action as? DispatchAction.Acknowledge)?.incidentId ?: command.relatedIncidentId,
            null,
        )
        dao.commandByKey(command.idempotencyKey)?.let { saved ->
            return Decision(if (matches(saved, proposal)) saved else proposal.copy(reason = "IDEMPOTENCY_CONFLICT"))
        }
        if (dao.command(command.id) != null) return Decision(proposal.copy(reason = "COMMAND_ID_CONFLICT"))
        suspend fun reject(reason: String): Decision {
            val row = proposal.copy(reason = reason)
            dao.insertCommand(row)
            return Decision(row)
        }

        if (command.role != DispatcherRole.DISPATCHER) return reject("ROLE_FORBIDDEN")
        if (command.author.isBlank()) return reject("MISSING_AUTHOR")
        val stored = dao.unit(command.unitId) ?: return reject("UNKNOWN_UNIT")
        val unit = stored.toDomain()
        if (unit.stateVersion != command.expectedStateVersion) return reject("STALE_STATE_VERSION")

        val action = command.action
        val live = running
        val snapshot = live?.simulator?.state?.value
        fun accepted(nextVersion: Long, apply: (() -> Unit)? = null) = Decision(
            proposal.copy(status = CommandStatus.ACCEPTED.name, resultingStateVersion = nextVersion), apply,
        )

        val decision = when (action) {
            is DispatchAction.StartSession -> {
                if (live != null || unit.mode != OperatingMode.STOPPED) return reject("SESSION_ALREADY_ACTIVE")
                val sessionId = "session-${command.id}"
                val points = plannedLoads(action, now) ?: return reject("INVALID_SCENARIO")
                val next = unit.copy(stateVersion = unit.stateVersion + 1)
                val entity = SessionEntity(
                    sessionId, unit.id, action.scenario.id, action.seed, StoredSessionStatus.ACTIVE,
                    now, plannedLoadsJson = gson.toJson(points),
                    ambientTemperatureC = action.scenario.ambientTemperatureC,
                    ambientPressureKpa = action.scenario.ambientPressureKpa,
                )
                val simulator = CcgtSimulator(
                    SimulationSession(sessionId, action.scenario, action.seed), VirtualClock(now), next,
                )
                dao.insertSession(entity)
                dao.putUnit(PowerUnitEntity.from(next))
                accepted(next.stateVersion) {
                    running = RunningSession(simulator, simulator.records.buffer(0).produceIn(scope))
                    liveState.value = simulator.state.value
                }
            }
            DispatchAction.StopSession -> {
                if (live == null || snapshot == null || snapshot.unit.id != unit.id) return reject("NO_ACTIVE_SESSION")
                val session = checkNotNull(dao.session(snapshot.session.id))
                val next = unit.copy(mode = OperatingMode.STOPPED, targetNetPowerMw = 0.0,
                    stateVersion = unit.stateVersion + 1)
                val completion = SimulationRecord(session.id, snapshot.lastSequence + 1,
                    snapshot.now, SimulationEvent.SessionCompleted)
                dao.insertEvent(completion.toEntity())
                dao.updateSession(session.copy(status = StoredSessionStatus.COMPLETED, endedAtUtc = now))
                dao.putUnit(PowerUnitEntity.from(next))
                accepted(next.stateVersion) {
                    live.simulator.complete()
                    // The terminal record is part of the command transaction.
                    live.records.cancel()
                    running = null
                    liveState.value = null
                }
            }
            is DispatchAction.InjectFault -> {
                if (live == null || snapshot == null || snapshot.unit.id != unit.id) return reject("NO_ACTIVE_SESSION")
                if (action.fault == com.example.cw_thermalpowerstation.simulator.model.Fault.TRIP &&
                    (!action.enabled || unit.mode == OperatingMode.TRIPPED)
                ) return reject("INVALID_TRANSITION")
                val next = unit.copy(stateVersion = unit.stateVersion + 1)
                dao.putUnit(PowerUnitEntity.from(next))
                accepted(next.stateVersion) {
                    live.simulator.applyCommittedUnit(next)
                    live.simulator.queueFault(action)
                    liveState.value = live.simulator.state.value
                }
            }
            is DispatchAction.Acknowledge -> {
                val alarm = dao.alarm(action.incidentId)
                if (alarm?.unitId != unit.id) return reject("UNKNOWN_INCIDENT")
                dao.acknowledge(action.incidentId, command.author, now)
                accepted(unit.stateVersion)
            }
            else -> {
                if (live == null || snapshot == null || snapshot.unit.id != unit.id) return reject("NO_ACTIVE_SESSION")
                if (action is DispatchAction.SetLoad && !hasFreshPower(snapshot, now)) return reject("STALE_TELEMETRY")
                val next = unit.planTransition(action) ?: return reject("INVALID_TRANSITION")
                dao.putUnit(PowerUnitEntity.from(next))
                if (unit.mode == OperatingMode.TRIPPED && next.mode == OperatingMode.STOPPED) {
                    dao.normalizeTrips(unit.id, now)
                }
                if (next.targetNetPowerMw != unit.targetNetPowerMw) {
                    updatePlannedLoad(snapshot.session.id, snapshot.now, next.targetNetPowerMw)
                }
                accepted(next.stateVersion) {
                    live.simulator.applyCommittedUnit(next)
                    liveState.value = live.simulator.state.value
                }
            }
        }
        dao.insertCommand(decision.result)
        return decision
    }

    private fun hasFreshPower(snapshot: SimulationSnapshot, now: Instant): Boolean {
        val power = snapshot.latest[Signal.NET_POWER] ?: return false
        return power.qualityAt(maxOf(now, snapshot.now), Duration.ofSeconds(3)) ==
            com.example.cw_thermalpowerstation.simulator.model.MeasurementQuality.GOOD
    }

    private fun plannedLoads(action: DispatchAction.StartSession, start: Instant): List<LoadPoint>? {
        if (action.scenario.id.isBlank()) return null
        val maxLoad = checkNotNull(Signal.NET_POWER.netlReference)
        val points = mutableListOf(LoadPoint(start.toString(), 0.0))
        for (item in action.scenario.actions.sortedBy { it.tick }) {
            val target = when (val phase = item.action) {
                is ScenarioAction.Start -> phase.targetMw
                is ScenarioAction.SetLoad -> phase.targetMw
                ScenarioAction.Stop, ScenarioAction.ResetTrip -> 0.0
                is ScenarioAction.Inject -> continue
            }
            if (target !in 0.0..maxLoad) return null
            val at = runCatching { start.plusSeconds(item.tick) }.getOrNull() ?: return null
            points.add(LoadPoint(at.toString(), target))
        }
        return points.distinctByLast { it.atUtc }
    }

    private suspend fun updatePlannedLoad(sessionId: String, at: Instant, mw: Double) {
        val session = checkNotNull(dao.session(sessionId))
        val points = gson.fromJson(session.plannedLoadsJson, Array<LoadPoint>::class.java).toList()
        val updated = (points + LoadPoint(at.toString(), mw))
            .distinctByLast { it.atUtc }
            .sortedBy { Instant.parse(it.atUtc) }
        dao.updateSession(session.copy(plannedLoadsJson = gson.toJson(updated)))
    }

    private fun matches(saved: CommandEntity, proposal: CommandEntity) =
        saved.unitId == proposal.unitId && saved.role == proposal.role && saved.author == proposal.author &&
            saved.actionType == proposal.actionType && saved.parametersJson == proposal.parametersJson &&
            saved.expectedStateVersion == proposal.expectedStateVersion &&
            saved.relatedIncidentId == proposal.relatedIncidentId

    private data class Decision(val result: CommandEntity, val apply: (() -> Unit)? = null)

    private data class RunningSession(
        val simulator: CcgtSimulator,
        val records: ReceiveChannel<SimulationRecord>,
        var consumedSequence: Long = 0,
    )
}

private fun List<LoadPoint>.distinctByLast(key: (LoadPoint) -> String) = associateBy(key).values.toList()

private fun DispatchAction.auditFields(): Pair<String, Map<String, Any>> = when (this) {
    is DispatchAction.Start -> "START" to mapOf("targetMw" to targetNetPowerMw.toString())
    is DispatchAction.SetLoad -> "SET_LOAD" to mapOf("targetMw" to targetNetPowerMw.toString())
    DispatchAction.Stop -> "STOP" to emptyMap()
    DispatchAction.ResetTrip -> "RESET_TRIP" to emptyMap()
    is DispatchAction.Acknowledge -> "ACKNOWLEDGE" to mapOf("incidentId" to incidentId)
    DispatchAction.StopSession -> "STOP_SESSION" to emptyMap()
    is DispatchAction.InjectFault -> "INJECT_FAULT" to mapOf("fault" to fault.name, "enabled" to enabled)
    is DispatchAction.StartSession -> "START_SESSION" to mapOf(
        "scenarioId" to scenario.id,
        "seed" to seed,
        "ambientTemperatureC" to scenario.ambientTemperatureC,
        "ambientPressureKpa" to scenario.ambientPressureKpa,
        "actions" to scenario.actions.map { scheduled ->
            val (type, parameters) = when (val action = scheduled.action) {
                is ScenarioAction.Start -> DispatchAction.Start(action.targetMw).auditFields()
                is ScenarioAction.SetLoad -> DispatchAction.SetLoad(action.targetMw).auditFields()
                ScenarioAction.Stop -> DispatchAction.Stop.auditFields()
                ScenarioAction.ResetTrip -> DispatchAction.ResetTrip.auditFields()
                is ScenarioAction.Inject -> "INJECT" to mapOf("fault" to action.fault.name, "enabled" to action.enabled)
            }
            mapOf("tick" to scheduled.tick, "type" to type, "parameters" to parameters)
        },
    )
}
