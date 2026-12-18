package com.ali.browser.engine

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.suspendCancellableCoroutine
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class TrackingProtectionLevel {
    OFF,
    STANDARD,
    STRICT
}

enum class EngineColorScheme {
    SYSTEM,
    LIGHT,
    DARK
}

enum class DohMode(val geckoTrrValue: Int) {
    OFF(0),
    PREFERRED(2),
    STRICT(3)
}

enum class ProxyMode {
    NONE,
    SOCKS5,
    HTTP
}

data class BrowserEngineConfig(
    val trackingLevel: TrackingProtectionLevel = TrackingProtectionLevel.STRICT,
    val blockThirdPartyCookies: Boolean = true,
    val safeBrowsingEnabled: Boolean = true,
    val httpsOnlyMode: Boolean = true,
    val blockPopups: Boolean = true,
    val javaScriptEnabled: Boolean = true,
    val hardwareAccelerationEnabled: Boolean = true,
    val desktopModeByDefault: Boolean = false,
    val remoteDebuggingEnabled: Boolean = false,
    val colorScheme: EngineColorScheme = EngineColorScheme.SYSTEM,
    val dohMode: DohMode = DohMode.PREFERRED,
    val dohUrl: String = "https://1.1.1.1/dns-query",
    val proxyMode: ProxyMode = ProxyMode.NONE,
    val proxyHost: String = "127.0.0.1",
    val proxyPort: Int = 7890
)

object EnginePrefs {
    private const val PREF_NAME = "ali_browser_engine_prefs"

    private const val KEY_TRACKING = "tracking_level"
    private const val KEY_BLOCK_3P_COOKIES = "block_3p_cookies"
    private const val KEY_SAFE_BROWSING = "safe_browsing"
    private const val KEY_HTTPS_ONLY = "https_only"
    private const val KEY_BLOCK_POPUPS = "block_popups"
    private const val KEY_JS_ENABLED = "js_enabled"
    private const val KEY_HW_ACCEL = "hw_accel"
    private const val KEY_DESKTOP_DEFAULT = "desktop_default"
    private const val KEY_REMOTE_DEBUG = "remote_debug"
    private const val KEY_COLOR_SCHEME = "color_scheme"
    private const val KEY_DOH_MODE = "doh_mode"
    private const val KEY_DOH_URL = "doh_url"
    private const val KEY_PROXY_MODE = "proxy_mode"
    private const val KEY_PROXY_HOST = "proxy_host"
    private const val KEY_PROXY_PORT = "proxy_port"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): BrowserEngineConfig {
        val sp = prefs(context)
        return BrowserEngineConfig(
            trackingLevel = parseEnum(sp.getString(KEY_TRACKING, null), TrackingProtectionLevel.STRICT),
            blockThirdPartyCookies = sp.getBoolean(KEY_BLOCK_3P_COOKIES, true),
            safeBrowsingEnabled = sp.getBoolean(KEY_SAFE_BROWSING, true),
            httpsOnlyMode = sp.getBoolean(KEY_HTTPS_ONLY, true),
            blockPopups = sp.getBoolean(KEY_BLOCK_POPUPS, true),
            javaScriptEnabled = sp.getBoolean(KEY_JS_ENABLED, true),
            hardwareAccelerationEnabled = sp.getBoolean(KEY_HW_ACCEL, true),
            desktopModeByDefault = sp.getBoolean(KEY_DESKTOP_DEFAULT, false),
            remoteDebuggingEnabled = sp.getBoolean(KEY_REMOTE_DEBUG, false),
            colorScheme = parseEnum(sp.getString(KEY_COLOR_SCHEME, null), EngineColorScheme.SYSTEM),
            dohMode = parseEnum(sp.getString(KEY_DOH_MODE, null), DohMode.PREFERRED),
            dohUrl = sp.getString(KEY_DOH_URL, "https://1.1.1.1/dns-query")
                .orEmpty().trim().ifBlank { "https://1.1.1.1/dns-query" },
            proxyMode = parseEnum(sp.getString(KEY_PROXY_MODE, null), ProxyMode.NONE),
            proxyHost = sp.getString(KEY_PROXY_HOST, "127.0.0.1")
                .orEmpty().trim().ifBlank { "127.0.0.1" },
            proxyPort = sp.getInt(KEY_PROXY_PORT, 7890).coerceIn(1, 65535)
        )
    }

    fun save(context: Context, config: BrowserEngineConfig) {
        prefs(context).edit()
            .putString(KEY_TRACKING, config.trackingLevel.name)
            .putBoolean(KEY_BLOCK_3P_COOKIES, config.blockThirdPartyCookies)
            .putBoolean(KEY_SAFE_BROWSING, config.safeBrowsingEnabled)
            .putBoolean(KEY_HTTPS_ONLY, config.httpsOnlyMode)
            .putBoolean(KEY_BLOCK_POPUPS, config.blockPopups)
            .putBoolean(KEY_JS_ENABLED, config.javaScriptEnabled)
            .putBoolean(KEY_HW_ACCEL, config.hardwareAccelerationEnabled)
            .putBoolean(KEY_DESKTOP_DEFAULT, config.desktopModeByDefault)
            .putBoolean(KEY_REMOTE_DEBUG, config.remoteDebuggingEnabled)
            .putString(KEY_COLOR_SCHEME, config.colorScheme.name)
            .putString(KEY_DOH_MODE, config.dohMode.name)
            .putString(KEY_DOH_URL, sanitizeYamlString(config.dohUrl))
            .putString(KEY_PROXY_MODE, config.proxyMode.name)
            .putString(KEY_PROXY_HOST, sanitizeYamlString(config.proxyHost))
            .putInt(KEY_PROXY_PORT, config.proxyPort.coerceIn(1, 65535))
            .apply()
    }

    private fun sanitizeYamlString(raw: String): String =
        raw.replace("\r", "").replace("\n", "").replace("\"", "").trim()

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw.trim().uppercase(Locale.US)) }
            .getOrDefault(fallback)
    }
}

