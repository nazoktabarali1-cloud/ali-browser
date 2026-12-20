package com.ali.browser

import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.GeckoResult

class BrowserAutofillDelegate(
    private val vault: PasswordVault
) : Autocomplete.StorageDelegate {

    override fun onLoginFetch(domain: String): GeckoResult<Array<Autocomplete.LoginEntry>> {
        val matches = vault.findMatchingForUrl(domain)
        val entries = matches.map { item ->
            val origin = if (item.site.startsWith("http", ignoreCase = true)) {
                item.site
            } else {
                "https://${item.site}"
            }
            Autocomplete.LoginEntry.Builder()
                .guid("ali_pw_${item.id}")
                .origin(origin)
                .username(item.username)
                .password(item.password)
                .build()
        }.toTypedArray()
        return GeckoResult.fromValue(entries)
    }

    override fun onLoginSave(login: Autocomplete.LoginEntry) {
        val origin = login.origin
        val user = login.username
        val pass = login.password
        if (origin.isNotBlank() && pass.isNotBlank()) {
            vault.upsertLogin(origin, user, pass)
        }
    }

    override fun onLoginUsed(login: Autocomplete.LoginEntry, usedFields: Int) {
        // Login entry used successfully; no extra write needed
    }
}
