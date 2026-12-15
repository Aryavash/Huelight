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
import dev.beam.lights.ble.Effects
import dev.beam.lights.ui.MainActivity

/** Keeps a running effect (rainbow etc.) going while Beam is in the background, with a Stop button. */
class EffectService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Effects.stopAll()
            stopSelf()
            return START_NOT_STICKY
        }
        val running = Effects.running.value.values
        if (running.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(2, notification(running.joinToString { "${it.kind.label} · ${it.roomName}" }),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        // Effects live in memory; if Android restarts the service without them there is nothing to run.
        return START_NOT_STICKY
    }

    private fun notification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Light effects", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 2, Intent(this, EffectService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_bulb)
            .setContentTitle("Effect running")
            .setContentText(text)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "effects"
        private const val ACTION_STOP = "stop"

        /** Starts/updates the service while effects run, stops it when none do. */
        fun sync(context: Context) {
            val intent = Intent(context, EffectService::class.java)
            if (Effects.running.value.isEmpty()) context.stopService(intent)
            else runCatching { context.startForegroundService(intent) }
        }
    }
}
