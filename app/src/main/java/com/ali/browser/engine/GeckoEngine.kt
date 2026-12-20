package com.ali.browser

import android.content.Context
import android.graphics.Bitmap
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController

object GeckoEngine {
    @Volatile
    private var runtime: GeckoRuntime? = null

    fun getRuntime(context: Context): GeckoRuntime {
        return runtime ?: synchronized(this) {
            runtime ?: buildRuntime(context.applicationContext).also { runtime = it }
        }
    }

    private fun buildRuntime(appContext: Context): GeckoRuntime {
        val cbSettings = ContentBlocking.Settings.Builder()
            .antiTracking(ContentBlocking.AntiTracking.DEFAULT)
            .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
            .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS)
            .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT)
            .build()

        val settings = GeckoRuntimeSettings.Builder()
            .javaScriptEnabled(true)
            .automaticFontSizeAdjustment(true)
            .doubleTapZoomingEnabled(true)
            .consoleOutput(false)
            .contentBlocking(cbSettings)
            .build()
        return GeckoRuntime.create(appContext, settings)
    }

    fun updateContentBlocking(context: Context, adTrackerBlock: Boolean, blockThirdPartyCookies: Boolean) {
        val rt = getRuntime(context)
        val cb = rt.settings.contentBlocking
        cb.setAntiTracking(
            if (adTrackerBlock) ContentBlocking.AntiTracking.DEFAULT
            else ContentBlocking.AntiTracking.NONE
        )
        cb.setEnhancedTrackingProtectionLevel(
            if (adTrackerBlock) ContentBlocking.EtpLevel.STRICT
            else ContentBlocking.EtpLevel.NONE
        )
        cb.setCookieBehavior(
            if (blockThirdPartyCookies) ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
            else ContentBlocking.CookieBehavior.ACCEPT_ALL
        )
    }

    fun clearBrowserData(
        context: Context,
        clearCache: Boolean,
        clearCookies: Boolean,
        onDone: (Boolean) -> Unit
    ) {
        var flags = 0L
        if (clearCache) flags = flags or StorageController.ClearFlags.ALL_CACHES
        if (clearCookies) flags = flags or StorageController.ClearFlags.COOKIES
        if (clearCache) {
            try {
                context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            } catch (_: Exception) {
            }
        }
        if (flags == 0L) {
            onDone(true)
            return
        }
        try {
            getRuntime(context).storageController.clearData(flags).accept(
                { _ -> onDone(true) },
                { _ -> onDone(false) }
            )
        } catch (_: Exception) {
            onDone(false)
        }
    }

    fun createSession(
        isIncognito: Boolean,
        desktopMode: Boolean
    ): GeckoSession {
        val sessionSettings = GeckoSessionSettings.Builder()
            .usePrivateMode(isIncognito)
            .userAgentMode(
                if (desktopMode) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            )
            .build()
        return GeckoSession(sessionSettings)
    }

    fun captureThumbnail(geckoView: GeckoView?, onCaptured: (Bitmap?) -> Unit) {
        if (geckoView == null) {
            onCaptured(null)
            return
        }
        try {
            geckoView.capturePixels().accept(
                { bitmap ->
                    if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
                        val targetW = 320
                        val targetH = ((bitmap.height.toFloat() / bitmap.width.toFloat()) * targetW)
                            .toInt()
                            .coerceIn(180, 560)
                        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
                        onCaptured(scaled)
                    } else {
                        onCaptured(null)
                    }
                },
                { _ -> onCaptured(null) }
            )
        } catch (_: Throwable) {
            onCaptured(null)
        }
    }
}
