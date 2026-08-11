package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Sync
import com.example.model.CustomUdpProtocolConfig
import com.example.model.PacketChecksumType
import com.example.model.PointDataLayout
import com.example.model.TimestampFormat
import com.example.model.UdpPacketProtocol
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.AlertDialog
import com.example.model.WorldPoint3D
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.export.MapExporter
import com.example.model.ExtrinsicOffsets
import com.example.model.PointColorScheme
import com.example.model.TrackingAndConnectionStatus
import java.util.Locale

/**
 * LiDAR HUD Aesthetic UI Container.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlamHudUi(
    viewModel: SlamViewModel,
    modifier: Modifier = Modifier
) {
    val pointCloud by viewModel.pointCloudList.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val telemetry by viewModel.telemetry.collectAsState()
    val statusDotState by viewModel.statusDotState.collectAsState()
    val config by viewModel.appConfig.collectAsState()
    val posePos by viewModel.arCorePoseManager.currentPosePosition.collectAsState()
    val poseEuler by viewModel.arCorePoseManager.currentPoseEuler.collectAsState()
    val exportResult by viewModel.exportResult.collectAsState()

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showStatsDialog by remember { mutableStateOf(false) }
    var showStatusInfoTooltip by remember { mutableStateOf(false) }
    var recenterSignal by remember { mutableIntStateOf(0) }
    var isHudVisible by remember { mutableStateOf(true) }
    var lastTouchTimeMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Auto-hide HUD after 7 seconds of inactivity if enabled in settings
    LaunchedEffect(isHudVisible, config.autoHideHudEnabled, lastTouchTimeMs) {
        if (config.autoHideHudEnabled && isHudVisible) {
            kotlinx.coroutines.delay(7000L)
            isHudVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable {
                isHudVisible = !isHudVisible
                lastTouchTimeMs = System.currentTimeMillis()
            }
    ) {
        // 1. Fullscreen 3D Viewport (Pitch Black + Neon Green Points)
        Lidar3DViewport(
            points = pointCloud,
            phonePosition = posePos,
            phoneEuler = poseEuler,
            pointSizeDp = config.pointSizeDp,
            colorScheme = config.colorScheme,
            recenterSignal = recenterSignal,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Floating "TAP TO SHOW HUD" pill when HUD is auto-hidden
        AnimatedVisibility(
            visible = !isHudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp)
        ) {
            Surface(
                onClick = {
                    isHudVisible = true
                    lastTouchTimeMs = System.currentTimeMillis()
                },
                color = Color(0xDD09120C),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF00FF66))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Visibility,
                        contentDescription = "Show HUD",
                        tint = Color(0xFF00FF66),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "TAP SCREEN TO SHOW HUD",
                        color = Color(0xFF00FF66),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // 3. Top-Left HUD Telemetry Overlay Box
        AnimatedVisibility(
            visible = isHudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopStart)
        ) {
            Box(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(top = 10.dp, start = 10.dp, end = 70.dp)
            ) {
                Surface(
                    color = Color(0xCC08120C),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x4400FF66)),
                    modifier = Modifier.widthIn(max = 280.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (config.isDemoMode) "3D HOUSE WALK DEMO" else "DELTA-2G HARDWARE",
                                color = if (config.isDemoMode) Color(0xFFFF9800) else Color(0xFF00FF66),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        if (config.isDemoMode) {
                            Text(
                                text = "SIMULATED WALK: Living Room → Hall → Kitchen → Bed",
                                color = Color(0xFF00E5FF),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "POINTS: ${String.format(Locale.US, "%,d", telemetry.totalPoints)}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Surface(
                                onClick = { showStatsDialog = true },
                                color = Color(0x2200FF66),
                                shape = RoundedCornerShape(4.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x8800FF66))
                            ) {
                                Text(
                                    text = "STATS »",
                                    color = Color(0xFF00FF66),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }

                        Text(
                            text = "LIDAR MOUNT: VERTICAL BACK (ROLL 90°)",
                            color = Color(0xFFFFCC00),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "UDP RX: ${telemetry.udpPacketRateHz} Hz (${config.udpProtocol.label})",
                            color = Color(0xFF00FF66),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = if (telemetry.isTimeSynced) {
                                String.format(
                                    Locale.US,
                                    "SYNC: RTT %.2f ms | DRIFT %.1f ppm",
                                    telemetry.timeSyncRttMs,
                                    telemetry.timeSyncDriftPpm
                                )
                            } else {
                                "SYNC: PENDING"
                            },
                            color = Color.LightGray,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = String.format(
                                Locale.US,
                                "POS: X:%.2f Y:%.2f Z:%.2f",
                                telemetry.currentPositionX,
                                telemetry.currentPositionY,
                                telemetry.currentPositionZ
                            ),
                            color = Color(0xFF00E5FF),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "ATT: R:%.1f° P:%.1f° Y:%.1f°",
                                telemetry.currentRollDeg,
                                telemetry.currentPitchDeg,
                                telemetry.currentYawDeg
                            ),
                            color = Color(0xFF00E5FF),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        // 4. Top-Right Status Dot (Tracking & Connection Indicator)
        AnimatedVisibility(
            visible = isHudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd)
        ) {
            Box(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(16.dp)
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    StatusDotIndicator(
                        status = statusDotState,
                        onClick = { showStatusInfoTooltip = !showStatusInfoTooltip }
                    )

                    AnimatedVisibility(visible = showStatusInfoTooltip) {
                        Card(
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .width(220.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xEE0D1912)),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x6600FF66))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = if (statusDotState == TrackingAndConnectionStatus.GREEN)
                                        "● GREEN STATUS" else "● ORANGE STATUS",
                                    color = if (statusDotState == TrackingAndConnectionStatus.GREEN)
                                        Color(0xFF00FF66) else Color(0xFFFF9800),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = telemetry.statusText,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Bottom Control Panel HUD Bar (Two Compact Professional Rows)
        AnimatedVisibility(
            visible = isHudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Box(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp, start = 10.dp, end = 10.dp)
            ) {
            Surface(
                color = Color(0xF209120C),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x5500FF66))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // --- ROW 1: PRIMARY ACTIONS (Scan, Demo, Reset View, Color) ---
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Start / Stop Scan Pill
                        Surface(
                            onClick = { viewModel.toggleScanning() },
                            color = if (isScanning) Color(0xFFD32F2F) else Color(0xFF00C853),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("scan_toggle_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isScanning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = if (isScanning) "STOP" else "SCAN",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        // Demo / Hardware Switch
                        Surface(
                            onClick = { viewModel.toggleDemoMode() },
                            color = if (config.isDemoMode) Color(0xFFFF9800) else Color(0xFF1E2D24),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("demo_mode_toggle_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (config.isDemoMode) "DEMO" else "HW SCAN",
                                    color = if (config.isDemoMode) Color.Black else Color(0xFF00FF66),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        // Reset 3D View Button
                        Surface(
                            onClick = { recenterSignal++ },
                            color = Color(0x3300E5FF),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x6600E5FF)),
                            modifier = Modifier.testTag("recenter_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CenterFocusStrong,
                                    contentDescription = "Reset 3D View",
                                    tint = Color(0xFF00E5FF),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "RESET VIEW",
                                    color = Color(0xFF00E5FF),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        // Quick Point Color Scheme Toggle Button
                        val currentColorBadge = when (config.colorScheme) {
                            PointColorScheme.NEON_GREEN -> Color(0xFF00FF66)
                            PointColorScheme.CYAN_GLOW -> Color(0xFF00E5FF)
                            PointColorScheme.CYBER_MAGENTA -> Color(0xFFFF007F)
                            PointColorScheme.AMBER_GOLD -> Color(0xFFFFB300)
                            PointColorScheme.PURE_WHITE -> Color(0xFFFFFFFF)
                            PointColorScheme.ELEVATION_MAP -> Color(0xFFFF5722)
                            PointColorScheme.INTENSITY_MAP -> Color(0xFF8BC34A)
                        }

                        Surface(
                            onClick = {
                                val schemes = PointColorScheme.values()
                                val nextIndex = (config.colorScheme.ordinal + 1) % schemes.size
                                viewModel.updateConfig(colorScheme = schemes[nextIndex])
                            },
                            color = Color(0x22FFFFFF),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, currentColorBadge.copy(alpha = 0.8f)),
                            modifier = Modifier.testTag("color_toggle_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .background(currentColorBadge, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = config.colorScheme.label,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }

                    // --- ROW 2: SECONDARY TOOLS (Point Size, Clear, Export, Settings) ---
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Quick Point Size Toggle (1.0dp -> 1.5dp -> 1.8dp -> 2.5dp -> 3.5dp)
                        Surface(
                            onClick = {
                                val newSize = when (config.pointSizeDp) {
                                    1.0f -> 1.5f
                                    1.5f -> 1.8f
                                    1.8f -> 2.5f
                                    2.5f -> 3.5f
                                    else -> 1.0f
                                }
                                viewModel.updateConfig(pointSizeDp = newSize)
                            },
                            color = Color(0x22FFFFFF),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("point_size_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "DOT: ${String.format(Locale.US, "%.1f", config.pointSizeDp)}dp",
                                    color = Color(0xFF00FF66),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        // Clear Point Cloud Button
                        Surface(
                            onClick = { viewModel.clearPointCloud() },
                            color = Color(0x22FF5252),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("clear_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Clear Map",
                                    tint = Color(0xFFFF5252),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "CLEAR",
                                    color = Color(0xFFFF5252),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        // Export Map Button
                        Surface(
                            onClick = { showExportDialog = true },
                            color = Color(0x2200E5FF),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("export_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = "Export Map",
                                    tint = Color(0xFF00E5FF),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "EXPORT",
                                    color = Color(0xFF00E5FF),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        // Point Cloud Stats Button
                        Surface(
                            onClick = { showStatsDialog = true },
                            color = Color(0x2200FF66),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x8800FF66)),
                            modifier = Modifier.testTag("stats_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Analytics,
                                    contentDescription = "Point Cloud Stats",
                                    tint = Color(0xFF00FF66),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "STATS",
                                    color = Color(0xFF00FF66),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }

                        // Full Settings Menu Button
                        Surface(
                            onClick = { showSettingsSheet = true },
                            color = Color(0x22FFFFFF),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("settings_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Settings",
                                    tint = Color(0xFF00FF66),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "SETUP",
                                    color = Color(0xFF00FF66),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }

        // Point Cloud Stats Dialog
        if (showStatsDialog) {
            PointCloudStatsDialog(
                points = pointCloud,
                config = config,
                telemetry = telemetry,
                onDismiss = { showStatsDialog = false }
            )
        }

        // Settings Bottom Sheet
        if (showSettingsSheet) {
            SettingsBottomSheet(
                config = config,
                telemetry = telemetry,
                onDismiss = { showSettingsSheet = false },
                onResetView = { recenterSignal++ },
                onTriggerTimeSyncHandshake = { viewModel.triggerTimeSyncHandshake() },
                onSaveConfig = { updated ->
                    viewModel.updateConfig(
                        udpPort = updated.udpPort,
                        ipAddress = updated.esp32IpAddress,
                        isDemoMode = updated.isDemoMode,
                        extrinsics = updated.extrinsics,
                        pointSizeDp = updated.pointSizeDp,
                        colorScheme = updated.colorScheme,
                        udpProtocol = updated.udpProtocol,
                        customProtocolConfig = updated.customProtocolConfig,
                        autoHideHudEnabled = updated.autoHideHudEnabled
                    )
                    showSettingsSheet = false
                }
            )
        }

        // Export Dialog
        if (showExportDialog) {
            ExportDialog(
                pointCount = pointCloud.size,
                exportResult = exportResult,
                onDismiss = {
                    showExportDialog = false
                    viewModel.clearExportResult()
                },
                onExportFormat = { format ->
                    viewModel.exportMap(format)
                },
                onShare = {
                    viewModel.shareExportedFile()
                }
            )
        }
    }
}

/**
 * Top-Right Status Dot Indicator Component with Pulsing Glow Effect.
 */
