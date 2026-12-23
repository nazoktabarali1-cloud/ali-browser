package com.ali.browser

import android.content.Context
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.io.File

object BrowserWebExtensionBridge {

    fun installOrApplyBlocker(context: Context, runtime: GeckoRuntime, enabled: Boolean) {
        val level = if (enabled) {
            org.mozilla.geckoview.ContentBlocking.AntiTracking.DEFAULT or
                org.mozilla.geckoview.ContentBlocking.AntiTracking.AD or
                org.mozilla.geckoview.ContentBlocking.AntiTracking.SOCIAL or
                org.mozilla.geckoview.ContentBlocking.AntiTracking.CRYPTOMINING
        } else {
            org.mozilla.geckoview.ContentBlocking.AntiTracking.NONE
        }
        runtime.settings.contentBlocking.setAntiTracking(level)
        runtime.settings.contentBlocking.setSafeBrowsing(
            org.mozilla.geckoview.ContentBlocking.SafeBrowsing.DEFAULT
        )
    }

    /**
     * Enables installing a local .xpi WebExtension file (e.g. uBlock Origin / Dark Reader).
     */
    fun installXpiFromFile(
        runtime: GeckoRuntime,
        xpiFile: File,
        onResult: (Result<WebExtension>) -> Unit
    ) {
        val uri = "file://${xpiFile.absolutePath}"
        runtime.webExtensionController.install(uri).accept(
            { ext ->
                if (ext != null) onResult(Result.success(ext))
                else onResult(Result.failure(IllegalStateException("Extension returned null")))
            },
            { err ->
                onResult(Result.failure(err ?: IllegalStateException("Install failed")))
            }
        )
    }

    /**
     * Keeps audio playing in background when the screen turns off or app moves to background.
     */
    fun enableBackgroundAudio(session: GeckoSession?, enabled: Boolean) {
        if (session == null) return
        val script = if (enabled) {
            """
            (function(){
              Object.defineProperty(document,'hidden',{get:()=>false,configurable:true});
              Object.defineProperty(document,'visibilityState',{get:()=>'visible',configurable:true});
              window.addEventListener('visibilitychange', e => e.stopImmediatePropagation(), true);
            })();
            """.trimIndent()
        } else {
            "void(0);"
        }
        session.loadUri("javascript:${android.net.Uri.encode(script)}")
    }
}