object GeckoEngine {

    @Volatile
    private var runtimeInstance: GeckoRuntime? = null

    @Volatile
    private var activeConfig: BrowserEngineConfig = BrowserEngineConfig()

    private const val GECKO_CONFIG_FILENAME = "geckoview-config.yaml"

    /**
     * ایجاد یا بازگرداندن نمونه واحد GeckoRuntime در کل اپلیکیشن.
     * داشتن تنها یک Runtime باعث مدیریت بهینه RAM و پردازش چندفرایندی استاندارد Gecko می‌شود.
     */
    @Synchronized
    fun getRuntime(context: Context): GeckoRuntime {
        runtimeInstance?.let { return it }

        val appCtx = context.applicationContext
        val config = EnginePrefs.load(appCtx)
        activeConfig = config

        val configFile = writeRuntimeConfigYaml(appCtx, config)
        val contentBlocking = buildContentBlockingSettings(config)

        val runtimeSettings = GeckoRuntimeSettings.Builder()
            .javaScriptEnabled(config.javaScriptEnabled)
            .consoleOutput(false)
            .remoteDebuggingEnabled(config.remoteDebuggingEnabled)
            .aboutConfigEnabled(true)
            .preferredColorScheme(toGeckoColorScheme(config.colorScheme))
            .contentBlocking(contentBlocking)
            .configFilePath(configFile.absolutePath)
            .build()

        val runtime = GeckoRuntime.create(appCtx, runtimeSettings)
        runtimeInstance = runtime
        return runtime
    }

    fun isInitialized(): Boolean = runtimeInstance != null

    fun currentConfig(): BrowserEngineConfig = activeConfig

    /**
     * ساخت و باز کردن یک نشست مستقل (Tab Session) در حالت عادی یا ناشناس (Incognito).
     */
    fun createSession(
        context: Context,
        isPrivate: Boolean = false,
        desktopMode: Boolean? = null
    ): GeckoSession {
        val runtime = getRuntime(context)
        val config = activeConfig
        val useDesktop = desktopMode ?: config.desktopModeByDefault

        val sessionSettings = GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .useTrackingProtection(config.trackingLevel != TrackingProtectionLevel.OFF)
            .userAgentMode(
                if (useDesktop) {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                }
            )
            .viewportMode(
                if (useDesktop) {
                    GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                }
            )
            .suspendMediaWhenInactive(true)
            .allowJavascript(config.javaScriptEnabled)
            .build()

        val session = GeckoSession(sessionSettings)
        session.open(runtime)
        return session
    }

