package com.example.network

import com.example.model.ExtrinsicOffsets
import com.example.model.LidarFrame360
import com.example.model.WorldPoint3D
import java.util.ArrayDeque
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 6-DoF Pose record containing position (x, y, z) and orientation quaternion (qx, qy, qz, qw).
 */
data class ArCorePoseRecord(
    val timestampNs: Long,
    val position: FloatArray,          // [x, y, z] in meters
    val rotationQuaternion: FloatArray // [qx, qy, qz, qw] normalized
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as ArCorePoseRecord
        return timestampNs == other.timestampNs
    }

    override fun hashCode(): Int = timestampNs.hashCode()
}

/**
 * Sensor Fusion Engine for Delta-2G LiDAR + ARCore VIO tracking.
 * Implements circular Pose Buffer, SLERP/Linear pose interpolation, and Math Transformation Pipeline:
 * P_world = T_ARCore(t) * T_extrinsic * P_lidar
 */
class SensorFusionEngine {

    private val poseHistoryMaxCapacity = 500
    private val poseBuffer = ArrayDeque<ArCorePoseRecord>(poseHistoryMaxCapacity)

    /**
     * Adds a newly captured ARCore 6-DoF Pose into the circular buffer.
     */
    @Synchronized
    fun addPose(timestampNs: Long, position: FloatArray, rotationQuat: FloatArray) {
        if (poseBuffer.size >= poseHistoryMaxCapacity) {
            poseBuffer.pollFirst()
        }
        poseBuffer.addLast(ArCorePoseRecord(timestampNs, position.clone(), rotationQuat.clone()))
    }

    /**
     * Finds or interpolates the 6-DoF pose at exact timestamp [targetTimestampNs].
     */
    @Synchronized
    fun getInterpolatedPose(targetTimestampNs: Long): ArCorePoseRecord? {
        if (poseBuffer.isEmpty()) return null

        val first = poseBuffer.first
        val last = poseBuffer.last

        if (targetTimestampNs <= first.timestampNs) return first
        if (targetTimestampNs >= last.timestampNs) return last

        var prev: ArCorePoseRecord? = null
        var next: ArCorePoseRecord? = null

        for (pose in poseBuffer) {
            if (pose.timestampNs <= targetTimestampNs) {
                prev = pose
            } else {
                next = pose
                break
            }
        }

        if (prev == null) return first
        if (next == null) return last
        if (prev.timestampNs == next.timestampNs) return prev

        val alpha = (targetTimestampNs - prev.timestampNs).toDouble() / (next.timestampNs - prev.timestampNs).toDouble()
        val clampedAlpha = alpha.coerceIn(0.0, 1.0).toFloat()

        // Linear interpolation for position
        val interpPos = floatArrayOf(
            prev.position[0] + clampedAlpha * (next.position[0] - prev.position[0]),
            prev.position[1] + clampedAlpha * (next.position[1] - prev.position[1]),
            prev.position[2] + clampedAlpha * (next.position[2] - prev.position[2])
        )

        // SLERP for rotation quaternion [qx, qy, qz, qw]
        val interpQuat = slerp(prev.rotationQuaternion, next.rotationQuaternion, clampedAlpha)

        return ArCorePoseRecord(targetTimestampNs, interpPos, interpQuat)
    }

