package dev.cardiag.app

import dev.cardiag.R
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
import dev.cardiag.recording.ScanState
import dev.cardiag.recording.Wanted
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Keeps the app alive while a drive is being recorded or waited for (D71) or the car is being scanned, and shows that it is. A scan of
 * every Mode 22 id takes about an hour, so it must go on with the phone in a pocket. The recorder does the work.
 */
class RecordingService : Service() {
    private val scope = MainScope()
    private val recorder get() = (application as CardiagApp).recorder
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            MARK -> recorder.mark()
            STOP -> (application as CardiagApp).stopRecording()
            PAUSE -> recorder.pauseScan()
            else -> begin()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        try {
            ServiceCompat.startForeground(this, ID, notification(recorder.state.value, recorder.scan.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: RuntimeException) {
            // Android refused, for instance because the board was pulled out that very moment. The drive
            // goes on without this protection rather than the app coming down.
            Log.w(TAG, "recording without a foreground service", e)
            return stopSelf()
        }
        if (awake != null) return
        awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cardiag:recording").apply { acquire() }
        scope.launch {
            combine(recorder.state, recorder.scan, (application as CardiagApp).boards.waiting) { r, s, waiting -> listOf(r.recording, Wanted.service(r, s, waiting), r.settled, s.running, r.paused, r.storageLow, r.link == Link.NEEDS_PERMISSION) }
                .distinctUntilChanged().collect { (recording, wanted) ->
                    if (recording || wanted) getSystemService(NotificationManager::class.java).notify(ID, notification(recorder.state.value, recorder.scan.value))
                    else stopSelf()
                }
        }
    }

    private fun notification(state: RecorderState, scan: ScanState): Notification {
        if (!state.recording && scan.running) return scanning()
        if (!state.recording && (application as CardiagApp).boards.waiting.value) return ready(state.settled)
        channel()
        val open = open()
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(if (state.paused) R.string.recording_paused else R.string.recording))
            .setContentText(
                when {
                    state.link == Link.NEEDS_PERMISSION -> getString(R.string.needs_permission)
                    state.paused -> getString(R.string.cable_out)
                    state.storageLow -> getString(R.string.storage_low)
                    else -> null
                },
            )
            // the system counts the time, so the notification need not be renewed every second
            .setUsesChronometer(true)
            .setWhen(System.currentTimeMillis() - (SystemClock.elapsedRealtime() - state.sinceMs))
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.mark), press(MARK))
            .addAction(0, getString(R.string.stop), press(STOP))
            .build()
    }

    /** Nothing is recorded yet, or [stopped] by hand, and nothing can be pressed. */
    private fun ready(stopped: Boolean): Notification {
        channel()
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(if (stopped) R.string.not_recording else R.string.ready))
            .setContentText(getString(if (stopped) R.string.not_recording_detail else R.string.ready_detail))
            .setOngoing(true)
            .setContentIntent(open())
            .build()
    }

    /** A scan, not a drive: it says so, and can be paused from here; Scan again continues it. */
    private fun scanning(): Notification {
        channel()
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.scanning))
            .setContentText(getString(R.string.scanning_detail))
            .setOngoing(true)
            .setContentIntent(open())
            .addAction(0, getString(R.string.pause), press(PAUSE))
            .build()
    }

    private fun channel() = getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.channel_recording), NotificationManager.IMPORTANCE_LOW))

    private fun open() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun press(action: String): PendingIntent =
        PendingIntent.getService(this, 0, Intent(this, RecordingService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)

    override fun onDestroy() {
        scope.cancel()
        awake?.release()
        awake = null
    }

    companion object {
        private const val ID = 1
        private const val CHANNEL = "recording"
        private const val MARK = "dev.cardiag.MARK"
        private const val STOP = "dev.cardiag.STOP"
        private const val PAUSE = "dev.cardiag.PAUSE_SCAN"

        private const val TAG = "RecordingService"

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Android would not start the recording service", e)
            }
        }
    }
}
