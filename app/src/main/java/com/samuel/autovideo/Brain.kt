package com.samuel.autovideo

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * El "cerebro" de Auto Video. Todo corre en el celular, sin servidor y sin costo:
 * mejores horas, hashtags automáticos, revisión del video y contador de la marca.
 *
 * Bases (estudios 2025-2026): Buffer (7,1 M publicaciones de TikTok y 1,8 M videos de YouTube),
 * Sprout Social (2026), Metricool (TikTok 2026, 2,3 M publicaciones) y la ayuda oficial de TikTok y YouTube.
 * Son promedios: sirven para empezar; lo que manda son los resultados de cada cuenta.
 */
object Brain {

    // ---------------------------------------------------------------- Horas

    /** Horas recomendadas por día (hora local de la AUDIENCIA). 1 = lunes … 7 = domingo. */
    private val TT = mapOf(
        1 to listOf(13, 18, 19, 20), 2 to listOf(17, 18, 19), 3 to listOf(18, 19, 20), 4 to listOf(17, 18, 19),
        5 to listOf(18, 19, 20), 6 to listOf(16, 17), 7 to listOf(9, 20)
    )
    private val SHORTS = mapOf(
        1 to listOf(18, 19, 20), 2 to listOf(18), 3 to listOf(18, 19), 4 to listOf(18),
        5 to listOf(16, 18, 19), 6 to listOf(18, 19, 20), 7 to listOf(19, 20, 21)
    )
    private val LONG = mapOf(
        1 to listOf(9), 2 to listOf(9), 3 to listOf(7), 4 to listOf(17), 5 to listOf(12), 6 to listOf(10), 7 to listOf(10)
    )

    /** Franjas más fuertes de la semana (para decir "la mejor"). */
    private fun isTop(net: String, dow: Int, h: Int) = when (net) {
        Net.TIKTOK -> (dow == 7 && h == 20) || (dow == 6 && h in 16..17) || (dow == 3 && h in 18..20)
        Net.SHORTS -> dow == 5 && h in listOf(16, 18, 19)
        else -> dow == 7 && h == 10
    }

    private fun table(net: String) = when (net) {
        Net.TIKTOK -> TT
        Net.SHORTS -> SHORTS
        else -> LONG
    }

    /** Red que manda para elegir la hora: TikTok, si no Shorts, si no YouTube largo. */
    fun mainNet(nets: Set<String>) = when {
        Net.TIKTOK in nets -> Net.TIKTOK
        Net.SHORTS in nets -> Net.SHORTS
        else -> Net.YOUTUBE
    }

    data class Slot(val millis: Long, val why: String, val top: Boolean)

    /** Próximas franjas recomendadas a partir de ahora (al menos 30 min después). */
    fun nextSlots(nets: Set<String>, audience: String, count: Int = 3): List<Slot> {
        val net = mainNet(nets)
        val zone = try { ZoneId.of(audience) } catch (e: Exception) { ZoneId.of("America/Bogota") }
        val from = ZonedDateTime.now(zone).plusMinutes(30)
        val out = mutableListOf<Slot>()
        var day = from.toLocalDate()
        for (i in 0..14) {
            val dow = day.dayOfWeek.value
            for (h in table(net)[dow].orEmpty()) {
                val t = day.atTime(h, 0).atZone(zone)
                if (t.isBefore(from)) continue
                out += Slot(t.toInstant().toEpochMilli(), why(net, dow, h), isTop(net, dow, h))
            }
            if (out.size >= count * 3) break
            day = day.plusDays(1)
        }
        // Primero las más cercanas, pero si una "mejor de la semana" está en los próximos 3 días, se sugiere.
        val soon = out.take(count)
        val top = out.firstOrNull { it.top && it.millis - System.currentTimeMillis() < 3 * 86_400_000L }
        return (if (top != null && top !in soon) listOf(top) + soon.take(count - 1) else soon)
    }

    private fun why(net: String, dow: Int, h: Int): String {
        val base = when (net) {
            Net.TIKTOK -> "TikTok: las tardes y noches (6 a 8 p. m.) son la franja fuerte según Metricool; Buffer ve el sábado como mejor día."
            Net.SHORTS -> "Shorts: las noches (6 a 11 p. m.) rinden más; las 3 mejores franjas de Buffer son el viernes 4, 6 y 7 p. m."
            else -> "YouTube largo: las mañanas dominan y el domingo 10 a. m. es la mejor hora según Buffer (publica 1-2 h antes del pico)."
        }
        return if (isTop(net, dow, h)) "⭐ Una de las mejores franjas de la semana. $base" else base
    }

