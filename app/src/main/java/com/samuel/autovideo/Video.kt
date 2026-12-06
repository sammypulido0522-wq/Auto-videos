package com.samuel.autovideo

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast

/** Ayudas para el video: miniatura, copiar texto y abrir TikTok con el video listo. */
object Video {
    val TIKTOK_PACKAGES = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")

    fun tiktokPackage(ctx: Context): String? = TIKTOK_PACKAGES.firstOrNull {
        try {
            ctx.packageManager.getPackageInfo(it, 0); true
        } catch (e: Exception) {
            false
        }
    }

    fun thumbnail(ctx: Context, uri: String): Bitmap? = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(ctx, Uri.parse(uri))
        val b = r.getFrameAtTime(1_000_000L)
        r.release()
        b
    } catch (e: Exception) {
        null
    }

    fun copy(ctx: Context, text: String) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Descripción", text))
    }

    /** Copia la descripción y abre TikTok con el video cargado. */
    fun openTikTok(act: Activity, p: Post) {
        copy(act, p.fullCaption())
        val uri = Uri.parse(p.uri)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "video/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("video", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val pkg = tiktokPackage(act)
        try {
            if (pkg != null) {
                send.setPackage(pkg)
                act.startActivity(send)
            } else {
                act.startActivity(Intent.createChooser(send, "Publicar con…"))
            }
            Toast.makeText(act, "Descripción copiada: pégala en TikTok (mantén presionado → Pegar)", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(act, "No se pudo abrir TikTok con el video. Ábrelo tú y elige el video de tu galería.", Toast.LENGTH_LONG).show()
        }
    }
}
