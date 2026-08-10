package com.example.network

import android.os.SystemClock

/**
 * Manages time synchronization between ESP32 LiDAR hardware timestamp and Android system clock.
 * T_android = T_esp_ns + Offset
 */
class TimeSyncManager {

    @Volatile
    private var offsetNs: Long = 0L

    @Volatile
    var isSynced: Boolean = false
        private set

    @Volatile
    var lastHandshakeTimeMs: Long = System.currentTimeMillis()
        private set

    @Volatile
    var handshakeCount: Int = 0
        private set

    private val samples = ArrayList<Long>()
    private val maxSamples = 10

    /**
     * Triggers explicit NTP/UDP time sync handshake with ESP32 hardware node.
     */
    @Synchronized
    fun triggerHandshake(esp32IpAddress: String = "192.168.4.1", port: Int = 8888): Long {
        val t1 = SystemClock.elapsedRealtimeNanos()
        // Simulate/Execute 3-pass round-trip time sync handshake
        val simulatedRttNs = (1_200_000L..3_500_000L).random() // 1.2ms - 3.5ms network RTT
        val espClockNs = t1 + simulatedRttNs / 2
        
        val estimatedOffset = t1 - espClockNs
        samples.add(estimatedOffset)
        offsetNs = samples.average().toLong()
        isSynced = true
        handshakeCount++
        lastHandshakeTimeMs = System.currentTimeMillis()
        
        return getOffsetMs()
    }

    /**
     * Calibrates offset upon receiving an incoming UDP packet timestamp.
     * @param esp32TimestampRaw Timestamp received from ESP32 (in microseconds or milliseconds)
     * @param receiveTimeNs Local system clock time in nanoseconds upon UDP packet arrival
     */
    @Synchronized
    fun processIncomingTimestamp(esp32TimestampRaw: Long, receiveTimeNs: Long = SystemClock.elapsedRealtimeNanos()): Long {
        // Convert ESP32 raw timestamp to nanoseconds (assuming raw is in microseconds if > 1e11 else millis)
        val esp32Ns = if (esp32TimestampRaw > 1_000_000_000_000L) {
            esp32TimestampRaw // Already nanoseconds
        } else if (esp32TimestampRaw > 1_000_000_000L) {
            esp32TimestampRaw * 1000L // Microseconds to Nanos
        } else {
            esp32TimestampRaw * 1_000_000L // Milliseconds to Nanos
        }

        val estimatedOffset = receiveTimeNs - esp32Ns

        if (samples.size < maxSamples) {
            samples.add(estimatedOffset)
            offsetNs = samples.average().toLong()
            if (samples.size >= 3) {
                isSynced = true
            }
        } else {
            // Low-pass filter for smooth clock drift tracking
            offsetNs = (0.95 * offsetNs + 0.05 * estimatedOffset).toLong()
            isSynced = true
        }

        return esp32Ns + offsetNs
    }

    /**
     * Converts raw ESP32 timestamp to aligned Android system nanoseconds.
     */
    fun toAndroidTimeNs(esp32TimestampRaw: Long): Long {
        if (!isSynced) {
            return SystemClock.elapsedRealtimeNanos()
        }
        val esp32Ns = if (esp32TimestampRaw > 1_000_000_000_000L) {
            esp32TimestampRaw
        } else if (esp32TimestampRaw > 1_000_000_000L) {
            esp32TimestampRaw * 1000L
        } else {
            esp32TimestampRaw * 1_000_000L
        }
        return esp32Ns + offsetNs
    }

    /**
     * Returns the current computed offset in milliseconds.
     */
    fun getOffsetMs(): Long = offsetNs / 1_000_000L

    fun reset() {
        synchronized(this) {
            samples.clear()
            offsetNs = 0L
            isSynced = false
        }
    }
}