    fun audienceName(zone: String) = AUDIENCES.firstOrNull { it.first == zone }?.second ?: zone

    val AUDIENCES = listOf(
        "America/Bogota" to "Colombia / Perú / Ecuador",
        "America/Mexico_City" to "México / Centroamérica",
        "America/Argentina/Buenos_Aires" to "Argentina / Chile / Uruguay",
        "America/Caracas" to "Venezuela / Rep. Dominicana",
        "America/New_York" to "Latinos en EE. UU. (Este)",
        "Europe/Madrid" to "España"
    )

    // ---------------------------------------------------------------- Hashtags

    /** Nicho: nombre, hashtags amplios, palabra -> hashtag de subtema, hashtag de audiencia. */
    class Niche(val name: String, val broad: List<String>, val sub: Map<String, String>, val audience: String)

    val NICHES = linkedMapOf(
        "finanzas" to Niche("Finanzas personales", listOf("#finanzaspersonales", "#educacionfinanciera"), mapOf(
            "ahorr" to "#ahorro", "presupuest" to "#presupuesto", "deuda" to "#deudas", "invert" to "#inversion",
            "inversion" to "#inversion", "interes compuesto" to "#interescompuesto", "tarjeta" to "#tarjetadecredito",
            "credito" to "#credito", "sueldo" to "#salario", "salario" to "#salario", "cripto" to "#criptomonedas",
            "bitcoin" to "#bitcoin", "accion" to "#bolsadevalores", "bolsa" to "#bolsadevalores", "cdt" to "#cdt",
            "emprend" to "#emprendimiento", "negocio" to "#negocios", "libertad financiera" to "#libertadfinanciera",
            "pension" to "#pension", "dinero" to "#dinero", "plata" to "#dinero", "rico" to "#mentalidadfinanciera"
        ), "#finanzasparajovenes"),
        "mentalidad" to Niche("Mentalidad y motivación", listOf("#mentalidad", "#motivacion"), mapOf(
            "disciplin" to "#disciplina", "habito" to "#habitos", "exito" to "#exito", "productiv" to "#productividad",
            "libro" to "#libros", "crec" to "#crecimientopersonal", "meta" to "#metas", "enfoque" to "#enfoque",
            "rutina" to "#rutina", "estoic" to "#estoicismo", "confianza" to "#confianza", "ansiedad" to "#saludmental"
        ), "#jovenes"),
        "fitness" to Niche("Fitness y gym", listOf("#fitness", "#gym"), mapOf(
            "dieta" to "#dieta", "proteina" to "#proteina", "rutina" to "#rutinagym", "masa" to "#ganarmasa",
            "musculo" to "#musculo", "grasa" to "#perdergrasa", "abdomen" to "#abdomen", "pierna" to "#piernas",
            "gluteo" to "#gluteos", "macro" to "#macros", "cardio" to "#cardio", "receta" to "#recetasfit", "casa" to "#entrenamientoencasa"
        ), "#gymmotivation"),
        "negocios" to Niche("Negocios y emprendimiento", listOf("#emprendimiento", "#negocios"), mapOf(
            "venta" to "#ventas", "vender" to "#ventas", "marketing" to "#marketingdigital", "redes" to "#redessociales",
            "cliente" to "#clientes", "tienda" to "#tiendaonline", "marca" to "#marcapersonal", "idea" to "#ideasdenegocio",
            "dropshipping" to "#dropshipping", "hotmart" to "#productosdigitales", "freelance" to "#freelance"
        ), "#emprendedores"),
        "educacion" to Niche("Educación / aprende algo", listOf("#aprendeentiktok", "#educacion"), mapOf(
            "ingles" to "#ingles", "matematica" to "#matematicas", "historia" to "#historia", "ciencia" to "#ciencia",
            "tecnologia" to "#tecnologia", "ia" to "#inteligenciaartificial", "dato" to "#datoscuriosos", "curios" to "#datoscuriosos"
        ), "#estudiantes"),
        "humor" to Niche("Humor y entretenimiento", listOf("#humor", "#comedia"), mapOf(
            "colegio" to "#colegio", "mama" to "#mamas", "amigo" to "#amigos", "novi" to "#parejas", "trabajo" to "#trabajo"
        ), "#risas"),
        "belleza" to Niche("Belleza y moda", listOf("#belleza", "#moda"), mapOf(
            "maquill" to "#maquillaje", "skincare" to "#skincare", "piel" to "#skincare", "pelo" to "#cabello",
            "cabello" to "#cabello", "outfit" to "#outfit", "ropa" to "#outfit", "una" to "#unas", "tenis" to "#tenis", "zapato" to "#zapatos"
        ), "#tips"),
        "cocina" to Niche("Cocina y recetas", listOf("#recetas", "#cocina"), mapOf(
            "facil" to "#recetasfaciles", "postre" to "#postres", "saludable" to "#comidasaludable", "desayuno" to "#desayuno",
            "arepa" to "#comidacolombiana", "colombian" to "#comidacolombiana", "economic" to "#recetaseconomicas"
        ), "#foodtok"),
        "gaming" to Niche("Gaming", listOf("#gaming", "#gamer"), mapOf(
            "free fire" to "#freefire", "freefire" to "#freefire", "fortnite" to "#fortnite", "minecraft" to "#minecraft",
            "roblox" to "#roblox", "fifa" to "#fc25", "clip" to "#clips", "stream" to "#streamer"
        ), "#gamers"),
        "musica" to Niche("Música", listOf("#musica", "#cover"), mapOf(
            "guitarra" to "#guitarra", "piano" to "#piano", "rap" to "#rap", "reggaeton" to "#reggaeton", "cant" to "#cantando", "beat" to "#beats"
        ), "#musicos"),
        "otro" to Niche("Otro tema", listOf("#tips", "#viral"), emptyMap(), "#latam")
    )