    /**
     * Sensor Fusion Math Transformation Pipeline:
     * Transforms 2D LiDAR frame points into 3D World Space coordinates using interpolated ARCore pose and mechanical extrinsics.
     */
    fun processFrame(
        frame: LidarFrame360,
        extrinsics: ExtrinsicOffsets,
        minDistMeters: Float = 0.15f,
        maxDistMeters: Float = 12.0f
    ): List<WorldPoint3D> {
        val targetNs = frame.startTimestampNs
        val pose = getInterpolatedPose(targetNs) ?: return emptyList()

        val worldPoints = ArrayList<WorldPoint3D>(frame.rawPoints.size)

        // Precompute Extrinsic Rotation & Translation
        val extRollRad = Math.toRadians(extrinsics.rollDeg.toDouble()).toFloat()
        val extPitchRad = Math.toRadians(extrinsics.pitchDeg.toDouble()).toFloat()
        val extYawRad = Math.toRadians(extrinsics.yawDeg.toDouble()).toFloat()

        val extQuat = eulerToQuaternion(extRollRad, extPitchRad, extYawRad)

        for (pt in frame.rawPoints) {
            if (pt.distanceMeters < minDistMeters || pt.distanceMeters > maxDistMeters) continue

            // 1. Convert 2D polar point (angleDeg, distance) to 3D Cartesian in local LiDAR sensor frame
            val rad = Math.toRadians(pt.angleDeg.toDouble()).toFloat()
            val xSensor = pt.distanceMeters * cos(rad)
            val ySensor = 0.0f // Delta-2G is a 2D planar LiDAR
            val zSensor = pt.distanceMeters * sin(rad)

            // 2. Apply Extrinsic transformation T_extrinsic (LiDAR frame -> Phone Camera frame)
            val pExtRot = rotateVectorByQuaternion(floatArrayOf(xSensor, ySensor, zSensor), extQuat)
            val xPhone = pExtRot[0] + extrinsics.xOffset
            val yPhone = pExtRot[1] + extrinsics.yOffset
            val zPhone = pExtRot[2] + extrinsics.zOffset

            // 3. Apply ARCore Pose transformation T_ARCore(t) (Phone Camera frame -> ARCore World space)
            val pWorldRot = rotateVectorByQuaternion(floatArrayOf(xPhone, yPhone, zPhone), pose.rotationQuaternion)
            val xWorld = pWorldRot[0] + pose.position[0]
            val yWorld = pWorldRot[1] + pose.position[1]
            val zWorld = pWorldRot[2] + pose.position[2]

            // Height color ratio normalized around current sensor Y elevation (-1m to +1m)
            val heightRatio = ((yWorld - pose.position[1] + 1.0f) / 2.0f).coerceIn(0.0f, 1.0f)

            worldPoints.add(
                WorldPoint3D(
                    x = xWorld,
                    y = yWorld,
                    z = zWorld,
                    intensity = pt.intensity,
                    frameId = frame.frameId,
                    timestampNs = frame.startTimestampNs,
                    heightColorRatio = heightRatio
                )
            )
        }

        return worldPoints
    }

    /**
     * Spherical Linear Interpolation (SLERP) for Quaternions q1 and q2.
     */
    private fun slerp(q1: FloatArray, q2: FloatArray, t: Float): FloatArray {
        var dot = q1[0] * q2[0] + q1[1] * q2[1] + q1[2] * q2[2] + q1[3] * q2[3]

        var q2Copy = q2
        if (dot < 0.0f) {
            dot = -dot
            q2Copy = floatArrayOf(-q2[0], -q2[1], -q2[2], -q2[3])
        }

        if (dot > 0.9995f) {
            // Linear interpolation if quaternions are virtually identical
            val result = floatArrayOf(
                q1[0] + t * (q2Copy[0] - q1[0]),
                q1[1] + t * (q2Copy[1] - q1[1]),
                q1[2] + t * (q2Copy[2] - q1[2]),
                q1[3] + t * (q2Copy[3] - q1[3])
            )
            return normalizeQuat(result)
        }

        val theta0 = acos(dot.toDouble().coerceIn(-1.0, 1.0)).toFloat()
        val theta = theta0 * t

        val sinTheta = sin(theta)
        val sinTheta0 = sin(theta0)

        val s0 = cos(theta) - dot * sinTheta / sinTheta0
        val s1 = sinTheta / sinTheta0

        val result = floatArrayOf(
            s0 * q1[0] + s1 * q2Copy[0],
            s0 * q1[1] + s1 * q2Copy[1],
            s0 * q1[2] + s1 * q2Copy[2],
            s0 * q1[3] + s1 * q2Copy[3]
        )

        return normalizeQuat(result)
    }

    private fun normalizeQuat(q: FloatArray): FloatArray {
        val len = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3])
        if (len < 1e-6f) return floatArrayOf(0f, 0f, 0f, 1f)
        return floatArrayOf(q[0] / len, q[1] / len, q[2] / len, q[3] / len)
    }

    private fun rotateVectorByQuaternion(v: FloatArray, q: FloatArray): FloatArray {
        val qx = q[0]; val qy = q[1]; val qz = q[2]; val qw = q[3]
        val vx = v[0]; val vy = v[1]; val vz = v[2]

        val ix = qw * vx + qy * vz - qz * vy
        val iy = qw * vy + qz * vx - qx * vz
        val iz = qw * vz + qx * vy - qy * vx
        val iw = -qx * vx - qy * vy - qz * vz

        return floatArrayOf(
            ix * qw + iw * -qx + iy * -qz - iz * -qy,
            iy * qw + iw * -qy + iz * -qx - ix * -qz,
            iz * qw + iw * -qz + ix * -qy - iy * -qx
        )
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

    fun clearHistory() {
        synchronized(this) {
            poseBuffer.clear()
        }
    }
}
