package com.samuel.autovideo

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Programa el aviso exacto (al segundo) para publicar en TikTok.
 * YouTube no necesita aviso: el video se sube antes y YouTube lo publica solo a la hora.
 */
object Scheduler {
    const val EXTRA_ID = "id"

    private fun pi(ctx: Context, id: Int, create: Boolean): PendingIntent? {
        val i = Intent(ctx, PublishReceiver::class.java).setAction("com.samuel.autovideo.PUBLISH.$id").putExtra(EXTRA_ID, id)
        val flags = PendingIntent.FLAG_IMMUTABLE or (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)
        return PendingIntent.getBroadcast(ctx, id, i, flags)
    }

    fun schedule(ctx: Context, p: Post) {
        cancel(ctx, p.id)
        if (!p.wantsTikTok || p.ttDone || p.atMillis <= System.currentTimeMillis()) return
        val am = ctx.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val pi = pi(ctx, p.id, true) ?: return
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(p.atMillis, show), pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.atMillis, pi)
        }
    }

    fun cancel(ctx: Context, id: Int) {
        val pi = pi(ctx, id, false) ?: return
        ctx.getSystemService(AlarmManager::class.java).cancel(pi)
        pi.cancel()
    }

    fun rescheduleAll(ctx: Context) {
        Store.posts(ctx).forEach { schedule(ctx, it) }
    }
}
