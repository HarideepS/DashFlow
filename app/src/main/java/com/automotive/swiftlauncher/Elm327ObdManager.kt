package com.automotive.swiftlauncher

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class Elm327ObdManager(
    private val context: Context,
    private val onUpdate: (ObdConnectionState, String, ObdSnapshot) -> Unit
) {
    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private val prefs = PreferenceHelper(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var workerJob: Job? = null
    private var activeSocket: BluetoothSocket? = null
    private var snapshot = ObdSnapshot()
    private var lastIntegrateMs = 0L
    private var tripFuelLiters = 0.0
    @Volatile
    private var sessionToken = 0L

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothAvailableAndEnabled(): Boolean {
        val adapter = getBluetoothAdapter() ?: return false
        return adapter.isEnabled
    }

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BluetoothDevice> {
        if (!hasBluetoothPermissions()) return emptyList()
        val adapter = getBluetoothAdapter() ?: return emptyList()
        return try {
            adapter.bondedDevices?.sortedByDescending {
                val name = it.name.orEmpty().uppercase()
                name.contains("OBD") || name.contains("ELM") || name.contains("V-LINK")
            } ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    fun start() {
        stop()
        val myToken = ++sessionToken
        lastIntegrateMs = System.currentTimeMillis()

        if (prefs.obdSimulatorEnabled) {
            startSimulatorLoop(myToken)
            return
        }

        val address = prefs.obdDeviceAddress.trim()
        if (address.isEmpty()) {
            emit(ObdConnectionState.DISCONNECTED, "No OBD-II adapter selected", snapshot, myToken)
            return
        }
        if (!hasBluetoothPermissions()) {
            emit(ObdConnectionState.ERROR, "Bluetooth permission required", snapshot, myToken)
            return
        }
        val adapter = getBluetoothAdapter()
        if (adapter == null || !adapter.isEnabled) {
            emit(ObdConnectionState.DISCONNECTED, "Bluetooth is off", snapshot, myToken)
            return
        }

        startBluetoothLoop(adapter, address, myToken)
    }

    fun stop() {
        val stopToken = ++sessionToken
        workerJob?.cancel()
        workerJob = null
        closeSocketQuietly()
        snapshot = ObdSnapshot()
        lastIntegrateMs = 0L
        tripFuelLiters = 0.0
        emit(ObdConnectionState.IDLE, "Idle", snapshot, stopToken)
    }

    private fun getBluetoothAdapter(): BluetoothAdapter? {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter
    }

    @SuppressLint("MissingPermission")
    private fun startBluetoothLoop(adapter: BluetoothAdapter, address: String, myToken: Long) {
        workerJob = scope.launch {
            while (isActive && sessionToken == myToken) {
                try {
                    emit(ObdConnectionState.CONNECTING, "Connecting to ${prefs.obdDeviceName.ifEmpty { address }}...", snapshot, myToken)
                    val device = adapter.getRemoteDevice(address)
                    try {
                        adapter.cancelDiscovery()
                    } catch (_: SecurityException) {}

                    val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                    activeSocket = socket
                    socket.connect()

                    val input = socket.inputStream
                    val output = socket.outputStream
                    if (!initializeElm327(input, output)) {
                        throw IllegalStateException("ELM327 init failed")
                    }

                    emit(ObdConnectionState.CONNECTED, "OBD-II Connected", snapshot, myToken)
                    pollLoop(input, output, myToken)
                } catch (e: Exception) {
                    closeSocketQuietly()
                    if (!isActive || sessionToken != myToken) break
                    emit(ObdConnectionState.DISCONNECTED, "Disconnected — retrying...", snapshot, myToken)
                    delay(3000L)
                }
            }
        }
    }

    private suspend fun initializeElm327(input: InputStream, output: OutputStream): Boolean {
        val initCmds = listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")
        for (cmd in initCmds) {
            val resp = sendCommand(input, output, cmd, timeoutMs = if (cmd == "ATZ") 1800L else 800L)
            if (cmd == "ATZ" && resp == null) return false
        }
        return true
    }

    private suspend fun CoroutineScope.pollLoop(input: InputStream, output: OutputStream, myToken: Long) {
        var cycle = 0
        var fetchDtcsNext = true
        while (isActive && sessionToken == myToken) {
            val now = System.currentTimeMillis()

            // Fast PIDs every cycle
            sendCommand(input, output, "010C")?.let { applyMode01(it, now) }
            sendCommand(input, output, "010D")?.let { applyMode01(it, now) }
            sendCommand(input, output, "0111")?.let { applyMode01(it, now) }
            sendCommand(input, output, "0104")?.let { applyMode01(it, now) }

            // Slow PIDs every 8 cycles (~1-2s)
            if (cycle % 8 == 0) {
                sendCommand(input, output, "0105")?.let { applyMode01(it, now) }
                sendCommand(input, output, "010F")?.let { applyMode01(it, now) }
                sendCommand(input, output, "011F")?.let { applyMode01(it, now) }
                sendCommand(input, output, "0110")?.let { applyMode01(it, now) }
                sendCommand(input, output, "010B")?.let { applyMode01(it, now) }

                sendCommand(input, output, "ATRV")?.let { rawV ->
                    ObdProtocol.parseVoltage(rawV)?.let { v ->
                        snapshot = snapshot.copy(obdVoltage = v, voltageTsMs = System.currentTimeMillis())
                    }
                }

                sendCommand(input, output, "0101")?.let { rawMil ->
                    val prevMil = snapshot.milOn
                    applyMode01(rawMil, System.currentTimeMillis())
                    if (snapshot.milOn == true && prevMil != true) {
                        fetchDtcsNext = true
                    }
                }

                // Strictly read-only Mode 03 fault code read (never Mode 04 clear)
                if (fetchDtcsNext || cycle % 40 == 0) {
                    fetchDtcsNext = false
                    sendCommand(input, output, "03", timeoutMs = 1200L)?.let { rawDtc ->
                        val dtcs = ObdProtocol.parseStoredDtcs(rawDtc)
                        snapshot = snapshot.copy(storedDtcs = dtcs, dtcTsMs = System.currentTimeMillis())
                    }
                }
            }

            updateTripAndFuelCalculations(System.currentTimeMillis())
            emit(ObdConnectionState.CONNECTED, "OBD-II Connected", snapshot, myToken)
            cycle++
            delay(60L)
        }
    }

    private fun applyMode01(raw: String, nowMs: Long) {
        val (pid, bytes) = ObdProtocol.parseMode01Response(raw) ?: return
        snapshot = when (pid) {
            0x0C -> {
                val rpm = ObdProtocol.parseRpm(bytes) ?: return
                snapshot.copy(
                    rpm = rpm,
                    rpmTsMs = nowMs,
                    peakRpm = maxOf(snapshot.peakRpm, rpm)
                )
            }
            0x0D -> {
                val spd = ObdProtocol.parseSpeedKmh(bytes) ?: return
                snapshot.copy(
                    ecuSpeedKmh = spd,
                    speedTsMs = nowMs,
                    peakSpeedKmh = maxOf(snapshot.peakSpeedKmh, spd)
                )
            }
            0x05 -> snapshot.copy(coolantTempC = ObdProtocol.parseCoolantC(bytes), coolantTsMs = nowMs)
            0x0F -> snapshot.copy(intakeAirTempC = ObdProtocol.parseIntakeAirC(bytes), iatTsMs = nowMs)
            0x11 -> snapshot.copy(throttlePct = ObdProtocol.parsePercent(bytes), throttleTsMs = nowMs)
            0x04 -> snapshot.copy(engineLoadPct = ObdProtocol.parsePercent(bytes), loadTsMs = nowMs)
            0x10 -> snapshot.copy(mafGramsPerSec = ObdProtocol.parseMafGramsPerSec(bytes), mafTsMs = nowMs)
            0x0B -> snapshot.copy(mapKpa = ObdProtocol.parseMapKpa(bytes), mapTsMs = nowMs)
            0x1F -> snapshot.copy(runtimeSec = ObdProtocol.parseRuntimeSec(bytes), runtimeTsMs = nowMs)
            0x01 -> {
                val (mil, count) = ObdProtocol.parseMilAndDtcCount(bytes) ?: return
                snapshot.copy(milOn = mil, dtcCount = count, dtcTsMs = nowMs)
            }
            else -> snapshot
        }
    }

    private fun updateTripAndFuelCalculations(nowMs: Long) {
        val dtSec = ((nowMs - lastIntegrateMs).coerceIn(0L, 2000L)) / 1000.0
        lastIntegrateMs = nowMs
        if (dtSec <= 0.0) return

        val freshSpeed = if (ObdProtocol.isFresh(snapshot.speedTsMs, nowMs)) snapshot.ecuSpeedKmh else null
        val freshMaf = if (ObdProtocol.isFresh(snapshot.mafTsMs, nowMs)) snapshot.mafGramsPerSec else null
        val freshMap = if (ObdProtocol.isFresh(snapshot.mapTsMs, nowMs)) snapshot.mapKpa else null
        val freshRpm = if (ObdProtocol.isFresh(snapshot.rpmTsMs, nowMs)) snapshot.rpm else null
        val freshIat = if (ObdProtocol.isFresh(snapshot.iatTsMs, nowMs)) snapshot.intakeAirTempC else null

        var newDistKm = snapshot.tripDistanceKm
        if (freshSpeed != null && freshSpeed > 0) {
            newDistKm += freshSpeed * (dtSec / 3600.0)
        }

        val fuelEst = ObdProtocol.estimateFuelEconomy(
            speedKmh = freshSpeed,
            mafGramsPerSec = freshMaf,
            mapKpa = freshMap,
            rpm = freshRpm,
            intakeAirTempC = freshIat,
            engineDisplacementCc = prefs.engineDisplacementCc
        )

        var newTripAvg = snapshot.tripAvgKmPerL
        if (fuelEst != null && freshSpeed != null && freshSpeed > 2) {
            val (liveKmL, _) = fuelEst
            val fuelLph = freshSpeed / liveKmL
            tripFuelLiters += fuelLph * (dtSec / 3600.0)
            if (tripFuelLiters > 0.002 && newDistKm > 0.02) {
                newTripAvg = (newDistKm / tripFuelLiters).coerceIn(1.0, 45.0)
            }
        }

        snapshot = snapshot.copy(
            tripDistanceKm = newDistKm,
            liveKmPerL = fuelEst?.first,
            tripAvgKmPerL = newTripAvg,
            fuelEstimateMethod = fuelEst?.second ?: snapshot.fuelEstimateMethod
        )
    }

    private fun sendCommand(
        input: InputStream,
        output: OutputStream,
        command: String,
        timeoutMs: Long = 700L
    ): String? {
        return try {
            output.write("$command\r".toByteArray(Charsets.US_ASCII))
            output.flush()
            val sb = StringBuilder()
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                while (input.available() > 0) {
                    val ch = input.read()
                    if (ch == -1) return null
                    val c = ch.toChar()
                    if (c == '>') {
                        return sb.toString()
                    }
                    sb.append(c)
                }
                Thread.sleep(10L)
            }
            if (sb.isNotEmpty()) sb.toString() else null
        } catch (_: Exception) {
            null
        }
    }

    private fun startSimulatorLoop(myToken: Long) {
        workerJob = scope.launch {
            val startMs = System.currentTimeMillis()
            while (isActive && sessionToken == myToken) {
                val now = System.currentTimeMillis()
                val elapsedSec = ((now - startMs) / 1000.0)
                // Smooth 14-second synthetic driving cycle for development & testing
                val phase = (elapsedSec % 14.0) / 14.0
                val wave = (sin(phase * 2.0 * PI - PI / 2.0) + 1.0) / 2.0
                val simSpeed = (12 + wave * 108).roundToInt()
                val simRpm = (900 + wave * 5700).roundToInt()
                val simThrottle = (8 + wave * 68).roundToInt()
                val simLoad = (16 + wave * 66).roundToInt()
                val simCoolant = (78 + (elapsedSec.coerceAtMost(60.0) / 60.0) * 12).roundToInt()
                val simMaf = 3.2 + wave * 28.5

                snapshot = snapshot.copy(
                    rpm = simRpm,
                    rpmTsMs = now,
                    peakRpm = maxOf(snapshot.peakRpm, simRpm),
                    ecuSpeedKmh = simSpeed,
                    speedTsMs = now,
                    peakSpeedKmh = maxOf(snapshot.peakSpeedKmh, simSpeed),
                    coolantTempC = simCoolant,
                    coolantTsMs = now,
                    intakeAirTempC = 34,
                    iatTsMs = now,
                    throttlePct = simThrottle,
                    throttleTsMs = now,
                    engineLoadPct = simLoad,
                    loadTsMs = now,
                    mafGramsPerSec = simMaf,
                    mafTsMs = now,
                    obdVoltage = 14.1,
                    voltageTsMs = now,
                    runtimeSec = elapsedSec.toInt() + 185,
                    runtimeTsMs = now,
                    milOn = true,
                    dtcCount = 1,
                    storedDtcs = listOf("P0420"),
                    dtcTsMs = now
                )

                updateTripAndFuelCalculations(now)
                emit(ObdConnectionState.SIMULATOR, "SIMULATOR (Synthetic ECU)", snapshot, myToken)
                delay(100L)
            }
        }
    }

    private fun closeSocketQuietly() {
        try {
            activeSocket?.close()
        } catch (_: Exception) {}
        activeSocket = null
    }

    private fun emit(
        state: ObdConnectionState,
        statusText: String,
        snap: ObdSnapshot = snapshot,
        token: Long = sessionToken
    ) {
        if (token != sessionToken) return
        onUpdate(state, statusText, snap)
    }
}
