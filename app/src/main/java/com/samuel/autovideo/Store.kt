package com.samuel.autovideo

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Redes donde se puede publicar. */
object Net {
    const val TIKTOK = "tt"
    const val SHORTS = "yts"
    const val YOUTUBE = "ytv"
    fun name(n: String) = when (n) {
        TIKTOK -> "TikTok"
        SHORTS -> "YouTube Shorts"
        else -> "YouTube"
    }
}

/** Estado de la subida a YouTube. */
object Yts {
    const val NONE = ""             // no va a YouTube
    const val PENDING = "pendiente" // falta subirlo
    const val UPLOADING = "subiendo"
    const val SCHEDULED = "programado"
    const val ERROR = "error"
}

/**
 * Una publicación programada.
 * atMillis: fecha y hora exacta (con segundos) en que debe salir.
 */
data class Post(
    val id: Int,
    val uri: String,
    val fileName: String,
    val title: String,
    val caption: String,
    val hashtags: String,
    val atMillis: Long,
    val nets: Set<String>,
    val ytStatus: String = Yts.NONE,
    val ytVideoId: String = "",
    val ytError: String = "",
    val ytProgress: Int = 0,
    val ttDone: Boolean = false,
    val hook: Boolean = false,       // el creador confirmó que tiene gancho en los primeros 2 s
    val subs: Boolean = false,       // tiene subtítulos o texto en pantalla
    val score: Int = -1,             // índice de preparación (0 a 100) al programarlo
    val ttViews: Long = -1,          // vistas en TikTok anotadas a mano
    val ytViews: Long = -1,
    val ytLikes: Long = -1,
    val ytComments: Long = -1
) {
    val wantsTikTok get() = Net.TIKTOK in nets
    val wantsYouTube get() = Net.SHORTS in nets || Net.YOUTUBE in nets
    val isShort get() = Net.SHORTS in nets

    /** Texto completo para pegar en TikTok: descripción + hashtags. */
    fun fullCaption(): String = listOf(caption.trim(), hashtags.trim()).filter { it.isNotEmpty() }.joinToString("\n\n")

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("uri", uri); put("fileName", fileName); put("title", title)
        put("caption", caption); put("hashtags", hashtags); put("atMillis", atMillis)
        put("nets", JSONArray(nets.toList())); put("ytStatus", ytStatus); put("ytVideoId", ytVideoId)
        put("ytError", ytError); put("ytProgress", ytProgress); put("ttDone", ttDone)
        put("hook", hook); put("subs", subs); put("score", score); put("ttViews", ttViews)
        put("ytViews", ytViews); put("ytLikes", ytLikes); put("ytComments", ytComments)
    }

    companion object {
        fun fromJson(o: JSONObject): Post {
            val n = mutableSetOf<String>()
            o.optJSONArray("nets")?.let { a -> for (i in 0 until a.length()) n.add(a.getString(i)) }
            return Post(
                id = o.getInt("id"), uri = o.optString("uri"), fileName = o.optString("fileName"),
                title = o.optString("title"), caption = o.optString("caption"), hashtags = o.optString("hashtags"),
                atMillis = o.optLong("atMillis"), nets = n, ytStatus = o.optString("ytStatus"),
                ytVideoId = o.optString("ytVideoId"), ytError = o.optString("ytError"),
                ytProgress = o.optInt("ytProgress"), ttDone = o.optBoolean("ttDone"),
                hook = o.optBoolean("hook"), subs = o.optBoolean("subs"), score = o.optInt("score", -1),
                ttViews = o.optLong("ttViews", -1), ytViews = o.optLong("ytViews", -1),
                ytLikes = o.optLong("ytLikes", -1), ytComments = o.optLong("ytComments", -1)
            )
        }
    }
}

/** Todo se guarda en el celular. Nada se manda a servidores de Auto Video. */
object Store {
    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("autovideo", Context.MODE_PRIVATE)

    fun posts(ctx: Context): List<Post> = try {
        val a = JSONArray(prefs(ctx).getString("posts", "[]"))
        (0 until a.length()).map { Post.fromJson(a.getJSONObject(it)) }.sortedBy { it.atMillis }
    } catch (e: Exception) {
        emptyList()
    }