    /**
     * اعمال آنی تنظیمات قابل تغییر بدون نیاز به ری‌استارت، و ذخیره فایل پیکربندی
     * برای تنظیمات سطح شبکه (DoH / Proxy) جهت اجرای بعدی.
     *
     * @return true اگر تغییرات شبکه (DoH یا Proxy) نیاز به بازگشایی مجدد مرورگر داشته باشند.
     */
    fun updateConfig(context: Context, newConfig: BrowserEngineConfig): Boolean {
        val appCtx = context.applicationContext
        val previous = activeConfig
        val requiresRestart =
            previous.dohMode != newConfig.dohMode ||
                previous.dohUrl != newConfig.dohUrl ||
                previous.proxyMode != newConfig.proxyMode ||
                previous.proxyHost != newConfig.proxyHost ||
                previous.proxyPort != newConfig.proxyPort ||
                previous.httpsOnlyMode != newConfig.httpsOnlyMode ||
                previous.blockPopups != newConfig.blockPopups ||
                previous.hardwareAccelerationEnabled != newConfig.hardwareAccelerationEnabled

        activeConfig = newConfig
        EnginePrefs.save(appCtx, newConfig)
        writeRuntimeConfigYaml(appCtx, newConfig)

        runtimeInstance?.let { rt ->
            val rtSettings = rt.settings
            rtSettings.setJavaScriptEnabled(newConfig.javaScriptEnabled)
            rtSettings.setRemoteDebuggingEnabled(newConfig.remoteDebuggingEnabled)
            rtSettings.setPreferredColorScheme(toGeckoColorScheme(newConfig.colorScheme))

            val cb = rtSettings.contentBlocking
            cb.setAntiTracking(toAntiTrackingFlags(newConfig.trackingLevel))
            cb.setSafeBrowsing(toSafeBrowsingFlags(newConfig.safeBrowsingEnabled))
            cb.setCookieBehavior(toCookieBehavior(newConfig))
            cb.setEnhancedTrackingProtectionLevel(toEtpLevel(newConfig.trackingLevel))
            cb.setStrictSocialTrackingProtection(
                newConfig.trackingLevel == TrackingProtectionLevel.STRICT
            )
        }

        return requiresRestart
    }

    /**
     * پاک‌سازی واقعی داده‌های مرور (کوکی‌ها، کش، حافظه سایت‌ها و مجوزها).
     */
    suspend fun clearBrowsingData(
        context: Context,
        clearCookies: Boolean = true,
        clearCache: Boolean = true,
        clearSiteData: Boolean = true,
        clearSiteSettings: Boolean = false
    ) {
        val rt = getRuntime(context)
        var flags = 0L
        if (clearCookies) flags = flags or StorageController.ClearFlags.COOKIES
        if (clearCache) flags = flags or StorageController.ClearFlags.ALL_CACHES
        if (clearSiteData) flags = flags or StorageController.ClearFlags.SITE_DATA
        if (clearSiteSettings) flags = flags or StorageController.ClearFlags.SITE_SETTINGS
        if (flags != 0L) {
            rt.storageController.clearData(flags).awaitGecko()
        }
    }

    // -------------------------------------------------------------------------
    // لایه مدیریت افزونه‌های واقعی (WebExtensions / فایل .xpi یا لینک AMO)
    // -------------------------------------------------------------------------

    suspend fun listExtensions(context: Context): List<WebExtension> {
        val controller = getRuntime(context).webExtensionController
        return controller.list().awaitGecko().orEmpty()
    }

    suspend fun installExtension(context: Context, xpiUri: String): WebExtension? {
        val controller = getRuntime(context).webExtensionController
        return controller.install(xpiUri.trim()).awaitGecko()
    }

    suspend fun uninstallExtension(context: Context, extension: WebExtension) {
        val controller = getRuntime(context).webExtensionController
        controller.uninstall(extension).awaitGecko()
    }

    suspend fun setExtensionEnabled(
        context: Context,
        extension: WebExtension,
        enabled: Boolean
    ): WebExtension? {
        val controller = getRuntime(context).webExtensionController
        return if (enabled) {
            controller.enable(extension, WebExtensionController.EnableSource.USER).awaitGecko()
        } else {
            controller.disable(extension, WebExtensionController.EnableSource.USER).awaitGecko()
        }
    }

    // -------------------------------------------------------------------------
    // تولید فایل geckoview-config.yaml و نگاشت تنظیمات هسته
    // -------------------------------------------------------------------------

