package com.lenne0815.karoomagicshine

enum class MagicshineModule {
    MODULE_1,
    MODULE_2,
}

enum class MagicshineMode {
    STEADY,
    SOS,
    BLITZ,
}

object MagicshineProtocol {
    // Read-only queries verified in the full-discharge capture. Never send A2/A6 here.
    val telemetryRequests = listOf("DE06A400A2ED", "DE06A100A7ED")

    fun buildPresetFrame(module: MagicshineModule, level: Int): String {
        val normalized = level.coerceIn(0, 100)
        return when (module) {
            MagicshineModule.MODULE_1 -> when (normalized) {
                0 -> "DE14A20101010100000000000000000000BB0DED"
                10 -> buildBrightnessFrame(module, 10)
                25 -> "DE14A20101010114000150000000000000BB48ED"
                50 -> "DE14A2010101013C000150000000000000BB60ED"
                75 -> buildBrightnessFrame(module, 75)
                else -> "DE14A20101010163000150000000000000BB3FED"
            }
            MagicshineModule.MODULE_2 -> when (normalized) {
                0 -> "DE14A20101010100000000000000000000BB0DED"
                10 -> buildBrightnessFrame(module, 10)
                25 -> "DE14A2010200010A010114000000000000BB11ED"
                50 -> "DE14A2010200010A010132000000000000BB37ED"
                75 -> buildBrightnessFrame(module, 75)
                else -> "DE14A2010200010A010164000000000000BB61ED"
            }
        }
    }

    fun buildBrightnessFrame(module: MagicshineModule, percent: Int): String {
        val value = percent.coerceIn(0, 100)
        return when (module) {
            MagicshineModule.MODULE_1 -> {
                val checksum = value xor 0x5C
                "DE14A201010101%02X000150000000000000BB%02XED".format(value, checksum)
            }
            MagicshineModule.MODULE_2 -> buildModule2Frame(modeCode = 0x01, value = value)
        }
    }

    fun buildModeFrame(module: MagicshineModule, mode: MagicshineMode): String {
        return when (module) {
            MagicshineModule.MODULE_1 -> {
                when (mode) {
                    MagicshineMode.STEADY -> "DE14A2010101010A000150000000000000BB56ED"
                    MagicshineMode.SOS -> "DE14A20101010263000150000000000000BB3CED"
                    MagicshineMode.BLITZ -> "DE14A20101010363000150000000000000BB3DED"
                }
            }
            MagicshineModule.MODULE_2 -> {
                val modeCode = when (mode) {
                    MagicshineMode.STEADY -> 0x01
                    MagicshineMode.SOS -> 0x02
                    MagicshineMode.BLITZ -> 0x03
                }
                buildModule2Frame(modeCode = modeCode, value = 0x64)
            }
        }
    }

    fun parseBatteryPercent(frameHex: String): Int? {
        val bytes = telemetryFrame(frameHex, 19, 0xB4) ?: return null
        return bytes[8].takeIf { it in 0..100 }
    }

    fun parseBatteryStatus(frameHex: String, lampName: String?): String? {
        val value = parseBatteryPercent(frameHex) ?: return null
        if (!usesCoarseBatteryTelemetry(lampName)) return "$value%"
        return when (value) {
            100 -> "HIGH"
            50 -> "MID"
            30 -> "LOW"
            else -> null
        }
    }

    fun usesCoarseBatteryTelemetry(lampName: String?): Boolean {
        val normalized = lampName?.replace("\u0000", "")?.trim().orEmpty()
        return normalized.startsWith("M2-B0", ignoreCase = true) ||
            normalized.startsWith("M2-BO", ignoreCase = true)
    }

    fun parseTemperatureCelsius(frameHex: String): Int? {
        val bytes = telemetryFrame(frameHex, 13, 0xB1) ?: return null
        val magnitude = bytes[8].takeIf { it <= 120 } ?: return null
        return when (bytes[9]) {
            0 -> -magnitude
            1 -> magnitude
            else -> null
        }
    }

    private fun telemetryFrame(hex: String, size: Int, command: Int): List<Int>? {
        if (hex.length != size * 2 || hex.any { it.digitToIntOrNull(16) == null }) return null
        val bytes = hex.chunked(2).map { it.toInt(16) }
        if (bytes[0] != 0xDE || bytes[1] != size || bytes[2] != command ||
            bytes[3] != 0 || bytes.last() != 0xED) return null
        val checksum = bytes.subList(1, size - 2).reduce(Int::xor)
        return bytes.takeIf { it[size - 2] == checksum }
    }

    private fun buildModule2Frame(modeCode: Int, value: Int): String {
        val checksum = value xor (modeCode + 0x04)
        return "DE14A2010200010A01%02X%02X000000000000BB%02XED".format(modeCode, value, checksum)
    }
}