@Composable
fun StatusDotIndicator(
    status: TrackingAndConnectionStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alphaPulse by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    val dotColor = when (status) {
        TrackingAndConnectionStatus.GREEN -> Color(0xFF00FF66)
        TrackingAndConnectionStatus.ORANGE -> Color(0xFFFF9800)
    }

    val statusText = when (status) {
        TrackingAndConnectionStatus.GREEN -> "TRACKING READY"
        TrackingAndConnectionStatus.ORANGE -> "RELOCALIZING / WAITING"
    }

    Surface(
        color = Color(0xDD0A140F),
        shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, dotColor.copy(alpha = 0.6f)),
        modifier = modifier
            .clickable { onClick() }
            .testTag("status_dot_indicator")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .alpha(alphaPulse)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = statusText,
                color = dotColor,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

/**
 * Settings Modal Bottom Sheet for configuring Extrinsic offsets, UDP, and Demo mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    config: com.example.model.AppConfig,
    telemetry: com.example.model.SlamTelemetry,
    onDismiss: () -> Unit,
    onSaveConfig: (com.example.model.AppConfig) -> Unit,
    onTriggerTimeSyncHandshake: () -> Unit,
    onResetView: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var isDemoMode by remember { mutableStateOf(config.isDemoMode) }
    var ipAddress by remember { mutableStateOf(config.esp32IpAddress) }
    var udpPortText by remember { mutableStateOf(config.udpPort.toString()) }

    var xOffset by remember { mutableStateOf(config.extrinsics.xOffset.toString()) }
    var yOffset by remember { mutableStateOf(config.extrinsics.yOffset.toString()) }
    var zOffset by remember { mutableStateOf(config.extrinsics.zOffset.toString()) }
    var rollDeg by remember { mutableStateOf(config.extrinsics.rollDeg.toString()) }
    var pitchDeg by remember { mutableStateOf(config.extrinsics.pitchDeg.toString()) }
    var yawDeg by remember { mutableStateOf(config.extrinsics.yawDeg.toString()) }

    var selectedColorScheme by remember { mutableStateOf(config.colorScheme) }
    var pointSizeVal by remember { mutableFloatStateOf(config.pointSizeDp) }
    var selectedProtocol by remember { mutableStateOf(config.udpProtocol) }
    var autoHideEnabled by remember { mutableStateOf(config.autoHideHudEnabled) }

    var customMagicHex by remember { mutableStateOf(config.customProtocolConfig.headerMagicHex) }
    var customTimestampFormat by remember { mutableStateOf(config.customProtocolConfig.timestampFormat) }
    var customPointLayout by remember { mutableStateOf(config.customProtocolConfig.pointLayout) }
    var customPayloadBytes by remember { mutableIntStateOf(config.customProtocolConfig.framePayloadBytes) }
    var customChecksumType by remember { mutableStateOf(config.customProtocolConfig.checksumType) }
    var syncSuccessMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF101C16),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "SYSTEM & VISUAL SETTINGS",
                color = Color(0xFF00FF66),
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                fontFamily = FontFamily.Monospace
            )

            Spacer(modifier = Modifier.height(16.dp))

            // --- ESP32 <-> PHONE TIME SYNCHRONIZATION ---
            Surface(
                color = Color(0xFF132219),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF00FF66)),
                modifier = Modifier.fillMaxWidth().testTag("time_sync_card")
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ESP32 <-> PHONE TIME SYNC",
                            color = Color(0xFF00FF66),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Surface(
                            color = if (telemetry.isTimeSynced) Color(0x3300FF66) else Color(0x33FF9800),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (telemetry.isTimeSynced) Color(0xFF00FF66) else Color(0xFFFF9800)
                            )
                        ) {
                            Text(
                                text = if (telemetry.isTimeSynced) "SYNCHRONIZED" else "SYNC PENDING",
                                color = if (telemetry.isTimeSynced) Color(0xFF00FF66) else Color(0xFFFF9800),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Synchronizes ESP32 esp_timer_get_time() with Android System.nanoTime(). No UTC/NTP server is used. Initial sync uses multiple low-RTT samples and periodic resync estimates oscillator drift.",
                        color = Color.LightGray,
                        fontSize = 10.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = {
                            onTriggerTimeSyncHandshake()
                            syncSuccessMsg = "Synchronization requested. Check the status above for the measured RTT/drift."
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00FF66)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().testTag("trigger_time_sync_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("RESYNC ESP32 MONOTONIC TIMER", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }

                    syncSuccessMsg?.let { msg ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = "✓ $msg", color = Color(0xFF00FF66), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // --- AUTO-HIDE MENUS ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Hide HUD Menus", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("Automatically hides HUD controls after 7 sec inactivity (tap screen to restore)", color = Color.Gray, fontSize = 10.sp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = autoHideEnabled,
                    onCheckedChange = { autoHideEnabled = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF00FF66),
                        checkedTrackColor = Color(0xFF1B3D2B)
                    ),
                    modifier = Modifier.testTag("auto_hide_hud_switch")
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // --- UDP PACKET PROTOCOL FORMAT ---
            Text(
                text = "UDP LIDAR PACKET PROTOCOL",
                color = Color(0xFF00E5FF),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(8.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UdpPacketProtocol.values().forEach { proto ->
                    val isSelected = proto == selectedProtocol
                    Surface(
                        onClick = { selectedProtocol = proto },
                        color = if (isSelected) Color(0xFF1E3A2B) else Color(0xFF132018),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isSelected) Color(0xFF00FF66) else Color(0x33FFFFFF)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("protocol_${proto.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .background(if (isSelected) Color(0xFF00FF66) else Color.Gray, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = proto.label,
                                    color = if (isSelected) Color.White else Color.LightGray,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = proto.description,
                                    color = Color.Gray,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }

            // --- CUSTOM UDP PACKET BUILDER SECTION ---
            AnimatedVisibility(visible = selectedProtocol == UdpPacketProtocol.CUSTOM_USER_DEFINED) {
                Surface(
                    color = Color(0xFF0C1810),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF00E5FF)),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "CUSTOM UDP PACKET BUILDER",
                            color = Color(0xFF00E5FF),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        // 1. Header Magic Hex
                        Text("Header Sync Magic Bytes (Hex)", color = Color.Gray, fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = customMagicHex,
                            onValueChange = { customMagicHex = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("custom_magic_hex"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF00E5FF),
                                unfocusedBorderColor = Color(0x44FFFFFF),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // 2. Timestamp Format Selection
                        Text("Timestamp Field Format", color = Color.Gray, fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            TimestampFormat.values().forEach { tf ->
                                val isTfSelected = tf == customTimestampFormat
                                Surface(
                                    onClick = { customTimestampFormat = tf },
                                    color = if (isTfSelected) Color(0xFF00E5FF).copy(alpha = 0.2f) else Color(0xFF132018),
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, if (isTfSelected) Color(0xFF00E5FF) else Color(0x22FFFFFF)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = tf.label,
                                        color = if (isTfSelected) Color(0xFF00E5FF) else Color.LightGray,
                                        fontSize = 11.sp,
                                        fontWeight = if (isTfSelected) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // 3. Point Layout
                        Text("Point Data Layout & Units", color = Color.Gray, fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            PointDataLayout.values().forEach { layout ->
                                val isLayoutSelected = layout == customPointLayout
                                Surface(
                                    onClick = { customPointLayout = layout },
                                    color = if (isLayoutSelected) Color(0xFF00FF66).copy(alpha = 0.2f) else Color(0xFF132018),
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, if (isLayoutSelected) Color(0xFF00FF66) else Color(0x22FFFFFF)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = layout.label,
                                        color = if (isLayoutSelected) Color(0xFF00FF66) else Color.LightGray,
                                        fontSize = 11.sp,
                                        fontWeight = if (isLayoutSelected) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // 4. Frame Payload Size
                        Text("Frame Payload Size: $customPayloadBytes Bytes", color = Color.Gray, fontSize = 11.sp)
                        Slider(
                            value = customPayloadBytes.toFloat(),
                            onValueChange = { customPayloadBytes = it.toInt() },
                            valueRange = 32f..1024f,
                            steps = 30,
                            colors = SliderDefaults.colors(
                                thumbColor = Color(0xFF00E5FF),
                                activeTrackColor = Color(0xFF00E5FF)
                            )
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        // 5. Checksum Type
                        Text("Checksum / Validation", color = Color.Gray, fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PacketChecksumType.values().forEach { chk ->
                                val isChkSelected = chk == customChecksumType
                                Surface(
                                    onClick = { customChecksumType = chk },
                                    color = if (isChkSelected) Color(0xFFFF9800).copy(alpha = 0.2f) else Color(0xFF132018),
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, if (isChkSelected) Color(0xFFFF9800) else Color(0x22FFFFFF)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = chk.name,
                                        color = if (isChkSelected) Color(0xFFFF9800) else Color.Gray,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // --- CAMERA VIEW CONTROL ---
            Button(
                onClick = {
                    onResetView?.invoke()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0x2200E5FF)),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF00E5FF)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .testTag("setup_reset_view_button")
            ) {
                Icon(
                    imageVector = Icons.Default.CenterFocusStrong,
                    contentDescription = null,
                    tint = Color(0xFF00E5FF),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "RESET 3D CAMERA VIEW",
                    color = Color(0xFF00E5FF),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // --- POINT CLOUD APPEARANCE & COLOR SCHEME ---
            Text(
                text = "POINT CLOUD APPEARANCE",
                color = Color(0xFF00E5FF),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Point Color Scheme:",
                color = Color.LightGray,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(6.dp))

            // Horizontal Scrollable Color Scheme Choices
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PointColorScheme.values().forEach { scheme ->
                    val isSelected = scheme == selectedColorScheme
                    val badgeColor = when (scheme) {
                        PointColorScheme.NEON_GREEN -> Color(0xFF00FF66)
                        PointColorScheme.CYAN_GLOW -> Color(0xFF00E5FF)
                        PointColorScheme.CYBER_MAGENTA -> Color(0xFFFF007F)
                        PointColorScheme.AMBER_GOLD -> Color(0xFFFFB300)
                        PointColorScheme.PURE_WHITE -> Color(0xFFFFFFFF)
                        PointColorScheme.ELEVATION_MAP -> Color(0xFFFF5722)
                        PointColorScheme.INTENSITY_MAP -> Color(0xFF8BC34A)
                    }

                    Surface(
                        onClick = { selectedColorScheme = scheme },
                        color = if (isSelected) Color(0xFF1E382A) else Color(0xFF16221B),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isSelected) badgeColor else Color(0x33FFFFFF)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(badgeColor, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = scheme.label,
                                color = if (isSelected) Color.White else Color.Gray,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Point Size Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Point Size (Dot Diameter):",
                    color = Color.LightGray,
                    fontSize = 12.sp
                )
                Text(
                    text = "${String.format(Locale.US, "%.1f", pointSizeVal)} dp",
                    color = Color(0xFF00FF66),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = pointSizeVal,
                onValueChange = { pointSizeVal = it },
                valueRange = 0.8f..4.0f,
                steps = 31,
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFF00FF66),
                    activeTrackColor = Color(0xFF00FF66),
                    inactiveTrackColor = Color.DarkGray
                )
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Demo Mode Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Demo Mode (Simulated Hardware)",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Generates virtual 360° LiDAR scans without ESP32",
                        color = Color.Gray,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = isDemoMode,
                    onCheckedChange = { isDemoMode = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF00FF66),
                        checkedTrackColor = Color(0x6600FF66)
                    )
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // ESP32 IP & UDP Port
            Text(
                text = "ESP32 Wi-Fi Connection",
                color = Color(0xFF00E5FF),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = ipAddress,
                    onValueChange = { ipAddress = it },
                    label = { Text("ESP32 IP", color = Color.Gray) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00FF66),
                        unfocusedBorderColor = Color.DarkGray,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.weight(1.5f)
                )
                OutlinedTextField(
                    value = udpPortText,
                    onValueChange = { udpPortText = it },
                    label = { Text("UDP Port", color = Color.Gray) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00FF66),
                        unfocusedBorderColor = Color.DarkGray,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.weight(1.0f)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Extrinsic Offsets
            Text(
                text = "Mechanical Extrinsic Offsets (LiDAR -> Phone Camera)",
                color = Color(0xFF00E5FF),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = xOffset, onValueChange = { xOffset = it },
                    label = { Text("Offset X (m)", color = Color.Gray) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFF00FF66), unfocusedTextColor = Color.White, focusedTextColor = Color.White),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = yOffset, onValueChange = { yOffset = it },
                    label = { Text("Offset Y (m)", color = Color.Gray) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFF00FF66), unfocusedTextColor = Color.White, focusedTextColor = Color.White),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = zOffset, onValueChange = { zOffset = it },
                    label = { Text("Offset Z (m)", color = Color.Gray) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFF00FF66), unfocusedTextColor = Color.White, focusedTextColor = Color.White),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rollDeg, onValueChange = { rollDeg = it },
                    label = { Text("Roll (°)", color = Color.Gray) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFF00FF66), unfocusedTextColor = Color.White, focusedTextColor = Color.White),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = pitchDeg, onValueChange = { pitchDeg = it },
                    label = { Text("Pitch (°)", color = Color.Gray) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFF00FF66), unfocusedTextColor = Color.White, focusedTextColor = Color.White),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = yawDeg, onValueChange = { yawDeg = it },
                    label = { Text("Yaw (°)", color = Color.Gray) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFF00FF66), unfocusedTextColor = Color.White, focusedTextColor = Color.White),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // --- SYSTEM & VERSION INFO ---
            Text(
                text = "SYSTEM & VERSION INFO",
                color = Color(0xFF00E5FF),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                color = Color(0xFF121E17),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x3300FF66)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("App Version", color = Color.Gray, fontSize = 11.sp)
                        Text("v3.1.0-SLAM (Monotonic Sync / 500k Cap)", color = Color(0xFF00FF66), fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("3D Engine", color = Color.Gray, fontSize = 11.sp)
                        Text("Jetpack Compose 3D Canvas", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("LiDAR Target", color = Color.Gray, fontSize = 11.sp)
                        Text("Delta-2G + ESP32 UDP", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Map Exporter", color = Color.Gray, fontSize = 11.sp)
                        Text("PCD & ASCII PLY", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    val portInt = udpPortText.toIntOrNull() ?: 8888
                    val ext = ExtrinsicOffsets(
                        xOffset = xOffset.toFloatOrNull() ?: 0.0f,
                        yOffset = yOffset.toFloatOrNull() ?: -0.08f,
                        zOffset = zOffset.toFloatOrNull() ?: -0.04f,
                        rollDeg = rollDeg.toFloatOrNull() ?: 0.0f,
                        pitchDeg = pitchDeg.toFloatOrNull() ?: 0.0f,
                        yawDeg = yawDeg.toFloatOrNull() ?: 0.0f
                    )

                    val updatedCustom = CustomUdpProtocolConfig(
                        headerMagicHex = customMagicHex,
                        timestampFormat = customTimestampFormat,
                        pointLayout = customPointLayout,
                        framePayloadBytes = customPayloadBytes,
                        checksumType = customChecksumType
                    )

                    onSaveConfig(
                        config.copy(
                            isDemoMode = isDemoMode,
                            esp32IpAddress = ipAddress,
                            udpPort = portInt,
                            extrinsics = ext,
                            pointSizeDp = pointSizeVal,
                            colorScheme = selectedColorScheme,
                            udpProtocol = selectedProtocol,
                            customProtocolConfig = updatedCustom,
                            autoHideHudEnabled = autoHideEnabled
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00FF66)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("APPLY & SAVE SETTINGS", color = Color.Black, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Export Map Dialog for saving PLY and PCD point clouds.
 */
@Composable
fun ExportDialog(
    pointCount: Int,
    exportResult: MapExporter.ExportResult?,
    onDismiss: () -> Unit,
    onExportFormat: (MapExporter.ExportFormat) -> Unit,
    onShare: () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1B14)),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF00FF66))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "EXPORT 3D POINT CLOUD MAP",
                    color = Color(0xFF00FF66),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Total Collected Points: ${String.format(Locale.US, "%,d", pointCount)}",
                    color = Color.White,
                    fontSize = 13.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

                if (exportResult == null) {
                    Text(
                        text = "Choose Export Format:",
                        color = Color.Gray,
                        fontSize = 12.sp
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onExportFormat(MapExporter.ExportFormat.PLY_ASCII) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C853)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(".PLY Format", fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = { onExportFormat(MapExporter.ExportFormat.PCD_ASCII) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00B0FF)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(".PCD Format", fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    if (exportResult.isSuccess) {
                        Text(
                            text = "✓ EXPORT SUCCESSFUL",
                            color = Color(0xFF00FF66),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Saved to:\n${exportResult.filePath}",
                            color = Color.LightGray,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = onShare,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share", tint = Color.Black)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("SHARE FILE", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Text(
                            text = "❌ Export Error: ${exportResult.errorMessage}",
                            color = Color(0xFFFF5252),
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("CLOSE", color = Color.Gray)
                }
            }
        }
    }
}

