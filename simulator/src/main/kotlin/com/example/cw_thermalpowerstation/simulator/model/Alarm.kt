package com.example.cw_thermalpowerstation.simulator.model

import java.time.Instant

enum class Severity { N, W, C }

data class Alarm(
    val incidentId: String,
    val ruleVersion: Long,
    val signal: Signal,
    val reason: String,
    val priority: Severity,
    val activatedAt: Instant,
    val active: Boolean = true,
    val acknowledged: Boolean = false,
    val acknowledgedAt: Instant? = null,
    val acknowledgedBy: String? = null,
    val normalizedAt: Instant? = null,
) {
    fun acknowledge(author: String, at: Instant): Alarm {
        require(author.isNotBlank() && at >= activatedAt)
        return if (acknowledged) this else copy(
            acknowledged = true,
            acknowledgedAt = at,
            acknowledgedBy = author,
        )
    }
}
