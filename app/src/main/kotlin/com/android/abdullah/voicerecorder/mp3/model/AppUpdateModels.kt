package com.android.abdullah.voicerecorder.mp3.model

enum class ApkVariant(
    val id: String,
    val label: String,
    val manifestFileName: String,
    val abis: Set<String>
) {
    BIT_64(
        id = "64bit",
        label = "64-bit",
        manifestFileName = "update-manifest-64bit.json",
        abis = setOf("arm64-v8a", "x86_64")
    ),
    BIT_32(
        id = "32bit",
        label = "32-bit",
        manifestFileName = "update-manifest-32bit.json",
        abis = setOf("armeabi-v7a", "x86")
    );

    companion object {
        fun fromId(raw: String?): ApkVariant? {
            val normalized = raw?.trim()?.lowercase() ?: return null
            return when (normalized) {
                "64bit", "64-bit", "arm64-v8a", "x86_64" -> BIT_64
                "32bit", "32-bit", "armeabi-v7a", "x86" -> BIT_32
                else -> null
            }
        }
    }
}

data class GitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val versionName: String,
    val versionCode: Long?,
    val releaseNotes: String,
    val publishedAt: String,
    val apkAssetName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String = "",
    val apkSha256: String? = null,
    val variantId: String? = null
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState

    data class Checking(
        val currentVersion: String
    ) : UpdateUiState

    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String?
    ) : UpdateUiState

    data class Available(
        val currentVersion: String,
        val release: GitHubReleaseInfo
    ) : UpdateUiState

    data class Downloading(
        val currentVersion: String,
        val release: GitHubReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progress: Float?
    ) : UpdateUiState

    data class ReadyToInstall(
        val currentVersion: String,
        val release: GitHubReleaseInfo,
        val apkFilePath: String,
        val needsUnknownSourcePermission: Boolean,
        val signatureMismatch: Boolean = false
    ) : UpdateUiState

    data class Installing(
        val currentVersion: String,
        val release: GitHubReleaseInfo,
        val apkFilePath: String
    ) : UpdateUiState

    data class Error(
        val currentVersion: String,
        val message: String,
        val release: GitHubReleaseInfo? = null
    ) : UpdateUiState
}
