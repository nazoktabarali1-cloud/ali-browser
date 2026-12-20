package com.ali.browser

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class ShortcutItem(
    val id: String,
    val title: String,
    val url: String,
    val colorHex: Long
)

data class SearchEngineOption(
    val id: String,
    val name: String,
    val queryUrl: String
)

data class GradientThemeOption(
    val id: Int,
    val nameFa: String,
    val nameEn: String,
    val colors: List<Color>
)

data class AccentColorOption(
    val id: Int,
    val nameFa: String,
    val nameEn: String,
    val primary: Color,
    val secondary: Color
)

data class WeatherState(
    val tempC: String = "--",
    val description: String = "",
    val city: String = "Tehran"
)

data class BrowserPrefs(
    val isPersian: Boolean = true,
    val themeIndex: Int = 0,
    val themeMode: Int = 2, // 0=System, 1=Light, 2=Dark (AMOLED)
    val accentIndex: Int = 0, // 0=Cyan/Turquoise
    val searchEngineId: String = "google",
    val textZoomPercent: Int = 100,
    val dohEnabled: Boolean = false,
    val dohUrl: String = "https://cloudflare-dns.com/dns-query",
    val localProxyEnabled: Boolean = false,
    val proxyAddress: String = "127.0.0.1:7890",
    val downloadDirUri: String = "",
    val autoSleepMinutes: Int = 0,
    val showQuickBookmarkBar: Boolean = true,
    val gridTabView: Boolean = true,
    val bottomAddressBar: Boolean = true
)

object Phase1BrowserData {

    private const val PREFS_NAME = "ali_browser_prefs"
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    val accentColors = listOf(
        AccentColorOption(0, "فیروزه‌ای", "Turquoise", Color(0xFF00E5FF), Color(0xFF18FFFF)),
        AccentColorOption(1, "آبی نئونی", "Electric Blue", Color(0xFF2979FF), Color(0xFF40C4FF)),
        AccentColorOption(2, "زمردی", "Emerald", Color(0xFF00E676), Color(0xFF69F0AE)),
        AccentColorOption(3, "طلایی", "Amber Gold", Color(0xFFFFB300), Color(0xFFFFD54F)),
        AccentColorOption(4, "مرجانی", "Coral", Color(0xFFFF5252), Color(0xFFFF8A80))
    )

    val searchEngines = listOf(
        SearchEngineOption("google", "Google", "https://www.google.com/search?q="),
        SearchEngineOption("duck", "DuckDuckGo", "https://duckduckgo.com/?q="),
        SearchEngineOption("bing", "Bing", "https://www.bing.com/search?q="),
        SearchEngineOption("wiki", "Wikipedia", "https://en.wikipedia.org/wiki/Special:Search?search=")
    )

    val gradientThemes = listOf(
        GradientThemeOption(0, "مشکی فیروزه‌ای", "AMOLED Cyan", listOf(Color(0xFF000000), Color(0xFF041C24), Color(0xFF062C36))),
        GradientThemeOption(1, "مشکی خالص", "Pure AMOLED", listOf(Color(0xFF000000), Color(0xFF05070A), Color(0xFF0B0F17))),
        GradientThemeOption(2, "اقیانوس آرام", "Ocean Breeze", listOf(Color(0xFF0F2027), Color(0xFF203A43), Color(0xFF2C5364))),
        GradientThemeOption(3, "جنگل زمردی", "Emerald Forest", listOf(Color(0xFF041F18), Color(0xFF0B3B2E), Color(0xFF145A32))),
        GradientThemeOption(4, "آبی عمیق", "Deep Blue", listOf(Color(0xFF020817), Color(0xFF0A1F44), Color(0xFF133B7A)))
    )

    val groupColorOptions = listOf(
        "#00E5FF", "#2979FF", "#00E676", "#FFB300",
        "#FF5252", "#24C1E0", "#FF6D01", "#E91E63"
    )

    private val defaultShortcuts = listOf(
        ShortcutItem("1", "Google", "https://www.google.com", 0xFF2979FF),
        ShortcutItem("2", "YouTube", "https://m.youtube.com", 0xFFFF5252),
        ShortcutItem("3", "GitHub", "https://github.com", 0xFF24292E),
        ShortcutItem("4", "Wikipedia", "https://fa.wikipedia.org", 0xFF00B8D4)
    )

