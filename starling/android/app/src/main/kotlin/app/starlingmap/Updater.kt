package app.starlingmap

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

// In-app update (R2-1). Reads app-version.json from one fixed source
// (BuildConfig.UPDATE_BASE: GitHub Releases of this repository by default,
// the family relay's /downloads/ if a build sets it), downloads the APK,
// checks its SHA-256 and that it is signed with the same key as this app,
// then hands it to the system installer, which always asks the person.
// The request carries nothing about the family: no ids, no location.
object Updater {

    data class Offer(val versionCode: Long, val versionName: String, val apk: String, val sha256: String)

    sealed interface Result {
        data object Current : Result
        data class Available(val offer: Offer) : Result
        data class Failed(val why: String) : Result
    }

    private const val MAX_JSON = 4 * 1024
    private const val MAX_APK = 200L * 1024 * 1024
    private val APK_NAME = Regex("^kidslocation-[0-9.]+-[0-9]+\\.apk$")
    private val HEX64 = Regex("^[0-9a-f]{64}$")

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Blisko")
        return c
    }

    fun installedCode(ctx: Context): Long =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode

    // Blocking: call off the main thread.
    fun check(ctx: Context, base: String = BuildConfig.UPDATE_BASE): Result = runCatching {
        if (!base.startsWith("https://")) return Result.Failed("Brak źródła aktualizacji")
        val c = open(base + "app-version.json")
        try {
            if (c.responseCode == 404) return Result.Current
            if (c.responseCode != 200) return Result.Failed("Serwer odpowiedział ${c.responseCode}")
            val text = c.inputStream.use { s ->
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(1024)
                while (buf.size() < MAX_JSON) {
                    val n = s.read(chunk)
                    if (n < 0) break
                    buf.write(chunk, 0, n)
                }
                buf.toString("UTF-8")
            }
            parse(text, installedCode(ctx))
        } finally {
            c.disconnect()
        }
    }.getOrElse { Result.Failed("Brak połączenia") }

    // Pure, for tests.
    fun parse(text: String, installed: Long): Result {
        val j = runCatching { JSONObject(text) }.getOrNull() ?: return Result.Failed("Zły plik wersji")
        val code = j.optLong("versionCode", 0)
        val apk = j.optString("apk", "")
        val sha = j.optString("sha256", "").lowercase()
        if (code <= 0) return Result.Failed("Zły plik wersji")
        if (code <= installed) return Result.Current
        if (!APK_NAME.matches(apk) || !HEX64.matches(sha)) return Result.Failed("Ta wersja nie obsługuje aktualizacji z aplikacji")
        return Result.Available(Offer(code, j.optString("versionName", code.toString()).take(32), apk, sha))
    }

    // Blocking. Returns the verified file, or throws with a message for the person.
    fun download(ctx: Context, offer: Offer, base: String = BuildConfig.UPDATE_BASE, progress: (Float) -> Unit = {}): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, offer.apk)
        val c = open(base + offer.apk)
        try {
            check(c.responseCode == 200) { "Nie udało się pobrać (${c.responseCode})" }
            val total = c.contentLengthLong.takeIf { it in 1..MAX_APK } ?: -1L
            val md = MessageDigest.getInstance("SHA-256")
            var read = 0L
            c.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        read += n
                        check(read <= MAX_APK) { "Plik jest za duży" }
                        md.update(buf, 0, n)
                        o.write(buf, 0, n)
                        if (total > 0) progress(read.toFloat() / total)
                    }
                }
            }
            val got = md.digest().joinToString("") { "%02x".format(it) }
            check(got == offer.sha256) { "Plik jest uszkodzony" }
        } catch (e: Exception) {
            out.delete()
            throw e
        } finally {
            c.disconnect()
        }
        check(sameSigner(ctx, out)) {
            out.delete()
            "Plik nie jest podpisany kluczem rodziny"
        }
        return out
    }

    // The downloaded APK must be this package, signed by the same certificate.
    fun sameSigner(ctx: Context, apk: File): Boolean {
        val pm = ctx.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val theirs = pm.getPackageArchiveInfo(apk.path, flags) ?: return false
        if (theirs.packageName != ctx.packageName) return false
        val mine = pm.getPackageInfo(ctx.packageName, flags)
        val a = theirs.signingInfo?.apkContentsSigners?.map { certSha(it.toByteArray()) }?.toSet() ?: return false
        val b = mine.signingInfo?.apkContentsSigners?.map { certSha(it.toByteArray()) }?.toSet() ?: return false
        return a.isNotEmpty() && a == b && theirs.longVersionCode > mine.longVersionCode
    }

    private fun certSha(b: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    fun canInstall(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    // Starts a PackageInstaller session; the system shows its own confirmation.
    fun install(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            apk.inputStream().use { input ->
                s.openWrite("base.apk", 0, apk.length()).use { o ->
                    input.copyTo(o)
                    s.fsync(o)
                }
            }
            val intent = Intent(ctx, UpdateReceiver::class.java)
            val pi = PendingIntent.getBroadcast(ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            s.commit(pi.intentSender)
        }
    }
}

// The installer's answer. On "needs the person" it opens the system's
// confirmation screen; everything else ends the flow.
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) != PackageInstaller.STATUS_PENDING_USER_ACTION) return
        val confirm = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        } ?: return
        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(confirm)
    }
}
