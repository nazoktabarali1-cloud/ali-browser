package com.ali.browser

import android.os.Handler
import android.os.Looper
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult
import java.util.concurrent.Executors

class BrowserAutofillDelegate(
    private val vault: PasswordVault
) : Autocomplete.StorageDelegate {

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onLoginFetch(domain: String): GeckoResult<Array<Autocomplete.LoginEntry>> {
        val result = GeckoResult<Array<Autocomplete.LoginEntry>>()
        val cleanDomain = domain.trim()
        if (cleanDomain.isBlank()) {
            result.complete(emptyArray())
            return result
        }

        executor.execute {
            val entries = try {
                vault.findMatchingForUrl(cleanDomain).map { item ->
                    val origin = normalizeOrigin(item.site, cleanDomain)
                    Autocomplete.LoginEntry.Builder()
                        .guid("ali_pw_${item.id}")
                        .origin(origin)
                        .username(item.username)
                        .password(item.password)
                        .build()
                }.toTypedArray()
            } catch (_: Exception) {
                emptyArray()
            }
            mainHandler.post {
                result.complete(entries)
            }
        }
        return result
    }

    override fun onLoginSave(login: Autocomplete.LoginEntry) {
        val origin = login.origin
        val user = login.username
        val pass = login.password
        if (origin.isNotBlank() && pass.isNotBlank()) {
            executor.execute {
                try {
                    vault.upsertLogin(origin, user, pass)
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onLoginUsed(login: Autocomplete.LoginEntry, usedFields: Int) {
        // No extra DB write needed on main thread
    }

    private fun normalizeOrigin(site: String, fallbackDomain: String): String {
        val raw = site.trim()
        val withScheme = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
            raw
        } else {
            "https://${raw.ifBlank { fallbackDomain }}"
        }
        return try {
            val uri = android.net.Uri.parse(withScheme)
            val scheme = uri.scheme?.lowercase() ?: "https"
            val host = uri.host ?: fallbackDomain
            val port = if (uri.port > 0) ":${uri.port}" else ""
            "$scheme://$host$port"
        } catch (_: Exception) {
            "https://$fallbackDomain"
        }
    }
}
