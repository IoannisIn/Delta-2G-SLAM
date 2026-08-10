package com.example.model

import com.example.network.ArCorePoseRecord
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3D House Environment Raycaster & Walking Trajectory Simulator for Demo Mode.
 * Simulates walking through a multi-room house (Living Room, Hallway, Kitchen, Bedroom)
 * with real 3D raycasting against walls, floor, ceiling, doors, and furniture.
 */
object House3DSimulator {

    data class Ray3D(
        val originX: Float, val originY: Float, val originZ: Float,
        val dirX: Float, val dirY: Float, val dirZ: Float
    )

    data class AABB(
        val minX: Float, val maxX: Float,
        val minY: Float, val maxY: Float,
        val minZ: Float, val maxZ: Float
    )

    // House Geometry Definition
    private const val FLOOR_Y = -0.85f
    private const val CEIL_Y = 1.65f

    // Outer house boundary: X in [-3.5, 3.5], Z in [-4.0, 4.5]
    private const val HOUSE_MIN_X = -3.5f
    private const val HOUSE_MAX_X = 3.5f
    private const val HOUSE_MIN_Z = -4.0f
    private const val HOUSE_MAX_Z = 4.5f

    // Furniture Boxes
    private val sofa = AABB(1.2f, 3.0f, -0.85f, -0.35f, 1.8f, 2.8f)
    private val coffeeTable = AABB(-0.5f, 0.8f, -0.85f, -0.55f, 2.0f, 3.0f)
    private val tvConsole = AABB(-3.4f, -3.0f, -0.85f, -0.20f, 1.0f, 3.5f)
    private val kitchenIsland = AABB(1.8f, 3.2f, -0.85f, -0.05f, -3.5f, -1.0f)
    private val bed = AABB(-3.2f, -1.8f, -0.85f, -0.35f, -3.5f, -1.5f)

    private val furnitureList = listOf(sofa, coffeeTable, tvConsole, kitchenIsland, bed)

    /**
     * Computes the 6-DoF phone camera pose at a given timestamp (seconds).
     * Simulates walking smoothly through rooms in a closed loop.
     */
    fun getPhonePoseAtTime(timeSeconds: Double): ArCorePoseRecord {
        val cycleSec = 35.0
        val tNorm = ((timeSeconds % cycleSec) / cycleSec).toFloat()

        // Waypoints [X, Y, Z, YawDeg]
        val waypoints = arrayOf(
            floatArrayOf(0.0f, 0.0f, 2.5f, 0.0f),      // Living room start
            floatArrayOf(1.2f, 0.0f, 2.6f, 45.0f),     // Looking at sofa
            floatArrayOf(0.0f, 0.0f, 0.4f, 180.0f),    // Walking toward hallway doorway
            floatArrayOf(2.0f, 0.0f, -2.0f, 90.0f),    // Kitchen facing counter
            floatArrayOf(0.0f, 0.0f, -1.5f, 270.0f),   // Hallway heading to bedroom
            floatArrayOf(-2.0f, 0.0f, -2.0f, 270.0f),  // Bedroom facing bed
            floatArrayOf(0.0f, 0.0f, 0.8f, 0.0f),      // Heading back to living room
            floatArrayOf(0.0f, 0.0f, 2.5f, 0.0f)       // Living room center
        )

        val numSegs = waypoints.size - 1
        val scaledT = tNorm * numSegs
        val segIndex = scaledT.toInt().coerceIn(0, numSegs - 1)
        val alpha = scaledT - segIndex

        val wpCurr = waypoints[segIndex]
        val wpNext = waypoints[segIndex + 1]

        // Smooth cosine interpolation
        val smoothAlpha = (1.0f - cos(alpha * PI.toFloat())) * 0.5f

        val posX = wpCurr[0] + (wpNext[0] - wpCurr[0]) * smoothAlpha
        val posZ = wpCurr[2] + (wpNext[2] - wpCurr[2]) * smoothAlpha

        // Natural walking vertical bounce (~2.5 cm amplitude)
        val stepBounce = 0.025f * sin((timeSeconds * 3.5 * PI).toFloat())
        val posY = wpCurr[1] + (wpNext[1] - wpCurr[1]) * smoothAlpha + stepBounce

        // Yaw angle interpolation
        var yawCurr = wpCurr[3]
        var yawNext = wpNext[3]
        if (yawNext - yawCurr > 180f) yawNext -= 360f
        if (yawNext - yawCurr < -180f) yawNext += 360f
        val yaw = yawCurr + (yawNext - yawCurr) * smoothAlpha

        val pitch = 3.0f * sin((timeSeconds * 3.5 * PI).toFloat()) // Slight walking pitch
        val roll = 1.5f * cos((timeSeconds * 3.5 * PI).toFloat())

        val quat = eulerToQuaternion(
            Math.toRadians(roll.toDouble()).toFloat(),
            Math.toRadians(pitch.toDouble()).toFloat(),
            Math.toRadians(yaw.toDouble()).toFloat()
        )

        val timeNs = (timeSeconds * 1_000_000_000.0).toLong()
        return ArCorePoseRecord(timeNs, floatArrayOf(posX, posY, posZ), quat)
    }

