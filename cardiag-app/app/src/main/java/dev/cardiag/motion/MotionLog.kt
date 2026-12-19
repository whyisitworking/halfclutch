package dev.cardiag.motion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import java.util.Locale

/** Averages the phone's motion sensors to ten rows a second: ax,ay,az,gx,gy,gz,hpa. Slope is worked out later. */
class MotionLog(context: Context, private val row: (String) -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val sums = RowMaker()
    private var thread: HandlerThread? = null

    fun start() {
        if (thread != null) return
        val t = HandlerThread("motion").also { it.start(); thread = it }
        for (type in listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_PRESSURE)) {
            sensors.getDefaultSensor(type)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, Handler(t.looper)) }
        }
    }

    fun stop() {
        sensors.unregisterListener(this)
        thread?.quitSafely()
        thread = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> sums.add(0, event.values, 3)
            Sensor.TYPE_GYROSCOPE -> sums.add(3, event.values, 3)
            Sensor.TYPE_PRESSURE -> sums.add(6, event.values, 1)
        }
        sums.rowAt(event.timestamp / 1_000_000)?.let(row)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}

/** Collects readings and gives one averaged row each tenth of a second. A sensor the phone lacks stays empty. */
internal class RowMaker {
    private val sums = DoubleArray(7)
    private val counts = IntArray(7)
    private var rowStart = -1L

    fun add(column: Int, values: FloatArray, count: Int) {
        for (i in 0 until count) { sums[column + i] += values[i]; counts[column + i]++ }
    }

    fun rowAt(tMs: Long): String? {
        if (rowStart < 0) rowStart = tMs
        if (tMs - rowStart < 100) return null
        rowStart = tMs
        val text = sums.indices.joinToString(",") { if (counts[it] == 0) "" else String.format(Locale.ROOT, "%.3f", sums[it] / counts[it]) }
        sums.fill(0.0)
        counts.fill(0)
        return text
    }
}
