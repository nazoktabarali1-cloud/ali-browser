package com.ali.browser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ReleaseUpdateInfo(
    val currentVersion: String,
    val latestTag: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val isUpdateAvailable: Boolean
)

object UpdateChecker {
    const val CURRENT_VERSION = "0.8.1"
    private const val RELEASES_API = "https://api.github.com/repos/nazoktabarali1-cloud/ali-browser/releases/latest"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun checkLatestRelease(currentVersion: String = CURRENT_VERSION): Result<ReleaseUpdateInfo> =
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url(RELEASES_API)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "AliBrowser/$currentVersion")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                    }
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val tag = json.optString("tag_name", currentVersion)
                    val notes = json.optString("body", "")
                    val htmlUrl = json.optString("html_url", "https://github.com/nazoktabarali1-cloud/ali-browser/releases")
                    var apkUrl: String? = null
                    val assets = json.optJSONArray("assets")
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val a = assets.getJSONObject(i)
                            val name = a.optString("name", "")
                            if (name.endsWith(".apk", ignoreCase = true)) {
                                apkUrl = a.optString("browser_download_url", null)
                                break
                            }
                        }
                    }
                    val newer = isNewerVersion(tag, currentVersion)
                    Result.success(
                        ReleaseUpdateInfo(
                            currentVersion = currentVersion,
                            latestTag = tag,
                            releaseNotes = notes,
                            htmlUrl = htmlUrl,
                            apkDownloadUrl = apkUrl,
                            isUpdateAvailable = newer
                        )
                    )
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun isNewerVersion(remoteTag: String, localVersion: String): Boolean {
        val rParts = remoteTag.trim().removePrefix("v").removePrefix("V").split(".").map { it.toIntOrNull() ?: 0 }
        val lParts = localVersion.trim().removePrefix("v").removePrefix("V").split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }
}
