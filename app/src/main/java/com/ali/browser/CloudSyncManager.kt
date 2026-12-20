package com.ali.browser

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CloudSyncConfig(
    val serverUrl: String = "https://ali-office.onrender.com",
    val appName: String = "browser",
    val userId: String = "ali",
    val apiKey: String = "",
    val lastSyncAt: Long = 0L
)

class CloudSyncManager(context: Context) {
    private val prefs = context.getSharedPreferences("ali_cloud_sync", Context.MODE_PRIVATE)

    fun loadConfig(): CloudSyncConfig = CloudSyncConfig(
        serverUrl = prefs.getString("server_url", "https://ali-office.onrender.com")
            ?: "https://ali-office.onrender.com",
        appName = prefs.getString("app_name", "browser") ?: "browser",
        userId = prefs.getString("user_id", "ali") ?: "ali",
        apiKey = prefs.getString("api_key", "") ?: "",
        lastSyncAt = prefs.getLong("last_sync_at", 0L)
    )

    fun saveConfig(cfg: CloudSyncConfig) {
        prefs.edit()
            .putString("server_url", cfg.serverUrl.trim().trimEnd('/'))
            .putString("app_name", cfg.appName.trim().lowercase().ifBlank { "browser" })
            .putString("user_id", cfg.userId.trim().ifBlank { "ali" })
            .putString("api_key", cfg.apiKey.trim())
            .putLong("last_sync_at", cfg.lastSyncAt)
            .apply()
    }

    private fun buildEndpoint(cfg: CloudSyncConfig): String {
        val base = cfg.serverUrl.trim().trimEnd('/')
        val app = URLEncoder.encode(cfg.appName.trim().lowercase(), "UTF-8")
        val uid = URLEncoder.encode(cfg.userId.trim(), "UTF-8")
        return "$base/api/v1/$app?userId=$uid"
    }

    suspend fun push(
        dataArray: JSONArray,
        cfg: CloudSyncConfig = loadConfig()
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            saveConfig(cfg)
            val now = System.currentTimeMillis()
            val bodyJson = JSONObject().apply {
                put("app", cfg.appName.trim().lowercase())
                put("userId", cfg.userId.trim())
                put("updatedAt", now)
                put("data", dataArray)
            }.toString()

            val conn = (URL(buildEndpoint(cfg)).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-App-Name", "ali-${cfg.appName.trim().lowercase()}")
                setRequestProperty("X-User-Id", cfg.userId.trim())
                if (cfg.apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${cfg.apiKey.trim()}")
                }
            }

            conn.outputStream.use { it.write(bodyJson.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val respText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            conn.disconnect()

            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("HTTP $code: ${respText.take(180)}"))
            }
            saveConfig(cfg.copy(lastSyncAt = now))
            Result.success(now)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pull(
        cfg: CloudSyncConfig = loadConfig()
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            saveConfig(cfg)
            val conn = (URL(buildEndpoint(cfg)).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-App-Name", "ali-${cfg.appName.trim().lowercase()}")
                setRequestProperty("X-User-Id", cfg.userId.trim())
                if (cfg.apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${cfg.apiKey.trim()}")
                }
            }

            val code = conn.responseCode
            val respText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            conn.disconnect()

            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("HTTP $code: ${respText.take(180)}"))
            }
            val root = JSONObject(respText)
            saveConfig(cfg.copy(lastSyncAt = System.currentTimeMillis()))
            Result.success(root)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
