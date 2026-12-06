package com.samuel.autovideo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Llega la hora exacta: muestra la pantalla "¡Hora de publicar!" aunque el celular esté bloqueado. */
class PublishReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra(Scheduler.EXTRA_ID, -1)
        val p = Store.get(ctx, id) ?: return
        if (p.ttDone) return
        Notify.publishNow(ctx, p)
    }
}

/** Al prender el celular o cambiar la hora, vuelve a programar los avisos. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Scheduler.rescheduleAll(ctx)
    }
}

object Notify {
    const val CH_PUBLISH = "publicar"
    const val CH_UPLOAD = "subidas"
    const val CH_INFO = "avisos"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_PUBLISH, "Hora de publicar", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Aviso a la hora exacta para publicar en TikTok."
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel(CH_UPLOAD, "Subidas a YouTube", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_INFO, "Avisos", NotificationManager.IMPORTANCE_DEFAULT)
        ))
    }

    fun publishNow(ctx: Context, p: Post) {
        channels(ctx)
        val open = Intent(ctx, PublishActivity::class.java)
            .putExtra(Scheduler.EXTRA_ID, p.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(ctx, 1000 + p.id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, CH_PUBLISH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("🎬 ¡Hora de publicar en TikTok!")
            .setContentText(p.title.ifBlank { p.fileName })
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .build()
        try {
            ctx.getSystemService(NotificationManager::class.java).notify(1000 + p.id, n)
        } catch (e: SecurityException) {
        }
    }

    fun info(ctx: Context, id: Int, title: String, text: String) {
        channels(ctx)
        val pi = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, CH_INFO)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            ctx.getSystemService(NotificationManager::class.java).notify(3000 + id, n)
        } catch (e: SecurityException) {
        }
    }
}
