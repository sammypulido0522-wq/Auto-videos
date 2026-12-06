package com.samuel.autovideo

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Programar (o editar) un video: elegir el video, las redes, el texto y el día con hora, minutos y segundos. */
class EditorActivity : Activity() {

    companion object {
        const val EXTRA_DAY = "day"         // "2026-12-07" para abrir con ese día elegido
        private const val REQ_VIDEO = 7
    }

    private var editing: Post? = null
    private var videoUri: String = ""
    private var fileName: String = ""
    private var date: LocalDate = LocalDate.now()
    private var hour = 18
    private var minute = 0
    private var second = 0

    private lateinit var videoName: TextView
    private lateinit var thumb: ImageView
    private lateinit var cbTikTok: CheckBox
    private lateinit var cbShorts: CheckBox
    private lateinit var cbYoutube: CheckBox
    private lateinit var title: EditText
    private lateinit var caption: EditText
    private lateinit var tags: EditText
    private lateinit var dateBtn: TextView
    private lateinit var timeBtn: TextView
    private lateinit var seconds: NumberPicker
    private lateinit var summary: TextView
    private lateinit var cbHook: CheckBox
    private lateinit var cbSubs: CheckBox
    private lateinit var reviewBox: LinearLayout
    private var brand: Brand? = null
    private var info: Brain.VideoInfo? = null
    private var lastScore = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(Scheduler.EXTRA_ID, -1)
        editing = if (id >= 0) Store.get(this, id) else null
        brand = Brand.load(this)
        val z = ZoneId.systemDefault()
        editing?.let { p ->
            videoUri = p.uri
            fileName = p.fileName
            val t = java.time.Instant.ofEpochMilli(p.atMillis).atZone(z)
            date = t.toLocalDate(); hour = t.hour; minute = t.minute; second = t.second
        } ?: run {
            intent.getStringExtra(EXTRA_DAY)?.let { date = LocalDate.parse(it) }
            // Por defecto: dentro de 1 hora, redondeado
            val soon = LocalDateTime.now().plusHours(1)
            if (date == LocalDate.now()) { hour = soon.hour; date = soon.toLocalDate() }
        }
        buildUi()
    }

    private fun buildUi() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Colors.BG)
            addView(col)
            padForSystemBars(dp(18))
        }
        col.addView(label(if (editing == null) "Programar video" else "Editar video", 26f, Colors.WHITE, true))

        // 1. Video
        val c1 = card()
        c1.addView(label("1. Tu video", 16f, Colors.ACCENT, true))
        thumb = ImageView(this).apply { adjustViewBounds = true }
        c1.addView(thumb, LinearLayout.LayoutParams(dp(120), LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        videoName = label("", 14f, Colors.TEXT)
        c1.addView(videoName, lp(top = dp(6)))
        c1.addView(pill("Elegir video de la galería", filled = false) { pickVideo() }, lp(top = dp(8)))
        col.addView(c1, lp(top = dp(14)))
        showVideo()

        // 2. Redes
        val c2 = card()
        c2.addView(label("2. ¿Dónde se publica?", 16f, Colors.ACCENT, true))
        val nets = editing?.nets ?: setOf(Net.TIKTOK, Net.SHORTS)
        cbTikTok = check("TikTok · te aviso a la hora exacta y se abre listo para publicar", Net.TIKTOK in nets)
        cbShorts = check("YouTube Shorts · se programa en YouTube (sale solo)", Net.SHORTS in nets)
        cbYoutube = check("YouTube (video largo) · se programa en YouTube (sale solo)", Net.YOUTUBE in nets)
        c2.addView(cbTikTok); c2.addView(cbShorts); c2.addView(cbYoutube)
        c2.addView(label("Shorts: video vertical de hasta 3 minutos.", 12f, Colors.MUTED), lp(top = dp(4)))
        col.addView(c2, lp(top = dp(12)))

        // 3. Texto
        val c3 = card()
        c3.addView(label("3. Texto", 16f, Colors.ACCENT, true))
        title = field("Título (para YouTube, máx. 100 letras)", editing?.title ?: "", false)
        caption = field("Descripción", editing?.caption ?: "", true)
        tags = field("Hashtags, ej: #finanzas #dinero #parati", editing?.hashtags ?: "", false)
        c3.addView(title); c3.addView(caption); c3.addView(tags)
        c3.addView(pill("#️⃣  Generar hashtags automáticos", filled = false, color = Colors.ACCENT2) { genTags() }, lp(top = dp(8)))
        c3.addView(label("Tip: termina la descripción con una pregunta para que comenten.", 12f, Colors.MUTED), lp(top = dp(4)))
        col.addView(c3, lp(top = dp(12)))

        // 4. Fecha y hora
        val c4 = card()
        c4.addView(label("4. Día y hora exacta", 16f, Colors.ACCENT, true))
        dateBtn = pickerButton { pickDate() }
        timeBtn = pickerButton { pickTime() }
        c4.addView(pill("✨  Sugerir mejor hora", filled = false, color = Colors.ACCENT2) { suggestTime() }, lp(top = dp(8)))
        c4.addView(dateBtn, lp(top = dp(8)))
        c4.addView(timeBtn, lp(top = dp(8)))
        val secRow = row()
        secRow.addView(label("Segundos:", 15f, Colors.TEXT), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        seconds = NumberPicker(this).apply {
            minValue = 0; maxValue = 59; value = second
            setFormatter { String.format("%02d", it) }
            setOnValueChangedListener { _, _, v -> second = v; updateSummary() }
        }
        secRow.addView(seconds)
        c4.addView(secRow, lp(top = dp(8)))
        summary = label("", 15f, Colors.ACCENT2, true)
        c4.addView(summary, lp(top = dp(8)))
        col.addView(c4, lp(top = dp(12)))

        // 5. Revisión antes de publicar
        val c5 = card()
        c5.addView(label("5. Revisión antes de publicar", 16f, Colors.ACCENT, true))
        c5.addView(label("No predice si será viral (nadie puede): revisa lo que TikTok y YouTube dicen premiar.", 12f, Colors.MUTED))
        cbHook = check("Mi video engancha en los primeros 2 segundos (cifra, pregunta o promesa)", editing?.hook ?: false)
        cbSubs = check("Tiene subtítulos o texto en pantalla", editing?.subs ?: false)
        c5.addView(cbHook); c5.addView(cbSubs)
        reviewBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c5.addView(reviewBox, lp(top = dp(8)))
        col.addView(c5, lp(top = dp(12)))
        listOf(cbHook, cbSubs, cbTikTok, cbShorts, cbYoutube).forEach { it.setOnCheckedChangeListener { b, on ->
            if (b == cbShorts && on) cbYoutube.isChecked = false
            if (b == cbYoutube && on) cbShorts.isChecked = false
            renderReview()
        } }
        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { renderReview() }
        }
        listOf(title, caption, tags).forEach { it.addTextChangedListener(watcher) }

        col.addView(pill(if (editing == null) "Programar" else "Guardar cambios") { save() }.apply { minHeight = dp(58) }, lp(top = dp(18)))
        col.addView(pill("Cancelar", filled = false, color = Colors.MUTED) { finish() }, lp(top = dp(10)))
        setContentView(scroll)
        updateSummary()
    }

    private fun currentNets(): Set<String> {
        val nets = mutableSetOf<String>()
        if (cbTikTok.isChecked) nets += Net.TIKTOK
        if (cbShorts.isChecked) nets += Net.SHORTS
        if (cbYoutube.isChecked) nets += Net.YOUTUBE
        return nets
    }

    private fun genTags() {
        val b = brand ?: Brand.load(this)
        val list = Brain.hashtags(b, title.text.toString(), caption.text.toString())
        tags.setText(list.joinToString(" "))
        val n = Brain.NICHES[b.niche]?.name ?: "tu tema"
        Toast.makeText(this,
            if (Brand.isSet(this)) "Hashtags para $n: tema + subtema + público + tu marca (máx. 5 para TikTok)."
            else "Hashtags listos. Configura «Mi marca» para que salgan de tu tema exacto.",
            Toast.LENGTH_LONG).show()
    }

    private fun suggestTime() {
        val nets = currentNets().ifEmpty { setOf(Net.TIKTOK) }
        val b = brand ?: Brand.load(this)
        val slots = Brain.nextSlots(nets, b.audience)
        if (slots.isEmpty()) return
        val names = slots.map { (if (it.top) "⭐ " else "") + Fmt.dateTime(it.millis).replace(":00 ", " ") }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle("Mejores horas para ${Net.name(Brain.mainNet(nets))}")
            .setItems(names) { _, i ->
                val z = java.time.Instant.ofEpochMilli(slots[i].millis).atZone(ZoneId.systemDefault())
                date = z.toLocalDate(); hour = z.hour; minute = z.minute; second = 0
                seconds.value = 0
                updateSummary()
                android.app.AlertDialog.Builder(this).setTitle("¿Por qué esta hora?")
                    .setMessage(slots[i].why + "\n\nPúblico: " + Brain.audienceName(b.audience) +
                        ".\n\nSon promedios de estudios grandes: prueba y mira qué te funciona a ti.")
                    .setPositiveButton("Entendido", null).show()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun renderReview() {
        if (!::reviewBox.isInitialized) return
        val b = brand ?: Brand.load(this)
        val items = Brain.review(info, currentNets(), title.text.toString(), caption.text.toString(), tags.text.toString(),
            cbHook.isChecked, cbSubs.isChecked, atMillis(), b.audience)
        val sc = Brain.score(items)
        lastScore = sc
        reviewBox.removeAllViews()
        val color = when { sc >= 85 -> Colors.OK; sc >= 65 -> Colors.ACCENT2; sc >= 45 -> Colors.WARN; else -> Colors.DANGER }
        reviewBox.addView(label("Índice de preparación: $sc/100", 22f, color, true))
        reviewBox.addView(label(Brain.scoreLabel(sc), 14f, color))
        items.sortedBy { it.ok }.forEach {
            reviewBox.addView(label((if (it.ok) "✅ " else "⚠️ ") + it.text, 13f, if (it.ok) Colors.TEXT else Colors.WARN), lp(top = dp(6)))
        }
    }

    private fun check(text: String, on: Boolean) = CheckBox(this).apply {
        this.text = text
        setTextColor(Colors.TEXT)
        isChecked = on
    }

    private fun field(hint: String, value: String, multi: Boolean) = EditText(this).apply {
        this.hint = hint
        setText(value)
        setTextColor(Colors.TEXT)
        setHintTextColor(Colors.MUTED)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            (if (multi) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
        if (multi) minLines = 3
    }

    private fun pickerButton(onClick: () -> Unit) = label("", 18f, Colors.WHITE, true).apply {
        background = rounded(Colors.CHIP, 14, Colors.LINE)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        gravity = Gravity.CENTER_VERTICAL
        setOnClickListener { onClick() }
    }

    private fun atMillis(): Long =
        date.atTime(hour, minute, second).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun updateSummary() {
        dateBtn.text = "📅  " + Fmt.date(date)
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        timeBtn.text = String.format("🕒  %d:%02d %s", h12, minute, if (hour < 12) "a. m." else "p. m.")
        val t = atMillis()
        renderReview()
        summary.text = if (t <= System.currentTimeMillis()) "⚠️ Esa hora ya pasó. Elige una más adelante."
        else "Saldrá el ${Fmt.dateTime(t)} (${Fmt.inHowLong(t)})"
    }

    private fun pickDate() {
        DatePickerDialog(this, { _, y, m, d ->
            date = LocalDate.of(y, m + 1, d)
            updateSummary()
        }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
            datePicker.minDate = System.currentTimeMillis() - 1000
        }.show()
    }

    private fun pickTime() {
        TimePickerDialog(this, { _, h, m ->
            hour = h; minute = m
            updateSummary()
        }, hour, minute, false).show()
    }

    private fun pickVideo() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        try {
            startActivityForResult(i, REQ_VIDEO)
        } catch (e: Exception) {
            Toast.makeText(this, "No se pudo abrir la galería.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_VIDEO || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
        }
        videoUri = uri.toString()
        fileName = nameOf(uri)
        showVideo()
    }

    private fun nameOf(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) return it.getString(0) ?: "video"
            }
        } catch (e: Exception) {
        }
        return "video"
    }

    private fun showVideo() {
        if (videoUri.isEmpty()) {
            videoName.text = "Todavía no elegiste un video."
            thumb.setImageDrawable(null)
            return
        }
        videoName.text = "🎞️ $fileName"
        val uri = videoUri
        Thread {
            val b = Video.thumbnail(this, uri)
            val i = Brain.videoInfo(this, uri)
            runOnUiThread {
                thumb.setImageBitmap(b)
                info = i
                if (i != null) videoName.text = "🎞️ $fileName · ${i.durationSec} s · ${i.width}×${i.height}"
                renderReview()
            }
        }.start()
    }

    private fun save() {
        val nets = mutableSetOf<String>()
        if (cbTikTok.isChecked) nets += Net.TIKTOK
        if (cbShorts.isChecked) nets += Net.SHORTS
        if (cbYoutube.isChecked) nets += Net.YOUTUBE
        val t = atMillis()
        when {
            videoUri.isEmpty() -> return toast("Primero elige el video.")
            nets.isEmpty() -> return toast("Elige al menos una red: TikTok o YouTube.")
            t <= System.currentTimeMillis() -> return toast("Esa hora ya pasó. Elige una más adelante.")
            Net.TIKTOK in nets && Brain.countTags(tags.text.toString() + " " + caption.text.toString()) > 5 ->
                return toast("TikTok permite máximo 5 hashtags. Quita algunos.")
        }
        val old = editing
        val wantsYt = Net.SHORTS in nets || Net.YOUTUBE in nets
        if (old != null && old.ytStatus == Yts.SCHEDULED && (wantsYt) &&
            (old.atMillis != t || old.title != title.text.toString() || old.caption != caption.text.toString() || old.uri != videoUri)
        ) {
            AlertDialog.Builder(this)
                .setTitle("Ya está subido a YouTube")
                .setMessage("Este video ya quedó programado en YouTube. Los cambios de YouTube hazlos en la app YouTube Studio. " +
                    "Aquí solo se cambiará el aviso de TikTok.")
                .setPositiveButton("Entendido") { _, _ -> store(nets, t, keepYt = true) }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        store(nets, t, keepYt = false)
    }

    private fun store(nets: Set<String>, t: Long, keepYt: Boolean) {
        val old = editing
        val wantsYt = Net.SHORTS in nets || Net.YOUTUBE in nets
        val ytStatus = when {
            keepYt && old != null -> old.ytStatus
            !wantsYt -> Yts.NONE
            old != null && old.ytStatus == Yts.SCHEDULED -> Yts.SCHEDULED
            else -> Yts.PENDING
        }
        val p = Post(
            id = old?.id ?: Store.nextId(this),
            uri = videoUri, fileName = fileName,
            title = title.text.toString().trim(), caption = caption.text.toString().trim(), hashtags = tags.text.toString().trim(),
            atMillis = t, nets = nets, ytStatus = ytStatus,
            ytVideoId = if (keepYt || ytStatus == Yts.SCHEDULED) old?.ytVideoId.orEmpty() else "",
            ttDone = if (old != null && old.atMillis == t) old.ttDone else false,
            hook = cbHook.isChecked, subs = cbSubs.isChecked, score = lastScore,
            ttViews = old?.ttViews ?: -1, ytViews = old?.ytViews ?: -1,
            ytLikes = old?.ytLikes ?: -1, ytComments = old?.ytComments ?: -1
        )
        Store.upsert(this, p)
        Scheduler.schedule(this, p)
        toast("Programado: ${Fmt.dateTime(t)}")
        setResult(RESULT_OK)
        finish()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
