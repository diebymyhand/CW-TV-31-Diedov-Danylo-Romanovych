package com.example.cw_thermalpowerstation.simulator.model

enum class PhysicalUnit(val symbol: String) {
    MEGAWATT("MW"),
    MEGAPASCAL("MPa"),
    KILOGRAM_PER_HOUR("kg/h"),
    CELSIUS("°C"),
    PERCENT("%"),
    MILLIGRAM_PER_NORMAL_CUBIC_METRE("mg/Nm³"),
    KILOPASCAL("kPa"),
    MICROMETRE_PEAK_TO_PEAK("µm p-p"),
}

enum class RiskDirection {
    BOTH, HIGH, LOW;

    fun deviation(residual: Double): Double = when (this) {
        BOTH -> kotlin.math.abs(residual)
        HIGH -> residual.coerceAtLeast(0.0)
        LOW -> (-residual).coerceAtLeast(0.0)
    }
}

private val dryGasAt15PercentOxygen = ReferenceBasis(
    description = "Normal conditions (0 °C, 101.3 kPa), 15% reference O₂",
    dryGas = true,
    referenceOxygenPercent = 15.0,
)

/** Numeric NETL B32A.1 values describe the reference point. */
enum class Signal(
    val id: String,
    val unit: PhysicalUnit,
    val basis: ReferenceBasis,
    val netlReference: Double?,
    val riskDirection: RiskDirection,
    val referenceNote: String? = null,
) {
    NET_POWER("net_power", PhysicalUnit.MEGAWATT, ReferenceBasis("Net of auxiliaries"), 649.0, RiskDirection.BOTH),
    GAS_PRESSURE("gas_pressure", PhysicalUnit.MEGAPASCAL, ReferenceBasis("Absolute, fuel supply"), 3.79, RiskDirection.BOTH),
    GAS_FLOW("gas_flow", PhysicalUnit.KILOGRAM_PER_HOUR, ReferenceBasis("Fuel mass flow"), 79_424.0, RiskDirection.BOTH),
    GT_EXHAUST_TEMPERATURE("gt_exhaust_temperature", PhysicalUnit.CELSIUS,
        ReferenceBasis("Gas turbine outlet before HRSG, mean"), 663.0, RiskDirection.BOTH),
    SHAFT_VIBRATION("shaft_vibration", PhysicalUnit.MICROMETRE_PEAK_TO_PEAK,
        ReferenceBasis("Relative shaft displacement, bearing 1, X axis, proximity probe"), null, RiskDirection.HIGH,
        "Channel and shaft speed reference; ISO 20816-2 applicability depends on machine class"),
    STEAM_PRESSURE("steam_pressure", PhysicalUnit.MEGAPASCAL,
        ReferenceBasis("Absolute, HP main steam"), 17.35, RiskDirection.BOTH),
    STEAM_TEMPERATURE("steam_temperature", PhysicalUnit.CELSIUS,
        ReferenceBasis("HP main steam"), 585.0, RiskDirection.BOTH),
    NET_LHV_EFFICIENCY("net_lhv_efficiency", PhysicalUnit.PERCENT,
        ReferenceBasis("Net electrical power, fuel LHV"), 62.3, RiskDirection.LOW),
    NOX("nox", PhysicalUnit.MILLIGRAM_PER_NORMAL_CUBIC_METRE, dryGasAt15PercentOxygen, null, RiskDirection.HIGH,
        "BAT-AEL 10–30 yearly and 15–40 daily or sampling-period average, subject to applicability"),
    CO("co", PhysicalUnit.MILLIGRAM_PER_NORMAL_CUBIC_METRE, dryGasAt15PercentOxygen, null, RiskDirection.HIGH,
        "Indicative BAT yearly range from <5 to 30, subject to applicability"),
    CONDENSER_PRESSURE("condenser_pressure", PhysicalUnit.KILOPASCAL,
        ReferenceBasis("Absolute, steam turbine exhaust"), 10.0, RiskDirection.HIGH),
}
