package com.automotive.swiftlauncher

import kotlin.math.roundToInt

enum class ObdConnectionState {
    IDLE,
    CONNECTING,
    CONNECTED,
    SIMULATOR,
    DISCONNECTED,
    ERROR
}

data class ObdSnapshot(
    val rpm: Int? = null,
    val rpmTsMs: Long = 0L,
    val peakRpm: Int = 0,
    val ecuSpeedKmh: Int? = null,
    val speedTsMs: Long = 0L,
    val coolantTempC: Int? = null,
    val coolantTsMs: Long = 0L,
    val intakeAirTempC: Int? = null,
    val iatTsMs: Long = 0L,
    val throttlePct: Int? = null,
    val throttleTsMs: Long = 0L,
    val engineLoadPct: Int? = null,
    val loadTsMs: Long = 0L,
    val mafGramsPerSec: Double? = null,
    val mafTsMs: Long = 0L,
    val mapKpa: Int? = null,
    val mapTsMs: Long = 0L,
    val obdVoltage: Double? = null,
    val voltageTsMs: Long = 0L,
    val runtimeSec: Int? = null,
    val runtimeTsMs: Long = 0L,
    val milOn: Boolean? = null,
    val dtcCount: Int? = null,
    val storedDtcs: List<String> = emptyList(),
    val dtcTsMs: Long = 0L,
    val liveKmPerL: Double? = null,
    val tripAvgKmPerL: Double? = null,
    val fuelEstimateMethod: String = "",
    val reportedGear: String? = null,
    val gearTsMs: Long = 0L,
    val tripDistanceKm: Double = 0.0,
    val peakSpeedKmh: Int = 0
)

/**
 * Pure Kotlin ELM327 OBD-II protocol parser, read-only DTC decoder,
 * fuel economy estimator (MAF & Speed-Density MAP), and staleness utilities.
 */
object ObdProtocol {

    const val STALE_THRESHOLD_MS = 4500L

    fun isFresh(tsMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        return tsMs > 0L && (nowMs - tsMs) <= STALE_THRESHOLD_MS
    }

    /**
     * Parses a Mode 01 response such as "41 0C 1A F8" or "410C1AF8"
     * into Pair(pid, dataBytes). Returns null on NO DATA / ERROR / malformed input.
     */
    fun parseMode01Response(raw: String): Pair<Int, List<Int>>? {
        val cleaned = cleanHexTokens(raw) ?: return null
        val startIdx = cleaned.indexOfFirst { it == "41" }
        if (startIdx < 0 || startIdx + 2 >= cleaned.size) return null

        val pid = cleaned[startIdx + 1].toIntOrNull(16) ?: return null
        val dataBytes = cleaned.drop(startIdx + 2).mapNotNull { it.toIntOrNull(16) }
        if (dataBytes.isEmpty()) return null
        return pid to dataBytes
    }

    fun parseRpm(bytes: List<Int>): Int? {
        if (bytes.size < 2) return null
        return ((bytes[0] * 256) + bytes[1]) / 4
    }

    fun parseSpeedKmh(bytes: List<Int>): Int? {
        if (bytes.isEmpty()) return null
        return bytes[0]
    }

    fun parseCoolantC(bytes: List<Int>): Int? {
        if (bytes.isEmpty()) return null
        return bytes[0] - 40
    }

    fun parseIntakeAirC(bytes: List<Int>): Int? {
        if (bytes.isEmpty()) return null
        return bytes[0] - 40
    }

    fun parsePercent(bytes: List<Int>): Int? {
        if (bytes.isEmpty()) return null
        return (bytes[0] * 100.0 / 255.0).roundToInt().coerceIn(0, 100)
    }

    fun parseMafGramsPerSec(bytes: List<Int>): Double? {
        if (bytes.size < 2) return null
        return ((bytes[0] * 256) + bytes[1]) / 100.0
    }

    fun parseMapKpa(bytes: List<Int>): Int? {
        if (bytes.isEmpty()) return null
        return bytes[0]
    }

    fun parseRuntimeSec(bytes: List<Int>): Int? {
        if (bytes.size < 2) return null
        return (bytes[0] * 256) + bytes[1]
    }

    fun parseMilAndDtcCount(bytes: List<Int>): Pair<Boolean, Int>? {
        if (bytes.isEmpty()) return null
        val a = bytes[0]
        val milOn = (a and 0x80) != 0
        val count = a and 0x7F
        return milOn to count
    }

    fun parseVoltage(raw: String): Double? {
        val match = Regex("""(\d{1,2}\.\d{1,2})\s*V?""", RegexOption.IGNORE_CASE).find(raw)
            ?: return null
        return match.groupValues[1].toDoubleOrNull()?.takeIf { it in 5.0..20.0 }
    }