    private val COUNTRY_TAG = mapOf(
        "America/Bogota" to "#colombia", "America/Mexico_City" to "#mexico", "America/Argentina/Buenos_Aires" to "#argentina",
        "America/Caracas" to "#latinoamerica", "America/New_York" to "#latinos", "Europe/Madrid" to "#espana"
    )

    fun norm(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /**
     * Fórmula de 5 casillas: tema amplio + subtema (sale del texto) + audiencia/país + marca.
     * TikTok acepta máximo 5 hashtags; en YouTube se usan los mismos 3-5 al final de la descripción.
     */
    fun hashtags(b: Brand, title: String, caption: String): List<String> {
        val n = NICHES[b.niche] ?: NICHES.getValue("otro")
        val text = norm("$title $caption")
        val subs = n.sub.entries.filter { text.contains(it.key) }.map { it.value }.distinct()
        val out = mutableListOf<String>()
        out += n.broad.first()
        out += subs.take(2)
        if (subs.isEmpty()) out += n.broad.getOrNull(1) ?: n.audience
        val brand = b.brandTag.trim().let { if (it.isEmpty() || it.startsWith("#")) it else "#$it" }.replace(" ", "")
        val country = COUNTRY_TAG[b.audience]
        // Audiencia o país, y el de marca al final
        if (out.size < 4) out += n.audience
        if (out.size < 4 && country != null) out += country
        if (brand.length > 1) out += brand else if (country != null && country !in out) out += country
        return out.distinct().take(5)
    }

    fun countTags(s: String) = Regex("#[\\p{L}\\p{N}_]+").findAll(s).count()

    // ---------------------------------------------------------------- Revisión del video

    data class VideoInfo(val durationSec: Int, val width: Int, val height: Int) {
        val vertical get() = height > width
        val ratioOk get() = vertical && kotlin.math.abs(height.toFloat() / width - 16f / 9f) < 0.15f
    }

    fun videoInfo(ctx: Context, uri: String): VideoInfo? = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(ctx, Uri.parse(uri))
        val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000
        var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        r.release()
        if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
        VideoInfo(dur.toInt(), w, h)
    } catch (e: Exception) {
        null
    }

    /** Un punto de la revisión: ok, puntos ganados de los posibles y por qué. */
    data class Item(val ok: Boolean, val got: Int, val max: Int, val text: String)

