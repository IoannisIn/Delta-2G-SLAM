package com.example.arcore

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.model.TrackingAndConnectionStatus
import com.example.network.SensorFusionEngine
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Manages ARCore Session & Pose tracking history.
 * Feeds 6-DoF device poses to [SensorFusionEngine] and updates ARCore tracking state.
 * Includes automatic emulator/non-ARCore fallback pose simulation.
 */
class ARCorePoseManager(
    private val sensorFusionEngine: SensorFusionEngine
) {
    private val TAG = "ARCorePoseManager"

    private var arSession: Session? = null

    private val _trackingState = MutableStateFlow(TrackingState.STOPPED)
    val trackingState: StateFlow<TrackingState> = _trackingState.asStateFlow()

    private val _isArCoreAvailable = MutableStateFlow(false)
    val isArCoreAvailable: StateFlow<Boolean> = _isArCoreAvailable.asStateFlow()

    private val _currentPosePosition = MutableStateFlow(floatArrayOf(0f, 0f, 0f))
    val currentPosePosition: StateFlow<FloatArray> = _currentPosePosition.asStateFlow()

    private val _currentPoseEuler = MutableStateFlow(floatArrayOf(0f, 0f, 0f)) // Roll, Pitch, Yaw
    val currentPoseEuler: StateFlow<FloatArray> = _currentPoseEuler.asStateFlow()

    private var simulatedPoseJob: Job? = null

    private var isArCoreSupportedOnDevice: Boolean? = null

    /**
     * Initializes ARCore session or falls back to simulation mode if ARCore unavailable.
     */
    fun setupARCore(context: Context, scope: CoroutineScope, isDemoMode: Boolean) {
        if (isDemoMode) {
            _isArCoreAvailable.value = false
            if (arSession != null) {
                try { arSession?.pause() } catch (e: Exception) {}
            }
            startSimulatedPoseLoop(scope)
            return
        }

        // If previously checked and determined unsupported on this device/emulator, jump straight to simulated pose
        if (isArCoreSupportedOnDevice == false) {
            _isArCoreAvailable.value = false
            startSimulatedPoseLoop(scope)
            return
        }

        // Check if ARCore package (com.google.ar.core) is actually installed on device
        val isArCorePackageInstalled = try {
            context.packageManager.getPackageInfo("com.google.ar.core", 0)
            true
        } catch (e: Exception) {
            false
        }

        if (!isArCorePackageInstalled) {
            Log.i(TAG, "ARCore package (com.google.ar.core) not installed on device. Using simulated pose.")
            isArCoreSupportedOnDevice = false
            _isArCoreAvailable.value = false
            startSimulatedPoseLoop(scope)
            return
        }

        try {
            val availability = ArCoreApk.getInstance().checkAvailability(context)
            Log.i(TAG, "ARCore Availability: $availability")

            if (availability == ArCoreApk.Availability.SUPPORTED_INSTALLED) {
                _isArCoreAvailable.value = true
                isArCoreSupportedOnDevice = true
                if (arSession == null) {
                    arSession = Session(context).apply {
                        val config = Config(this).apply {
                            updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                            focusMode = Config.FocusMode.AUTO
                        }
                        configure(config)
                        resume()
                    }
                }
            } else {
                Log.w(TAG, "ARCore not installed or unsupported ($availability). Switching to simulated pose.")
                isArCoreSupportedOnDevice = false
                _isArCoreAvailable.value = false
                startSimulatedPoseLoop(scope)
            }
        } catch (e: Exception) {
            Log.e(TAG, "ARCore setup exception (switching to simulated pose): ${e.message}")
            isArCoreSupportedOnDevice = false
            _isArCoreAvailable.value = false
            startSimulatedPoseLoop(scope)
        }
    }

    /**
     * Called on each camera frame or timer loop to update current pose and push to PoseBuffer.
     */
    fun updateFrame(frame: Frame?) {
        if (frame == null) return

        val camera = frame.camera
        val state = camera.trackingState
        _trackingState.value = state

        if (state == TrackingState.TRACKING) {
            val pose = camera.pose
            val timestampNs = frame.timestamp

            val translation = pose.translation // [x, y, z]
            val quat = pose.rotationQuaternion // [qx, qy, qz, qw]

            _currentPosePosition.value = translation
            _currentPoseEuler.value = extractEulerAngles(quat)

            sensorFusionEngine.addPose(timestampNs, translation, quat)
        }
    }

    /**
     * Fallback loop when running in emulator or Demo Mode:
     * Generates a smooth figure-8 walking trajectory so SLAM 3D point clouds build visually.
     */
    private fun startSimulatedPoseLoop(scope: CoroutineScope) {
        simulatedPoseJob?.cancel()
        simulatedPoseJob = scope.launch(Dispatchers.Default) {
            _trackingState.value = TrackingState.TRACKING
            Log.i(TAG, "Simulated 6-DoF Indoor Walking Trajectory active")

            while (isActive) {
                val nowNs = SystemClock.elapsedRealtimeNanos()
                val timeSec = nowNs / 1_000_000_000.0

                val simulatedPose = com.example.model.House3DSimulator.getPhonePoseAtTime(timeSec)

                _currentPosePosition.value = simulatedPose.position
                _currentPoseEuler.value = extractEulerAngles(simulatedPose.rotationQuaternion)

                sensorFusionEngine.addPose(nowNs, simulatedPose.position, simulatedPose.rotationQuaternion)

                delay(33) // ~30 FPS pose updates
            }
        }
    }

    fun pause() {
        simulatedPoseJob?.cancel()
        try {
            arSession?.pause()
        } catch (e: Exception) {
            Log.e(TAG, "Error pausing ARCore session: ${e.message}")
        }
    }

    fun resume() {
        try {
            arSession?.resume()
        } catch (e: Exception) {
            Log.e(TAG, "Error resuming ARCore session: ${e.message}")
        }
    }

    fun getStatusDotState(isUdpActive: Boolean): TrackingAndConnectionStatus {
        val arTracking = _trackingState.value == TrackingState.TRACKING
        return if (arTracking && isUdpActive) {
            TrackingAndConnectionStatus.GREEN
        } else {
            TrackingAndConnectionStatus.ORANGE
        }
    }

    private fun extractEulerAngles(q: FloatArray): FloatArray {
        val qx = q[0]; val qy = q[1]; val qz = q[2]; val qw = q[3]

        // Roll (X-axis)
        val sinrCosp = 2.0f * (qw * qx + qy * qz)
        val cosrCosp = 1.0f - 2.0f * (qx * qx + qy * qy)
        val roll = Math.toDegrees(Math.atan2(sinrCosp.toDouble(), cosrCosp.toDouble())).toFloat()

        // Pitch (Y-axis)
        val sinp = 2.0f * (qw * qy - qz * qx)
        val pitch = if (Math.abs(sinp) >= 1.0f) {
            Math.toDegrees(Math.copySign(Math.PI / 2.0, sinp.toDouble())).toFloat()
        } else {
            Math.toDegrees(Math.asin(sinp.toDouble())).toFloat()
        }

        // Yaw (Z-axis)
        val sinyCosp = 2.0f * (qw * qz + qx * qy)
        val cosyCosp = 1.0f - 2.0f * (qy * qy + qz * qz)
        val yaw = Math.toDegrees(Math.atan2(sinyCosp.toDouble(), cosyCosp.toDouble())).toFloat()

        return floatArrayOf(roll, pitch, yaw)
    }

    private fun eulerToQuaternion(roll: Float, pitch: Float, yaw: Float): FloatArray {
        val cr = cos(roll * 0.5f); val sr = sin(roll * 0.5f)
        val cp = cos(pitch * 0.5f); val sp = sin(pitch * 0.5f)
        val cy = cos(yaw * 0.5f); val sy = sin(yaw * 0.5f)

        val qw = cr * cp * cy + sr * sp * sy
        val qx = sr * cp * cy - cr * sp * sy
        val qy = cr * sp * cy + sr * cp * sy
        val qz = cr * cp * sy - sr * sp * cy

        return floatArrayOf(qx, qy, qz, qw)
    }
}
