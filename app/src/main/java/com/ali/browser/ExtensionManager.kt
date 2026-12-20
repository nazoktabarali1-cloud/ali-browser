package com.ali.browser

import android.content.Context
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

data class AmoAddonSuggestion(
    val id: String,
    val name: String,
    val summaryFa: String,
    val summaryEn: String,
    val amoUrl: String,
    val xpiUrl: String
)

data class InstalledExtensionInfo(
    val extension: WebExtension,
    val id: String,
    val name: String,
    val version: String,
    val enabled: Boolean
)

object ExtensionManager {

    val featuredAmoAddons = listOf(
        AmoAddonSuggestion(
            id = "ublock",
            name = "uBlock Origin",
            summaryFa = "مسدودکننده سبک تبلیغات و ردیاب‌ها",
            summaryEn = "Efficient ad and tracker blocker",
            amoUrl = "https://addons.mozilla.org/en-US/firefox/addon/ublock-origin/",
            xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi"
        ),
        AmoAddonSuggestion(
            id = "darkreader",
            name = "Dark Reader",
            summaryFa = "حالت تاریک هوشمند برای همه سایت‌ها",
            summaryEn = "Dark mode for every website",
            amoUrl = "https://addons.mozilla.org/en-US/firefox/addon/darkreader/",
            xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/darkreader/latest.xpi"
        ),
        AmoAddonSuggestion(
            id = "privacybadger",
            name = "Privacy Badger",
            summaryFa = "مسدودسازی خودکار ردیاب‌های پنهان",
            summaryEn = "Blocks invisible trackers automatically",
            amoUrl = "https://addons.mozilla.org/en-US/firefox/addon/privacy-badger17/",
            xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/privacy-badger17/latest.xpi"
        ),
        AmoAddonSuggestion(
            id = "bitwarden",
            name = "Bitwarden",
            summaryFa = "مدیریت رمز عبور متن‌باز",
            summaryEn = "Open-source password manager",
            amoUrl = "https://addons.mozilla.org/en-US/firefox/addon/bitwarden-password-manager/",
            xpiUrl = "https://addons.mozilla.org/firefox/downloads/latest/bitwarden-password-manager/latest.xpi"
        )
    )

    fun listInstalled(context: Context, onResult: (List<InstalledExtensionInfo>) -> Unit) {
        val controller = GeckoEngine.getRuntime(context).webExtensionController
        controller.list().accept(
            { list ->
                val mapped = list.orEmpty().map { ext ->
                    InstalledExtensionInfo(
                        extension = ext,
                        id = ext.id,
                        name = ext.metaData?.name ?: ext.id,
                        version = ext.metaData?.version.orEmpty(),
                        enabled = ext.metaData?.enabled ?: true
                    )
                }
                onResult(mapped)
            },
            { _ -> onResult(emptyList()) }
        )
    }

    fun installFromUrl(
        context: Context,
        xpiUrl: String,
        onComplete: (Boolean, String) -> Unit
    ) {
        val clean = xpiUrl.trim()
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) {
            onComplete(false, "Invalid URL")
            return
        }
        val controller = GeckoEngine.getRuntime(context).webExtensionController
        controller.install(clean).accept(
            { ext ->
                onComplete(true, ext?.metaData?.name ?: "Installed")
            },
            { err ->
                onComplete(false, err?.message ?: "Install failed")
            }
        )
    }

    fun setEnabled(
        context: Context,
        info: InstalledExtensionInfo,
        enable: Boolean,
        onDone: () -> Unit
    ) {
        val controller = GeckoEngine.getRuntime(context).webExtensionController
        val res = if (enable) {
            controller.enable(info.extension, WebExtensionController.EnableSource.USER)
        } else {
            controller.disable(info.extension, WebExtensionController.EnableSource.USER)
        }
        res.accept({ _ -> onDone() }, { _ -> onDone() })
    }

    fun uninstall(context: Context, info: InstalledExtensionInfo, onDone: () -> Unit) {
        val controller = GeckoEngine.getRuntime(context).webExtensionController
        controller.uninstall(info.extension).accept({ _ -> onDone() }, { _ -> onDone() })
    }
}