    /**
     * Índice de preparación (0-100). NO predice si será viral (nadie puede):
     * revisa lo que TikTok y YouTube dicen premiar, sobre todo que la gente no deslice y vea hasta el final.
     */
    fun review(info: VideoInfo?, nets: Set<String>, title: String, caption: String, tags: String,
               hook: Boolean, subs: Boolean, atMillis: Long, audience: String): List<Item> {
        val items = mutableListOf<Item>()
        val short = Net.TIKTOK in nets || Net.SHORTS in nets
        // 1. Gancho (lo que más pesa)
        items += if (hook) Item(true, 25, 25, "Gancho en los primeros 2 segundos: es lo que decide si la gente se queda o desliza (YouTube lo mide como «vieron vs. deslizaron»).")
        else Item(false, 0, 25, "Sin gancho marcado. Empieza con una cifra, una pregunta o una promesa en el segundo 0-2 («Con \$50.000 al mes puedes…»).")
        // 2. Formato
        if (info != null && short) {
            items += if (info.ratioOk) Item(true, 15, 15, "Formato vertical 9:16 (${info.width}×${info.height}): ocupa toda la pantalla.")
            else if (info.vertical) Item(false, 8, 15, "Es vertical pero no 9:16 exacto (${info.width}×${info.height}). Lo ideal es 1080×1920.")
            else Item(false, 0, 15, "El video es horizontal (${info.width}×${info.height}). En TikTok y Shorts se ve pequeño: grábalo vertical.")
        } else if (info != null) {
            items += if (!info.vertical) Item(true, 15, 15, "Formato horizontal, correcto para YouTube largo.")
            else Item(false, 8, 15, "Video vertical en YouTube largo: si es corto, mejor publícalo como Short.")
        }
        // 3. Duración
        if (info != null) {
            val d = info.durationSec
            items += when {
                Net.SHORTS in nets && d > 180 -> Item(false, 0, 15, "Dura ${d}s: un Short puede durar máximo 3 minutos. Recórtalo o súbelo como video largo.")
                short && d in 20..75 -> Item(true, 15, 15, "Dura ${d}s: buena duración para explicar una idea y que la vean completa.")
                short && d < 20 -> Item(true, 12, 15, "Dura ${d}s: muy corto, fácil de ver completo; asegúrate de que la idea quede clara.")
                short && d in 76..180 -> Item(false, 10, 15, "Dura ${d}s: largo para video corto. Solo funciona si cada segundo mantiene la atención. (En TikTok, 1 min o más cuenta para Creator Rewards).")
                short -> Item(false, 6, 15, "Dura ${d}s: muy largo para TikTok; corta lo que no aporte.")
                else -> Item(true, 15, 15, "Dura ${d / 60} min ${d % 60} s.")
            }
            items += if (minOf(info.width, info.height) >= 720) Item(true, 5, 5, "Calidad HD (${minOf(info.width, info.height)}p).")
            else Item(false, 0, 5, "Calidad baja (${minOf(info.width, info.height)}p). Graba en 1080p si puedes.")
        } else {
            items += Item(false, 0, 15, "No pude leer el video (duración y formato).")
        }
        // 4. Subtítulos
        items += if (subs) Item(true, 10, 10, "Subtítulos o texto en pantalla: mucha gente ve sin sonido y ayudan a retener.")
        else Item(false, 0, 10, "Sin subtítulos marcados. Agrega subtítulos grandes (CapCut los hace automáticos).")
        // 5. Título / primera línea
        val t = title.trim()
        items += when {
            t.length in 20..70 -> Item(true, 10, 10, "Título claro (${t.length} letras). En YouTube que sea algo que la gente busque.")
            t.isEmpty() -> Item(false, 0, 10, "Sin título. Escribe uno buscable, ej.: «Cómo ahorrar con un sueldo mínimo en Colombia».")
            t.length < 20 -> Item(false, 5, 10, "Título muy corto: di de qué trata y para quién.")
            else -> Item(false, 6, 10, "Título largo (${t.length}): YouTube corta en 100 y la gente lee las primeras 60 letras.")
        }
        // 6. Hashtags
        val n = countTags(tags + " " + caption)
        items += when {
            n in 3..5 -> Item(true, 10, 10, "$n hashtags: bien. Sirven para clasificar el video (no lo hacen viral solos).")
            n == 0 -> Item(false, 0, 10, "Sin hashtags. Toca «Generar hashtags».")
            n > 5 && Net.TIKTOK in nets -> Item(false, 4, 10, "$n hashtags: TikTok permite máximo 5 por publicación.")
            n < 3 -> Item(false, 6, 10, "Solo $n hashtag(s). Usa entre 3 y 5.")
            else -> Item(false, 6, 10, "$n hashtags: con 3-5 de tu tema basta.")
        }
        // 7. Pregunta para comentarios
        items += if (caption.contains("?")) Item(true, 5, 5, "Termina con una pregunta: las publicaciones con preguntas reciben ~26 % más comentarios (Metricool).")
        else Item(false, 0, 5, "Agrega una pregunta al final de la descripción para que comenten.")
        // 8. Hora
        val good = isGoodHour(nets, atMillis, audience)
        items += if (good) Item(true, 5, 5, "Hora dentro de una franja recomendada.")
        else Item(false, 2, 5, "Hora fuera de las franjas recomendadas (la hora pesa menos que el contenido). Toca «Sugerir mejor hora».")
        return items
    }