    private fun writeRuntimeConfigYaml(
        context: Context,
        config: BrowserEngineConfig
    ): File {
        val yaml = buildString {
            appendLine("prefs:")
            // امنیت و حریم خصوصی
            appendLine("  dom.security.https_only_mode: ${config.httpsOnlyMode}")
            appendLine("  dom.security.https_only_mode_pbm: true")
            appendLine("  dom.disable_open_during_load: ${config.blockPopups}")
            appendLine("  privacy.globalprivacycontrol.enabled: true")
            appendLine("  privacy.donottrackheader.enabled: true")
            appendLine("  security.ssl.require_safe_negotiation: false")

            // شتاب‌دهی سخت‌افزاری و WebGL
            appendLine("  webgl.disabled: ${!config.hardwareAccelerationEnabled}")

            // DNS over HTTPS (DoH / TRR)
            appendLine("  network.trr.mode: ${config.dohMode.geckoTrrValue}")
            if (config.dohMode != DohMode.OFF && config.dohUrl.startsWith("https://", ignoreCase = true)) {
                appendLine("  network.trr.uri: \"${escapeYaml(config.dohUrl)}\"")
            }

            // پروکسی داخلی مرورگر (مثلاً اتصال مستقیم به Mihomo روی 127.0.0.1:7890)
            when (config.proxyMode) {
                ProxyMode.NONE -> {
                    appendLine("  network.proxy.type: 0")
                }
                ProxyMode.SOCKS5 -> {
                    appendLine("  network.proxy.type: 1")
                    appendLine("  network.proxy.socks: \"${escapeYaml(config.proxyHost)}\"")
                    appendLine("  network.proxy.socks_port: ${config.proxyPort}")
                    appendLine("  network.proxy.socks_version: 5")
                    appendLine("  network.proxy.socks_remote_dns: true")
                }
                ProxyMode.HTTP -> {
                    appendLine("  network.proxy.type: 1")
                    appendLine("  network.proxy.http: \"${escapeYaml(config.proxyHost)}\"")
                    appendLine("  network.proxy.http_port: ${config.proxyPort}")
                    appendLine("  network.proxy.ssl: \"${escapeYaml(config.proxyHost)}\"")
                    appendLine("  network.proxy.ssl_port: ${config.proxyPort}")
                }
            }
        }

        val outFile = File(context.filesDir, GECKO_CONFIG_FILENAME)
        outFile.writeText(yaml, Charsets.UTF_8)
        return outFile
    }

    private fun buildContentBlockingSettings(
        config: BrowserEngineConfig
    ): ContentBlocking.Settings {
        return ContentBlocking.Settings.Builder()
            .antiTracking(toAntiTrackingFlags(config.trackingLevel))
            .safeBrowsing(toSafeBrowsingFlags(config.safeBrowsingEnabled))
            .cookieBehavior(toCookieBehavior(config))
            .enhancedTrackingProtectionLevel(toEtpLevel(config.trackingLevel))
            .strictSocialTrackingProtection(config.trackingLevel == TrackingProtectionLevel.STRICT)
            .build()
    }

    private fun toAntiTrackingFlags(level: TrackingProtectionLevel): Int = when (level) {
        TrackingProtectionLevel.OFF -> ContentBlocking.AntiTracking.NONE
        TrackingProtectionLevel.STANDARD -> ContentBlocking.AntiTracking.DEFAULT
        TrackingProtectionLevel.STRICT -> ContentBlocking.AntiTracking.STRICT
    }

    private fun toSafeBrowsingFlags(enabled: Boolean): Int =
        if (enabled) ContentBlocking.SafeBrowsing.DEFAULT else ContentBlocking.SafeBrowsing.NONE

    private fun toCookieBehavior(config: BrowserEngineConfig): Int = when {
        config.trackingLevel == TrackingProtectionLevel.OFF ->
            ContentBlocking.CookieBehavior.ACCEPT_ALL
        config.blockThirdPartyCookies ->
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
        else ->
            ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
    }

    private fun toEtpLevel(level: TrackingProtectionLevel): Int = when (level) {
        TrackingProtectionLevel.OFF -> ContentBlocking.EtpLevel.NONE
        TrackingProtectionLevel.STANDARD -> ContentBlocking.EtpLevel.DEFAULT
        TrackingProtectionLevel.STRICT -> ContentBlocking.EtpLevel.STRICT
    }

    private fun toGeckoColorScheme(scheme: EngineColorScheme): Int = when (scheme) {
        EngineColorScheme.SYSTEM -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
        EngineColorScheme.LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        EngineColorScheme.DARK -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
    }

    private fun escapeYaml(input: String): String =
        input.replace("\\", "").replace("\"", "").replace("\n", "").replace("\r", "").trim()
}

suspend fun <T> GeckoResult<T>.awaitGecko(): T? =
    suspendCancellableCoroutine { cont ->
        this.then<Void>(
            { value ->
                if (cont.isActive) cont.resume(value)
                null
            },
            { throwable ->
                if (cont.isActive) cont.resumeWithException(throwable)
                null
            }
        )
    }