    @Synchronized
    private fun saveAll(ctx: Context, list: List<Post>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        prefs(ctx).edit().putString("posts", a.toString()).commit()
    }

    fun get(ctx: Context, id: Int): Post? = posts(ctx).firstOrNull { it.id == id }

    @Synchronized
    fun upsert(ctx: Context, p: Post) = saveAll(ctx, posts(ctx).filter { it.id != p.id } + p)

    @Synchronized
    fun update(ctx: Context, id: Int, f: (Post) -> Post) {
        val list = posts(ctx)
        val old = list.firstOrNull { it.id == id } ?: return
        saveAll(ctx, list.filter { it.id != id } + f(old))
    }

    fun delete(ctx: Context, id: Int) = saveAll(ctx, posts(ctx).filter { it.id != id })

    fun nextId(ctx: Context): Int {
        val n = prefs(ctx).getInt("next_id", 1)
        prefs(ctx).edit().putInt("next_id", n + 1).commit()
        return n
    }

    fun str(ctx: Context, key: String): String = prefs(ctx).getString(key, "") ?: ""
    fun setStr(ctx: Context, key: String, v: String) = prefs(ctx).edit().putString(key, v).apply()

    fun postsOn(ctx: Context, day: LocalDate): List<Post> {
        val z = ZoneId.systemDefault()
        return posts(ctx).filter { Instant.ofEpochMilli(it.atMillis).atZone(z).toLocalDate() == day }
    }
}

/** Formatos de fecha y hora en español (12 horas con segundos). */
object Fmt {
    private val MONTHS = arrayOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio",
        "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val DAYS = arrayOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

    fun month(m: Int) = MONTHS[m - 1]

    fun hms(h: Int, m: Int, s: Int): String {
        val h12 = if (h % 12 == 0) 12 else h % 12
        return String.format("%d:%02d:%02d %s", h12, m, s, if (h < 12) "a. m." else "p. m.")
    }

    fun time(millis: Long): String {
        val z = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return hms(z.hour, z.minute, z.second)
    }

    fun date(d: LocalDate): String = "${DAYS[d.dayOfWeek.value - 1]} ${d.dayOfMonth} de ${MONTHS[d.monthValue - 1]}"

    fun dateTime(millis: Long): String {
        val z = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return date(z.toLocalDate()) + " · " + hms(z.hour, z.minute, z.second)
    }

    fun inHowLong(millis: Long): String {
        val secs = (millis - System.currentTimeMillis()) / 1000L
        if (secs <= 0) return "ya pasó"
        val d = secs / 86400; val h = (secs % 86400) / 3600; val m = (secs % 3600) / 60; val s = secs % 60
        return when {
            d > 0 -> "en $d d $h h"
            h > 0 -> "en $h h $m min"
            m > 0 -> "en $m min $s s"
            else -> "en $s s"
        }
    }
}

/** Perfil de la marca personal del creador (se usa para horas, hashtags y metas). */
data class Brand(
    val name: String,
    val niche: String,        // clave de Brain.NICHES
    val audience: String,     // zona horaria de la audiencia, ej. America/Bogota
    val weeklyGoal: Int,      // videos por semana
    val brandTag: String,     // ej. #sxmmfinanzas
    val pillars: String
) {
    companion object {
        fun load(ctx: Context) = Brand(
            name = Store.str(ctx, "b_name"),
            niche = Store.str(ctx, "b_niche").ifEmpty { "finanzas" },
            audience = Store.str(ctx, "b_aud").ifEmpty { "America/Bogota" },
            weeklyGoal = Store.str(ctx, "b_goal").toIntOrNull() ?: 4,
            brandTag = Store.str(ctx, "b_tag"),
            pillars = Store.str(ctx, "b_pillars")
        )

        fun isSet(ctx: Context) = Store.str(ctx, "b_name").isNotEmpty()
    }

    fun save(ctx: Context) {
        Store.setStr(ctx, "b_name", name); Store.setStr(ctx, "b_niche", niche); Store.setStr(ctx, "b_aud", audience)
        Store.setStr(ctx, "b_goal", weeklyGoal.toString()); Store.setStr(ctx, "b_tag", brandTag); Store.setStr(ctx, "b_pillars", pillars)
    }
}
