package com.samuel.autovideo

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Pantalla principal: conexiones, calendario y videos programados. */
class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var month: YearMonth = YearMonth.now()
    private var selected: LocalDate = LocalDate.now()
    private var token: String? = null
    private var asked = false

    private lateinit var nextBox: LinearLayout
    private lateinit var connBox: LinearLayout
    private lateinit var calBox: LinearLayout
    private lateinit var dayBox: LinearLayout
    private lateinit var checksBox: LinearLayout

    private val tick = object : Runnable {
        override fun run() {
            renderNext()
            renderDay()   // para ver el avance de las subidas
            handler.postDelayed(this, 2_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notify.channels(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Colors.BG)
            addView(col)
            padForSystemBars(dp(18))
        }
        col.addView(label("AUTO VIDEO", 30f, Colors.ACCENT, true))
        col.addView(label("Programa tus videos de TikTok y YouTube al segundo.", 14f, Colors.MUTED))
        nextBox = card(); col.addView(nextBox, lp(top = dp(14)))
        connBox = card(); col.addView(connBox, lp(top = dp(12)))
        calBox = card(); col.addView(calBox, lp(top = dp(12)))
        dayBox = card(); col.addView(dayBox, lp(top = dp(12)))
        col.addView(pill("+  Programar video", color = Colors.ACCENT) { openEditor(null) }.apply { minHeight = dp(58) }, lp(top = dp(16)))
        checksBox = card(); col.addView(checksBox, lp(top = dp(16)))
        val how = card()
        how.addView(label("Cómo funciona", 16f, Colors.WHITE, true))
        how.addView(label(
            "• YouTube y Shorts: apenas programas, Auto Video sube el video a tu canal como privado con la fecha exacta, y YouTube lo publica solo a esa hora (aunque tu celular esté apagado).\n" +
                "• TikTok: TikTok no deja que otras apps publiquen solas sin su aprobación. A la hora exacta te sale un aviso a pantalla completa; tocas «Abrir TikTok» y se abre con tu video y la descripción copiada: solo pegas y publicas.\n" +
                "• Necesitas internet para subir a YouTube. Mientras sube, verás el porcentaje aquí.",
            14f, Colors.MUTED
        ), lp(top = dp(6)))
        col.addView(how, lp(top = dp(12)))
        setContentView(scroll)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() {
        super.onResume()
        Scheduler.rescheduleAll(this)
        render()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 2_000L)
        maybeUpload()
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == Yt.REQ_AUTH) Yt.onResult(this, resultCode, data)
    }

    private fun render() {
        renderNext(); renderConn(); renderCalendar(); renderDay(); renderChecks()
    }

    // ---------- Próxima publicación ----------
    private fun renderNext() {
        nextBox.removeAllViews()
        val now = System.currentTimeMillis()
        val next = Store.posts(this).firstOrNull { it.atMillis > now }
        nextBox.addView(label("Próxima publicación", 14f, Colors.MUTED, true))
        if (next == null) {
            nextBox.addView(label("Nada programado todavía.", 18f, Colors.WHITE, true), lp(top = dp(4)))
        } else {
            nextBox.addView(label(next.title.ifBlank { next.fileName }, 18f, Colors.WHITE, true), lp(top = dp(4)))
            nextBox.addView(label(Fmt.dateTime(next.atMillis), 15f, Colors.ACCENT2, true), lp(top = dp(2)))
            nextBox.addView(label(Fmt.inHowLong(next.atMillis) + " · " + next.nets.joinToString(" + ") { Net.name(it) }, 13f, Colors.MUTED))
        }
    }

    // ---------- Cuentas conectadas ----------
    private fun renderConn() {
        connBox.removeAllViews()
        connBox.addView(label("Tus cuentas", 16f, Colors.WHITE, true))
        val ch = Store.str(this, "yt_channel")
        val yt = row()
        yt.addView(label(if (ch.isEmpty()) "▶️ YouTube: no conectado" else "▶️ YouTube: $ch ✅", 15f, if (ch.isEmpty()) Colors.MUTED else Colors.TEXT),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        yt.addView(pill(if (ch.isEmpty()) "Conectar" else "Quitar", filled = ch.isEmpty(), color = Colors.YT) {
            if (ch.isEmpty()) connectYouTube() else disconnectYouTube()
        })
        connBox.addView(yt, lp(top = dp(10)))

        val pkg = Video.tiktokPackage(this)
        val user = Store.str(this, "tt_user")
        val tt = row()
        val ttText = when {
            pkg == null -> "🎵 TikTok: app no instalada"
            user.isEmpty() -> "🎵 TikTok: app instalada ✅"
            else -> "🎵 TikTok: @$user ✅"
        }
        tt.addView(label(ttText, 15f, if (pkg == null) Colors.MUTED else Colors.TEXT), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tt.addView(pill(if (pkg == null) "Instalar" else "Vincular", filled = false, color = Colors.ACCENT2) {
            if (pkg == null) open(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.zhiliaoapp.musically")))
            else linkTikTok()
        })
        connBox.addView(tt, lp(top = dp(8)))
    }

    private fun connectYouTube() {
        Yt.authorize(this) { tok, err ->
            if (tok == null) {
                AlertDialog.Builder(this).setTitle("No se pudo conectar YouTube").setMessage(err ?: "Error").setPositiveButton("Entendido", null).show()
                return@authorize
            }
            token = tok
            Thread {
                val result = try {
                    Result.success(Yt.channelName(tok))
                } catch (e: Exception) {
                    Result.failure(e)
                }
                runOnUiThread {
                    result.onSuccess {
                        Store.setStr(this, "yt_channel", it)
                        toast("YouTube conectado: $it")
                        render()
                        UploadService.start(this, tok)
                    }.onFailure {
                        AlertDialog.Builder(this).setTitle("No se pudo conectar YouTube").setMessage(it.message).setPositiveButton("Entendido", null).show()
                    }
                }
            }.start()
        }
    }

    private fun disconnectYouTube() {
        AlertDialog.Builder(this)
            .setTitle("¿Quitar YouTube?")
            .setMessage("Los videos que ya subiste siguen programados en YouTube. Los pendientes no se subirán hasta que lo conectes otra vez.")
            .setPositiveButton("Quitar") { _, _ ->
                Store.setStr(this, "yt_channel", "")
                token = null
                render()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun linkTikTok() {
        val input = EditText(this).apply {
            hint = "tu_usuario (sin @)"
            setText(Store.str(this@MainActivity, "tt_user"))
            inputType = InputType.TYPE_CLASS_TEXT
            setTextColor(Colors.TEXT)
        }
        AlertDialog.Builder(this)
            .setTitle("Vincular TikTok")
            .setMessage("Escribe tu usuario de TikTok. A la hora de cada video, Auto Video abre TikTok (con la cuenta que tengas abierta) y te deja el video listo para publicar.")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                Store.setStr(this, "tt_user", input.text.toString().trim().removePrefix("@"))
                render()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Si hay videos pendientes para YouTube, renueva el permiso en silencio y los sube. */
    private fun maybeUpload() {
        if (!Yt.isConnected(this) || UploadService.running) return
        if (Store.posts(this).none { it.ytStatus == Yts.PENDING }) return
        val t = token
        if (t != null) {
            UploadService.start(this, t)
            return
        }
        if (asked) return
        asked = true
        Yt.authorize(this) { tok, err ->
            asked = false
            if (tok != null) {
                token = tok
                UploadService.start(this, tok)
            } else if (err != null) toast(err)
        }
    }

    // ---------- Calendario ----------
    private fun renderCalendar() {
        calBox.removeAllViews()
        val head = row()
        head.addView(pill("‹", filled = false, color = Colors.WHITE) { month = month.minusMonths(1); renderCalendar() })
        head.addView(label("${Fmt.month(month.monthValue).replaceFirstChar { it.uppercase() }} ${month.year}", 18f, Colors.WHITE, true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(pill("›", filled = false, color = Colors.WHITE) { month = month.plusMonths(1); renderCalendar() })
        calBox.addView(head)

        val names = row()
        listOf("L", "M", "X", "J", "V", "S", "D").forEach {
            names.addView(label(it, 13f, Colors.MUTED, true).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        calBox.addView(names, lp(top = dp(8)))

        val z = ZoneId.systemDefault()
        val byDay = Store.posts(this).groupBy { Instant.ofEpochMilli(it.atMillis).atZone(z).toLocalDate() }
        val first = month.atDay(1)
        val offset = first.dayOfWeek.value - 1
        val days = month.lengthOfMonth()
        val today = LocalDate.now()
        var day = 1 - offset
        while (day <= days) {
            val r = row()
            for (i in 0 until 7) {
                val cell: View = if (day in 1..days) {
                    val d = month.atDay(day)
                    val posts = byDay[d].orEmpty()
                    val dots = buildString {
                        if (posts.any { it.wantsTikTok }) append("●")
                        if (posts.any { it.wantsYouTube }) append("●")
                    }
                    val isSel = d == selected
                    LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(0, dp(6), 0, dp(4))
                        background = when {
                            isSel -> rounded(Colors.ACCENT, 12)
                            d == today -> rounded(0x00000000, 12, Colors.ACCENT2)
                            else -> null
                        }
                        addView(label("${d.dayOfMonth}", 15f, if (d.isBefore(today)) Colors.MUTED else Colors.WHITE, isSel || d == today).apply { gravity = Gravity.CENTER })
                        addView(TextView(this@MainActivity).apply {
                            gravity = Gravity.CENTER
                            textSize = 9f
                            text = android.text.SpannableString(dots.ifEmpty { " " }).apply {
                                var k = 0
                                if (posts.any { it.wantsTikTok }) {
                                    setSpan(android.text.style.ForegroundColorSpan(if (isSel) Colors.WHITE else Colors.ACCENT2), k, k + 1, 0); k++
                                }
                                if (posts.any { it.wantsYouTube }) {
                                    setSpan(android.text.style.ForegroundColorSpan(if (isSel) Colors.WHITE else Colors.YT), k, k + 1, 0)
                                }
                            }
                        })
                        setOnClickListener { selected = d; renderCalendar(); renderDay() }
                    }
                } else View(this)
                r.addView(cell, LinearLayout.LayoutParams(0, dp(50), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
                day++
            }
            calBox.addView(r)
        }
        calBox.addView(label("● celeste = TikTok   ● rojo = YouTube", 12f, Colors.MUTED), lp(top = dp(6)))
    }

    // ---------- Videos del día elegido ----------
    private fun renderDay() {
        dayBox.removeAllViews()
        dayBox.addView(label(Fmt.date(selected).replaceFirstChar { it.uppercase() }, 16f, Colors.WHITE, true))
        val posts = Store.postsOn(this, selected)
        if (posts.isEmpty()) {
            dayBox.addView(label("No hay videos este día.", 14f, Colors.MUTED), lp(top = dp(6)))
            if (!selected.isBefore(LocalDate.now())) {
                dayBox.addView(pill("Programar para este día", filled = false) { openEditor(null) }, lp(top = dp(8)))
            }
            return
        }
        posts.forEach { p ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(Colors.CHIP, 14)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                setOnClickListener { postMenu(p) }
            }
            item.addView(label(Fmt.time(p.atMillis) + "  ·  " + p.title.ifBlank { p.fileName }, 15f, Colors.WHITE, true))
            if (p.wantsTikTok) {
                item.addView(label("🎵 TikTok: " + when {
                    p.ttDone -> "publicado ✅"
                    p.atMillis <= System.currentTimeMillis() -> "toca para publicar ahora"
                    else -> "aviso programado ⏰"
                }, 13f, Colors.ACCENT2), lp(top = dp(4)))
            }
            if (p.wantsYouTube) {
                val n = if (p.isShort) "Shorts" else "YouTube"
                val (txt, col) = when (p.ytStatus) {
                    Yts.PENDING -> (if (Yt.isConnected(this)) "pendiente de subir…" else "conecta YouTube para subirlo") to Colors.WARN
                    Yts.UPLOADING -> "subiendo ${p.ytProgress} %" to Colors.WARN
                    Yts.SCHEDULED -> (if (p.atMillis <= System.currentTimeMillis()) "publicado ✅" else "programado en YouTube ✅") to Colors.OK
                    Yts.ERROR -> "error: ${p.ytError} (toca para reintentar)" to Colors.DANGER
                    else -> "" to Colors.MUTED
                }
                item.addView(label("▶️ $n: $txt", 13f, col), lp(top = dp(2)))
            }
            dayBox.addView(item, lp(top = dp(8)))
        }
    }

    private fun postMenu(p: Post) {
        val opts = mutableListOf<Pair<String, () -> Unit>>()
        if (p.wantsTikTok) opts += "Publicar ahora en TikTok" to {
            startActivity(Intent(this, PublishActivity::class.java).putExtra(Scheduler.EXTRA_ID, p.id))
        }
        if (p.ytStatus == Yts.ERROR) opts += "Reintentar subida a YouTube" to {
            Store.update(this, p.id) { it.copy(ytStatus = Yts.PENDING, ytError = "") }
            token = null
            maybeUpload()
            renderDay()
        }
        if (p.ytVideoId.isNotEmpty()) opts += "Ver en YouTube" to {
            open(Intent(Intent.ACTION_VIEW, Uri.parse("https://youtu.be/${p.ytVideoId}")))
        }
        opts += "Editar" to { openEditor(p) }
        opts += "Borrar" to { confirmDelete(p) }
        AlertDialog.Builder(this)
            .setTitle(p.title.ifBlank { p.fileName })
            .setItems(opts.map { it.first }.toTypedArray()) { _, i -> opts[i].second() }
            .show()
    }

    private fun confirmDelete(p: Post) {
        AlertDialog.Builder(this)
            .setTitle("¿Borrar esta publicación?")
            .setMessage(if (p.ytStatus == Yts.SCHEDULED) "Se borra de Auto Video. El video que ya está en YouTube bórralo también desde YouTube Studio." else "Se quitará del calendario.")
            .setPositiveButton("Borrar") { _, _ ->
                Scheduler.cancel(this, p.id)
                Store.delete(this, p.id)
                render()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun openEditor(p: Post?) {
        val i = Intent(this, EditorActivity::class.java)
        if (p != null) i.putExtra(Scheduler.EXTRA_ID, p.id)
        else i.putExtra(EditorActivity.EXTRA_DAY, (if (selected.isBefore(LocalDate.now())) LocalDate.now() else selected).toString())
        startActivity(i)
    }

    // ---------- Permisos necesarios ----------
    private fun renderChecks() {
        checksBox.removeAllViews()
        checksBox.addView(label("Para que los avisos lleguen a tiempo", 16f, Colors.WHITE, true))
        val nm = getSystemService(NotificationManager::class.java)
        val notifOk = nm.areNotificationsEnabled()
        val fullOk = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
        val batteryOk = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        addCheck(notifOk, "Notificaciones", "Abrir") {
            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
        addCheck(fullOk, "Aviso a pantalla completa", "Permitir") {
            if (Build.VERSION.SDK_INT >= 34) open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
        }
        addCheck(batteryOk, "Batería sin restricciones", "Permitir") {
            open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
    }

    private fun addCheck(ok: Boolean, text: String, action: String, fix: () -> Unit) {
        val r = row()
        r.addView(label((if (ok) "✅ " else "⚠️ ") + text, 15f, if (ok) Colors.TEXT else Colors.WARN),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (!ok) r.addView(pill(action, filled = false) { fix() })
        checksBox.addView(r, lp(top = dp(8)))
    }

    private fun open(i: Intent) {
        try {
            startActivity(i)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (x: Exception) {
            }
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
