package dev.omalauncher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import dev.omalauncher.net.httpGet
import dev.omalauncher.net.openHttp
import dev.omalauncher.system.installerOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.security.MessageDigest
import java.util.Locale

class LauncherUpdates(
    context: Context,
) {
    data class Release(
        val version: String,
        val pageUrl: String,
        val apkUrl: String?,
        val apkSize: Long?,
        val apkSha256: String?,
    )

    private val context = context.applicationContext
    private val fromFdroid = installerOf(context) in FDROID_CLIENTS
    private val scope = MainScope()
    private var checkedAt = 0L

    internal var originalRelease by mutableStateOf<Release?>(null)
        private set

    internal var forkRelease by mutableStateOf<Release?>(null)
        private set

    var available by mutableStateOf(false)
        private set

    var checking by mutableStateOf(false)
        private set

    var failed by mutableStateOf(false)
        private set

    internal var downloading by mutableStateOf(false)
        private set

    internal var downloadProgress by mutableStateOf<Int?>(null)
        private set

    internal var installPermissionNeeded by mutableStateOf(false)
        private set

    internal var downloadFailed by mutableStateOf(false)
        private set

    val version: String? get() = forkRelease?.version
    val sectionVisible: Boolean get() = !fromFdroid
    internal val forkUpdateHasNoApk: Boolean
        get() = forkRelease?.let { compareVersions(it.version, BuildConfig.VERSION_NAME) > 0 && it.apkUrl == null } == true

    fun check(force: Boolean = false) {
        if (fromFdroid || checking) return
        if (!force && System.currentTimeMillis() - checkedAt < CHECK_EVERY) return
        checking = true
        failed = false
        downloadFailed = false
        scope.launch {
            val (original, fork) =
                withContext(Dispatchers.IO) {
                    runCatching { latestRelease(String(httpGet(ORIGINAL_RELEASES))) } to
                        runCatching { latestRelease(String(httpGet(FORK_RELEASES))) }
                }
            original.fold(
                onSuccess = { originalRelease = it },
                onFailure = { Log.w(TAG, "checking the original project's releases failed", it) },
            )
            fork.fold(
                onSuccess = { forkRelease = it },
                onFailure = { Log.w(TAG, "checking the fork's releases failed", it) },
            )
            failed = original.isFailure || fork.isFailure
            available = forkRelease?.let { it.apkUrl != null && compareVersions(it.version, BuildConfig.VERSION_NAME) > 0 } == true
            checkedAt = System.currentTimeMillis()
            checking = false
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun onResult(resultCode: Int) {}

    fun startUpdate() {
        val release = forkRelease ?: return
        if (!available || downloading) return
        if (!context.packageManager.canRequestPackageInstalls()) {
            installPermissionNeeded = true
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure {
                failed = true
                Log.w(TAG, "couldn't open Android's install permission settings", it)
            }
            return
        }
        installPermissionNeeded = false
        failed = false
        downloadFailed = false
        downloading = true
        downloadProgress = 0
        scope.launch {
            try {
                val apk = download(release)
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", apk)
                val intent =
                    Intent(Intent.ACTION_INSTALL_PACKAGE)
                        .setDataAndType(uri, APK_MIME)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            } catch (e: Exception) {
                failed = true
                downloadFailed = true
                Log.w(TAG, "downloading or opening the fork's APK failed", e)
            } finally {
                downloading = false
                downloadProgress = null
            }
        }
    }

    private suspend fun download(release: Release): File =
        withContext(Dispatchers.IO) {
            val url = release.apkUrl ?: throw IOException("the release has no APK")
            val targetDirectory = File(context.cacheDir, UPDATE_DIRECTORY)
            if (!targetDirectory.exists() && !targetDirectory.mkdirs()) throw IOException("couldn't create the APK cache")
            val name = "omalauncher-${release.version}.apk"
            val target = File(targetDirectory, name)
            val partial = File(targetDirectory, "$name.part")
            partial.delete()
            val connection = openHttp(url, readTimeout = DOWNLOAD_READ_TIMEOUT)
            connection.instanceFollowRedirects = true
            connection.useCaches = false
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
                val responseSize = connection.contentLengthLong.takeIf { it > 0 } ?: release.apkSize ?: -1L
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(partial).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var reported = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            downloaded += count
                            if (downloaded - reported >= PROGRESS_STEP || downloaded == responseSize) {
                                reported = downloaded
                                val progress = if (responseSize > 0) ((downloaded * 100) / responseSize).toInt().coerceIn(0, 99) else 0
                                withContext(Dispatchers.Main) { downloadProgress = progress }
                            }
                        }
                    }
                }
                if (release.apkSize != null && downloaded != release.apkSize) throw IOException("APK size doesn't match GitHub's metadata")
                val actualDigest = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
                if (release.apkSha256 != null && actualDigest != release.apkSha256) throw IOException("APK SHA-256 doesn't match GitHub's metadata")
                if (target.exists() && !target.delete()) throw IOException("couldn't replace the cached APK")
                if (!partial.renameTo(target)) throw IOException("couldn't finish the APK download")
                target
            } catch (e: Exception) {
                partial.delete()
                throw e
            } finally {
                connection.disconnect()
            }
        }

    internal companion object {
        const val TAG = "LauncherUpdates"
        const val ORIGINAL_RELEASES = "https://api.github.com/repos/SimonSchubert/omalauncher/releases?per_page=20"
        const val FORK_RELEASES = "https://api.github.com/repos/vladyslavbokovnia/omalauncher/releases?per_page=20"
        const val CHECK_EVERY = 60 * 60_000L
        const val APK_MIME = "application/vnd.android.package-archive"
        const val UPDATE_DIRECTORY = "app-updates"
        const val DOWNLOAD_READ_TIMEOUT = 60_000
        const val BUFFER_SIZE = 64 * 1024
        const val PROGRESS_STEP = 1024 * 1024L

        val FDROID_CLIENTS = setOf("org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify", "com.machiav3lli.fdroid")
        private val TAG_VERSION = Regex("""v(\d+(?:\.\d+)*)""")
        private val SHA_256 = Regex("""[0-9a-f]{64}""")

        fun latestRelease(json: String): Release? {
            val releases = JSONArray(json)
            return (0 until releases.length())
                .mapNotNull { index ->
                    val release = releases.getJSONObject(index)
                    if (release.optBoolean("draft") || release.optBoolean("prerelease")) return@mapNotNull null
                    val version = TAG_VERSION.matchEntire(release.optString("tag_name"))?.groupValues?.get(1) ?: return@mapNotNull null
                    val pageUrl = release.optString("html_url")
                    val assets = release.optJSONArray("assets") ?: JSONArray()
                    val apk =
                        (0 until assets.length())
                            .map(assets::getJSONObject)
                            .firstOrNull { it.optString("name") == "omalauncher-$version.apk" }
                    val url = apk?.optString("browser_download_url")?.takeIf { it.startsWith("https://github.com/") }
                    val digest = apk?.optString("digest")?.removePrefix("sha256:")?.lowercase(Locale.ROOT)?.takeIf(SHA_256::matches)
                    val size = apk?.optLong("size", -1L)?.takeIf { it > 0 }
                    Release(version, pageUrl, url, size, digest)
                }.maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
        }

        fun newerRelease(
            json: String,
            current: String,
        ): Pair<String, String>? =
            latestRelease(json)
                ?.takeIf { compareVersions(it.version, current) > 0 }
                ?.let { it.version to it.pageUrl }

        fun compareVersions(
            a: String,
            b: String,
        ): Int {
            val x = a.split('.').map { it.toIntOrNull() ?: 0 }
            val y = b.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) {
                val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
                if (c != 0) return c
            }
            return 0
        }
    }
}
