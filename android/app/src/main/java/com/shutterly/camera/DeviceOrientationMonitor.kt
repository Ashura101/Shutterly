package com.shutterly.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.round

/**
 * Snapshot of device gravity-derived orientation and horizon tilt emitted for rotation-aware
 * camera HUD icons, horizon level overlay, and capture rotation metadata.
 */
data class DeviceOrientationSample(
    val rollDegrees: Double,
    val levelOffsetDegrees: Double,
    val orientationDegrees: Int,
    val isFlat: Boolean,
    val isLevel: Boolean,
    val timestampMs: Long = 0L,
)

/** Pure trigonometric and hysteresis helpers for [DeviceOrientationMonitor]. */
object OrientationMath {
  private const val RADIANS_TO_DEGREES = 180.0 / PI
  private const val FLAT_XY_RATIO_THRESHOLD = 0.28
  private const val SNAP_SWITCH_THRESHOLD_DEGREES = 57.0
  private const val LEVEL_THRESHOLD_DEGREES = 1.5

  fun computeFromGravity(
      gx: Float,
      gy: Float,
      gz: Float,
      previousOrientationDegrees: Int = 0,
      timestampMs: Long = 0L,
  ): DeviceOrientationSample {
    val normalizedPrev = normalizeQuarterTurn(previousOrientationDegrees)
    val xyMag = hypot(gx.toDouble(), gy.toDouble())
    val totalMag = hypot(xyMag, gz.toDouble())
    if (totalMag < 0.1 || (xyMag / totalMag) < FLAT_XY_RATIO_THRESHOLD) {
      return DeviceOrientationSample(
          rollDegrees = normalizedPrev.toDouble(),
          levelOffsetDegrees = 0.0,
          orientationDegrees = normalizedPrev,
          isFlat = true,
          isLevel = false,
          timestampMs = timestampMs,
      )
    }

    // Standard Android accelerometer/gravity axes in portrait:
    // upright: gx ~ 0, gy ~ +9.8 -> atan2(0, 9.8) = 0 deg
    // landscape left-down (90 deg CCW): gx ~ +9.8, gy ~ 0 -> +90 deg
    // landscape right-down (270 deg CCW / -90): gx ~ -9.8, gy ~ 0 -> -90 deg
    // upside-down (180 deg): gx ~ 0, gy ~ -9.8 -> +-180 deg
    val rawRoll = atan2(gx.toDouble(), gy.toDouble()) * RADIANS_TO_DEGREES
    val signedPrev = toSignedQuarterTurn(normalizedPrev)
    val diffFromPrev = shortestAngleDegrees(signedPrev.toDouble(), rawRoll)

    val nextOrientation =
        if (abs(diffFromPrev) > SNAP_SWITCH_THRESHOLD_DEGREES) {
          snapToQuarterTurn(rawRoll)
        } else {
          normalizedPrev
        }

    val targetAxis = toSignedQuarterTurn(nextOrientation).toDouble()
    val levelOffset =
        shortestAngleDegrees(targetAxis, rawRoll).coerceIn(-45.0, 45.0)
    val roundedRoll = roundToTenth(rawRoll)
    val roundedOffset = roundToTenth(levelOffset)

    return DeviceOrientationSample(
        rollDegrees = roundedRoll,
        levelOffsetDegrees = roundedOffset,
        orientationDegrees = nextOrientation,
        isFlat = false,
        isLevel = abs(roundedOffset) <= LEVEL_THRESHOLD_DEGREES,
        timestampMs = timestampMs,
    )
  }

  fun snapToQuarterTurn(rawRollDegrees: Double): Int {
    val wrapped = ((rawRollDegrees % 360.0) + 360.0) % 360.0
    return when {
      wrapped >= 45.0 && wrapped < 135.0 -> 90
      wrapped >= 135.0 && wrapped < 225.0 -> 180
      wrapped >= 225.0 && wrapped < 315.0 -> 270
      else -> 0
    }
  }

  fun shortestAngleDegrees(fromDegrees: Double, toDegrees: Double): Double {
    var diff = (toDegrees - fromDegrees + 180.0) % 360.0
    if (diff < 0.0) {
      diff += 360.0
    }
    return diff - 180.0
  }

  private fun normalizeQuarterTurn(degrees: Int): Int {
    val wrapped = ((degrees % 360) + 360) % 360
    return when {
      wrapped in 45 until 135 -> 90
      wrapped in 135 until 225 -> 180
      wrapped in 225 until 315 -> 270
      else -> 0
    }
  }

  private fun toSignedQuarterTurn(orientationDegrees: Int): Int =
      if (orientationDegrees == 270) -90 else orientationDegrees

  private fun roundToTenth(value: Double): Double = round(value * 10.0) / 10.0
}

/**
 * Lightweight Android gravity/accelerometer listener emitting throttled [DeviceOrientationSample]
 * updates without blocking the JS thread.
 */
class DeviceOrientationMonitor(
    context: Context,
    private val minEmitIntervalMs: Long = DEFAULT_EMIT_INTERVAL_MS,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val onOrientationChanged: (DeviceOrientationSample) -> Unit,
) {
  private val sensorManager =
      context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
  private val lock = Any()
  private var activeListener: SensorEventListener? = null
  private var lastOrientationDegrees: Int = 0
  private var lastEmitMs: Long = 0L

  fun start(): Boolean {
    synchronized(lock) {
      if (activeListener != null) {
        return true
      }
      val manager = sensorManager ?: return false
      val sensor =
          manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
              ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
              ?: return false

      val listener =
          object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
              if (event.values.size < 3) return
              val now = clockMs()
              val sample =
                  synchronized(lock) {
                    if (now - lastEmitMs < minEmitIntervalMs) {
                      return
                    }
                    lastEmitMs = now
                    val computed =
                        OrientationMath.computeFromGravity(
                            gx = event.values[0],
                            gy = event.values[1],
                            gz = event.values[2],
                            previousOrientationDegrees = lastOrientationDegrees,
                            timestampMs = now,
                        )
                    lastOrientationDegrees = computed.orientationDegrees
                    computed
                  }
              onOrientationChanged(sample)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
          }

      val registered = manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
      if (registered) {
        activeListener = listener
      }
      return registered
    }
  }

  fun stop() {
    synchronized(lock) {
      val listener = activeListener ?: return
      sensorManager?.unregisterListener(listener)
      activeListener = null
    }
  }

  companion object {
    private const val DEFAULT_EMIT_INTERVAL_MS = 50L
  }
}