/**
 * Real-time Point Cloud Statistics and Spatial Bounding Box Modal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PointCloudStatsDialog(
    points: List<WorldPoint3D>,
    config: com.example.model.AppConfig,
    telemetry: com.example.model.SlamTelemetry,
    onDismiss: () -> Unit
) {
    val count = points.size
    var minX = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    var minZ = Float.MAX_VALUE
    var maxZ = -Float.MAX_VALUE

    if (count > 0) {
        val step = (count / 2000).coerceAtLeast(1)
        for (i in 0 until count step step) {
            val p = points[i]
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
            if (p.z < minZ) minZ = p.z
            if (p.z > maxZ) maxZ = p.z
        }
    } else {
        minX = 0f; maxX = 0f; minY = 0f; maxY = 0f; minZ = 0f; maxZ = 0f
    }

    val spanX = if (count > 0) (maxX - minX) else 0f
    val spanY = if (count > 0) (maxY - minY) else 0f
    val spanZ = if (count > 0) (maxZ - minZ) else 0f
    val estimatedRamKb = (count * 28L) / 1024L
    val activeRenderBatch = count.coerceAtMost(50000)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF20B150E),
        titleContentColor = Color(0xFF00FF66),
        shape = RoundedCornerShape(20.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Analytics,
                    contentDescription = null,
                    tint = Color(0xFF00FF66),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "POINT CLOUD STATS",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = Color(0xFF132219),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0x4400FF66)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("DENSITY & CAPACITY", color = Color(0xFF00E5FF), fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        Spacer(modifier = Modifier.height(6.dp))
                        StatRow("Total Registered Points", String.format(Locale.US, "%,d pts", count), Color(0xFF00FF66))
                        StatRow("Active 3D Render Batch", String.format(Locale.US, "%,d / 50,000 pts", activeRenderBatch), Color.White)
                        StatRow("Max Buffer Capacity", String.format(Locale.US, "%,d pts", config.maxPointCloudCapacity), Color.Gray)
                        StatRow("Est. RAM Footprint", if (estimatedRamKb > 1024) String.format(Locale.US, "%.2f MB", estimatedRamKb / 1024f) else "$estimatedRamKb KB", Color.LightGray)
                    }
                }

                Surface(
                    color = Color(0xFF132219),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0x4400E5FF)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("SPATIAL BOUNDING BOX", color = Color(0xFF00E5FF), fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        Spacer(modifier = Modifier.height(6.dp))
                        StatRow("X Span (Width)", String.format(Locale.US, "%.2f m (%.2f to %.2f)", spanX, minX, maxX), Color.White)
                        StatRow("Y Span (Height)", String.format(Locale.US, "%.2f m (%.2f to %.2f)", spanY, minY, maxY), Color.White)
                        StatRow("Z Span (Depth)", String.format(Locale.US, "%.2f m (%.2f to %.2f)", spanZ, minZ, maxZ), Color.White)
                    }
                }

                Surface(
                    color = Color(0xFF132219),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0x33FFFFFF)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("STREAM & VISUAL METRICS", color = Color(0xFF00E5FF), fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        Spacer(modifier = Modifier.height(6.dp))
                        StatRow("UDP Packet Stream Rate", "${telemetry.udpPacketRateHz} Hz", Color(0xFF00FF66))
                        StatRow("Time Alignment Sync", telemetry.timeSyncStatusText, Color(0xFF00FF66))
                        StatRow("Color Palette", config.colorScheme.label, Color.White)
                        StatRow("Dot Size Diameter", "${String.format(Locale.US, "%.1f", config.pointSizeDp)} dp", Color.White)
                        StatRow("UDP Data Protocol", config.udpProtocol.label, Color(0xFFFFCC00))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_stats_button")
            ) {
                Text("CLOSE", color = Color(0xFF00FF66), fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
        }
    )
}

@Composable
fun StatRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = Color.Gray, fontSize = 11.sp)
        Text(text = value, color = valueColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}
