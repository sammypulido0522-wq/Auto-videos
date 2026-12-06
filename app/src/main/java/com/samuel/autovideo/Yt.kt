package com.samuel.autovideo

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * YouTube: permiso con la cuenta de Google y subida del video con fecha de publicación.
 * El video sube como "privado" con publishAt: YouTube lo vuelve público solo a la hora exacta.
 */
object Yt {
    private const val SCOPE_UPLOAD = "https://www.googleapis.com/auth/youtube.upload"
    private const val SCOPE_READ = "https://www.googleapis.com/auth/youtube.readonly"
    const val REQ_AUTH = 501

    private var pending: ((String?, String?) -> Unit)? = null

    fun isConnected(ctx: Context) = Store.str(ctx, "yt_channel").isNotEmpty()

    /** Pide (o renueva en silencio) el permiso de YouTube. onDone(token, error). */
    fun authorize(act: Activity, onDone: (String?, String?) -> Unit) {
        val req = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SCOPE_UPLOAD), Scope(SCOPE_READ)))
            .build()
        Identity.getAuthorizationClient(act).authorize(req)
            .addOnSuccessListener { r ->
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) {
                    pending = onDone
                    try {
                        act.startIntentSenderForResult(pi.intentSender, REQ_AUTH, null, 0, 0, 0)
                    } catch (e: Exception) {
                        pending = null
                        onDone(null, "No se pudo abrir el inicio de sesión de Google.")
                    }
                } else {
                    onDone(r.accessToken, if (r.accessToken == null) "Google no entregó el permiso." else null)
                }
            }
            .addOnFailureListener { e -> onDone(null, explain(e.message)) }
    }

    /** Llamar desde onActivityResult cuando requestCode == REQ_AUTH. */
    fun onResult(act: Activity, resultCode: Int, data: Intent?) {
        val cb = pending ?: return
        pending = null
        // Aunque Google devuelva "cancelado", a veces trae dentro el error real: se lee siempre.
        if (data != null) {
            try {
                val r = Identity.getAuthorizationClient(act).getAuthorizationResultFromIntent(data)
                if (r.accessToken != null) {
                    cb(r.accessToken, null)
                    return
                }
            } catch (e: ApiException) {
                cb(null, explainCode(e.statusCode, e.message))
                return
            } catch (e: Exception) {
                cb(null, explain(e.message))
                return
            }
        }
        cb(null, if (resultCode == Activity.RESULT_OK) "Google no entregó el permiso." else NOT_CONFIGURED)
    }

    const val NOT_CONFIGURED =
        "Google cerró sin dar el permiso. Casi siempre pasa por una de estas 3 cosas:\n\n" +
            "1. Falta el cliente Android en Google Cloud (paquete com.samuel.autovideo y la huella SHA-1 de la app).\n" +
            "2. La app está en modo «Prueba» y tu Gmail no está en «Usuarios de prueba». Para que cualquier cliente pueda conectarse, pon la app en «Producción».\n" +
            "3. No habilitaste «YouTube Data API v3» en ese proyecto.\n\n" +
            "Toca «Guía de Google Cloud» en la app para ver los pasos."

    private fun explainCode(code: Int, msg: String?): String = when (code) {
        10 -> "Error de configuración (10): el cliente Android de Google Cloud no coincide. Revisa que el paquete sea com.samuel.autovideo y la SHA-1 sea la de la guía."
        12501, 16 -> NOT_CONFIGURED
        7 -> "Sin internet. Revisa tu conexión."
        else -> "Error de Google ($code): ${msg.orEmpty()}"
    }

    /** Vistas, likes y comentarios de los videos subidos (cuesta 1 unidad de cuota por cada 50 videos). */
    fun stats(token: String, ids: List<String>): Map<String, Triple<Long, Long, Long>> {
        val out = HashMap<String, Triple<Long, Long, Long>>()
        ids.chunked(50).forEach { chunk ->
            val c = URL("https://www.googleapis.com/youtube/v3/videos?part=statistics&id=" + chunk.joinToString(","))
                .openConnection() as HttpURLConnection
            c.setRequestProperty("Authorization", "Bearer $token")
            c.connectTimeout = 20_000
            c.readTimeout = 20_000
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) throw IOException(apiError(code, body))
            val items = JSONObject(body).optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val it = items.getJSONObject(i)
                val st = it.optJSONObject("statistics") ?: continue
                out[it.getString("id")] = Triple(st.optLong("viewCount"), st.optLong("likeCount"), st.optLong("commentCount"))
            }
        }
        return out
    }

    private fun explain(msg: String?): String {
        val m = msg.orEmpty()
        return when {
            m.contains("10:") || m.contains("DEVELOPER_ERROR") ->
                "Falta configurar Google Cloud (ID de cliente Android con el SHA-1 de la app). Mira la guía."
            m.contains("16:") || m.contains("12501") -> NOT_CONFIGURED
            m.contains("7:") -> "Sin internet. Revisa tu conexión."
            else -> "Error de Google: $m"
        }
    }

    /** Nombre del canal conectado (se llama en un hilo aparte). */
    fun channelName(token: String): String {
        val c = URL("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true").openConnection() as HttpURLConnection
        c.setRequestProperty("Authorization", "Bearer $token")
        c.connectTimeout = 20_000
        c.readTimeout = 20_000
        val code = c.responseCode
        val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) throw IOException(apiError(code, body))
        val items = JSONObject(body).optJSONArray("items")
        if (items == null || items.length() == 0) throw IOException("Esa cuenta de Google no tiene canal de YouTube. Crea tu canal primero.")
        return items.getJSONObject(0).getJSONObject("snippet").optString("title", "Mi canal")
    }

    fun apiError(code: Int, body: String): String {
        val msg = try {
            val e = JSONObject(body).getJSONObject("error")
            val reason = e.optJSONArray("errors")?.optJSONObject(0)?.optString("reason").orEmpty()
            when (reason) {
                "quotaExceeded" -> "Se acabó la cuota diaria de YouTube de tu proyecto de Google. Intenta mañana."
                "uploadLimitExceeded" -> "YouTube dice que llegaste al límite de subidas de hoy."
                "youtubeSignupRequired" -> "Esa cuenta no tiene canal de YouTube."
                else -> e.optString("message", body.take(200))
            }
        } catch (x: Exception) {
            body.take(200)
        }
        return when (code) {
            401 -> "El permiso de YouTube venció. Abre Auto Video para renovarlo."
            else -> "YouTube ($code): $msg"
        }
    }

    private fun fileSize(ctx: Context, uri: Uri): Long {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) return c.getLong(0)
        }
        ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { return it.length }
        return -1
    }

    /** Sube el video. Devuelve el ID del video en YouTube. */
    fun upload(ctx: Context, p: Post, token: String, progress: (Int) -> Unit): String {
        val uri = Uri.parse(p.uri)
        val size = fileSize(ctx, uri)
        if (size <= 0) throw IOException("No se pudo leer el video. ¿Lo borraste o lo moviste?")

        var title = p.title.ifBlank { p.fileName.substringBeforeLast('.') }.trim()
        if (p.isShort && !title.contains("#shorts", ignoreCase = true)) title = "$title #Shorts"
        if (title.length > 100) title = title.take(100)
        val tags = JSONArray()
        Regex("#?([\\p{L}\\p{N}_]+)").findAll(p.hashtags).forEach { tags.put(it.groupValues[1]) }
        val now = System.currentTimeMillis()
        val status = JSONObject().put("selfDeclaredMadeForKids", false)
        if (p.atMillis > now + 60_000L) {
            status.put("privacyStatus", "private")
            status.put("publishAt", DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(p.atMillis)))
        } else {
            status.put("privacyStatus", "public")   // la hora ya pasó: se publica de una vez
        }
        val meta = JSONObject()
            .put("snippet", JSONObject()
                .put("title", title)
                .put("description", p.fullCaption().take(4900))
                .put("tags", tags)
                .put("categoryId", "22"))
            .put("status", status)

        // 1) Abrir la subida reanudable
        val start = URL("https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
            .openConnection() as HttpURLConnection
        start.requestMethod = "POST"
        start.doOutput = true
        start.connectTimeout = 30_000
        start.readTimeout = 60_000
        start.setRequestProperty("Authorization", "Bearer $token")
        start.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        start.setRequestProperty("X-Upload-Content-Type", "video/*")
        start.setRequestProperty("X-Upload-Content-Length", size.toString())
        start.outputStream.use { it.write(meta.toString().toByteArray()) }
        val sc = start.responseCode
        if (sc !in 200..299) throw IOException(apiError(sc, start.errorStream?.bufferedReader()?.readText().orEmpty()))
        val location = start.getHeaderField("Location") ?: throw IOException("YouTube no devolvió la dirección de subida.")

        // 2) Enviar el archivo
        val put = URL(location).openConnection() as HttpURLConnection
        put.requestMethod = "PUT"
        put.doOutput = true
        put.connectTimeout = 30_000
        put.readTimeout = 120_000
        put.setFixedLengthStreamingMode(size)
        put.setRequestProperty("Authorization", "Bearer $token")
        put.setRequestProperty("Content-Type", "video/*")
        val input = ctx.contentResolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el video.")
        input.use { inp ->
            put.outputStream.use { out ->
                val buf = ByteArray(256 * 1024)
                var sent = 0L
                var last = -1
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    sent += n
                    val pct = (sent * 100 / size).toInt()
                    if (pct != last) {
                        last = pct
                        progress(pct)
                    }
                }
            }
        }
        val pc = put.responseCode
        val body = (if (pc in 200..299) put.inputStream else put.errorStream)?.bufferedReader()?.readText().orEmpty()
        if (pc !in 200..299) throw IOException(apiError(pc, body))
        return JSONObject(body).getString("id")
    }
}
