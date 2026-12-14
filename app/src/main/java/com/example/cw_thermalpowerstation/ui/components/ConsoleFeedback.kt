package com.example.cw_thermalpowerstation.ui.components

import com.example.cw_thermalpowerstation.data.local.entity.CommandEntity
import com.example.cw_thermalpowerstation.data.local.entity.PowerUnitEntity
import com.example.cw_thermalpowerstation.data.remote.ApiFailure
import com.example.cw_thermalpowerstation.simulator.model.CommandStatus
import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.DispatcherCommand
import com.example.cw_thermalpowerstation.simulator.model.DispatcherRole
import java.time.Instant
import java.util.UUID

internal const val observerMessage = "Спостерігач може переглядати дані. Для команд виберіть роль диспетчера."

internal fun command(unit: PowerUnitEntity, role: DispatcherRole, action: DispatchAction, now: Instant): DispatcherCommand {
    val id = UUID.randomUUID().toString()
    return DispatcherCommand(id, unit.id, "Навчальний диспетчер", role, action, unit.stateVersion, id, now)
}

internal fun CommandEntity.feedback(): String = if (status == CommandStatus.ACCEPTED.name) {
    if (actionType == "INJECT_FAULT") "Ін’єкція запланована на наступний такт" else "Команду виконано"
} else when (reason) {
    "ROLE_FORBIDDEN" -> observerMessage
    "STALE_STATE_VERSION" -> "Стан блока вже змінився. Перевірте його та повторіть команду."
    "STALE_TELEMETRY" -> "Для зміни навантаження потрібна свіжа телеметрія."
    "NO_ACTIVE_SESSION" -> "Спочатку запустіть сесію симуляції."
    "INVALID_TRANSITION" -> "Команда недоступна в поточному режимі блока."
    "SESSION_ALREADY_ACTIVE" -> "Сесія вже активна."
    "UNKNOWN_INCIDENT" -> "Інцидент не знайдено."
    else -> "Команду відхилено (${reason ?: status})."
}

internal fun ApiFailure.description(): String = when (this) {
    is ApiFailure.Http -> when (kind) {
        ApiFailure.HttpKind.INVALID_REQUEST -> "Дані запиту відхилено."
        ApiFailure.HttpKind.NOT_FOUND -> "Дані ще недоступні."
        ApiFailure.HttpKind.CONFLICT -> "Цей ID уже пов’язано з іншим звітом."
        else -> "Помилка сервісу (HTTP $code)."
    }
    ApiFailure.Timeout -> "Час очікування відповіді вичерпано."
    ApiFailure.Connection -> "Не вдалося отримати відповідь."
    ApiFailure.InvalidJson -> "Отримано некоректні дані."
    ApiFailure.Unexpected -> "Не вдалося опрацювати відповідь."
}
