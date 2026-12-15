package dev.beam.lights.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import dev.beam.lights.R
import dev.beam.lights.ble.ConnState
import dev.beam.lights.ble.LightController
import dev.beam.lights.data.Store
import dev.beam.lights.ui.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Live mode: keeps bulbs connected so widgets and tiles always show real state, and taps
 * respond instantly. Costs some battery; off by default.
 */
class LiveService : Service() {
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Store.setLiveMode(false)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        if (job == null) {
            LightController.hold()
            job = LightController.scope.launch {
                while (isActive) {
                    val live = LightController.live.value
                    val missing = Store.data.value.lights.map { it.address }
                        .filter { live[it]?.conn != ConnState.CONNECTED }
                    if (missing.isNotEmpty()) LightController.refresh(missing)
                    delay(30_000)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        job = null
        LightController.release()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Live mode", NotificationManager.IMPORTANCE_MIN)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, LiveService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_bulb)
            .setContentTitle("Huelight is keeping your lights connected")
            .setContentText("Widgets and tiles show live state")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "live"
        private const val ACTION_STOP = "stop"

        /** Must be called from the foreground (Android blocks background starts). */
        fun start(context: Context) = runCatching {
            context.startForegroundService(Intent(context, LiveService::class.java))
        }

        fun stop(context: Context) = context.stopService(Intent(context, LiveService::class.java))
    }
}
