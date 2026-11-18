package com.alertalert.ps5.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.alertalert.ps5.data.SettingsStore
import com.alertalert.ps5.engine.AlertPolicy
import com.alertalert.ps5.engine.Monitor
import com.alertalert.ps5.model.SourceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.random.Random

/**
 * Foreground service that checks every source on a loop (default every 45 s, with jitter so the
 * requests don't look robotic). A foreground service plus a partial wake lock keeps it running
 * with the screen off.
 */
class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loop: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            SettingsStore(this).update { it.copy(monitoring = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Notifier.MONITOR_ID, Notifier.monitorNotification(this, "Starting…"), type)
        if (loop?.isActive != true) loop = scope.launch { runLoop() }
        return START_STICKY
    }

    private suspend fun runLoop() {
        while (scope.isActive) {
            val settings = SettingsStore(this).load()
            setWakeLock(settings.keepAwake)
            val text = try {
                val snap = Monitor.checkNow(this)
                val hits = snap.offers.count { AlertPolicy.isHit(it, settings) }
                val bad = snap.statuses.count { it.state == SourceState.BLOCKED || it.state == SourceState.ERROR }
                val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(snap.checkedAt))
                buildString {
                    append(if (hits > 0) "$hits IN STOCK at base price" else "Nothing at base price")
                    append(" · checked $time")
                    if (bad > 0) append(" · $bad source(s) need attention")
                }
            } catch (e: Exception) {
                "Last check failed: ${e.message}"
            }
            if (Notifier.canPost(this)) {
                NotificationManagerCompat.from(this).notify(Notifier.MONITOR_ID, Notifier.monitorNotification(this, text))
            }
            val base = settings.intervalSec.coerceAtLeast(SettingsStore.MIN_INTERVAL) * 1000L
            delay((base * Random.nextDouble(0.8, 1.2)).toLong())
        }
    }

    private fun setWakeLock(on: Boolean) {
        if (on && wakeLock == null) {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alertalert:monitor").apply {
                setReferenceCounted(false)
                acquire()
            }
        } else if (!on && wakeLock != null) {
            wakeLock?.release()
            wakeLock = null
        }
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.alertalert.ps5.STOP"

        fun start(context: Context) {
            SettingsStore(context).update { it.copy(monitoring = true) }
            ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
        }

        fun stop(context: Context) {
            SettingsStore(context).update { it.copy(monitoring = false) }
            context.stopService(Intent(context, MonitorService::class.java))
        }
    }
}
