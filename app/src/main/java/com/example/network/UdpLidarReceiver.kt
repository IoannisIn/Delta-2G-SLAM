package com.example.network

import android.os.SystemClock
import android.util.Log
import com.example.model.LidarChunkPacket
import com.example.model.LidarFrame360
import com.example.model.LidarPoint2D
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

import com.example.model.House3DSimulator

/**
 * Background UDP Listener and Chunk Assembly Engine for Delta-2G LiDAR.
 */
class UdpLidarReceiver(
    private val timeSyncManager: TimeSyncManager
) {
    private val TAG = "UdpLidarReceiver"

    private var socket: DatagramSocket? = null
    private var listeningJob: Job? = null
    private var demoJob: Job? = null

    private val _reassembledFrames = MutableSharedFlow<LidarFrame360>(extraBufferCapacity = 64)
    val reassembledFrames: SharedFlow<LidarFrame360> = _reassembledFrames.asSharedFlow()

    @Volatile
    var packetRateHz: Int = 0
        private set

    @Volatile
    var isReceivingPackets: Boolean = false
        private set

    // Chunk Assembly Buffer: FrameID -> Map<ChunkIndex, LidarChunkPacket>
    private val frameAssemblyBuffer = ConcurrentHashMap<Int, FrameAssemblySlot>()
    private val frameTimeoutMs = 500L

    private class FrameAssemblySlot(
        val frameId: Int,
        val totalChunks: Int,
        val creationTimeMs: Long = SystemClock.elapsedRealtime()
    ) {
        val chunkMap = ConcurrentHashMap<Int, LidarChunkPacket>()
    }

    /**
     * Starts listening on the specified UDP port or launches Demo Mode simulation.
     */
    fun start(scope: CoroutineScope, port: Int, isDemoMode: Boolean) {
        stop()

        if (isDemoMode) {
            startDemoSimulation(scope)
        } else {
            startUdpSocketListener(scope, port)
        }
    }

    fun stop() {
        listeningJob?.cancel()
        listeningJob = null
        demoJob?.cancel()
        demoJob = null

        try {
            socket?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing socket: ${e.message}")
        }
        socket = null

        isReceivingPackets = false
        packetRateHz = 0
        frameAssemblyBuffer.clear()
    }

    private fun startUdpSocketListener(scope: CoroutineScope, port: Int) {
        listeningJob = scope.launch(Dispatchers.IO) {
            var packetsInLastSecond = 0
            var lastRateCalcTime = SystemClock.elapsedRealtime()

            try {
                socket = DatagramSocket(port).apply {
                    soTimeout = 1000
                    receiveBufferSize = 64 * 1024
                }
                Log.i(TAG, "UDP Socket bound on port $port")

                val rxBuffer = ByteArray(1472) // Standard Ethernet MTU size payload

                while (isActive) {
                    val datagramPacket = DatagramPacket(rxBuffer, rxBuffer.size)
                    try {
                        socket?.receive(datagramPacket)
                        val receiveNs = SystemClock.elapsedRealtimeNanos()

                        val chunk = parsePacket(datagramPacket.data, datagramPacket.length, receiveNs)
                        if (chunk != null) {
                            packetsInLastSecond++
                            isReceivingPackets = true

                            // Assembly logic
                            processIncomingChunk(chunk)
                        }
                    } catch (e: SocketTimeoutException) {
                        // Socket read timeout - check if connection lost
                        if (SystemClock.elapsedRealtime() - lastRateCalcTime > 2000) {
                            isReceivingPackets = false
                        }
                    } catch (e: Exception) {
                        if (isActive) Log.e(TAG, "UDP receive error: ${e.message}")
                    }

                    val now = SystemClock.elapsedRealtime()
                    if (now - lastRateCalcTime >= 1000) {
                        packetRateHz = packetsInLastSecond
                        packetsInLastSecond = 0
                        lastRateCalcTime = now

                        cleanupStaleFrames(now)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind UDP Socket on port $port: ${e.message}")
                isReceivingPackets = false
            }
        }
    }

    /**
     * Binary & JSON packet parser for Delta-2G LiDAR UDP protocol.
     * Header format (20 bytes):
     * [0..7] Timestamp (Long, 8 bytes)
     * [8..11] Frame ID (Int, 4 bytes)
     * [12..13] Chunk Index (Short, 2 bytes)
     * [14..15] Total Chunks (Short, 2 bytes)
     * [16..17] Point Count in this chunk (Short, 2 bytes)
     * [18..19] Reserved
     * Followed by array of points: [Angle_deg (Float, 4 bytes), Distance_m (Float, 4 bytes), Intensity (Float, 4 bytes)]
     */
    private fun parsePacket(data: ByteArray, length: Int, receiveTimeNs: Long): LidarChunkPacket? {
        if (length < 20) return null

        return try {
            val buffer = ByteBuffer.wrap(data, 0, length).order(ByteOrder.LITTLE_ENDIAN)

            val rawTimestamp = buffer.long
            val frameId = buffer.int
            val chunkIndex = buffer.short.toInt() and 0xFFFF
            val totalChunks = buffer.short.toInt() and 0xFFFF
            val pointCount = buffer.short.toInt() and 0xFFFF

            val alignedNs = timeSyncManager.processIncomingTimestamp(rawTimestamp, receiveTimeNs)

            val points = ArrayList<LidarPoint2D>(pointCount)
            for (i in 0 until pointCount) {
                if (buffer.remaining() < 12) break
                val angleDeg = buffer.float
                val distanceMeters = buffer.float
                val intensity = buffer.float

                points.add(LidarPoint2D(angleDeg, distanceMeters, intensity))
            }

            LidarChunkPacket(
                timestampNs = alignedNs,
                frameId = frameId,
                chunkIndex = chunkIndex,
                totalChunks = totalChunks,
                points = points
            )
        } catch (e: Exception) {
            Log.e(TAG, "Malformed UDP packet: ${e.message}")
            null
        }
    }

    /**
     * Reassembles chunks matching the same Frame_ID into a full 360° scan frame.
     */
    private fun processIncomingChunk(chunk: LidarChunkPacket) {
        val slot = frameAssemblyBuffer.computeIfAbsent(chunk.frameId) {
            FrameAssemblySlot(chunk.frameId, chunk.totalChunks)
        }

        slot.chunkMap[chunk.chunkIndex] = chunk

        // Check if full 360° scan frame assembly is complete
        if (slot.chunkMap.size >= slot.totalChunks) {
            frameAssemblyBuffer.remove(chunk.frameId)

            val allPoints = ArrayList<LidarPoint2D>()
            var minTimestamp = Long.MAX_VALUE
            var maxTimestamp = Long.MIN_VALUE

            for (i in 0 until slot.totalChunks) {
                val c = slot.chunkMap[i]
                if (c != null) {
                    allPoints.addAll(c.points)
                    if (c.timestampNs < minTimestamp) minTimestamp = c.timestampNs
                    if (c.timestampNs > maxTimestamp) maxTimestamp = c.timestampNs
                }
            }

            if (minTimestamp == Long.MAX_VALUE) minTimestamp = chunk.timestampNs
            if (maxTimestamp == Long.MIN_VALUE) maxTimestamp = chunk.timestampNs

            val fullFrame = LidarFrame360(
                frameId = chunk.frameId,
                startTimestampNs = minTimestamp,
                endTimestampNs = maxTimestamp,
                rawPoints = allPoints
            )

            _reassembledFrames.tryEmit(fullFrame)
        }
    }

    private fun cleanupStaleFrames(nowMs: Long) {
        val iterator = frameAssemblyBuffer.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (nowMs - entry.value.creationTimeMs > frameTimeoutMs) {
                iterator.remove()
            }
        }
    }

    /**
     * Demo Mode Simulator: Simulates a real 360° Delta-2G LiDAR spinning at 10 Hz (600 RPM)
     * vertically mounted behind a phone walking through a multi-room 3D house.
     */
    private fun startDemoSimulation(scope: CoroutineScope) {
        demoJob = scope.launch(Dispatchers.Default) {
            var frameCounter = 1
            var packetCounter = 0
            var lastRateCalc = SystemClock.elapsedRealtime()

            Log.i(TAG, "Demo Mode House Scan Simulation Started - 10 Hz 360° Scan")

            while (isActive) {
                val startNs = SystemClock.elapsedRealtimeNanos()
                val timeSec = startNs / 1_000_000_000.0
                timeSyncManager.processIncomingTimestamp(startNs / 1_000_000L, startNs)

                val phonePose = House3DSimulator.getPhonePoseAtTime(timeSec)

                // Vertical LiDAR mounting behind phone (Roll = 90 deg)
                val extRollRad = Math.toRadians(90.0).toFloat()
                val cr = cos(extRollRad * 0.5f); val sr = sin(extRollRad * 0.5f)
                val extQuat = floatArrayOf(sr, 0f, 0f, cr) // Rotation around X axis by 90°

                val lidarQuat = House3DSimulator.multiplyQuaternions(phonePose.rotationQuaternion, extQuat)

                val extOffset = floatArrayOf(0.0f, -0.08f, -0.04f)
                val lidarRotOffset = House3DSimulator.rotateVectorByQuaternion(extOffset, phonePose.rotationQuaternion)

                val lidarWorldX = phonePose.position[0] + lidarRotOffset[0]
                val lidarWorldY = phonePose.position[1] + lidarRotOffset[1]
                val lidarWorldZ = phonePose.position[2] + lidarRotOffset[2]

                val pointsPerScan = 360
                val chunksPerFrame = 4
                val pointsPerChunk = pointsPerScan / chunksPerFrame

                val simulatedPoints = ArrayList<LidarPoint2D>(pointsPerScan)

                // Raycast 360 vertical LiDAR beams into 3D house environment
                for (angle in 0 until pointsPerScan) {
                    val rad = Math.toRadians(angle.toDouble()).toFloat()
                    val localBeam = floatArrayOf(cos(rad), 0.0f, sin(rad))
                    val worldDir = House3DSimulator.rotateVectorByQuaternion(localBeam, lidarQuat)

                    val ray = House3DSimulator.Ray3D(
                        originX = lidarWorldX, originY = lidarWorldY, originZ = lidarWorldZ,
                        dirX = worldDir[0], dirY = worldDir[1], dirZ = worldDir[2]
                    )

                    val dist = House3DSimulator.raycastHouse(ray)
                    val intensity = (0.7f + 0.3f * sin(angle * 0.05f)).toFloat()

                    simulatedPoints.add(LidarPoint2D(angle.toFloat(), dist, intensity))
                }

                // Send 4 chunks
                for (chunkIdx in 0 until chunksPerFrame) {
                    val fromIndex = chunkIdx * pointsPerChunk
                    val toIndex = fromIndex + pointsPerChunk
                    val chunkPoints = simulatedPoints.subList(fromIndex, toIndex)

                    val chunkPacket = LidarChunkPacket(
                        timestampNs = startNs + (chunkIdx * 2_500_000L),
                        frameId = frameCounter,
                        chunkIndex = chunkIdx,
                        totalChunks = chunksPerFrame,
                        points = chunkPoints
                    )

                    packetCounter++
                    processIncomingChunk(chunkPacket)
                }

                frameCounter++
                isReceivingPackets = true

                val now = SystemClock.elapsedRealtime()
                if (now - lastRateCalc >= 1000) {
                    packetRateHz = packetCounter
                    packetCounter = 0
                    lastRateCalc = now
                }

                // 10 Hz scanning rate (100ms per revolution)
                delay(100)
            }
        }
    }
}
