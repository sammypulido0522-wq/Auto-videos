package com.samuel.autovideo

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Toast

/** Perfil de la marca personal: nicho, audiencia, meta semanal, hashtag de marca y pilares. */
class BrandActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = Brand.load(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Colors.BG)
            addView(col)
            padForSystemBars(dp(18))
        }
        col.addView(label("Mi marca", 26f, Colors.WHITE, true))
        col.addView(label("Con esto Auto Video elige tus horas, tus hashtags y tu meta de cada semana.", 14f, Colors.MUTED))

        fun field(hint: String, v: String, multi: Boolean = false) = EditText(this).apply {
            this.hint = hint
            setText(v)
            setTextColor(Colors.TEXT)
            setHintTextColor(Colors.MUTED)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                (if (multi) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
            if (multi) minLines = 3
        }

        val c1 = card()
        c1.addView(label("Nombre de tu marca o canal", 15f, Colors.ACCENT, true))
        val name = field("Ej.: Sammy Finanzas", b.name)
        c1.addView(name)
        c1.addView(label("Hashtag de tu marca (para crear tu serie)", 15f, Colors.ACCENT, true), lp(top = dp(12)))
        val tagField = field("Ej.: #sxmmfinanzas", b.brandTag)
        c1.addView(tagField)
        col.addView(c1, lp(top = dp(14)))

        val c2 = card()
        c2.addView(label("¿De qué es tu contenido?", 15f, Colors.ACCENT, true))
        val nicheGroup = RadioGroup(this)
        val nicheKeys = Brain.NICHES.keys.toList()
        nicheKeys.forEach { k ->
            nicheGroup.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = Brain.NICHES.getValue(k).name
                setTextColor(Colors.TEXT)
                tag = k
                isChecked = k == b.niche
            })
        }
        c2.addView(nicheGroup)
        col.addView(c2, lp(top = dp(12)))

        val c3 = card()
        c3.addView(label("¿Dónde está la mayoría de tu público?", 15f, Colors.ACCENT, true))
        c3.addView(label("Las horas recomendadas se calculan en la hora de tu público.", 12f, Colors.MUTED))
        val audGroup = RadioGroup(this)
        Brain.AUDIENCES.forEach { (zone, label) ->
            audGroup.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = label
                setTextColor(Colors.TEXT)
                tag = zone
                isChecked = zone == b.audience
            })
        }
        c3.addView(audGroup)
        col.addView(c3, lp(top = dp(12)))

        val c4 = card()
        c4.addView(label("Meta: videos por semana", 15f, Colors.ACCENT, true))
        c4.addView(label("Lo más eficiente según Buffer: 3 a 5 por semana.", 12f, Colors.MUTED))
        val goal = NumberPicker(this).apply { minValue = 1; maxValue = 21; value = b.weeklyGoal }
        c4.addView(goal)
        c4.addView(label("Tus pilares de contenido (temas fijos)", 15f, Colors.ACCENT, true), lp(top = dp(12)))
        val pillars = field("Ej.: 1. Ahorro con sueldo mínimo  2. Mentalidad  3. Construyendo en público  4. Mitos del dinero", b.pillars, true)
        c4.addView(pillars)
        col.addView(c4, lp(top = dp(12)))

        col.addView(pill("Guardar") {
            val niche = nicheGroup.findViewById<RadioButton>(nicheGroup.checkedRadioButtonId)?.tag as? String ?: "otro"
            val aud = audGroup.findViewById<RadioButton>(audGroup.checkedRadioButtonId)?.tag as? String ?: "America/Bogota"
            if (name.text.isBlank()) {
                Toast.makeText(this, "Escribe el nombre de tu marca.", Toast.LENGTH_SHORT).show()
                return@pill
            }
            Brand(name.text.toString().trim(), niche, aud, goal.value, tagField.text.toString().trim(), pillars.text.toString().trim()).save(this)
            Toast.makeText(this, "Marca guardada ✅", Toast.LENGTH_SHORT).show()
            finish()
        }.apply { minHeight = dp(56) }, lp(top = dp(16)))
        col.addView(pill("Cancelar", filled = false, color = Colors.MUTED) { finish() }, lp(top = dp(10)))
        setContentView(scroll)
    }
}
