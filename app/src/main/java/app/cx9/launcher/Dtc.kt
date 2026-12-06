package app.cx9.launcher

/** Plain-English meanings for common OBD-II trouble codes. */
object Dtc {
    private val names: Map<String, String> = mapOf(
        "P0010" to "Intake camshaft timing actuator circuit",
        "P0011" to "Intake camshaft timing too far advanced",
        "P0012" to "Intake camshaft timing too far retarded",
        "P0013" to "Exhaust camshaft timing actuator circuit",
        "P0014" to "Exhaust camshaft timing too far advanced",
        "P0016" to "Crankshaft and camshaft positions don't agree",
        "P0030" to "Front oxygen sensor heater circuit",
        "P0031" to "Front oxygen sensor heater circuit low",
        "P0032" to "Front oxygen sensor heater circuit high",
        "P0036" to "Rear oxygen sensor heater circuit",
        "P0037" to "Rear oxygen sensor heater circuit low",
        "P0038" to "Rear oxygen sensor heater circuit high",
        "P0068" to "Throttle position and air flow readings don't agree",
        "P0087" to "Fuel pressure too low",
        "P0088" to "Fuel pressure too high",
        "P0089" to "Fuel pressure regulator not working correctly",
        "P0100" to "Air flow (MAF) sensor circuit",
        "P0101" to "Air flow (MAF) sensor reading out of range",
        "P0102" to "Air flow (MAF) sensor circuit low",
        "P0103" to "Air flow (MAF) sensor circuit high",
        "P0106" to "Manifold pressure (MAP) sensor reading out of range",
        "P0107" to "Manifold pressure (MAP) sensor circuit low",
        "P0108" to "Manifold pressure (MAP) sensor circuit high",
        "P0111" to "Intake air temperature sensor reading out of range",
        "P0112" to "Intake air temperature sensor circuit low",
        "P0113" to "Intake air temperature sensor circuit high",
        "P0116" to "Coolant temperature sensor reading out of range",
        "P0117" to "Coolant temperature sensor circuit low",
        "P0118" to "Coolant temperature sensor circuit high",
        "P0121" to "Throttle position sensor reading out of range",
        "P0122" to "Throttle position sensor circuit low",
        "P0123" to "Throttle position sensor circuit high",
        "P0125" to "Engine takes too long to warm up",
        "P0128" to "Engine running too cool",
        "P0130" to "Front oxygen sensor circuit",
        "P0131" to "Front oxygen sensor voltage low",
        "P0132" to "Front oxygen sensor voltage high",
        "P0133" to "Front oxygen sensor responding slowly",
        "P0134" to "Front oxygen sensor not responding",
        "P0135" to "Front oxygen sensor heater circuit",
        "P0136" to "Rear oxygen sensor circuit",
        "P0137" to "Rear oxygen sensor voltage low",
        "P0138" to "Rear oxygen sensor voltage high",
        "P0139" to "Rear oxygen sensor responding slowly",
        "P0140" to "Rear oxygen sensor not responding",
        "P0141" to "Rear oxygen sensor heater circuit",
        "P0171" to "Engine running lean (too much air or too little fuel)",
        "P0172" to "Engine running rich (too much fuel)",
        "P0191" to "Fuel rail pressure sensor reading out of range",
        "P0192" to "Fuel rail pressure sensor circuit low",
        "P0193" to "Fuel rail pressure sensor circuit high",
        "P0201" to "Fuel injector circuit, cylinder 1",
        "P0202" to "Fuel injector circuit, cylinder 2",
        "P0203" to "Fuel injector circuit, cylinder 3",
        "P0204" to "Fuel injector circuit, cylinder 4",
        "P0217" to "Engine overheating",
        "P0219" to "Engine over-revved",
        "P0234" to "Turbo overboost (too much boost)",
        "P0236" to "Turbo boost sensor reading out of range",
        "P0237" to "Turbo boost sensor circuit low",
        "P0238" to "Turbo boost sensor circuit high",
        "P0243" to "Turbo wastegate solenoid circuit",
        "P0299" to "Turbo underboost (not enough boost)",
        "P0300" to "Random or multiple cylinder misfire",
        "P0301" to "Misfire in cylinder 1",
        "P0302" to "Misfire in cylinder 2",
        "P0303" to "Misfire in cylinder 3",
        "P0304" to "Misfire in cylinder 4",
        "P0325" to "Knock sensor circuit",
        "P0326" to "Knock sensor reading out of range",
        "P0327" to "Knock sensor circuit low",
        "P0328" to "Knock sensor circuit high",
        "P0335" to "Crankshaft position sensor circuit",
        "P0336" to "Crankshaft position sensor reading out of range",
        "P0340" to "Camshaft position sensor circuit",
        "P0341" to "Camshaft position sensor reading out of range",
        "P0351" to "Ignition coil circuit, cylinder 1",
        "P0352" to "Ignition coil circuit, cylinder 2",
        "P0353" to "Ignition coil circuit, cylinder 3",
        "P0354" to "Ignition coil circuit, cylinder 4",
        "P0401" to "Exhaust gas recirculation (EGR) flow too low",
        "P0402" to "Exhaust gas recirculation (EGR) flow too high",
        "P0403" to "Exhaust gas recirculation (EGR) circuit",
        "P0420" to "Catalytic converter not cleaning the exhaust well enough",
        "P0421" to "Catalytic converter slow to warm up",
        "P0441" to "Fuel vapour (EVAP) purge flow incorrect",
        "P0442" to "Small leak in the fuel vapour (EVAP) system",
        "P0443" to "Fuel vapour (EVAP) purge valve circuit",
        "P0446" to "Fuel vapour (EVAP) vent valve problem",
        "P0451" to "Fuel tank pressure sensor reading out of range",
        "P0455" to "Large leak in the fuel vapour (EVAP) system",
        "P0456" to "Very small leak in the fuel vapour (EVAP) system",
        "P0457" to "Fuel vapour leak: fuel cap loose or missing",
        "P0461" to "Fuel level sensor reading out of range",
        "P0480" to "Cooling fan relay circuit",
        "P0500" to "Vehicle speed sensor",
        "P0504" to "Brake switch signals don't agree",
        "P0505" to "Idle speed control system",
        "P0506" to "Idle speed lower than expected",
        "P0507" to "Idle speed higher than expected",
        "P0562" to "System voltage low",
        "P0563" to "System voltage high",
        "P0571" to "Brake switch circuit",
        "P0600" to "Engine computer communication fault",
        "P0601" to "Engine computer memory error",
        "P0606" to "Engine computer processor fault",
        "P0700" to "The transmission computer has stored a fault",
        "P0705" to "Gear selector (range) sensor circuit",
        "P0710" to "Transmission fluid temperature sensor circuit",
        "P0715" to "Transmission input speed sensor circuit",
        "P0720" to "Transmission output speed sensor circuit",
        "P0740" to "Torque converter clutch circuit",
        "P0741" to "Torque converter clutch stuck off",
        "P2096" to "Rear oxygen sensor shows lean after the catalyst",
        "P2097" to "Rear oxygen sensor shows rich after the catalyst",
        "P2101" to "Throttle motor control circuit",
        "P2119" to "Throttle body not responding correctly",
        "P2135" to "Throttle position sensors don't agree",
        "P2138" to "Accelerator pedal sensors don't agree",
        "P2177" to "Engine running lean at cruise",
        "P2187" to "Engine running lean at idle",
        "P2195" to "Front oxygen sensor stuck lean",
        "P2196" to "Front oxygen sensor stuck rich",
        "P2227" to "Barometric pressure sensor reading out of range",
        "P2261" to "Turbo bypass valve problem",
        "P2263" to "Turbo boost system not performing correctly",
        "U0100" to "Lost communication with the engine computer",
        "U0101" to "Lost communication with the transmission computer",
        "U0121" to "Lost communication with the ABS module",
        "U0140" to "Lost communication with the body control module",
        "U0155" to "Lost communication with the instrument cluster",
    )