    /**
     * Raycasts a LiDAR beam in 3D world space against the simulated house surfaces.
     * Returns nearest distance in meters.
     */
    fun raycastHouse(ray: Ray3D): Float {
        var minDistance = 12.0f // Max LiDAR range

        // 1. Floor Plane Y = FLOOR_Y
        if (ray.dirY < -0.001f) {
            val t = (FLOOR_Y - ray.originY) / ray.dirY
            if (t in 0.15f..minDistance) {
                val hitX = ray.originX + t * ray.dirX
                val hitZ = ray.originZ + t * ray.dirZ
                if (hitX in HOUSE_MIN_X..HOUSE_MAX_X && hitZ in HOUSE_MIN_Z..HOUSE_MAX_Z) {
                    minDistance = t
                }
            }
        }

        // 2. Ceiling Plane Y = CEIL_Y
        if (ray.dirY > 0.001f) {
            val t = (CEIL_Y - ray.originY) / ray.dirY
            if (t in 0.15f..minDistance) {
                val hitX = ray.originX + t * ray.dirX
                val hitZ = ray.originZ + t * ray.dirZ
                if (hitX in HOUSE_MIN_X..HOUSE_MAX_X && hitZ in HOUSE_MIN_Z..HOUSE_MAX_Z) {
                    minDistance = t
                }
            }
        }

        // 3. Outer Wall X = HOUSE_MIN_X
        if (ray.dirX < -0.001f) {
            val t = (HOUSE_MIN_X - ray.originX) / ray.dirX
            if (t in 0.15f..minDistance) {
                val hitY = ray.originY + t * ray.dirY
                val hitZ = ray.originZ + t * ray.dirZ
                if (hitY in FLOOR_Y..CEIL_Y && hitZ in HOUSE_MIN_Z..HOUSE_MAX_Z) {
                    minDistance = t
                }
            }
        }

        // 4. Outer Wall X = HOUSE_MAX_X
        if (ray.dirX > 0.001f) {
            val t = (HOUSE_MAX_X - ray.originX) / ray.dirX
            if (t in 0.15f..minDistance) {
                val hitY = ray.originY + t * ray.dirY
                val hitZ = ray.originZ + t * ray.dirZ
                if (hitY in FLOOR_Y..CEIL_Y && hitZ in HOUSE_MIN_Z..HOUSE_MAX_Z) {
                    minDistance = t
                }
            }
        }

        // 5. Outer Wall Z = HOUSE_MIN_Z
        if (ray.dirZ < -0.001f) {
            val t = (HOUSE_MIN_Z - ray.originZ) / ray.dirZ
            if (t in 0.15f..minDistance) {
                val hitX = ray.originX + t * ray.dirX
                val hitY = ray.originY + t * ray.dirY
                if (hitY in FLOOR_Y..CEIL_Y && hitX in HOUSE_MIN_X..HOUSE_MAX_X) {
                    minDistance = t
                }
            }
        }

        // 6. Outer Wall Z = HOUSE_MAX_Z
        if (ray.dirZ > 0.001f) {
            val t = (HOUSE_MAX_Z - ray.originZ) / ray.dirZ
            if (t in 0.15f..minDistance) {
                val hitX = ray.originX + t * ray.dirX
                val hitY = ray.originY + t * ray.dirY
                if (hitY in FLOOR_Y..CEIL_Y && hitX in HOUSE_MIN_X..HOUSE_MAX_X) {
                    minDistance = t
                }
            }
        }

        // 7. Interior Wall Z = 0.0 (Living room / Hallway partition with Doorway 1)
        if (abs(ray.dirZ) > 0.001f) {
            val t = (0.0f - ray.originZ) / ray.dirZ
            if (t in 0.15f..minDistance) {
                val hitX = ray.originX + t * ray.dirX
                val hitY = ray.originY + t * ray.dirY
                if (hitY in FLOOR_Y..CEIL_Y && hitX in HOUSE_MIN_X..HOUSE_MAX_X) {
                    // Check if inside Doorway 1 opening [-0.85m .. +0.85m, Y < 1.25m]
                    val isDoorway = (hitX in -0.85f..0.85f) && (hitY in FLOOR_Y..1.25f)
                    if (!isDoorway) {
                        minDistance = t
                    }
                }
            }
        }

        // 8. Interior Wall X = 0.0 for Z in [-4.0, 0.0] (Kitchen / Bedroom partition with Doorway 2)
        if (abs(ray.dirX) > 0.001f) {
            val t = (0.0f - ray.originX) / ray.dirX
            if (t in 0.15f..minDistance) {
                val hitY = ray.originY + t * ray.dirY
                val hitZ = ray.originZ + t * ray.dirZ
                if (hitY in FLOOR_Y..CEIL_Y && hitZ in -4.0f..0.0f) {
                    // Check if inside Doorway 2 opening [Z in -2.2 .. -1.0, Y < 1.25m]
                    val isDoorway = (hitZ in -2.2f..-1.0f) && (hitY in FLOOR_Y..1.25f)
                    if (!isDoorway) {
                        minDistance = t
                    }
                }
            }
        }

        // 9. Furniture Boxes Ray-AABB Intersections
        for (box in furnitureList) {
            val tBox = rayAabbIntersect(ray, box)
            if (tBox in 0.15f..minDistance) {
                minDistance = tBox
            }
        }

        // Add small measurement noise (± 8mm)
        val noise = ((Math.random() - 0.5) * 0.016).toFloat()
        return (minDistance + noise).coerceIn(0.15f, 12.0f)
    }

