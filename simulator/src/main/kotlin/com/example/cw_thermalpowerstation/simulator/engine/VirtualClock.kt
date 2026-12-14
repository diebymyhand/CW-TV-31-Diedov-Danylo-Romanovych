package com.example.cw_thermalpowerstation.simulator.engine

import java.time.Duration
import java.time.Instant

class VirtualClock(start: Instant = Instant.EPOCH, val tickDuration: Duration = Duration.ofSeconds(1)) {
    init {
        require(tickDuration > Duration.ZERO)
    }

    var now: Instant = start
        private set

    internal fun advance(): Instant {
        now = now.plus(tickDuration)
        return now
    }
}