    /**
     * Read-only Mode 03 DTC decoder. Parses "43 01 33 04 20 00 00" into ["P0133", "P0420"].
     */
    fun parseStoredDtcs(raw: String): List<String> {
        val cleaned = cleanHexTokens(raw) ?: return emptyList()
        val dtcs = LinkedHashSet<String>()
        var i = 0
        while (i < cleaned.size) {
            if (cleaned[i] == "43") {
                i++
                // Some ISO-15765 responses include a byte count or frame pairs; pair remaining bytes
                while (i + 1 < cleaned.size) {
                    val b1 = cleaned[i].toIntOrNull(16)
                    val b2 = cleaned[i + 1].toIntOrNull(16)
                    if (b1 == null || b2 == null) break
                    if (b1 != 0 || b2 != 0) {
                        dtcs.add(decodeDtcPair(b1, b2))
                    }
                    i += 2
                }
            } else {
                i++
            }
        }
        return dtcs.toList()
    }

    private fun decodeDtcPair(b1: Int, b2: Int): String {
        val prefix = when ((b1 ushr 6) and 0x03) {
            0 -> 'P'
            1 -> 'C'
            2 -> 'B'
            else -> 'U'
        }
        val d1 = (b1 ushr 4) and 0x03
        val d2 = b1 and 0x0F
        val d3 = (b2 ushr 4) and 0x0F
        val d4 = b2 and 0x0F
        return String.format("%c%X%X%X%X", prefix, d1, d2, d3, d4)
    }

    /**
     * Estimates fuel flow (L/hr) and instantaneous km/L when credible inputs exist.
     * Returns Pair(kmPerL, methodLabel) or null if speed <= 0 or airflow inputs are missing.
     */
    fun estimateFuelEconomy(
        speedKmh: Int?,
        mafGramsPerSec: Double?,
        mapKpa: Int?,
        rpm: Int?,
        intakeAirTempC: Int?,
        engineDisplacementCc: Int
    ): Pair<Double, String>? {
        if (speedKmh == null || speedKmh <= 2) return null

        // Method 1: Direct MAF sensor (most accurate on petrol cars)
        if (mafGramsPerSec != null && mafGramsPerSec > 0.1) {
            val fuelLph = (mafGramsPerSec / 14.7 / 745.0) * 3600.0
            if (fuelLph > 0.05) {
                val kmPerL = (speedKmh / fuelLph).coerceIn(1.0, 45.0)
                return kmPerL to "EST · MAF"
            }
        }

        // Method 2: Speed-Density via MAP + RPM + IAT + Engine CC (common on compact petrol cars)
        if (mapKpa != null && mapKpa > 5 && rpm != null && rpm > 250 && engineDisplacementCc > 200) {
            val tempK = (intakeAirTempC ?: 25) + 273.15
            val imap = (rpm * mapKpa.toDouble()) / (tempK * 2.0)
            val volumetricEfficiency = 0.82
            val mafEst = (imap / 60.0) * volumetricEfficiency * (engineDisplacementCc / 1000.0) * (28.97 / 8.314)
            val fuelLph = (mafEst / 14.7 / 745.0) * 3600.0
            if (fuelLph > 0.05) {
                val kmPerL = (speedKmh / fuelLph).coerceIn(1.0, 45.0)
                return kmPerL to "EST · MAP"
            }
        }

        return null
    }

    fun formatRuntime(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val h = safe / 3600
        val m = (safe % 3600) / 60
        val s = safe % 60
        return String.format("%02d:%02d:%02d", h, m, s)
    }

    private fun cleanHexTokens(raw: String): List<String>? {
        val upper = raw.uppercase()
        if (upper.contains("NO DATA") ||
            upper.contains("ERROR") ||
            upper.contains("UNABLE") ||
            upper.contains("STOPPED") ||
            upper.contains("?")
        ) {
            return null
        }
        val hexOnly = upper
            .replace("SEARCHING...", " ")
            .replace(">", " ")
            .replace("\r", " ")
            .replace("\n", " ")
            .trim()
        if (hexOnly.isEmpty()) return null

        val spaced = hexOnly.split(Regex("\\s+")).filter { it.isNotEmpty() }
        // Handle ATS0 compact hex strings like "410C1AF8"
        if (spaced.size == 1 && spaced[0].length >= 4 && spaced[0].length % 2 == 0) {
            return spaced[0].chunked(2)
        }
        return spaced.flatMap { token ->
            if (token.length > 2 && token.length % 2 == 0 && token.all { it in '0'..'9' || it in 'A'..'F' }) {
                token.chunked(2)
            } else {
                listOf(token)
            }
        }
    }
}
