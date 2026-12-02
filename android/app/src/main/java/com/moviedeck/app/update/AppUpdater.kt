package com.moviedeck.app.update

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.moviedeck.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Remote app updates via GitHub Releases.
 *
 * Configure the repository in app/build.gradle.kts:
 *   buildConfigField("String", "GITHUB_RELEASES_URL", "https://api.github.com/repos/<owner>/<repo>/releases/latest")
 *
 * Publish a new APK by creating a GitHub release whose tag is the version
 * (e.g. "v1.1.0") and whose assets include the .apk file.
 */
class AppUpdater(private val context: Context) {

    sealed class Status {
        data object Idle : Status()
        data object Checking : Status()
        data object UpToDate : Status()
        data class Available(
            val version: String,
            val downloadUrl: String,
            val sizeBytes: Long,
            val notes: String
        ) : Status()

        data class Downloading(val progress: Int) : Status()
        data class ReadyToInstall(val version: String) : Status()
        data class Error(val message: String) : Status()
    }

    var status by mutableStateOf<Status>(Status.Idle)
        private set

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Silent check on app launch (does not report UpToDate to the user). */
    suspend fun checkSilently(): Boolean = withContext(Dispatchers.IO) {
        val result = runCatching { fetchLatestRelease() }.getOrNull()
        val available = result != null && isNewer(result.tag, BuildConfig.VERSION_NAME)
        if (available && result != null) {
            status = Status.Available(result.tag, result.apkUrl, result.sizeBytes, result.notes)
        }
        available
    }

    fun checkForUpdates() {
        if (status is Status.Checking || status is Status.Downloading) return
        status = Status.Checking
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val (tag, url, size, notes) = fetchLatestRelease()
                if (isNewer(tag, BuildConfig.VERSION_NAME)) {
                    status = Status.Available(tag, url, size, notes)
                } else {
                    status = Status.UpToDate
                }
            } catch (e: Exception) {
                status = Status.Error(e.message ?: "Could not reach GitHub.")
            }
        }
    }

    fun downloadUpdate() {
        val current = status as? Status.Available ?: return
        status = Status.Downloading(0)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                val target = File(dir, "moviedeck-update.apk")
                val req = Request.Builder()
                    .url(current.downloadUrl)
                    .header("User-Agent", USER_AGENT)
                    .build()
                downloadClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw java.io.IOException("Download failed: HTTP ${resp.code}")
                    val body = resp.body ?: throw java.io.IOException("Empty download response.")
                    val total = body.contentLength().takeIf { it > 0 } ?: current.sizeBytes
                    body.byteStream().use { input ->
                        target.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var read: Int
                            var written = 0L
                            var lastPct = -1
                            while (input.read(buffer).also { read = it } != -1) {
                                output.write(buffer, 0, read)
                                written += read
                                if (total > 0) {
                                    val pct = ((written * 100) / total).toInt()
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        status = Status.Downloading(pct)
                                    }
                                }
                            }
                        }
                    }
                }
                status = Status.ReadyToInstall(current.version)
            } catch (e: Exception) {
                status = Status.Error(e.message ?: "Download failed.")
            }
        }
    }

    fun installUpdate() {
        val current = status as? Status.ReadyToInstall ?: return
        val file = File(context.cacheDir, "updates/moviedeck-update.apk")
        if (!file.exists()) {
            status = Status.Error("Downloaded update file is missing. Please download again.")
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            status = Status.Error("Could not open the installer. Allow installs from this app in Android settings.")
        }
    }

    fun reset() {
        if (status is Status.Downloading) return
        status = Status.Idle
    }

    private fun fetchLatestRelease(): TupleRelease {
        val url = BuildConfig.GITHUB_RELEASES_URL.trim()
        if (url.isBlank()) throw java.io.IOException("Update source is not configured.")
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/vnd.github+json")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 404) throw java.io.IOException("No releases published yet.")
            if (!resp.isSuccessful) throw java.io.IOException("GitHub returned HTTP ${resp.code}")
            val body = resp.body?.string().orEmpty()
            val json = JSONObject(body)
            val tag = json.optString("tag_name").ifBlank {
                json.optString("name")
            }
            val notes = json.optString("body", "").take(600)
            val assets = json.optJSONArray("assets")
            var apkUrl: String? = null
            var apkSize = 0L
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = a.optString("browser_download_url")
                        apkSize = a.optLong("size", 0L)
                        break
                    }
                }
            }
            if (apkUrl.isNullOrBlank()) {
                // Fall back to the zipball-style APK attached to the release body via "browser_download_url"
                throw java.io.IOException("No .apk asset attached to the latest release.")
            }
            return TupleRelease(tag, apkUrl, apkSize, notes)
        }
    }

    private data class TupleRelease(
        val tag: String,
        val apkUrl: String,
        val sizeBytes: Long,
        val notes: String
    )

    companion object {
        const val USER_AGENT = "MovieDeckApp/1.0 (Android; Update)"

        /** Compares dotted version strings such as "1.2.10" or "v1.2.10". */
        fun isNewer(candidate: String, current: String): Boolean {
            fun normalize(v: String) = v.trim().removePrefix("v").removePrefix("V")
            fun parts(v: String): List<Int> = normalize(v)
                .split('.')
                .map { it.takeWhile { c -> c.isDigit() }.ifBlank { "0" }.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            val len = maxOf(a.size, b.size)
            for (i in 0 until len) {
                val ai = a.getOrElse(i) { 0 }
                val bi = b.getOrElse(i) { 0 }
                if (ai != bi) return ai > bi
            }
            return false
        }
    }
}
