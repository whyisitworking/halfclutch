package dev.cardiag.app

import dev.cardiag.R
import dev.cardiag.recording.Recorder
import dev.cardiag.recording.Link
import dev.cardiag.recording.RecorderState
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps the app alive while a drive is being recorded, and shows that it is. The recorder does the work. */
class RecordingService : Service() {
    private val scope = MainScope()
    private val recorder get() = (application as CardiagApp).recorder
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            MARK -> recorder.mark()
            STOP -> recorder.stop()
            else -> begin()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        try {
            ServiceCompat.startForeground(this, ID, notification(recorder.state.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: RuntimeException) {
            // Android refused, for instance because the board was pulled out that very moment. The drive
            // goes on without this protection rather than the app coming down.
            Log.w(TAG, "recording without a foreground service", e)
            return stopSelf()
        }
        if (awake != null) return
        awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cardiag:recording").apply { acquire() }
        scope.launch {
            recorder.state.map { listOf(it.recording, it.paused, it.storageLow, it.link == Link.NEEDS_PERMISSION) }.distinctUntilChanged().collect { (recording) ->
                if (recording) getSystemService(NotificationManager::class.java).notify(ID, notification(recorder.state.value)) else stopSelf()
            }
        }
    }

    private fun notification(state: RecorderState): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.channel_recording), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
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
