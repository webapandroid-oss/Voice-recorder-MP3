package com.android.abdullah.voicerecorder.mp3.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.util.Xml
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.text.HtmlCompat
import com.android.abdullah.voicerecorder.mp3.model.ApkVariant
import com.android.abdullah.voicerecorder.mp3.model.GitHubReleaseInfo
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Locale

data class InstalledVersionInfo(
    val versionName: String,
    val versionCode: Long
)

sealed interface ReleaseCheckResult {
    data class UpdateAvailable(val release: GitHubReleaseInfo) : ReleaseCheckResult
    data class UpToDate(val latestVersion: String?) : ReleaseCheckResult
}

data class AtomReleaseEntry(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val updatedAt: String,
    val htmlUrl: String
)

data class ParsedApkAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

class GitHubUpdateRepository(private val context: Context) {

    private val cachePrefs by lazy {
        context.getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var trackedSessionId: Int? = null

    @Volatile
    private var isPostCommitPhase = false

    @Volatile
    private var hasInstallExecutionStarted = false

    @Volatile
    private var isSessionCallbackRegistered = false

    private val sessionCallback = object : PackageInstaller.SessionCallback() {
        override fun onCreated(sessionId: Int) {}

        override fun onBadgingChanged(sessionId: Int) {}

        override fun onActiveChanged(sessionId: Int, active: Boolean) {
            if (sessionId == trackedSessionId && isPostCommitPhase && active) {
                hasInstallExecutionStarted = true
            }
        }

        override fun onProgressChanged(sessionId: Int, progress: Float) {
            if (sessionId == trackedSessionId && isPostCommitPhase && progress > 0f) {
                hasInstallExecutionStarted = true
            }
        }

        override fun onFinished(sessionId: Int, success: Boolean) {
            if (sessionId == trackedSessionId) {
                isPostCommitPhase = false
                hasInstallExecutionStarted = false
                trackedSessionId = null
                if (!success) {
                    InstallSessionEventBus.emit(InstallSessionEvent.SessionFinishedFailed(sessionId))
                }
            }
        }
    }

    fun registerInstallSessionCallback() {
        if (isSessionCallbackRegistered) return
        synchronized(this) {
            if (isSessionCallbackRegistered) return
            runCatching {
                context.packageManager.packageInstaller.registerSessionCallback(
                    sessionCallback,
                    Handler(Looper.getMainLooper())
                )
                isSessionCallbackRegistered = true
            }
        }
    }

    fun unregisterInstallSessionCallback() {
        if (!isSessionCallbackRegistered) return
        synchronized(this) {
            if (!isSessionCallbackRegistered) return
            runCatching {
                context.packageManager.packageInstaller.unregisterSessionCallback(sessionCallback)
            }
            isSessionCallbackRegistered = false
        }
    }

    fun clearTrackedInstallSession() {
        trackedSessionId = null
        isPostCommitPhase = false
        hasInstallExecutionStarted = false
    }

    fun isInstallSessionInProgress(sessionId: Int? = null): Boolean {
        val targetId = sessionId ?: trackedSessionId ?: return false
        val info = runCatching {
            context.packageManager.packageInstaller.mySessions.firstOrNull { it.sessionId == targetId }
        }.getOrNull() ?: return false
        return info.isActive || hasInstallExecutionStarted
    }

    fun getInstalledVersion(): InstalledVersionInfo {
        return try {
            val pkgInfo = getPackageInfoCompat(context.packageName, 0)
            InstalledVersionInfo(
                versionName = pkgInfo?.versionName ?: "2.0.3",
                versionCode = pkgInfo?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 17L
            )
        } catch (_: Exception) {
            InstalledVersionInfo(versionName = "2.0.3", versionCode = 17L)
        }
    }

    fun getInstalledApkVariant(): ApkVariant {
        val assetMarker = runCatching {
            context.assets.open(APK_VARIANT_ASSET).bufferedReader().use { it.readText().trim() }
        }.getOrNull()

        val bundledAbis = readApkBundledAbis(context.applicationInfo?.sourceDir)
        val is64BitProcess = runCatching { Process.is64Bit() }.getOrElse {
            defaultProcessVariant() == ApkVariant.BIT_64
        }
        return resolveApkVariant(
            assetMarker = assetMarker,
            bundledAbis = bundledAbis,
            processIs64Bit = is64BitProcess
        )
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildInstallApkIntent(apkFile: File): Intent {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
        }
    }

    suspend fun installApkViaPackageInstaller(apkFile: File): Int = withContext(Dispatchers.IO) {
        registerInstallSessionCallback()
        clearTrackedInstallSession()

        val packageInstaller = context.packageManager.packageInstaller
        runCatching {
            packageInstaller.mySessions.forEach { info ->
                runCatching { packageInstaller.abandonSession(info.sessionId) }
            }
        }

        val apkSize = apkFile.length()
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apkSize)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setInstallReason(PackageManager.INSTALL_REASON_USER)
            }
        }

        val sessionId = packageInstaller.createSession(params)
        var session: PackageInstaller.Session? = null
        try {
            session = packageInstaller.openSession(sessionId)
            session.openWrite("voice-recorder-update.apk", 0, apkSize).use { out ->
                apkFile.inputStream().use { input ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                    }
                }
                session.fsync(out)
            }

            val callbackIntent = Intent(context, ApkInstallReceiver::class.java)
            val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                sessionId,
                callbackIntent,
                pendingFlags
            )
            trackedSessionId = sessionId
            hasInstallExecutionStarted = false
            isPostCommitPhase = true
            session.commit(pendingIntent.intentSender)
            sessionId
        } catch (t: Throwable) {
            clearTrackedInstallSession()
            runCatching { session?.abandon() }
            runCatching { packageInstaller.abandonSession(sessionId) }
            throw t
        } finally {
            runCatching { session?.close() }
        }
    }

    fun findValidDownloadedApk(release: GitHubReleaseInfo): File? {
        val updatesDir = File(context.filesDir, UPDATES_DIR_NAME)
        if (!updatesDir.exists()) return null

        val targetFile = File(updatesDir, resolveApkFileName(release))
        if (!targetFile.isFile || targetFile.length() <= 0L) return null

        if (release.apkSizeBytes > 0L && targetFile.length() != release.apkSizeBytes) {
            return null
        }
        if (!hasMatchingSha256(targetFile, release.apkSha256)) {
            return null
        }

        return if (isValidUpdateApk(targetFile)) targetFile else null
    }

    fun isValidUpdateApk(apkFile: File): Boolean {
        if (!apkFile.isFile || apkFile.length() <= 0L) return false
        val archiveInfo = getPackageArchiveInfoCompat(apkFile.absolutePath, 0) ?: return false
        if (archiveInfo.packageName != context.packageName) return false
        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        val installedVersionCode = getInstalledVersion().versionCode
        if (archiveVersionCode < installedVersionCode) return false
        if (!hasCompatibleApkVariant(apkFile, getInstalledApkVariant())) return false
        if (isReleaseBuild() && !hasCompatibleSigningCertificate(apkFile)) return false
        return true
    }

    private fun hasMatchingSha256(file: File, expectedSha256: String?): Boolean {
        val expected = expectedSha256?.trim()?.lowercase(Locale.US)
        if (expected.isNullOrBlank()) return true
        return computeSha256Hex(file).equals(expected, ignoreCase = true)
    }

    fun isReleaseBuild(): Boolean {
        return (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0
    }

    fun hasCompatibleSigningCertificate(apkFile: File): Boolean {
        return try {
            val installedCerts = extractSigningCerts(
                getPackageInfoCompat(context.packageName, signingFlags())
            )
            val archiveCerts = extractSigningCerts(
                getPackageArchiveInfoCompat(apkFile.absolutePath, signingFlags())
            )
            if (installedCerts.isEmpty() || archiveCerts.isEmpty()) {
                true
            } else {
                installedCerts.intersect(archiveCerts).isNotEmpty()
            }
        } catch (_: Exception) {
            true
        }
    }

    suspend fun checkLatestRelease(rawRepo: String = TRUSTED_GITHUB_REPO): ReleaseCheckResult = withContext(Dispatchers.IO) {
        val repoSlug = normalizeRepoSlug(rawRepo)
        if (repoSlug == null || !repoSlug.equals(TRUSTED_GITHUB_REPO, ignoreCase = true)) {
            throw SecurityException("Updates are restricted to the official release source.")
        }

        val installed = getInstalledVersion()
        val latestRelease = try {
            fetchLatestReleaseUnlimited(TRUSTED_GITHUB_REPO)
        } catch (e: UnknownHostException) {
            throw IllegalStateException("No internet connection. Check your network and try again.", e)
        } catch (e: SocketTimeoutException) {
            throw IllegalStateException("Connection to the update server timed out. Please try again.", e)
        } catch (e: IOException) {
            throw IllegalStateException("Network error while checking for updates: ${e.message ?: "I/O error"}", e)
        } ?: return@withContext ReleaseCheckResult.UpToDate(latestVersion = installed.versionName)

        if (!isTrustedReleaseDownloadUrl(latestRelease.apkDownloadUrl)) {
            throw SecurityException("Blocked untrusted update download URL.")
        }

        if (isRemoteNewer(latestRelease, installed)) {
            ReleaseCheckResult.UpdateAvailable(latestRelease)
        } else {
            ReleaseCheckResult.UpToDate(latestVersion = latestRelease.versionName)
        }
    }

    suspend fun downloadApk(
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File = downloadApk(
        downloadUrl = release.apkDownloadUrl,
        assetFileName = resolveApkFileName(release),
        expectedSizeBytes = release.apkSizeBytes,
        expectedSha256 = release.apkSha256,
        onProgress = onProgress
    )

    suspend fun downloadApk(
        downloadUrl: String,
        assetFileName: String,
        expectedSizeBytes: Long,
        expectedSha256: String? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (!isTrustedReleaseDownloadUrl(downloadUrl)) {
            throw SecurityException("Blocked untrusted download URL. Only official releases are permitted.")
        }

        val updatesDir = File(context.filesDir, UPDATES_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

        val safeName = sanitizeApkFileName(assetFileName)

        updatesDir.listFiles()?.forEach { existing ->
            if (existing.isFile && existing.name != safeName) {
                existing.delete()
            }
        }

        val finalFile = File(updatesDir, safeName)
        if (finalFile.isFile &&
            finalFile.length() > 0L &&
            (expectedSizeBytes <= 0L || finalFile.length() == expectedSizeBytes) &&
            hasMatchingSha256(finalFile, expectedSha256) &&
            isValidUpdateApk(finalFile)
        ) {
            onProgress(finalFile.length(), finalFile.length())
            return@withContext finalFile
        }

        val tempFile = File(updatesDir, "$safeName.tmp")
        if (tempFile.exists()) tempFile.delete()

        var connection: HttpURLConnection? = null
        try {
            connection = openFollowingRedirects(
                urlString = downloadUrl,
                acceptHeader = "application/octet-stream",
                allowAssetCdnHosts = true
            )
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                throw IllegalStateException(formatHttpError("Download failed", responseCode, connection))
            }

            val headerLength = connection.contentLengthLong
            val totalBytes = when {
                headerLength > 0L -> headerLength
                expectedSizeBytes > 0L -> expectedSizeBytes
                else -> -1L
            }

            var downloaded = 0L
            onProgress(0L, totalBytes)

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var lastReportTime = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastReportTime >= 60L || (totalBytes > 0L && downloaded >= totalBytes)) {
                            lastReportTime = now
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded <= 0L || !tempFile.exists() || tempFile.length() <= 0L) {
                throw IllegalStateException("Downloaded APK file is empty.")
            }

            if (expectedSizeBytes > 0L && tempFile.length() != expectedSizeBytes) {
                throw IllegalStateException("Downloaded APK size mismatch (expected $expectedSizeBytes bytes, got ${tempFile.length()}).")
            }
            if (!hasMatchingSha256(tempFile, expectedSha256)) {
                throw SecurityException("Downloaded APK checksum verification failed.")
            }

            val archiveInfo = getPackageArchiveInfoCompat(tempFile.absolutePath, 0)
                ?: throw IllegalStateException("Downloaded file is not a valid Android APK package.")
            if (archiveInfo.packageName != context.packageName) {
                throw SecurityException("Downloaded APK package (${archiveInfo.packageName}) does not match this app.")
            }
            val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
            val installedVersionCode = getInstalledVersion().versionCode
            if (archiveVersionCode < installedVersionCode) {
                throw SecurityException("Blocked downgrade APK (versionCode=$archiveVersionCode < $installedVersionCode).")
            }
            val expectedVariant = getInstalledApkVariant()
            if (!hasCompatibleApkVariant(tempFile, expectedVariant)) {
                throw SecurityException("Downloaded APK does not match installed ${expectedVariant.label} variant.")
            }
            if (isReleaseBuild() && !hasCompatibleSigningCertificate(tempFile)) {
                throw SecurityException("Blocked APK with untrusted signing certificate.")
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            onProgress(finalFile.length(), finalFile.length())
            finalFile
        } catch (ce: CancellationException) {
            tempFile.delete()
            throw ce
        } catch (e: UnknownHostException) {
            tempFile.delete()
            throw IllegalStateException("Internet connection lost while downloading update.", e)
        } catch (e: SocketTimeoutException) {
            tempFile.delete()
            throw IllegalStateException("Download timed out. Please try again.", e)
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Fetches the latest GitHub Release using rate-limit-free workflow manifest endpoints
     * (raw CDN feed + release asset download) and releases.atom fallback, with ETag /
     * Last-Modified conditional caching. Never touches api.github.com's 60 req/hr quota.
     */
    private fun fetchLatestReleaseUnlimited(repoSlug: String): GitHubReleaseInfo? {
        val installedVariant = getInstalledApkVariant()
        val cachedRelease = loadCachedRelease(repoSlug, installedVariant)
        var lastError: Throwable? = null

        // 1) Primary: Dedicated variant update manifest stream (update-manifest-64bit.json / update-manifest-32bit.json)
        //    with fallback to combined update-manifest.json on update-feed branch or latest release assets.
        try {
            val manifestResult = fetchFromWorkflowManifest(repoSlug, cachedRelease, installedVariant)
            if (manifestResult != null) {
                saveCachedRelease(repoSlug, manifestResult, installedVariant)
                return manifestResult
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            lastError = t
        }

        // 2) Secondary: github.com/{owner}/{repo}/releases.atom (rate-limit-free + ETag 304)
        try {
            val atomResult = fetchFromAtomFeed(repoSlug, cachedRelease, installedVariant)
            if (atomResult != null) {
                saveCachedRelease(repoSlug, atomResult, installedVariant)
                return atomResult
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (lastError == null) lastError = t
        }

        // 3) Tertiary rate-limit-free path: /releases/latest redirect + expanded_assets
        return try {
            val redirectTag = resolveLatestTagViaRedirect(repoSlug)
            if (redirectTag != null) {
                if (cachedRelease != null &&
                    cachedRelease.tagName == redirectTag &&
                    cachedRelease.apkDownloadUrl.isNotBlank()
                ) {
                    return cachedRelease
                }
                val entry = AtomReleaseEntry(
                    tagName = redirectTag,
                    title = redirectTag,
                    releaseNotes = "",
                    updatedAt = "",
                    htmlUrl = "https://github.com/$repoSlug/releases/tag/${Uri.encode(redirectTag)}"
                )
                val resolved = resolveReleaseAssetsForEntry(repoSlug, entry, installedVariant)
                if (resolved != null) {
                    saveCachedRelease(repoSlug, resolved, installedVariant)
                    return resolved
                }
            }
            if (cachedRelease != null) cachedRelease else null
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (cachedRelease != null) {
                cachedRelease
            } else {
                throw (lastError ?: t)
            }
        }
    }

    private fun fetchFromWorkflowManifest(
        repoSlug: String,
        cachedRelease: GitHubReleaseInfo?,
        installedVariant: ApkVariant
    ): GitHubReleaseInfo? {
        val prevRepo = cachePrefs.getString(KEY_CACHED_REPO, null)
        val prevVariant = cachePrefs.getString(KEY_CACHED_VARIANT, null)
        val sameStream = prevRepo == repoSlug && prevVariant == installedVariant.id
        val prevEtag = if (sameStream) cachePrefs.getString(KEY_MANIFEST_ETAG, null) else null
        val prevModified = if (sameStream) cachePrefs.getString(KEY_MANIFEST_LAST_MODIFIED, null) else null

        val extraHeaders = buildMap {
            if (!prevEtag.isNullOrBlank() && cachedRelease != null) {
                put("If-None-Match", prevEtag)
            }
            if (!prevModified.isNullOrBlank() && cachedRelease != null) {
                put("If-Modified-Since", prevModified)
            }
        }

        var rawError: Throwable? = null
        val rawFeedFiles = listOf(installedVariant.manifestFileName, UPDATE_MANIFEST_FILE)
        for ((index, manifestFileName) in rawFeedFiles.withIndex()) {
            val rawManifestUrl = "https://raw.githubusercontent.com/$repoSlug/$UPDATE_FEED_BRANCH/$manifestFileName"
            var rawConn: HttpURLConnection? = null
            try {
                rawConn = openFollowingRedirects(
                    urlString = rawManifestUrl,
                    acceptHeader = "application/json",
                    extraHeaders = if (index == 0) extraHeaders else emptyMap(),
                    allowAssetCdnHosts = true
                )
                val code = rawConn.responseCode
                if (index == 0 &&
                    code == HttpURLConnection.HTTP_NOT_MODIFIED &&
                    cachedRelease != null &&
                    isTrustedReleaseDownloadUrl(cachedRelease.apkDownloadUrl)
                ) {
                    return cachedRelease
                }
                if (code in 200..299) {
                    val newEtag = rawConn.getHeaderField("ETag")?.trim()
                    val newLastModified = rawConn.getHeaderField("Last-Modified")?.trim()
                    val body = rawConn.inputStream.bufferedReader().use { it.readText() }
                    val parsed = parseUpdateManifestJson(body, installedVariant)
                    if (parsed != null && isTrustedReleaseDownloadUrl(parsed.apkDownloadUrl)) {
                        if (index == 0) {
                            saveManifestHeaders(repoSlug, installedVariant, newEtag, newLastModified)
                        }
                        return parsed
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (rawError == null) rawError = t
            } finally {
                rawConn?.disconnect()
            }
        }

        // 1B) Fallback to GitHub Release asset manifest (variant stream first, then combined manifest)
        for (manifestFileName in rawFeedFiles) {
            val releaseManifestUrl = "https://github.com/$repoSlug/releases/latest/download/$manifestFileName"
            var probeConn: HttpURLConnection? = null
            try {
                val probeUrl = URL(releaseManifestUrl)
                if (isAllowedGitHubUrl(probeUrl, allowAssetCdnHosts = false)) {
                    probeConn = (probeUrl.openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 10_000
                        readTimeout = 15_000
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", USER_AGENT)
                        setRequestProperty("Accept", "application/json")
                    }
                    val status = probeConn.responseCode
                    if (status in listOf(301, 302, 303, 307, 308)) {
                        val loc = probeConn.getHeaderField("Location").orEmpty()
                        val redirectedTag = loc.substringAfter("/releases/download/", "")
                            .substringBefore('/')
                            .trim()
                        if (redirectedTag.isNotEmpty() &&
                            cachedRelease != null &&
                            cachedRelease.tagName == Uri.decode(redirectedTag) &&
                            cachedRelease.variantId == installedVariant.id &&
                            !cachedRelease.apkSha256.isNullOrBlank() &&
                            isTrustedReleaseDownloadUrl(cachedRelease.apkDownloadUrl)
                        ) {
                            return cachedRelease
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Continue to full fetch below
            } finally {
                probeConn?.disconnect()
            }

            var assetConn: HttpURLConnection? = null
            try {
                assetConn = openFollowingRedirects(
                    urlString = releaseManifestUrl,
                    acceptHeader = "application/json",
                    allowAssetCdnHosts = true
                )
                val code = assetConn.responseCode
                if (code in 200..299) {
                    val body = assetConn.inputStream.bufferedReader().use { it.readText() }
                    val parsed = parseUpdateManifestJson(body, installedVariant)
                    if (parsed != null && isTrustedReleaseDownloadUrl(parsed.apkDownloadUrl)) {
                        return parsed
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (rawError == null) rawError = t
            } finally {
                assetConn?.disconnect()
            }
        }

        if (rawError != null) throw rawError
        return null
    }

    private fun fetchFromAtomFeed(
        repoSlug: String,
        cachedRelease: GitHubReleaseInfo?,
        installedVariant: ApkVariant
    ): GitHubReleaseInfo? {
        val atomUrl = "https://github.com/$repoSlug/releases.atom"
        val prevRepo = cachePrefs.getString(KEY_CACHED_REPO, null)
        val prevVariant = cachePrefs.getString(KEY_CACHED_VARIANT, null)
        val sameStream = prevRepo == repoSlug && prevVariant == installedVariant.id
        val prevEtag = if (sameStream) cachePrefs.getString(KEY_ATOM_ETAG, null) else null
        val prevModified = if (sameStream) cachePrefs.getString(KEY_ATOM_LAST_MODIFIED, null) else null

        val extraHeaders = buildMap {
            if (!prevEtag.isNullOrBlank() && cachedRelease != null) {
                put("If-None-Match", prevEtag)
            }
            if (!prevModified.isNullOrBlank() && cachedRelease != null) {
                put("If-Modified-Since", prevModified)
            }
        }

        val conn = openFollowingRedirects(
            urlString = atomUrl,
            acceptHeader = "application/atom+xml, application/xml, text/xml",
            extraHeaders = extraHeaders
        )
        try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED && cachedRelease != null) {
                return cachedRelease
            }
            if (code == 404) {
                throw IllegalStateException("Update feed was not found.")
            }
            if (code !in 200..299) {
                throw IllegalStateException(formatHttpError("Update server error", code, conn))
            }

            val newEtag = conn.getHeaderField("ETag")?.trim()
            val newLastModified = conn.getHeaderField("Last-Modified")?.trim()
            val xmlPayload = conn.inputStream.bufferedReader().use { it.readText() }
            val entries = parseAtomFeedEntries(xmlPayload)

            if (entries.isEmpty()) {
                return null
            }

            // Prefer the latest non-prerelease tag if /releases/latest points to a valid entry,
            // otherwise use the newest entry in the feed that has an .apk asset.
            val latestStableTag = runCatching { resolveLatestTagViaRedirect(repoSlug) }.getOrNull()
            val orderedEntries = if (!latestStableTag.isNullOrBlank()) {
                val matching = entries.filter { it.tagName == latestStableTag }
                val others = entries.filterNot { it.tagName == latestStableTag }
                matching + others
            } else {
                entries
            }

            for (entry in orderedEntries.take(5)) {
                if (cachedRelease != null &&
                    cachedRelease.tagName == entry.tagName &&
                    cachedRelease.apkDownloadUrl.isNotBlank() &&
                    (entry.releaseNotes.isBlank() || cachedRelease.releaseNotes == entry.releaseNotes)
                ) {
                    saveAtomHeaders(repoSlug, installedVariant, newEtag, newLastModified)
                    return cachedRelease
                }

                val release = resolveReleaseAssetsForEntry(repoSlug, entry, installedVariant)
                if (release != null) {
                    saveAtomHeaders(repoSlug, installedVariant, newEtag, newLastModified)
                    return release
                }
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    private fun resolveLatestTagViaRedirect(repoSlug: String): String? {
        val url = URL("https://github.com/$repoSlug/releases/latest")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "text/html")
        }
        try {
            val status = conn.responseCode
            if (status in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location").orEmpty()
                val tagPart = location.substringAfter("/releases/tag/", "")
                    .substringBefore('?')
                    .substringBefore('#')
                    .trim()
                if (tagPart.isNotEmpty()) {
                    return Uri.decode(tagPart)
                }
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    private fun resolveReleaseAssetsForEntry(
        repoSlug: String,
        entry: AtomReleaseEntry,
        installedVariant: ApkVariant
    ): GitHubReleaseInfo? {
        val encodedTag = Uri.encode(entry.tagName)
        val assetsUrl = "https://github.com/$repoSlug/releases/expanded_assets/$encodedTag"
        val conn = openFollowingRedirects(
            urlString = assetsUrl,
            acceptHeader = "text/html"
        )
        val apkAssets = try {
            val code = conn.responseCode
            if (code !in 200..299) {
                return null
            }
            val html = conn.inputStream.bufferedReader().use { it.readText() }
            parseExpandedAssetsHtml(html)
        } finally {
            conn.disconnect()
        }

        val trustedAssets = apkAssets.filter { isTrustedReleaseDownloadUrl(it.downloadUrl) }
        if (trustedAssets.isEmpty()) return null
        val chosen = selectBestApkAsset(trustedAssets, installedVariant) ?: return null
        val exactSize = resolveRemoteFileSize(chosen.downloadUrl) ?: chosen.sizeBytes

        val versionName = extractVersionName(entry.tagName, entry.title, chosen.name)
            ?: entry.tagName.removePrefix("v").ifBlank { "0.0.0" }
        val versionCode = extractVersionCode(entry.releaseNotes)

        return GitHubReleaseInfo(
            tagName = entry.tagName,
            releaseName = entry.title.ifBlank { entry.tagName },
            versionName = versionName,
            versionCode = versionCode,
            releaseNotes = entry.releaseNotes,
            publishedAt = entry.updatedAt,
            apkAssetName = chosen.name,
            apkDownloadUrl = chosen.downloadUrl,
            apkSizeBytes = exactSize,
            htmlUrl = entry.htmlUrl,
            variantId = installedVariant.id
        )
    }

    private fun resolveRemoteFileSize(downloadUrl: String): Long? {
        if (!isTrustedReleaseDownloadUrl(downloadUrl)) return null
        var conn: HttpURLConnection? = null
        return try {
            conn = openFollowingRedirects(
                urlString = downloadUrl,
                acceptHeader = "application/octet-stream",
                method = "HEAD",
                allowAssetCdnHosts = true
            )
            if (conn.responseCode in 200..299) {
                conn.contentLengthLong.takeIf { it > 0L }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun saveManifestHeaders(
        repoSlug: String,
        variant: ApkVariant,
        etag: String?,
        lastModified: String?
    ) {
        cachePrefs.edit()
            .putString(KEY_CACHED_REPO, repoSlug)
            .putString(KEY_CACHED_VARIANT, variant.id)
            .apply {
                if (!etag.isNullOrBlank()) putString(KEY_MANIFEST_ETAG, etag)
                if (!lastModified.isNullOrBlank()) putString(KEY_MANIFEST_LAST_MODIFIED, lastModified)
            }
            .apply()
    }

    private fun saveAtomHeaders(
        repoSlug: String,
        variant: ApkVariant,
        etag: String?,
        lastModified: String?
    ) {
        cachePrefs.edit()
            .putString(KEY_CACHED_REPO, repoSlug)
            .putString(KEY_CACHED_VARIANT, variant.id)
            .apply {
                if (!etag.isNullOrBlank()) putString(KEY_ATOM_ETAG, etag)
                if (!lastModified.isNullOrBlank()) putString(KEY_ATOM_LAST_MODIFIED, lastModified)
            }
            .apply()
    }

    private fun saveCachedRelease(repoSlug: String, release: GitHubReleaseInfo, variant: ApkVariant) {
        val json = JSONObject().apply {
            put("tagName", release.tagName)
            put("releaseName", release.releaseName)
            put("versionName", release.versionName)
            if (release.versionCode != null) {
                put("versionCode", release.versionCode)
            }
            put("releaseNotes", release.releaseNotes)
            put("publishedAt", release.publishedAt)
            put("apkAssetName", release.apkAssetName)
            put("apkDownloadUrl", release.apkDownloadUrl)
            put("apkSizeBytes", release.apkSizeBytes)
            put("htmlUrl", release.htmlUrl)
            put("variantId", release.variantId ?: variant.id)
            if (!release.apkSha256.isNullOrBlank()) {
                put("apkSha256", release.apkSha256)
            }
        }
        cachePrefs.edit()
            .putString(KEY_CACHED_REPO, repoSlug)
            .putString(KEY_CACHED_VARIANT, variant.id)
            .putString(KEY_CACHED_RELEASE_JSON, json.toString())
            .apply()
    }

    private fun loadCachedRelease(repoSlug: String, variant: ApkVariant): GitHubReleaseInfo? {
        if (!repoSlug.equals(TRUSTED_GITHUB_REPO, ignoreCase = true)) return null
        if (cachePrefs.getString(KEY_CACHED_REPO, null) != TRUSTED_GITHUB_REPO) return null
        if (cachePrefs.getString(KEY_CACHED_VARIANT, null) != variant.id) return null
        val raw = cachePrefs.getString(KEY_CACHED_RELEASE_JSON, null) ?: return null
        return try {
            val json = JSONObject(raw)
            val downloadUrl = json.optString("apkDownloadUrl", "")
            val tagName = json.optString("tagName", "")
            val cachedVariantId = json.optString("variantId", "").takeIf { it.isNotBlank() }
            if (cachedVariantId != null && cachedVariantId != variant.id) return null
            if (downloadUrl.isBlank() || tagName.isBlank()) return null
            if (!isTrustedReleaseDownloadUrl(downloadUrl)) return null
            GitHubReleaseInfo(
                tagName = tagName,
                releaseName = json.optString("releaseName", tagName),
                versionName = json.optString("versionName", "0.0.0"),
                versionCode = if (json.has("versionCode")) json.optLong("versionCode") else null,
                releaseNotes = json.optString("releaseNotes", ""),
                publishedAt = json.optString("publishedAt", ""),
                apkAssetName = json.optString("apkAssetName", "update.apk"),
                apkDownloadUrl = downloadUrl,
                apkSizeBytes = json.optLong("apkSizeBytes", -1L),
                htmlUrl = json.optString("htmlUrl", ""),
                apkSha256 = json.optString("apkSha256", "").takeIf { it.isNotBlank() },
                variantId = cachedVariantId ?: variant.id
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun formatHttpError(prefix: String, code: Int, conn: HttpURLConnection): String {
        val rateRemaining = conn.getHeaderField("X-RateLimit-Remaining")
        if ((code == 403 || code == 429) && rateRemaining == "0") {
            val resetEpochSec = conn.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()
            val waitMins = resetEpochSec?.let {
                ((it * 1000L - System.currentTimeMillis()) / 60_000L).coerceAtLeast(1L)
            }
            return if (waitMins != null) {
                "Update server is temporarily busy. Try again in about $waitMins min."
            } else {
                "Update server is temporarily busy. Please try again later."
            }
        }
        val errBody = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val msg = extractApiMessage(errBody)
        return "$prefix ($code)${if (msg.isNotBlank()) ": $msg" else ""}"
    }

    private fun openFollowingRedirects(
        urlString: String,
        acceptHeader: String,
        method: String = "GET",
        extraHeaders: Map<String, String> = emptyMap(),
        allowAssetCdnHosts: Boolean = false,
        maxRedirects: Int = 8
    ): HttpURLConnection {
        var currentUrl = urlString
        var redirects = 0
        while (true) {
            val parsedUrl = URL(currentUrl)
            if (!isAllowedGitHubUrl(parsedUrl, allowAssetCdnHosts)) {
                throw SecurityException("Blocked connection to untrusted host: ${parsedUrl.host}")
            }
            val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                requestMethod = method
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", USER_AGENT)
                if (parsedUrl.host.equals("api.github.com", ignoreCase = true)) {
                    setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                }
                if (redirects == 0) {
                    extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
                }
            }

            val status = conn.responseCode
            if (status in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank() || redirects >= maxRedirects) {
                    throw IllegalStateException("Too many redirects while contacting the update server.")
                }
                currentUrl = URL(parsedUrl, location).toString()
                redirects++
                continue
            }
            return conn
        }
    }

    private fun extractApiMessage(rawJson: String): String {
        return try {
            JSONObject(rawJson).optString("message", "").take(140)
        } catch (_: Exception) {
            ""
        }
    }

    private fun getPackageInfoCompat(packageName: String, flags: Int): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(flags.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, flags)
        }
    }

    private fun getPackageArchiveInfoCompat(archiveFilePath: String, flags: Int): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(
                archiveFilePath,
                PackageManager.PackageInfoFlags.of(flags.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(archiveFilePath, flags)
        }
    }

    private fun signingFlags(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
    }

    private fun extractSigningCerts(pkgInfo: PackageInfo?): Set<String> {
        if (pkgInfo == null) return emptySet()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo ?: return emptySet()
            val signers = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory ?: signingInfo.apkContentsSigners
            }
            signers.orEmpty().map { it.toCharsString() }.toSet()
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures.orEmpty().map { it.toCharsString() }.toSet()
        }
    }

    private fun resolveApkFileName(release: GitHubReleaseInfo): String {
        val base = sanitizeApkFileName(release.apkAssetName)
        return if (base.contains(release.versionName, ignoreCase = true)) {
            base
        } else {
            val tagPrefix = release.tagName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { release.versionName }
            "${tagPrefix}_$base"
        }
    }

    private fun sanitizeApkFileName(rawName: String): String {
        return rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "voice-recorder-update.apk" }
    }

    companion object {
        const val TRUSTED_GITHUB_REPO = "webapandroid-oss/Voice-recorder-MP3"
        private const val UPDATE_FEED_BRANCH = "update-feed"
        private const val UPDATE_MANIFEST_FILE = "update-manifest.json"
        private const val APK_VARIANT_ASSET = "apk_variant.txt"
        private const val TRUSTED_DOWNLOAD_PREFIX = "https://github.com/webapandroid-oss/Voice-recorder-MP3/releases/download/"
        private const val UPDATES_DIR_NAME = "updates"
        private const val CACHE_PREFS_NAME = "github_update_cache"
        private const val KEY_CACHED_REPO = "cached_repo"
        private const val KEY_CACHED_VARIANT = "cached_variant"
        private const val KEY_MANIFEST_ETAG = "manifest_etag"
        private const val KEY_MANIFEST_LAST_MODIFIED = "manifest_last_modified"
        private const val KEY_ATOM_ETAG = "atom_etag"
        private const val KEY_ATOM_LAST_MODIFIED = "atom_last_modified"
        private const val KEY_CACHED_RELEASE_JSON = "cached_release_json"
        private const val USER_AGENT = "VoiceRecorder-Android-Updater/1.4"

        fun defaultProcessVariant(): ApkVariant {
            val is64 = Build.SUPPORTED_64_BIT_ABIS.orEmpty().isNotEmpty()
            return if (is64) ApkVariant.BIT_64 else ApkVariant.BIT_32
        }

        fun resolveApkVariant(
            assetMarker: String?,
            bundledAbis: Set<String>,
            processIs64Bit: Boolean
        ): ApkVariant {
            ApkVariant.fromId(assetMarker)?.let { return it }
            val has64 = bundledAbis.any { it == "arm64-v8a" || it == "x86_64" }
            val has32 = bundledAbis.any { it == "armeabi-v7a" || it == "x86" }
            return when {
                has64 && !has32 -> ApkVariant.BIT_64
                has32 && !has64 -> ApkVariant.BIT_32
                processIs64Bit -> ApkVariant.BIT_64
                else -> ApkVariant.BIT_32
            }
        }

        private fun readApkBundledAbis(sourceDir: String?): Set<String> {
            if (sourceDir.isNullOrBlank()) return emptySet()
            val apkFile = File(sourceDir)
            if (!apkFile.isFile) return emptySet()
            return runCatching {
                ZipFile(apkFile).use { zip ->
                    val abis = mutableSetOf<String>()
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val name = entries.nextElement().name
                        if (name.startsWith("lib/") && name.endsWith(".so")) {
                            val abi = name.removePrefix("lib/").substringBefore('/')
                            if (abi.isNotBlank()) abis.add(abi)
                        }
                    }
                    abis
                }
            }.getOrDefault(emptySet())
        }

        fun hasCompatibleApkVariant(apkFile: File, expectedVariant: ApkVariant): Boolean {
            if (!apkFile.isFile) return false
            return runCatching {
                ZipFile(apkFile).use { zip ->
                    val markerEntry = zip.getEntry("assets/$APK_VARIANT_ASSET")
                    if (markerEntry != null) {
                        val markerText = zip.getInputStream(markerEntry).bufferedReader().use { it.readText().trim() }
                        val parsed = ApkVariant.fromId(markerText)
                        if (parsed != null && parsed != expectedVariant) {
                            return false
                        }
                    }
                    val bundledAbis = mutableSetOf<String>()
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val name = entries.nextElement().name
                        if (name.startsWith("lib/") && name.endsWith(".so")) {
                            val abi = name.removePrefix("lib/").substringBefore('/')
                            if (abi.isNotBlank()) bundledAbis.add(abi)
                        }
                    }
                    if (bundledAbis.isEmpty()) return true
                    val has64 = bundledAbis.any { it == "arm64-v8a" || it == "x86_64" }
                    val has32 = bundledAbis.any { it == "armeabi-v7a" || it == "x86" }
                    when (expectedVariant) {
                        ApkVariant.BIT_64 -> has64
                        ApkVariant.BIT_32 -> has32
                    }
                }
            }.getOrDefault(true)
        }

        fun isTrustedReleaseDownloadUrl(urlString: String): Boolean {
            val trimmed = urlString.trim()
            if (!trimmed.startsWith(TRUSTED_DOWNLOAD_PREFIX, ignoreCase = true)) return false
            val parsed = runCatching { URL(trimmed) }.getOrNull() ?: return false
            return parsed.protocol.equals("https", ignoreCase = true) &&
                parsed.host.equals("github.com", ignoreCase = true) &&
                parsed.path.startsWith("/$TRUSTED_GITHUB_REPO/releases/download/", ignoreCase = true) &&
                parsed.path.endsWith(".apk", ignoreCase = true)
        }

        fun isAllowedGitHubUrl(url: URL, allowAssetCdnHosts: Boolean): Boolean {
            if (!url.protocol.equals("https", ignoreCase = true)) return false
            val host = url.host.lowercase(Locale.US)
            if (host == "github.com" || host == "api.github.com") return true
            if (!allowAssetCdnHosts) return false
            return host == "objects.githubusercontent.com" ||
                host == "release-assets.githubusercontent.com" ||
                host.endsWith(".githubusercontent.com")
        }

        private val SEMVER_REGEX = Regex("""(\d+(?:\.\d+)+)""")
        private val VERSION_CODE_REGEX = Regex("""versionCode\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
        private val REPO_URL_REGEX = Regex(
            """^(?:(?:https?://)?(?:www\.)?github\.com/)?([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+?)(?:\.git|/(?:releases|tags|tree|blob|issues|actions).*)?/?$""",
            RegexOption.IGNORE_CASE
        )
        private val APK_HREF_REGEX = Regex(
            """href\s*=\s*["']([^"']*?/releases/download/[^"']+?\.apk(?:\?[^"']*)?)["']""",
            RegexOption.IGNORE_CASE
        )
        private val ASSET_SIZE_REGEX = Regex(
            """(\d+(?:\.\d+)?)\s*(Bytes?|KB|KiB|MB|MiB|GB|GiB)\b""",
            RegexOption.IGNORE_CASE
        )

        fun normalizeRepoSlug(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val match = REPO_URL_REGEX.matchEntire(trimmed) ?: return null
            return match.groupValues[1].removeSuffix(".git")
        }

        fun parseAtomFeedEntries(xmlPayload: String): List<AtomReleaseEntry> {
            val entries = mutableListOf<AtomReleaseEntry>()
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xmlPayload))

            var inEntry = false
            var tagId = ""
            var title = ""
            var rawHtmlNotes = ""
            var updated = ""
            var linkHref = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.lowercase(Locale.US)) {
                            "entry" -> {
                                inEntry = true
                                tagId = ""
                                title = ""
                                rawHtmlNotes = ""
                                updated = ""
                                linkHref = ""
                            }

                            "id" -> if (inEntry) {
                                tagId = parser.nextText().trim()
                            }

                            "title" -> if (inEntry) {
                                title = parser.nextText().trim()
                            }

                            "updated" -> if (inEntry) {
                                updated = parser.nextText().trim()
                            }

                            "content" -> if (inEntry) {
                                rawHtmlNotes = parser.nextText()
                            }

                            "link" -> if (inEntry) {
                                val rel = parser.getAttributeValue(null, "rel").orEmpty()
                                val href = parser.getAttributeValue(null, "href").orEmpty().trim()
                                if ((rel.isBlank() || rel == "alternate") && href.isNotBlank()) {
                                    linkHref = href
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        if (parser.name.equals("entry", ignoreCase = true) && inEntry) {
                            inEntry = false
                            val rawTagFromLink = linkHref.substringAfter("/releases/tag/", "")
                                .substringBefore('?')
                                .substringBefore('#')
                                .trim()
                            val rawTagFromId = tagId.substringAfterLast('/').trim()
                            val resolvedTag = when {
                                rawTagFromLink.isNotBlank() -> Uri.decode(rawTagFromLink)
                                rawTagFromId.isNotBlank() -> Uri.decode(rawTagFromId)
                                else -> ""
                            }
                            if (resolvedTag.isNotBlank()) {
                                entries.add(
                                    AtomReleaseEntry(
                                        tagName = resolvedTag,
                                        title = title.ifBlank { resolvedTag },
                                        releaseNotes = htmlToReadableText(rawHtmlNotes),
                                        updatedAt = updated,
                                        htmlUrl = linkHref
                                    )
                                )
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
            return entries
        }

        fun parseExpandedAssetsHtml(html: String): List<ParsedApkAsset> {
            val results = mutableListOf<ParsedApkAsset>()
            val seenUrls = mutableSetOf<String>()
            val matches = APK_HREF_REGEX.findAll(html).toList()

            for ((index, match) in matches.withIndex()) {
                val rawHref = match.groupValues[1].trim()
                val fullUrl = when {
                    rawHref.startsWith("http://", ignoreCase = true) ||
                        rawHref.startsWith("https://", ignoreCase = true) -> rawHref
                    rawHref.startsWith("/") -> "https://github.com$rawHref"
                    else -> "https://github.com/$rawHref"
                }
                if (!seenUrls.add(fullUrl)) continue

                val assetName = Uri.decode(
                    fullUrl.substringAfterLast('/').substringBefore('?')
                ).ifBlank { "update.apk" }

                val nextStart = matches.getOrNull(index + 1)?.range?.first ?: (match.range.last + 1200)
                val snippetEnd = minOf(html.length, nextStart, match.range.last + 1200)
                val snippet = html.substring(match.range.last, snippetEnd)
                val parsedSize = parseHumanFileSizeBytes(snippet)

                results.add(
                    ParsedApkAsset(
                        name = assetName,
                        downloadUrl = fullUrl,
                        sizeBytes = parsedSize
                    )
                )
            }
            return results
        }

        private fun parseHumanFileSizeBytes(snippet: String): Long {
            val match = ASSET_SIZE_REGEX.find(snippet) ?: return -1L
            val value = match.groupValues[1].toDoubleOrNull() ?: return -1L
            val unit = match.groupValues[2].lowercase(Locale.US)
            val multiplier = when (unit) {
                "b", "byte", "bytes" -> 1.0
                "kb", "kib" -> 1024.0
                "mb", "mib" -> 1024.0 * 1024.0
                "gb", "gib" -> 1024.0 * 1024.0 * 1024.0
                else -> return -1L
            }
            return (value * multiplier).toLong().takeIf { it > 0L } ?: -1L
        }

        fun detectAssetVariant(assetName: String): ApkVariant? {
            val lower = assetName.lowercase(Locale.US)
            return when {
                lower.contains("64bit") || lower.contains("arm64") || lower.contains("x86_64") -> ApkVariant.BIT_64
                lower.contains("32bit") || lower.contains("armeabi") || Regex("""(^|[-_.])x86([-_.]|$)""").containsMatchIn(lower) -> ApkVariant.BIT_32
                else -> null
            }
        }

        fun selectBestApkAsset(
            apkAssets: List<ParsedApkAsset>,
            expectedVariant: ApkVariant = defaultProcessVariant()
        ): ParsedApkAsset? {
            if (apkAssets.isEmpty()) return null
            val supportedAbis = Build.SUPPORTED_ABIS.orEmpty().toList()
            val variantSpecific = apkAssets.filter { detectAssetVariant(it.name) == expectedVariant }
            if (variantSpecific.isNotEmpty()) {
                return variantSpecific.firstOrNull { asset ->
                    supportedAbis.any { abi -> asset.name.contains(abi, ignoreCase = true) } &&
                        asset.name.contains("release", ignoreCase = true)
                } ?: variantSpecific.firstOrNull {
                    it.name.contains("release", ignoreCase = true)
                } ?: variantSpecific.first()
            }
            // Fallback only to variant-neutral/universal APKs (never cross-match 64bit <-> 32bit)
            val universalAssets = apkAssets.filter { detectAssetVariant(it.name) == null }
            if (universalAssets.isNotEmpty()) {
                return universalAssets.firstOrNull {
                    it.name.contains("release", ignoreCase = true)
                } ?: universalAssets.first()
            }
            return null
        }

        private fun htmlToReadableText(rawHtml: String): String {
            if (rawHtml.isBlank()) return ""
            val structuredHtml = rawHtml
                .replace(Regex("(?i)<br\\s*/?>"), "\n")
                .replace(Regex("(?i)<h[1-6][^>]*>(.*?)</h[1-6]>", RegexOption.DOT_MATCHES_ALL)) { m ->
                    "\n## ${m.groupValues[1].trim()}\n"
                }
                .replace(Regex("(?i)<li[^>]*>(.*?)</li>", RegexOption.DOT_MATCHES_ALL)) { m ->
                    "\n- ${m.groupValues[1].trim()}\n"
                }
            val plain = try {
                HtmlCompat.fromHtml(
                    structuredHtml.replace("\n", "<br/>"),
                    HtmlCompat.FROM_HTML_MODE_COMPACT
                ).toString()
            } catch (_: Throwable) {
                structuredHtml
                    .replace(Regex("(?i)</(p|div|li|h[1-6]|tr)>"), "\n")
                    .replace(Regex("<[^>]+>"), "")
            }
            return plain
                .replace('\u00A0', ' ')
                .replace("\r\n", "\n")
                .lines()
                .joinToString("\n") { it.trimEnd() }
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
        }

        fun parseReleaseJson(
            json: JSONObject,
            expectedVariant: ApkVariant = defaultProcessVariant()
        ): GitHubReleaseInfo? {
            if (json.optBoolean("draft", false)) return null
            val assets = json.optJSONArray("assets") ?: JSONArray()
            val apkAssets = mutableListOf<ParsedApkAsset>()
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                val size = asset.optLong("size", -1L)
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                    apkAssets.add(ParsedApkAsset(name = name, downloadUrl = url, sizeBytes = size))
                }
            }
            if (apkAssets.isEmpty()) return null

            val chosenAsset = selectBestApkAsset(apkAssets, expectedVariant) ?: return null
            val tagName = json.optString("tag_name", "").trim()
            val releaseName = json.optString("name", "").trim().ifEmpty { tagName }
            val body = json.optString("body", "").replace("\r\n", "\n").trim()
            val publishedAt = json.optString("published_at", "")
            val htmlUrl = json.optString("html_url", "").trim()

            val versionName = extractVersionName(tagName, releaseName, chosenAsset.name)
                ?: tagName.removePrefix("v").ifBlank { "0.0.0" }
            val versionCode = extractVersionCode(body)

            return GitHubReleaseInfo(
                tagName = tagName,
                releaseName = releaseName,
                versionName = versionName,
                versionCode = versionCode,
                releaseNotes = body,
                publishedAt = publishedAt,
                apkAssetName = chosenAsset.name,
                apkDownloadUrl = chosenAsset.downloadUrl,
                apkSizeBytes = chosenAsset.sizeBytes,
                htmlUrl = htmlUrl,
                variantId = detectAssetVariant(chosenAsset.name)?.id
            )
        }

        fun parseUpdateManifestJson(
            rawJson: String,
            expectedVariant: ApkVariant = defaultProcessVariant()
        ): GitHubReleaseInfo? {
            return try {
                val json = JSONObject(rawJson)
                val tagName = json.optString("tag_name", json.optString("tagName", "")).trim()
                if (tagName.isBlank()) return null

                val releaseName = json.optString("release_name", json.optString("releaseName", tagName))
                    .trim()
                    .ifBlank { tagName }
                val releaseNotes = json.optString("release_notes", json.optString("releaseNotes", ""))
                    .replace("\r\n", "\n")
                    .trim()
                val versionCode = when {
                    json.has("version_code") -> json.optLong("version_code").takeIf { it > 0L }
                    json.has("versionCode") -> json.optLong("versionCode").takeIf { it > 0L }
                    else -> extractVersionCode(releaseNotes)
                }
                val publishedAt = json.optString("published_at", json.optString("publishedAt", "")).trim()
                val htmlUrl = json.optString("html_url", json.optString("htmlUrl", "")).trim()

                val variantsObj = json.optJSONObject("variants")
                val selectedVariantObj = variantsObj?.optJSONObject(expectedVariant.id)
                if (variantsObj != null && selectedVariantObj == null) {
                    return null
                }

                val rootVariantId = json.optString("variant_id", json.optString("variantId", "")).trim()
                if (selectedVariantObj == null && rootVariantId.isNotBlank()) {
                    val parsedRootVariant = ApkVariant.fromId(rootVariantId)
                    if (parsedRootVariant != null && parsedRootVariant != expectedVariant) {
                        return null
                    }
                }

                val sourceObj = selectedVariantObj ?: json
                val downloadUrl = sourceObj.optString("apk_download_url", sourceObj.optString("apkDownloadUrl", "")).trim()
                if (downloadUrl.isBlank()) return null

                val assetName = sourceObj.optString("apk_asset_name", sourceObj.optString("apkAssetName", "update.apk"))
                    .trim()
                    .ifBlank { "update.apk" }
                val assetVariant = detectAssetVariant(assetName)
                if (assetVariant != null && assetVariant != expectedVariant) {
                    return null
                }

                val rawVersionName = json.optString("version_name", json.optString("versionName", "")).trim()
                val versionName = rawVersionName.ifBlank {
                    extractVersionName(tagName, releaseName, assetName)
                        ?: tagName.removePrefix("v").ifBlank { "0.0.0" }
                }
                val sizeBytes = when {
                    sourceObj.has("apk_size_bytes") -> sourceObj.optLong("apk_size_bytes", -1L)
                    sourceObj.has("apkSizeBytes") -> sourceObj.optLong("apkSizeBytes", -1L)
                    else -> -1L
                }
                val sha256 = sourceObj.optString("apk_sha256", sourceObj.optString("apkSha256", ""))
                    .trim()
                    .lowercase(Locale.US)
                    .takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }

                GitHubReleaseInfo(
                    tagName = tagName,
                    releaseName = releaseName,
                    versionName = versionName,
                    versionCode = versionCode,
                    releaseNotes = releaseNotes,
                    publishedAt = publishedAt,
                    apkAssetName = assetName,
                    apkDownloadUrl = downloadUrl,
                    apkSizeBytes = sizeBytes,
                    htmlUrl = htmlUrl,
                    apkSha256 = sha256,
                    variantId = expectedVariant.id
                )
            } catch (_: Exception) {
                null
            }
        }

        fun computeSha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun extractVersionName(tagName: String, releaseName: String, assetName: String): String? {
            return SEMVER_REGEX.find(tagName)?.groupValues?.get(1)
                ?: SEMVER_REGEX.find(releaseName)?.groupValues?.get(1)
                ?: SEMVER_REGEX.find(assetName)?.groupValues?.get(1)
        }

        fun extractVersionCode(body: String): Long? {
            return VERSION_CODE_REGEX.find(body)?.groupValues?.get(1)?.toLongOrNull()
        }

        fun compareVersions(remote: String, local: String): Int {
            val remoteParts = SEMVER_REGEX.find(remote)?.groupValues?.get(1)
                ?.split('.')?.map { it.toIntOrNull() ?: 0 } ?: return 0
            val localParts = SEMVER_REGEX.find(local)?.groupValues?.get(1)
                ?.split('.')?.map { it.toIntOrNull() ?: 0 } ?: return 0
            val maxLen = maxOf(remoteParts.size, localParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val l = localParts.getOrElse(i) { 0 }
                if (r != l) return r.compareTo(l)
            }
            return 0
        }

        fun isRemoteNewer(remote: GitHubReleaseInfo, installed: InstalledVersionInfo): Boolean {
            val cmp = compareVersions(remote.versionName, installed.versionName)
            if (cmp > 0) return true
            if (cmp < 0) return false
            val remoteCode = remote.versionCode
            return remoteCode != null && remoteCode > installed.versionCode
        }
    }
}