    private fun rayAabbIntersect(ray: Ray3D, box: AABB): Float {
        var tmin = (box.minX - ray.originX) / if (abs(ray.dirX) > 1e-6f) ray.dirX else 1e-6f
        var tmax = (box.maxX - ray.originX) / if (abs(ray.dirX) > 1e-6f) ray.dirX else 1e-6f
        if (tmin > tmax) { val tmp = tmin; tmin = tmax; tmax = tmp }

        var tymin = (box.minY - ray.originY) / if (abs(ray.dirY) > 1e-6f) ray.dirY else 1e-6f
        var tymax = (box.maxY - ray.originY) / if (abs(ray.dirY) > 1e-6f) ray.dirY else 1e-6f
        if (tymin > tymax) { val tmp = tymin; tymin = tymax; tymax = tmp }

        if ((tmin > tymax) || (tymin > tmax)) return Float.MAX_VALUE
        if (tymin > tmin) tmin = tymin
        if (tymax < tmax) tmax = tymax

        var tzmin = (box.minZ - ray.originZ) / if (abs(ray.dirZ) > 1e-6f) ray.dirZ else 1e-6f
        var tzmax = (box.maxZ - ray.originZ) / if (abs(ray.dirZ) > 1e-6f) ray.dirZ else 1e-6f
        if (tzmin > tzmax) { val tmp = tzmin; tzmin = tzmax; tzmax = tmp }

        if ((tmin > tzmax) || (tzmin > tmax)) return Float.MAX_VALUE
        if (tzmin > tmin) tmin = tzmin
        if (tzmax < tmax) tmax = tzmax

        return if (tmin > 0) tmin else Float.MAX_VALUE
    }

    fun rotateVectorByQuaternion(v: FloatArray, q: FloatArray): FloatArray {
        val qx = q[0]; val qy = q[1]; val qz = q[2]; val qw = q[3]
        val vx = v[0]; val vy = v[1]; val vz = v[2]

        val tx = 2.0f * (qy * vz - qz * vy)
        val ty = 2.0f * (qz * vx - qx * vz)
        val tz = 2.0f * (qx * vy - qy * vx)

        val rx = vx + qw * tx + (qy * tz - qz * ty)
        val ry = vy + qw * ty + (qz * tx - qx * tz)
        val rz = vz + qw * tz + (qx * ty - qy * tx)

        return floatArrayOf(rx, ry, rz)
    }

    fun multiplyQuaternions(q1: FloatArray, q2: FloatArray): FloatArray {
        val x1 = q1[0]; val y1 = q1[1]; val z1 = q1[2]; val w1 = q1[3]
        val x2 = q2[0]; val y2 = q2[1]; val z2 = q2[2]; val w2 = q2[3]

        return floatArrayOf(
            w1 * x2 + x1 * w2 + y1 * z2 - z1 * y2,
            w1 * y2 - x1 * z2 + y1 * w2 + z1 * x2,
            w1 * z2 + x1 * y2 - y1 * x2 + z1 * w2,
            w1 * w2 - x1 * x2 - y1 * y2 - z1 * z2
        )
    }

    fun eulerToQuaternion(roll: Float, pitch: Float, yaw: Float): FloatArray {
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
