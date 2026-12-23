package com.ali.browser

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object CrossPlatformSyncCodec {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun buildUnifiedPayload(
        userId: String,
        db: BrowserDb,
        tabManager: TabManager,
        readingListStore: ReadingListStore
    ): JSONObject {
        val bookmarksArr = JSONArray()
        db.getAllBookmarks().forEach {
            bookmarksArr.put(JSONObject().put("id", it.id).put("title", it.title).put("url", it.url))
        }

        val tabsArr = JSONArray()
        tabManager.tabs.filter { it.url.isNotBlank() }.forEach {
            tabsArr.put(JSONObject().put("title", it.title).put("url", it.url))
        }

        val readingArr = JSONArray()
        readingListStore.getAll().forEach {
            readingArr.put(JSONObject().put("title", it.title).put("url", it.url).put("isRead", it.isRead))
        }

        val stateObj = JSONObject()
            .put("type", "browser_state")
            .put("updatedAt", System.currentTimeMillis())
            .put("bookmarks", bookmarksArr)
            .put("openTabs", tabsArr)
            .put("readingList", readingArr)

        return JSONObject()
            .put("user_id", userId)
            .put("app", "browser")
            .put("data", JSONArray().put(stateObj))
    }

    suspend fun pushUnified(
        serverUrl: String,
        userId: String,
        apiKey: String,
        payload: JSONObject
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val url = "${serverUrl.trimEnd('/')}/sync/push"
            val builder = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer $apiKey")
            client.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) Result.failure(IllegalStateException("HTTP ${resp.code}"))
                else Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
