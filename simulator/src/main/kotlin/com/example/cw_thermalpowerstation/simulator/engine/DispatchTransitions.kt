package com.example.cw_thermalpowerstation.simulator.engine

import com.example.cw_thermalpowerstation.simulator.model.DispatchAction
import com.example.cw_thermalpowerstation.simulator.model.OperatingMode
import com.example.cw_thermalpowerstation.simulator.model.PowerUnit
import com.example.cw_thermalpowerstation.simulator.model.Signal

/** Plans a state change without mutating the running simulator. */
fun PowerUnit.planTransition(action: DispatchAction): PowerUnit? {
    val ratedPower = checkNotNull(Signal.NET_POWER.netlReference)
    val loadRange = ratedPower * 0.12..ratedPower
    return when (action) {
        is DispatchAction.Start -> if (mode == OperatingMode.STOPPED && action.targetNetPowerMw in loadRange) {
            copy(mode = OperatingMode.STARTING, targetNetPowerMw = action.targetNetPowerMw)
        } else null
        is DispatchAction.SetLoad -> if (mode == OperatingMode.ON_LOAD && action.targetNetPowerMw in loadRange) {
            copy(targetNetPowerMw = action.targetNetPowerMw)
        } else null
        DispatchAction.Stop -> if (mode == OperatingMode.STARTING || mode == OperatingMode.ON_LOAD) {
            copy(mode = OperatingMode.STOPPING, targetNetPowerMw = 0.0)
        } else null
        DispatchAction.ResetTrip -> if (mode == OperatingMode.TRIPPED) copy(mode = OperatingMode.STOPPED) else null
        else -> null
    }?.copy(stateVersion = stateVersion + 1)
}
