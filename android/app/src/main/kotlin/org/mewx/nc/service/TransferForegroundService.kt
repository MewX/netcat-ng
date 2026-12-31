package org.mewx.nc.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.mewx.nc.MainActivity
import org.mewx.nc.R

class TransferForegroundService : Service() {

    // Trap: once foregrounded, subsequent progress ticks MUST use NotificationManager.notify()
    // rather than repeatedly calling startForeground() (which triggers heavy ActivityManager IPC
    // and can hit Android 14+/15+ FGS start restrictions on rapid updates).
    @Volatile
    private var isForegrounded: Boolean = false

    @Volatile
    private var lastRenderedKey: Triple<String, String, Int>? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelHandler?.invoke()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                ensureChannel()
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Netcat NG active"
                val detail = intent?.getStringExtra(EXTRA_DETAIL) ?: "Transferring over local network…"
                val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1
                val key = Triple(title, detail, progress)
                if (isForegrounded && lastRenderedKey == key) {
                    return START_NOT_STICKY
                }
                val notification = buildNotification(title, detail, progress)
                if (isForegrounded) {
                    val nm = getSystemService(NotificationManager::class.java)
                    runCatching { nm?.notify(NOTIFICATION_ID, notification) }
                    lastRenderedKey = key
                } else {
                    // Trap (Android 14+/15+): startForeground() can throw
                    // ForegroundServiceStartNotAllowedException or SecurityException when quota
                    // or background start policies reject the launch. Fail safely instead of crashing.
                    val started = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            startForeground(
                                NOTIFICATION_ID,
                                notification,
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                            )
                        } else {
                            startForeground(NOTIFICATION_ID, notification)
                        }
                    }.isSuccess
                    if (started) {
                        isForegrounded = true
                        lastRenderedKey = key
                    } else {
                        stopSelf(startId)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Android 15+ (`targetSdk >= 35`) invokes [onTimeout] when a `dataSync` foreground service
     * reaches its OS time-limit quota; failing to call [stopSelf] triggers a fatal OS exception.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopForegroundCompat()
        stopSelf(startId)
    }

    override fun onDestroy() {
        stopForegroundCompat()
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        isForegrounded = false
        lastRenderedKey = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Network Transfers & Listener",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows live Raw TCP stream, Flow, and nc -l listener status."
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(title: String, detail: String, progress: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TransferForegroundService::class.java).apply { action = ACTION_CANCEL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_stream)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.action_cancel), cancelIntent)
            .apply {
                if (progress in 0..100) setProgress(100, progress, false)
                else setProgress(0, 0, true)
            }
            .build()
    }

    companion object {
        internal const val CHANNEL_ID = "netcat_ng_transfers"
        internal const val NOTIFICATION_ID = 4109
        internal const val ACTION_UPDATE = "org.mewx.nc.action.UPDATE_TRANSFER"
        internal const val ACTION_STOP = "org.mewx.nc.action.STOP_TRANSFER"
        internal const val ACTION_CANCEL = "org.mewx.nc.action.CANCEL_TRANSFER"
        internal const val EXTRA_TITLE = "extra_title"
        internal const val EXTRA_DETAIL = "extra_detail"
        internal const val EXTRA_PROGRESS = "extra_progress"

        @Volatile
        var cancelHandler: (() -> Unit)? = null

        fun startOrUpdate(context: Context, title: String, detail: String, progressPercent: Int = -1) {
            val intent = Intent(context.applicationContext, TransferForegroundService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_DETAIL, detail)
                putExtra(EXTRA_PROGRESS, progressPercent)
            }
            runCatching { ContextCompat.startForegroundService(context.applicationContext, intent) }
        }

        fun stop(context: Context) {
            // Trap (Android 8+): calling startService(ACTION_STOP) while the app is backgrounded
            // throws BackgroundServiceStartNotAllowedException and leaves the FGS notification
            // stuck permanently. Always use stopService(), which is permitted from any state and
            // invokes onDestroy() -> stopForeground(STOP_FOREGROUND_REMOVE).
            val intent = Intent(context.applicationContext, TransferForegroundService::class.java)
            runCatching { context.applicationContext.stopService(intent) }
        }
    }
}