    fun describe(code: String): String = names[code] ?: when {
        code.startsWith("P1") -> "Mazda-specific engine code"
        code.startsWith("P") -> "Engine or transmission code"
        code.startsWith("C") -> "Chassis code (brakes, steering or suspension)"
        code.startsWith("B") -> "Body code"
        else -> "Network communication code"
    }

    fun hint(code: String): String? = when {
        code in setOf("P0442", "P0455", "P0456", "P0457") ->
            "Often just a loose fuel cap. Tighten it until it clicks; the light can take a few drives to go off on its own."
        code in setOf("P0300", "P0301", "P0302", "P0303", "P0304") ->
            "If the check-engine light is flashing, ease off and have it checked soon. Misfires can damage the catalytic converter."
        code in setOf("P0171", "P0172", "P2177", "P2187") ->
            "Often a vacuum leak, a dirty air flow sensor or a fuel delivery problem."
        code == "P0420" -> "A faulty oxygen sensor can also cause this. Have it checked."
        code == "P0128" -> "Usually the thermostat. Not urgent, but it affects fuel economy."
        code == "P0217" -> "Stop somewhere safe and let the engine cool. Don't open the coolant cap while it's hot."
        code in setOf("P0234", "P0299", "P2263") -> "Can be a leaking boost hose or a turbo problem. Have it checked."
        code in setOf("P0562", "P0563") -> "The battery or alternator may not be charging properly."
        code.startsWith("U") -> "A module isn't talking to the others. Often wiring or a weak battery."
        code !in names -> "Search the code online with \"Mazda CX-9\" for details."
        else -> null
    }
}
