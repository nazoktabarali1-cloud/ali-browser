package com.ali.browser

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class SyncRestoreSummary(
    val foldersRestored: Int,
    val bookmarksRestored: Int,
    val historyRestored: Int,
    val tabsRestored: Int
)

object E2eeSyncManager {

    private const val MAGIC = "ALI_BROWSER_E2EE_V1"
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val PBKDF2_ITERATIONS = 100_000
    private const val KEY_BITS = 256

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    fun exportEncryptedBackup(
        context: Context,
        db: BrowserDb,
        tabManager: TabManager,
        passphrase: String
    ): Result<String> {
        if (passphrase.length < 4) {
            return Result.failure(IllegalArgumentException("Passphrase must be at least 4 characters"))
        }
        return try {
            val prefs = Phase1BrowserData.loadPrefs(context)
            val shortcuts = Phase1BrowserData.loadShortcuts(context)
            val folders = db.getAllFolders()
            val bookmarks = db.getAllBookmarks()
            val history = db.getHistory(500)
            val groups = db.getTabGroups()
            val tabs = tabManager.tabs.filter { !it.isIncognito }

            val root = JSONObject().apply {
                put("exported_at", System.currentTimeMillis())
                put("app_version", "0.8.1")
                put("prefs", JSONObject().apply {
                    put("is_persian", prefs.isPersian)
                    put("theme_index", prefs.themeIndex)
                    put("theme_mode", prefs.themeMode)
                    put("search_engine", prefs.searchEngineId)
                    put("text_zoom", prefs.textZoomPercent)
                    put("doh_enabled", prefs.dohEnabled)
                    put("doh_url", prefs.dohUrl)
                    put("proxy_enabled", prefs.localProxyEnabled)
                    put("proxy_addr", prefs.proxyAddress)
                    put("auto_sleep_min", prefs.autoSleepMinutes)
                    put("show_bm_bar", prefs.showQuickBookmarkBar)
                    put("grid_tab_view", prefs.gridTabView)
                })
                put("shortcuts", JSONArray().apply {
                    shortcuts.forEach { s ->
                        put(JSONObject().apply {
                            put("id", s.id)
                            put("title", s.title)
                            put("url", s.url)
                            put("colorHex", s.colorHex)
                        })
                    }
                })
                put("folders", JSONArray().apply {
                    folders.forEach { f ->
                        put(JSONObject().apply {
                            put("id", f.id)
                            put("name", f.name)
                            put("parent_id", f.parentId ?: JSONObject.NULL)
                            put("created_at", f.createdAt)
                        })
                    }
                })
                put("bookmarks", JSONArray().apply {
                    bookmarks.forEach { b ->
                        put(JSONObject().apply {
                            put("title", b.title)
                            put("url", b.url)
                            put("folder_id", b.folderId ?: JSONObject.NULL)
                        })
                    }
                })
                put("history", JSONArray().apply {
                    history.forEach { h ->
                        put(JSONObject().apply {
                            put("title", h.title)
                            put("url", h.url)
                        })
                    }
                })
                put("tab_groups", JSONArray().apply {
                    groups.forEach { g ->
                        put(JSONObject().apply {
                            put("id", g.id)
                            put("name", g.name)
                            put("color_hex", g.colorHex)
                        })
                    }
                })
                put("tabs", JSONArray().apply {
                    tabs.forEach { t ->
                        put(JSONObject().apply {
                            put("title", t.title)
                            put("url", t.url)
                            put("is_pinned", t.isPinned)
                            put("is_muted", t.isMuted)
                            put("desktop_mode", t.desktopMode)
                        })
                    }
                })
            }

            val salt = ByteArray(SALT_LEN).also { SecureRandom().nextBytes(it) }
            val iv = ByteArray(IV_LEN).also { SecureRandom().nextBytes(it) }
            val key = deriveKey(passphrase, salt)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(root.toString().toByteArray(Charsets.UTF_8))

            val envelope = JSONObject().apply {
                put("format", MAGIC)
                put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                put("data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            }
            Result.success(envelope.toString(2))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun importEncryptedBackup(
        context: Context,
        db: BrowserDb,
        tabManager: TabManager,
        envelopeJson: String,
        passphrase: String
    ): Result<SyncRestoreSummary> {
        return try {
            val env = JSONObject(envelopeJson)
            if (env.optString("format") != MAGIC) {
                return Result.failure(IllegalArgumentException("Invalid Ali Browser E2EE backup file"))
            }
            val salt = Base64.decode(env.getString("salt"), Base64.NO_WRAP)
            val iv = Base64.decode(env.getString("iv"), Base64.NO_WRAP)
            val cipherBytes = Base64.decode(env.getString("data"), Base64.NO_WRAP)

            val key = deriveKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            val root = JSONObject(String(plainBytes, Charsets.UTF_8))

            root.optJSONObject("prefs")?.let { p ->
                Phase1BrowserData.savePrefs(
                    context,
                    BrowserPrefs(
                        isPersian = p.optBoolean("is_persian", true),
                        themeIndex = p.optInt("theme_index", 0),
                        themeMode = p.optInt("theme_mode", 0),
                        searchEngineId = p.optString("search_engine", "google"),
                        textZoomPercent = p.optInt("text_zoom", 100),
                        dohEnabled = p.optBoolean("doh_enabled", false),
                        dohUrl = p.optString("doh_url", "https://cloudflare-dns.com/dns-query"),
                        localProxyEnabled = p.optBoolean("proxy_enabled", false),
                        proxyAddress = p.optString("proxy_addr", "127.0.0.1:7890"),
                        autoSleepMinutes = p.optInt("auto_sleep_min", 0),
                        showQuickBookmarkBar = p.optBoolean("show_bm_bar", true),
                        gridTabView = p.optBoolean("grid_tab_view", true)
                    )
                )
            }

            root.optJSONArray("shortcuts")?.let { arr ->
                val list = mutableListOf<ShortcutItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        ShortcutItem(
                            id = o.optString("id", System.nanoTime().toString()),
                            title = o.optString("title", "Site"),
                            url = o.optString("url", ""),
                            colorHex = o.optLong("colorHex", 0xFF4285F4)
                        )
                    )
                }
                if (list.isNotEmpty()) Phase1BrowserData.saveShortcuts(context, list)
            }

            val folderIdMap = mutableMapOf<Long, Long>()
            var foldersRestored = 0
            root.optJSONArray("folders")?.let { arr ->
                val pending = mutableListOf<JSONObject>()
                for (i in 0 until arr.length()) pending.add(arr.getJSONObject(i))
                repeat(5) {
                    val iter = pending.iterator()
                    while (iter.hasNext()) {
                        val f = iter.next()
                        val oldId = f.getLong("id")
                        val oldParent = if (f.isNull("parent_id")) null else f.getLong("parent_id")
                        if (oldParent == null || folderIdMap.containsKey(oldParent)) {
                            val newParent = oldParent?.let { folderIdMap[it] }
                            val newId = db.createFolder(f.getString("name"), newParent)
                            folderIdMap[oldId] = newId
                            foldersRestored++
                            iter.remove()
                        }
                    }
                }
            }

            var bookmarksRestored = 0
            root.optJSONArray("bookmarks")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val b = arr.getJSONObject(i)
                    val url = b.optString("url")
                    if (url.isNotBlank()) {
                        val oldFolder = if (b.isNull("folder_id")) null else b.getLong("folder_id")
                        db.addBookmark(b.optString("title", url), url, oldFolder?.let { folderIdMap[it] })
                        bookmarksRestored++
                    }
                }
            }

            var historyRestored = 0
            root.optJSONArray("history")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val h = arr.getJSONObject(i)
                    val url = h.optString("url")
                    if (url.isNotBlank()) {
                        db.recordHistory(h.optString("title", url), url)
                        historyRestored++
                    }
                }
            }

            root.optJSONArray("tab_groups")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val g = arr.getJSONObject(i)
                    val name = g.optString("name")
                    val color = g.optString("color_hex", "#4285F4")
                    if (name.isNotBlank() && tabManager.tabGroups.none { it.name.equals(name, true) }) {
                        tabManager.createGroup(name, color)
                    }
                }
            }

            var tabsRestored = 0
            root.optJSONArray("tabs")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val t = arr.getJSONObject(i)
                    val url = t.optString("url")
                    if (url.isNotBlank() && tabManager.tabs.none { it.url == url }) {
                        tabManager.createTab(
                            url = url,
                            title = t.optString("title", url),
                            isIncognito = false,
                            desktopMode = t.optBoolean("desktop_mode", false),
                            makeActive = false
                        )
                        tabsRestored++
                    }
                }
            }

            Result.success(
                SyncRestoreSummary(
                    foldersRestored = foldersRestored,
                    bookmarksRestored = bookmarksRestored,
                    historyRestored = historyRestored,
                    tabsRestored = tabsRestored
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
