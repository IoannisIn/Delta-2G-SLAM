package com.example.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.arcore.ARCorePoseManager
import com.example.export.MapExporter
import com.example.model.AppConfig
import com.example.model.ExtrinsicOffsets
import com.example.model.PointColorScheme
import com.example.model.UdpPacketProtocol
import com.example.model.SlamTelemetry
import com.example.model.TrackingAndConnectionStatus
import com.example.model.WorldPoint3D
import com.example.network.SensorFusionEngine
import com.example.network.TimeSyncManager
import com.example.network.UdpLidarReceiver
import com.google.ar.core.TrackingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Collections

/**
 * Main ViewModel driving 3D Mobile Mapping / SLAM logic, UDP stream, ARCore Pose fusion, and map exporting.
 */
class SlamViewModel(application: Application) : AndroidViewModel(application) {

    val timeSyncManager = TimeSyncManager()
    val udpReceiver = UdpLidarReceiver(timeSyncManager)
    val sensorFusionEngine = SensorFusionEngine()
    val arCorePoseManager = ARCorePoseManager(sensorFusionEngine)
    val mapExporter = MapExporter(application)

    private val _appConfig = MutableStateFlow(AppConfig())
    val appConfig: StateFlow<AppConfig> = _appConfig.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _pointCloudList = MutableStateFlow<List<WorldPoint3D>>(emptyList())
    val pointCloudList: StateFlow<List<WorldPoint3D>> = _pointCloudList.asStateFlow()

    private val internalPoints = Collections.synchronizedList(ArrayList<WorldPoint3D>())

    private val _telemetry = MutableStateFlow(SlamTelemetry())
    val telemetry: StateFlow<SlamTelemetry> = _telemetry.asStateFlow()

    private val _statusDotState = MutableStateFlow(TrackingAndConnectionStatus.ORANGE)
    val statusDotState: StateFlow<TrackingAndConnectionStatus> = _statusDotState.asStateFlow()

    private val _exportResult = MutableStateFlow<MapExporter.ExportResult?>(null)
    val exportResult: StateFlow<MapExporter.ExportResult?> = _exportResult.asStateFlow()

    private var frameProcessingJob: Job? = null
    private var telemetryJob: Job? = null

    init {
        // Collect reassembled 360° frames from UDP receiver and feed through Sensor Fusion
        frameProcessingJob = viewModelScope.launch(Dispatchers.Default) {
            udpReceiver.reassembledFrames.collect { frame360 ->
                if (_isScanning.value) {
                    val newWorldPoints = sensorFusionEngine.processFrame(
                        frame = frame360,
                        extrinsics = _appConfig.value.extrinsics,
                        minDistMeters = _appConfig.value.minDistanceMeters,
                        maxDistMeters = _appConfig.value.maxDistanceMeters
                    )

                    if (newWorldPoints.isNotEmpty()) {
                        val snapshot = synchronized(internalPoints) {
                            internalPoints.addAll(newWorldPoints)

                            // Capacity cap enforcement
                            if (internalPoints.size > _appConfig.value.maxPointCloudCapacity) {
                                val overage = internalPoints.size - _appConfig.value.maxPointCloudCapacity
                                if (overage > 0 && overage < internalPoints.size) {
                                    internalPoints.subList(0, overage).clear()
                                }
                            }

                            ArrayList(internalPoints)
                        }

                        // Emit point cloud copy for Compose rendering
                        _pointCloudList.value = snapshot
                    }
                }
            }
        }

        // Periodic telemetry monitor loop (10 Hz)
        telemetryJob = viewModelScope.launch(Dispatchers.Default) {
            var frameCount = 0

            while (true) {
                if (!_isScanning.value) {
                    _statusDotState.value = TrackingAndConnectionStatus.ORANGE
                    _telemetry.value = SlamTelemetry(
                        fps = 0,
                        totalPoints = internalPoints.size,
                        totalFrames = frameCount,
                        udpPacketRateHz = 0,
                        timeSyncOffsetMs = timeSyncManager.getOffsetMs(),
                        trackingStateName = "IDLE",
                        statusText = "IDLE - Tap START SCAN to begin"
                    )
                } else {
                    val pos = arCorePoseManager.currentPosePosition.value
                    val euler = arCorePoseManager.currentPoseEuler.value
                    val arState = arCorePoseManager.trackingState.value
                    val isUdpConnected = udpReceiver.isReceivingPackets

                    val status = arCorePoseManager.getStatusDotState(isUdpConnected)
                    _statusDotState.value = status

                    val statusMessage = when {
                        status == TrackingAndConnectionStatus.GREEN -> "TRACKING ACTIVE - Walk & Scan"
                        arState != TrackingState.TRACKING -> "ARCore Relocalizing - Hold Phone Still"
                        !isUdpConnected -> "Waiting for ESP32 UDP Packets (${_appConfig.value.esp32IpAddress}:${_appConfig.value.udpPort})"
                        else -> "Initializing Sensor Fusion..."
                    }

                    val isSynced = timeSyncManager.isSynced
                    val offsetMs = timeSyncManager.getOffsetMs()
                    val syncText = if (isSynced) "SYNCHRONIZED (ΔOffset: ${offsetMs} ms)" else "SYNC PENDING..."

                    _telemetry.value = SlamTelemetry(
                        fps = 60,
                        totalPoints = internalPoints.size,
                        totalFrames = frameCount++,
                        udpPacketRateHz = udpReceiver.packetRateHz,
                        timeSyncOffsetMs = offsetMs,
                        isTimeSynced = isSynced,
                        timeSyncStatusText = syncText,
                        currentPositionX = pos[0],
                        currentPositionY = pos[1],
                        currentPositionZ = pos[2],
                        currentRollDeg = euler[0],
                        currentPitchDeg = euler[1],
                        currentYawDeg = euler[2],
                        trackingStateName = arState.name,
                        statusText = statusMessage
                    )
                }

                kotlinx.coroutines.delay(100)
            }
        }

        // App starts in IDLE state. User taps START SCAN to begin scanning/simulation.
    }

