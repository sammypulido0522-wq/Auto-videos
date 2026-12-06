package com.samuel.autovideo

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** Pantalla que sale a la hora exacta: publica en TikTok con un toque. */
class PublishActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        val p = Store.get(this, intent.getIntExtra(Scheduler.EXTRA_ID, -1))
        if (p == null) {
            finish()
            return
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Colors.BG)
            addView(col)
            padForSystemBars(dp(22))
        }
        col.addView(label("🎬 ¡HORA DE PUBLICAR!", 26f, Colors.ACCENT, true).apply { gravity = Gravity.CENTER }, lp(top = dp(12)))
        col.addView(label(Fmt.dateTime(p.atMillis), 15f, Colors.MUTED).apply { gravity = Gravity.CENTER }, lp(top = dp(4)))
        Video.thumbnail(this, p.uri)?.let { bmp ->
            col.addView(ImageView(this).apply {
                setImageBitmap(bmp)
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = rounded(Colors.CARD, 16)
                clipToOutline = true
            }, LinearLayout.LayoutParams(dp(180), LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
        }
        col.addView(label(p.title.ifBlank { p.fileName }, 20f, Colors.WHITE, true).apply { gravity = Gravity.CENTER }, lp(top = dp(14)))
        val box = card()
        box.addView(label("Descripción para TikTok", 14f, Colors.MUTED, true))
        box.addView(label(p.fullCaption().ifBlank { "(sin descripción)" }, 15f, Colors.TEXT), lp(top = dp(6)))
        col.addView(box, lp(top = dp(14)))

        col.addView(pill("Abrir TikTok y publicar", color = Colors.ACCENT) { Video.openTikTok(this, p) }.apply {
            minHeight = dp(60)
        }, lp(top = dp(18)))
        col.addView(label("1. Se copia la descripción y TikTok se abre con tu video.\n2. Pega la descripción y toca Publicar.", 13f, Colors.MUTED), lp(top = dp(8)))
        col.addView(pill("Ya lo publiqué ✅", filled = false, color = Colors.OK) {
            Store.update(this, p.id) { it.copy(ttDone = true) }
            Toast.makeText(this, "¡Bien! Marcado como publicado.", Toast.LENGTH_SHORT).show()
            finish()
        }, lp(top = dp(16)))
        col.addView(pill("Recordarme en 10 minutos", filled = false, color = Colors.WHITE) {
            val later = p.copy(atMillis = System.currentTimeMillis() + 10 * 60_000L)
            Scheduler.schedule(this, later)   // solo el aviso; la fecha original no cambia
            Toast.makeText(this, "Te aviso a las ${Fmt.time(later.atMillis)}", Toast.LENGTH_SHORT).show()
            finish()
        }, lp(top = dp(10)))
        col.addView(pill("Cerrar", filled = false, color = Colors.MUTED) { finish() }, lp(top = dp(10)))
        setContentView(scroll)
    }
}