    fun score(items: List<Item>): Int {
        val max = items.sumOf { it.max }
        return if (max == 0) 0 else items.sumOf { it.got } * 100 / max
    }

    fun scoreLabel(s: Int) = when {
        s >= 85 -> "Listo para publicar 🔥"
        s >= 65 -> "Bien, con detalles por mejorar"
        s >= 45 -> "Mejóralo antes de publicar"
        else -> "Le falta trabajo"
    }

    fun isGoodHour(nets: Set<String>, atMillis: Long, audience: String): Boolean {
        val zone = try { ZoneId.of(audience) } catch (e: Exception) { ZoneId.of("America/Bogota") }
        val t = Instant.ofEpochMilli(atMillis).atZone(zone)
        val hours = table(mainNet(nets))[t.dayOfWeek.value].orEmpty()
        return hours.any { kotlin.math.abs(it * 60 - (t.hour * 60 + t.minute)) <= 75 }
    }

    // ---------------------------------------------------------------- Contador

    data class Progress(
        val weekCount: Int, val goal: Int, val streak: Int, val total: Int,
        val ttDone: Int, val ytDone: Int, val ytViews: Long, val avgScore: Int, val best: Post?
    )

    fun progress(ctx: Context, b: Brand): Progress {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val posts = Store.posts(ctx)
        fun weekStart(d: LocalDate) = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val byWeek = posts.groupBy { weekStart(Instant.ofEpochMilli(it.atMillis).atZone(zone).toLocalDate()) }
        val thisWeek = weekStart(LocalDate.now())
        var streak = 0
        var w = thisWeek.minusWeeks(1)
        while ((byWeek[w]?.size ?: 0) >= b.weeklyGoal) { streak++; w = w.minusWeeks(1) }
        if ((byWeek[thisWeek]?.size ?: 0) >= b.weeklyGoal) streak++
        val past = posts.filter { it.atMillis <= now }
        val scored = posts.filter { it.score >= 0 }
        return Progress(
            weekCount = byWeek[thisWeek]?.size ?: 0, goal = b.weeklyGoal, streak = streak, total = posts.size,
            ttDone = past.count { it.wantsTikTok && it.ttDone },
            ytDone = past.count { it.wantsYouTube && it.ytStatus == Yts.SCHEDULED },
            ytViews = posts.filter { it.ytViews > 0 }.sumOf { it.ytViews },
            avgScore = if (scored.isEmpty()) -1 else scored.sumOf { it.score } / scored.size,
            best = posts.maxByOrNull { maxOf(it.ytViews, it.ttViews) }?.takeIf { maxOf(it.ytViews, it.ttViews) > 0 }
        )
    }

    /** Qué hace más probable que un video corto crezca (lo que dicen TikTok y YouTube, en orden de peso). */
    val VIRAL_TIPS = listOf(
        "1. Que lo vean completo: es la señal más fuerte (TikTok lo dice oficialmente).",
        "2. Gancho en 1-3 s: si deslizan rápido, el video se frena. En Shorts, YouTube Studio muestra «Cuántos eligieron ver».",
        "3. Compartidos, guardados y comentarios: termina con una pregunta o algo que valga la pena guardar.",
        "4. Un solo tema claro y un nicho constante: así el algoritmo aprende a quién mostrarlo.",
        "5. Duración justa: un video largo visto completo vale más que uno corto que deslizan.",
        "6. Publicar 3-5 veces por semana sube las probabilidades de un video grande (más oportunidades), aunque no sube el promedio.",
        "7. Subtítulos grandes: mucha gente ve sin sonido.",
        "8. La hora ayuda al arranque, pero pesa menos que el contenido. El número de seguidores NO es un factor directo."
    )
}