    fun toggleScanning(enable: Boolean? = null) {
        val newState = enable ?: !_isScanning.value
        _isScanning.value = newState

        if (newState) {
            arCorePoseManager.setupARCore(getApplication(), viewModelScope, _appConfig.value.isDemoMode)
            udpReceiver.start(
                scope = viewModelScope,
                port = _appConfig.value.udpPort,
                isDemoMode = _appConfig.value.isDemoMode
            )
        } else {
            udpReceiver.stop()
        }
    }

    fun toggleDemoMode(enable: Boolean? = null) {
        val newDemoState = enable ?: !_appConfig.value.isDemoMode
        updateConfig(isDemoMode = newDemoState)
        if (_isScanning.value) {
            arCorePoseManager.setupARCore(getApplication(), viewModelScope, newDemoState)
        }
    }

    fun triggerTimeSyncHandshake(): Long {
        val offsetMs = timeSyncManager.triggerHandshake(_appConfig.value.esp32IpAddress, _appConfig.value.udpPort)
        _telemetry.value = _telemetry.value.copy(
            timeSyncOffsetMs = offsetMs,
            isTimeSynced = true,
            timeSyncStatusText = "SYNCHRONIZED (ΔOffset: ${offsetMs} ms)"
        )
        return offsetMs
    }

    fun updateConfig(
        udpPort: Int? = null,
        ipAddress: String? = null,
        isDemoMode: Boolean? = null,
        extrinsics: ExtrinsicOffsets? = null,
        pointSizeDp: Float? = null,
        colorScheme: PointColorScheme? = null,
        udpProtocol: UdpPacketProtocol? = null,
        customProtocolConfig: com.example.model.CustomUdpProtocolConfig? = null,
        autoHideHudEnabled: Boolean? = null
    ) {
        val current = _appConfig.value
        val updated = current.copy(
            udpPort = udpPort ?: current.udpPort,
            esp32IpAddress = ipAddress ?: current.esp32IpAddress,
            isDemoMode = isDemoMode ?: current.isDemoMode,
            extrinsics = extrinsics ?: current.extrinsics,
            pointSizeDp = pointSizeDp ?: current.pointSizeDp,
            colorScheme = colorScheme ?: current.colorScheme,
            udpProtocol = udpProtocol ?: current.udpProtocol,
            customProtocolConfig = customProtocolConfig ?: current.customProtocolConfig,
            autoHideHudEnabled = autoHideHudEnabled ?: current.autoHideHudEnabled
        )

        _appConfig.value = updated

        // Restart receiver and pose manager if scanning is active
        if (_isScanning.value) {
            udpReceiver.start(viewModelScope, updated.udpPort, updated.isDemoMode)
            arCorePoseManager.setupARCore(getApplication(), viewModelScope, updated.isDemoMode)
        }
    }

    fun clearPointCloud() {
        synchronized(internalPoints) {
            internalPoints.clear()
        }
        _pointCloudList.value = emptyList()
        sensorFusionEngine.clearHistory()
    }

    fun exportMap(format: MapExporter.ExportFormat) {
        viewModelScope.launch {
            val snapshot = synchronized(internalPoints) { ArrayList(internalPoints) }
            val result = mapExporter.exportPointCloud(
                points = snapshot,
                format = format
            )
            _exportResult.value = result
        }
    }

    fun clearExportResult() {
        _exportResult.value = null
    }

    fun shareExportedFile() {
        _exportResult.value?.let { result ->
            mapExporter.shareExportedFile(result)
        }
    }

    override fun onCleared() {
        super.onCleared()
        udpReceiver.stop()
        arCorePoseManager.pause()
    }
}
