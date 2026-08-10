package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.example.model.PointColorScheme
import com.example.model.WorldPoint3D
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * High-Contrast Dark 3D Viewport for Delta-2G LiDAR Point Cloud.
 * Features pitch-black viewport background (#000000), glowing neon green 3D points,
 * interactive 3D Orbit / Zoom / Pan camera controls, and floor grid visualization.
 */
@Composable
fun Lidar3DViewport(
    points: List<WorldPoint3D>,
    phonePosition: FloatArray,
    phoneEuler: FloatArray,
    pointSizeDp: Float = 1.8f,
    colorScheme: PointColorScheme = PointColorScheme.NEON_GREEN,
    recenterSignal: Int = 0,
    modifier: Modifier = Modifier
) {
    // 3D Camera Orbit Controls State
    var cameraYawDeg by remember { mutableFloatStateOf(45f) }
    var cameraPitchDeg by remember { mutableFloatStateOf(30f) }
    var cameraDistanceMeters by remember { mutableFloatStateOf(6.0f) }
    var targetOffsetX by remember { mutableFloatStateOf(0.0f) }
    var targetOffsetY by remember { mutableFloatStateOf(0.0f) }
    var targetOffsetZ by remember { mutableFloatStateOf(0.0f) }

    // Recenter camera position when signal updates
    androidx.compose.runtime.LaunchedEffect(recenterSignal) {
        if (recenterSignal > 0) {
            cameraYawDeg = 45f
            cameraPitchDeg = 30f
            cameraDistanceMeters = 6.0f
            targetOffsetX = 0.0f
            targetOffsetY = 0.0f
            targetOffsetZ = 0.0f
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black) // Pitch-black background
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var previousCentroid = Offset.Zero
                    var previousDistance = 0f

                    do {
                        val event = awaitPointerEvent()
                        val activePointers = event.changes.filter { it.pressed }
                        val count = activePointers.size

                        if (count == 1) {
                            // 1 finger -> Orbit camera rotation (Yaw & Pitch)
                            val change = activePointers[0]
                            val dragAmount = change.positionChange()
                            if (dragAmount != Offset.Zero) {
                                cameraYawDeg = (cameraYawDeg - dragAmount.x * 0.25f) % 360f
                                cameraPitchDeg = (cameraPitchDeg + dragAmount.y * 0.25f).coerceIn(-85f, 85f)
                                change.consume()
                            }
                            previousDistance = 0f
                        } else if (count >= 2) {
                            // 2 or more fingers -> Zoom (pinch) and Pan (two finger drag)
                            val p1 = activePointers[0].position
                            val p2 = activePointers[1].position
                            val currentCentroid = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)
                            val currentDistance = hypot(p1.x - p2.x, p1.y - p2.y)

                            if (previousDistance > 0f) {
                                // Controlled smooth zoom
                                val zoomRatio = currentDistance / previousDistance
                                val zoomFactor = 1f + (zoomRatio - 1f) * 0.35f
                                cameraDistanceMeters = (cameraDistanceMeters / zoomFactor).coerceIn(0.5f, 50.0f)

                                // Smooth pan / translation
                                val pan = currentCentroid - previousCentroid
                                val yawRad = Math.toRadians(cameraYawDeg.toDouble()).toFloat()
                                val panScale = 0.0008f * cameraDistanceMeters
                                targetOffsetX += (-pan.x * cos(yawRad) + pan.y * sin(yawRad)) * panScale
                                targetOffsetZ += (pan.x * sin(yawRad) + pan.y * cos(yawRad)) * panScale
                                targetOffsetY += pan.y * 0.0008f * cameraDistanceMeters
                            }

                            previousCentroid = currentCentroid
                            previousDistance = currentDistance

                            activePointers.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasWidth = size.width
            val canvasHeight = size.height
            val fovPx = canvasWidth * 0.9f

            val yawRad = Math.toRadians(cameraYawDeg.toDouble()).toFloat()
            val pitchRad = Math.toRadians(cameraPitchDeg.toDouble()).toFloat()

            val cosYaw = cos(yawRad)
            val sinYaw = sin(yawRad)
            val cosPitch = cos(pitchRad)
            val sinPitch = sin(pitchRad)

            // Camera position relative to target
            val camX = targetOffsetX + cameraDistanceMeters * cosPitch * sinYaw
            val camY = targetOffsetY + cameraDistanceMeters * sinPitch
            val camZ = targetOffsetZ + cameraDistanceMeters * cosPitch * cosYaw

            // 3D to 2D perspective projection function
            fun project(x: Float, y: Float, z: Float): Offset? {
                // Translate relative to camera
                val dx = x - camX
                val dy = y - camY
                val dz = z - camZ

                // Rotate around Yaw (Y)
                val rx = dx * cosYaw - dz * sinYaw
                val rz = dx * sinYaw + dz * cosYaw

                // Rotate around Pitch (X)
                val ry = dy * cosPitch - rz * sinPitch
                val depth = -(dy * sinPitch + rz * cosPitch)

                if (depth <= 0.1f) return null // Near plane clipping

                val scale = fovPx / depth
                val screenX = canvasWidth / 2f + rx * scale
                val screenY = canvasHeight / 2f - ry * scale

                return Offset(screenX, screenY)
            }

            // 1. Draw Subtle High-Tech Floor Grid (5m x 5m grid with 1m spacing)
            val gridColor = Color(0x2200FF66)
            for (i in -5..5) {
                val p1 = project(i.toFloat(), 0f, -5f)
                val p2 = project(i.toFloat(), 0f, 5f)
                if (p1 != null && p2 != null) {
                    drawLine(gridColor, p1, p2, strokeWidth = 1f)
                }

                val p3 = project(-5f, 0f, i.toFloat())
                val p4 = project(5f, 0f, i.toFloat())
                if (p3 != null && p4 != null) {
                    drawLine(gridColor, p3, p4, strokeWidth = 1f)
                }
            }

            // 2. Draw World Origin Coordinate Axes (X=Red, Y=Green, Z=Blue)
            val origin = project(0f, 0f, 0f)
            val xAxis = project(0.5f, 0f, 0f)
            val yAxis = project(0f, 0.5f, 0f)
            val zAxis = project(0f, 0f, 0.5f)

            if (origin != null) {
                if (xAxis != null) drawLine(Color(0xFFFF3333), origin, xAxis, strokeWidth = 3f)
                if (yAxis != null) drawLine(Color(0xFF33FF33), origin, yAxis, strokeWidth = 3f)
                if (zAxis != null) drawLine(Color(0xFF3388FF), origin, zAxis, strokeWidth = 3f)
            }

            // 3. Draw Mobile Phone 3D Frustum Indicator
            val phonePos = project(phonePosition[0], phonePosition[1], phonePosition[2])
            if (phonePos != null) {
                // Draw Phone Origin Node
                drawCircle(Color(0xFF00E5FF), radius = 8f, center = phonePos)

                // Frustum Pyramid edges
                val f1 = project(phonePosition[0] - 0.15f, phonePosition[1] + 0.15f, phonePosition[2] + 0.3f)
                val f2 = project(phonePosition[0] + 0.15f, phonePosition[1] + 0.15f, phonePosition[2] + 0.3f)
                val f3 = project(phonePosition[0] + 0.15f, phonePosition[1] - 0.15f, phonePosition[2] + 0.3f)
                val f4 = project(phonePosition[0] - 0.15f, phonePosition[1] - 0.15f, phonePosition[2] + 0.3f)

                val frustumColor = Color(0xAA00E5FF)
                if (f1 != null) drawLine(frustumColor, phonePos, f1, strokeWidth = 2f)
                if (f2 != null) drawLine(frustumColor, phonePos, f2, strokeWidth = 2f)
                if (f3 != null) drawLine(frustumColor, phonePos, f3, strokeWidth = 2f)
                if (f4 != null) drawLine(frustumColor, phonePos, f4, strokeWidth = 2f)

                if (f1 != null && f2 != null && f3 != null && f4 != null) {
                    drawLine(frustumColor, f1, f2, strokeWidth = 2f)
                    drawLine(frustumColor, f2, f3, strokeWidth = 2f)
                    drawLine(frustumColor, f3, f4, strokeWidth = 2f)
                    drawLine(frustumColor, f4, f1, strokeWidth = 2f)
                }
            }

            // 4. Draw 3D Point Cloud Points (Optimized Batch Rendering)
            val pointSizePx = (pointSizeDp * density).coerceAtLeast(1.0f)
            val solidColor = when (colorScheme) {
                PointColorScheme.NEON_GREEN -> Color(0xFF00FF66)
                PointColorScheme.CYAN_GLOW -> Color(0xFF00E5FF)
                PointColorScheme.CYBER_MAGENTA -> Color(0xFFFF007F)
                PointColorScheme.AMBER_GOLD -> Color(0xFFFFB300)
                PointColorScheme.PURE_WHITE -> Color(0xFFFFFFFF)
                else -> null
            }

            val totalPoints = points.size
            val maxPointsRender = 50_000 // Sample points for smooth rendering
            val step = if (totalPoints > maxPointsRender) totalPoints / maxPointsRender else 1

            val pointOffsets = java.util.ArrayList<Offset>(Math.min(totalPoints, maxPointsRender))
            val pointColors = if (solidColor == null) java.util.ArrayList<Color>(Math.min(totalPoints, maxPointsRender)) else null

            for (i in 0 until totalPoints step step) {
                val pt = points[i]
                
                // Inline 3D Projection to avoid function call overhead
                val dx = pt.x - camX
                val dy = pt.y - camY
                val dz = pt.z - camZ

                val rx = dx * cosYaw - dz * sinYaw
                val rz = dx * sinYaw + dz * cosYaw

                val ry = dy * cosPitch - rz * sinPitch
                val depth = -(dy * sinPitch + rz * cosPitch)

                if (depth <= 0.1f) continue // Near plane clipping

                val scale = fovPx / depth
                val screenX = canvasWidth / 2f + rx * scale
                val screenY = canvasHeight / 2f - ry * scale

                pointOffsets.add(Offset(screenX, screenY))

                if (solidColor == null && pointColors != null) {
                    val color = when (colorScheme) {
                        PointColorScheme.ELEVATION_MAP -> {
                            val h = pt.heightColorRatio
                            Color(
                                red = h.coerceIn(0f, 1f),
                                green = (1f - Math.abs(h - 0.5f) * 2f).coerceIn(0.2f, 1f),
                                blue = (1f - h).coerceIn(0f, 1f)
                            )
                        }
                        PointColorScheme.INTENSITY_MAP -> {
                            val g = pt.intensity.coerceIn(0.2f, 1.0f)
                            Color(red = 0.1f * g, green = g, blue = 0.4f * g)
                        }
                        else -> Color(0xFF00FF66)
                    }
                    pointColors.add(color)
                }
            }

            // Fast batch points rendering for solid colors
            if (solidColor != null && pointOffsets.isNotEmpty()) {
                drawPoints(
                    points = pointOffsets,
                    pointMode = PointMode.Points,
                    color = solidColor,
                    strokeWidth = pointSizePx
                )
            } else if (pointColors != null && pointOffsets.isNotEmpty()) {
                // Fallback for multi-color elevation/intensity map rendering
                val radiusPx = (pointSizePx * 0.5f).coerceAtLeast(1.0f)
                for (idx in pointOffsets.indices) {
                    drawCircle(
                        color = pointColors[idx],
                        radius = radiusPx,
                        center = pointOffsets[idx]
                    )
                }
            }
        }
    }
}
