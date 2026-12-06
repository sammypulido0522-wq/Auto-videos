package com.samuel.autovideo

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/** Sube a YouTube, en segundo plano, todos los videos que estén pendientes. */
class UploadService : Service() {

    companion object {
        private const val EXTRA_TOKEN = "token"
        private const val NOTIF = 4001
        @Volatile var running = false

        fun start(ctx: Context, token: String) {
            if (running) return
            if (Store.posts(ctx).none { it.ytStatus == Yts.PENDING || it.ytStatus == Yts.ERROR }) return
            try {
                ctx.startForegroundService(Intent(ctx, UploadService::class.java).putExtra(EXTRA_TOKEN, token))
            } catch (e: Exception) {
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun note(text: String, pct: Int): Notification {
        val pi = PendingIntent.getActivity(this, 5, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, Notify.CH_UPLOAD)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Subiendo a YouTube")
            .setContentText(text)
            .setProgress(100, pct, pct < 0)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val token = intent?.getStringExtra(EXTRA_TOKEN)
        Notify.channels(this)
        val n = note("Preparando…", -1)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(NOTIF, n)
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (token == null || running) {
            if (!running) stopSelf()
            return START_NOT_STICKY
        }
        running = true
        val wl = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "autovideo:subida")
        wl.acquire(2 * 60 * 60_000L)
        Thread {
            try {
                val nm = getSystemService(android.app.NotificationManager::class.java)
                val todo = Store.posts(this).filter { it.ytStatus == Yts.PENDING || it.ytStatus == Yts.ERROR }
                for (p in todo) {
                    Store.update(this, p.id) { it.copy(ytStatus = Yts.UPLOADING, ytProgress = 0, ytError = "") }
                    try {
                        val name = p.title.ifBlank { p.fileName }
                        val vid = Yt.upload(this, p, token) { pct ->
                            Store.update(this, p.id) { it.copy(ytProgress = pct) }
                            nm.notify(NOTIF, note("$name · $pct %", pct))
                        }
                        Store.update(this, p.id) { it.copy(ytStatus = Yts.SCHEDULED, ytVideoId = vid, ytProgress = 100) }
                        Notify.info(this, p.id, "✅ Listo en YouTube", "«$name» saldrá ${Fmt.dateTime(p.atMillis)}.")
                    } catch (e: Exception) {
                        val msg = e.message ?: "Error desconocido"
                        Store.update(this, p.id) { it.copy(ytStatus = Yts.ERROR, ytError = msg) }
                        Notify.info(this, p.id, "No se pudo subir a YouTube", msg)
                        if (msg.contains("venció") || msg.contains("cuota")) break
                    }
                }
            } finally {
                running = false
                if (wl.isHeld) wl.release()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }.start()
        return START_NOT_STICKY
    }
}