    fun loadPrefs(context: Context): BrowserPrefs {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return BrowserPrefs(
            isPersian = sp.getBoolean("is_persian", true),
            themeIndex = sp.getInt("theme_index", 0).coerceIn(0, gradientThemes.lastIndex),
            themeMode = sp.getInt("theme_mode", 2).coerceIn(0, 2),
            accentIndex = sp.getInt("accent_index", 0).coerceIn(0, accentColors.lastIndex),
            searchEngineId = sp.getString("search_engine", "google") ?: "google",
            textZoomPercent = sp.getInt("text_zoom", 100).coerceIn(70, 160),
            dohEnabled = sp.getBoolean("doh_enabled", false),
            dohUrl = sp.getString("doh_url", "https://cloudflare-dns.com/dns-query")
                ?: "https://cloudflare-dns.com/dns-query",
            localProxyEnabled = sp.getBoolean("proxy_enabled", false),
            proxyAddress = sp.getString("proxy_addr", "127.0.0.1:7890") ?: "127.0.0.1:7890",
            downloadDirUri = sp.getString("download_dir_uri", "") ?: "",
            autoSleepMinutes = sp.getInt("auto_sleep_min", 0),
            showQuickBookmarkBar = sp.getBoolean("show_bm_bar", true),
            gridTabView = sp.getBoolean("grid_tab_view", true),
            bottomAddressBar = sp.getBoolean("bottom_address_bar", true)
        )
    }

    fun savePrefs(context: Context, prefs: BrowserPrefs) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("is_persian", prefs.isPersian)
            .putInt("theme_index", prefs.themeIndex)
            .putInt("theme_mode", prefs.themeMode)
            .putInt("accent_index", prefs.accentIndex)
            .putString("search_engine", prefs.searchEngineId)
            .putInt("text_zoom", prefs.textZoomPercent)
            .putBoolean("doh_enabled", prefs.dohEnabled)
            .putString("doh_url", prefs.dohUrl.trim())
            .putBoolean("proxy_enabled", prefs.localProxyEnabled)
            .putString("proxy_addr", prefs.proxyAddress.trim())
            .putString("download_dir_uri", prefs.downloadDirUri)
            .putInt("auto_sleep_min", prefs.autoSleepMinutes)
            .putBoolean("show_bm_bar", prefs.showQuickBookmarkBar)
            .putBoolean("grid_tab_view", prefs.gridTabView)
            .putBoolean("bottom_address_bar", prefs.bottomAddressBar)
            .apply()
    }

    fun loadShortcuts(context: Context): List<ShortcutItem> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("shortcuts_json", null) ?: return defaultShortcuts
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                ShortcutItem(
                    id = obj.getString("id"),
                    title = obj.getString("title"),
                    url = obj.getString("url"),
                    colorHex = obj.getLong("colorHex")
                )
            }
        } catch (_: Exception) {
            defaultShortcuts
        }
    }

    fun saveShortcuts(context: Context, items: List<ShortcutItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().apply {
                    put("id", it.id)
                    put("title", it.title)
                    put("url", it.url)
                    put("colorHex", it.colorHex)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("shortcuts_json", arr.toString())
            .apply()
    }

    fun buildTargetUrl(input: String, engineId: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) || trimmed.startsWith("about:", true)) {
            return trimmed
        }
        val looksLikeUrl = !trimmed.contains(" ") && trimmed.contains(".")
        return if (looksLikeUrl) {
            "https://$trimmed"
        } else {
            val engine = searchEngines.firstOrNull { it.id == engineId } ?: searchEngines.first()
            engine.queryUrl + URLEncoder.encode(trimmed, "UTF-8")
        }
    }

    suspend fun fetchLiveWeather(isPersian: Boolean): WeatherState = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.open-meteo.com/v1/forecast?latitude=35.6892&longitude=51.3890&current_weather=true"
            val req = Request.Builder().url(url).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext WeatherState()
                val body = resp.body?.string() ?: return@withContext WeatherState()
                val cw = JSONObject(body).getJSONObject("current_weather")
                val temp = cw.getDouble("temperature").toInt()
                val code = cw.getInt("weathercode")
                val desc = when (code) {
                    0 -> if (isPersian) "صاف" else "Clear"
                    1, 2, 3 -> if (isPersian) "کمی ابری" else "Partly cloudy"
                    45, 48 -> if (isPersian) "مه‌آلود" else "Foggy"
                    in 51..67 -> if (isPersian) "بارانی" else "Rain"
                    in 71..77 -> if (isPersian) "برفی" else "Snow"
                    else -> if (isPersian) "متغیر" else "Variable"
                }
                WeatherState(
                    tempC = "$temp°C",
                    description = desc,
                    city = if (isPersian) "تهران" else "Tehran"
                )
            }
        } catch (_: Exception) {
            WeatherState(city = if (isPersian) "تهران" else "Tehran")
        }
    }

    suspend fun fetchSearchSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        try {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val req = Request.Builder()
                .url("https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string() ?: return@withContext emptyList()
                val arr = JSONArray(body).getJSONArray(1)
                (0 until minOf(arr.length(), 6)).map { arr.getString(it) }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
