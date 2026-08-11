package com.example.model

/**
 * Single 2D point measured by Delta-2G LiDAR in polar coordinates.
 */
data class LidarPoint2D(
    val angleDeg: Float,
    val distanceMeters: Float,
    val intensity: Float = 1.0f,
    // Android-aligned monotonic acquisition time for this individual LiDAR point.
    // 0L means "use the frame timestamp" for backward compatibility/demo data.
    val timestampNs: Long = 0L
)

/**
 * Incoming UDP Packet Chunk containing a fragment of a 360° LiDAR rotation scan.
 */
data class LidarChunkPacket(
    val timestampNs: Long,
    val frameId: Int,
    val chunkIndex: Int,
    val totalChunks: Int,
    val points: List<LidarPoint2D>
)

/**
 * Fully reassembled 360° LiDAR Scan Frame.
 */
data class LidarFrame360(
    val frameId: Int,
    val startTimestampNs: Long,
    val endTimestampNs: Long,
    val rawPoints: List<LidarPoint2D>
)

/**
 * Transformed 3D point in ARCore World Space.
 */
data class WorldPoint3D(
    val x: Float,
    val y: Float,
    val z: Float,
    val intensity: Float = 1.0f,
    val frameId: Int = 0,
    val timestampNs: Long = 0L,
    val heightColorRatio: Float = 0.5f // For elevation/intensity color mapping
)

/**
 * Mechanical Extrinsic Offsets of Delta-2G LiDAR mounted on back of mobile device.
 */
data class ExtrinsicOffsets(
    val xOffset: Float = 0.0f,       // Lateral offset (meters)
    val yOffset: Float = -0.08f,     // Vertical offset relative to camera center (meters)
    val zOffset: Float = -0.04f,     // Depth offset behind phone camera (meters)
    val rollDeg: Float = 90.0f,      // Vertical LiDAR mounting rotation (90° roll behind phone)
    val pitchDeg: Float = 0.0f,      // Rotation around Y axis
    val yawDeg: Float = 0.0f         // Rotation around Z axis
)

/**
 * Status Dot State for top-right HUD indicator.
 */
enum class TrackingAndConnectionStatus {
    GREEN,   // ARCore TRACKING + UDP Connected/Demo + Time Sync Ready
    ORANGE   // ARCore Relocalizing/Initializing or Waiting for UDP/ESP32
}

/**
 * Point cloud visual color scheme.
 */
enum class PointColorScheme(val label: String) {
    NEON_GREEN("Neon Green"),
    CYAN_GLOW("Cyan Glow"),
    CYBER_MAGENTA("Cyber Magenta"),
    AMBER_GOLD("Amber Gold"),
    PURE_WHITE("Pure White"),
    ELEVATION_MAP("Height Map"),
    INTENSITY_MAP("Intensity Map")
}

/**
 * UDP Packet Data Protocol / Format for incoming LiDAR stream.
 */
enum class UdpPacketProtocol(val label: String, val description: String) {
    DELTA_2G_RAW(
        "Delta-2G Binary UDP",
        "Raw binary packet frame header with 16-bit angle & 16-bit distance samples"
    ),
    STANDARD_CSV(
        "ASCII CSV (Angle, Dist, Int)",
        "Comma-separated text stream: angle_deg, dist_m, intensity"
    ),
    JSON_PACKETS(
        "Structured JSON Stream",
        "JSON payload with timestamp, frame_id, and array of 2D/3D points"
    ),
    NMEA_LIDAR(
        "NMEA-L LiDAR Stream",
        "\$PLIDAR sentence stream with CRC checksums and polar coordinate tuples"
    ),
    CUSTOM_USER_DEFINED(
        "Custom User Protocol",
        "Configurable UDP packet with custom header magic, timestamp field & data layout"
    )
}

/**
 * Custom UDP Protocol Configurator definitions.
 */
enum class TimestampFormat(val label: String) {
    UINT32_MILLIS("32-bit uint32 Epoch (ms)"),
    UINT64_MICROS("64-bit uint64 Epoch (us)"),
    UNIX_SEC_FLOAT("32-bit Float Sec"),
    NONE_NO_TIMESTAMP("No Timestamp (Local arrival time)")
}

enum class PointDataLayout(val label: String) {
    POLAR_DEG_MM("Polar: Angle(Deg), Dist(mm), Intensity(8-bit)"),
    POLAR_RAD_CM("Polar: Angle(Rad), Dist(cm), Intensity(8-bit)"),
    CARTESIAN_XYZ_FLOAT("Cartesian: X, Y, Z (Float32 meters)"),
    ASCII_CSV_TUPLES("ASCII CSV Text Tuples")
}

enum class PacketChecksumType(val label: String) {
    NONE("None"),
    CRC16_CCITT("CRC16-CCITT"),
    SUM_8BIT("8-bit Byte Sum"),
    XOR_BYTE("XOR Byte Checksum")
}

data class CustomUdpProtocolConfig(
    val headerMagicHex: String = "0xAA55",
    val timestampFormat: TimestampFormat = TimestampFormat.UINT32_MILLIS,
    val pointLayout: PointDataLayout = PointDataLayout.POLAR_DEG_MM,
    val framePayloadBytes: Int = 128,
    val checksumType: PacketChecksumType = PacketChecksumType.CRC16_CCITT
)

/**
 * Application Settings state.
 */
data class AppConfig(
    val udpPort: Int = 8888,
    val esp32IpAddress: String = "192.168.4.1",
    val isDemoMode: Boolean = true,
    val maxPointCloudCapacity: Int = 500_000,
    val pointSizeDp: Float = 1.8f,
    val colorScheme: PointColorScheme = PointColorScheme.NEON_GREEN,
    val udpProtocol: UdpPacketProtocol = UdpPacketProtocol.DELTA_2G_RAW,
    val customProtocolConfig: CustomUdpProtocolConfig = CustomUdpProtocolConfig(),
    val autoHideHudEnabled: Boolean = false,
    val extrinsics: ExtrinsicOffsets = ExtrinsicOffsets(),
    val minDistanceMeters: Float = 0.15f,
    val maxDistanceMeters: Float = 12.0f
)

/**
 * Telemetry metrics for real-time HUD view.
 */
data class SlamTelemetry(
    val fps: Int = 0,
    val totalPoints: Int = 0,
    val totalFrames: Int = 0,
    val udpPacketRateHz: Int = 0,
    val timeSyncOffsetMs: Long = 0L,
    val timeSyncRttMs: Double = Double.NaN,
    val timeSyncDriftPpm: Double = 0.0,
    val isTimeSynced: Boolean = false,
    val timeSyncStatusText: String = "SYNC PENDING...",
    val currentPositionX: Float = 0.0f,
    val currentPositionY: Float = 0.0f,
    val currentPositionZ: Float = 0.0f,
    val currentRollDeg: Float = 0.0f,
    val currentPitchDeg: Float = 0.0f,
    val currentYawDeg: Float = 0.0f,
    val trackingStateName: String = "INITIALIZING",
    val statusText: String = "Initializing ARCore & Network..."
)
