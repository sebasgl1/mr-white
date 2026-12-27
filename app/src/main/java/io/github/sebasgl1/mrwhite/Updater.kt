package io.github.sebasgl1.mrwhite

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

fun sha256(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { s ->
        val buf = ByteArray(1 shl 16)
        while (true) {
            val r = s.read(buf)
            if (r < 0) break
            md.update(buf, 0, r)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

/** Lo que dice update.json de la última versión publicada en GitHub (lo crea .github/scripts/make_update.py). */
data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
    val apkSha: String,
) {
    companion object {
        fun parse(json: String): UpdateInfo {
            val o = JSONObject(json)
            val apk = o.getJSONObject("apk")
            return UpdateInfo(
                versionCode = o.getLong("versionCode"),
                versionName = o.getString("versionName"),
                notes = o.optString("notes", ""),
                apkUrl = apk.getString("url"),
                apkSize = apk.getLong("size"),
                apkSha = apk.getString("sha256").lowercase(),
            )
        }
    }
}

/**
 * Actualizador: revisa la última versión en GitHub Releases, descarga la app completa (pesa poco más de 1 MB),
 * comprueba que llegó bien y abre el instalador de Android.
 * Solo usa internet cuando se toca "Buscar actualización".
 */
class Updater(private val ctx: Context) {
    companion object {
        const val INFO_URL = "https://github.com/sebasgl1/mr-white/releases/latest/download/update.json"
    }

    private val pkgInfo get() = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
    val versionCode: Long get() = PackageInfoCompat.getLongVersionCode(pkgInfo)
    val versionName: String get() = pkgInfo.versionName ?: ""

    /** Devuelve la versión nueva si hay una; null si ya está al día. */
    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        val json = stream(INFO_URL, -1, {}) { String(it.readBytes(), Charsets.UTF_8) }
        UpdateInfo.parse(json).takeIf { it.versionCode > versionCode }
    }

    /** Descarga el APK nuevo y lo deja listo y verificado. */
    suspend fun prepare(info: UpdateInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "mr-white-${info.versionName}.apk")
        out.outputStream().use { os ->
            stream(info.apkUrl, info.apkSize, onProgress) { input -> input.copyTo(os, 1 shl 16) }
        }
        check(sha256(out) == info.apkSha) { "La descarga llegó dañada. Intenta de nuevo." }
        out
    }

    /** ¿Android ya dejó que Mr. White instale actualizaciones? */
    fun canInstall(): Boolean = ctx.packageManager.canRequestPackageInstalls()

    /** Abre el ajuste de Android para permitir que Mr. White instale actualizaciones. */
    fun askInstallPermission() {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Abre el instalador de Android con el APK nuevo (Android siempre pide confirmar). */
    fun install(apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun <T> stream(url: String, expected: Long, onProgress: (Float) -> Unit, body: (InputStream) -> T): T {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MrWhite-Android")
        }
        try {
            if (c.responseCode !in 200..299) error("No se pudo descargar (código ${c.responseCode}).")
            val total = if (expected > 0) expected else c.contentLengthLong
            val counting = object : InputStream() {
                val inner = c.inputStream
                var read = 0L
                var last = -1
                override fun read(): Int = inner.read().also { if (it >= 0) tick(1) }
                override fun read(b: ByteArray, off: Int, len: Int): Int = inner.read(b, off, len).also { if (it > 0) tick(it) }
                private fun tick(n: Int) {
                    read += n
                    if (total > 0) {
                        val pct = (read * 100 / total).toInt()
                        if (pct != last) { last = pct; onProgress(read.toFloat() / total) }
                    }
                }
                override fun close() = inner.close()
            }
            return counting.use { body(it) }
        } finally {
            c.disconnect()
        }
    }
}
