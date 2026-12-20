package com.ali.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri

enum class SitePermType {
    LOCATION, NOTIFICATIONS, CAMERA, MICROPHONE
}

enum class SitePermDecision {
    ASK, ALLOW, DENY
}

data class SitePermissionRule(
    val host: String,
    val type: SitePermType,
    val decision: SitePermDecision
)

class SitePermissionsStore(private val context: Context) :
    SQLiteOpenHelper(context, "ali_site_perms.db", null, 1) {

    private val prefs = context.getSharedPreferences("ali_security_prefs", Context.MODE_PRIVATE)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS site_permissions (
                host TEXT NOT NULL,
                perm_type TEXT NOT NULL,
                decision TEXT NOT NULL,
                PRIMARY KEY (host, perm_type)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun isAdTrackerBlockEnabled(): Boolean = prefs.getBoolean("ad_tracker_block", true)
    fun setAdTrackerBlockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("ad_tracker_block", enabled).apply()
        GeckoEngine.updateContentBlocking(context, enabled, isBlockThirdPartyCookiesEnabled())
    }

    fun isBlockThirdPartyCookiesEnabled(): Boolean = prefs.getBoolean("block_3p_cookies", true)
    fun setBlockThirdPartyCookiesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("block_3p_cookies", enabled).apply()
        GeckoEngine.updateContentBlocking(context, isAdTrackerBlockEnabled(), enabled)
    }

    fun getWhitelistedHosts(): Set<String> {
        return prefs.getStringSet("adblock_whitelist", emptySet())?.toSet() ?: emptySet()
    }

    fun isHostWhitelisted(urlOrHost: String?): Boolean {
        val host = extractHost(urlOrHost).ifBlank { urlOrHost?.trim()?.lowercase().orEmpty() }
            .removePrefix("www.")
        if (host.isBlank()) return false
        return getWhitelistedHosts().contains(host)
    }

    fun setHostWhitelisted(urlOrHost: String?, whitelisted: Boolean) {
        val host = extractHost(urlOrHost).ifBlank { urlOrHost?.trim()?.lowercase().orEmpty() }
            .removePrefix("www.")
        if (host.isBlank()) return
        val next = getWhitelistedHosts().toMutableSet()
        if (whitelisted) next.add(host) else next.remove(host)
        prefs.edit().putStringSet("adblock_whitelist", next).apply()
    }

    fun extractHost(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return try {
            val normalized = if (url.startsWith("http", true)) url else "https://$url"
            Uri.parse(normalized).host?.lowercase().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun getDecision(url: String?, type: SitePermType): SitePermDecision {
        val host = extractHost(url)
        if (host.isBlank()) return SitePermDecision.ASK
        readableDatabase.query(
            "site_permissions",
            arrayOf("decision"),
            "host=? AND perm_type=?",
            arrayOf(host, type.name),
            null, null, null, "1"
        ).use { c ->
            if (c.moveToFirst()) {
                return try {
                    SitePermDecision.valueOf(c.getString(0))
                } catch (_: Exception) {
                    SitePermDecision.ASK
                }
            }
        }
        return SitePermDecision.ASK
    }

    fun setDecision(host: String, type: SitePermType, decision: SitePermDecision) {
        val cleanHost = host.trim().lowercase()
        if (cleanHost.isBlank()) return
        if (decision == SitePermDecision.ASK) {
            writableDatabase.delete(
                "site_permissions",
                "host=? AND perm_type=?",
                arrayOf(cleanHost, type.name)
            )
            return
        }
        val cv = ContentValues().apply {
            put("host", cleanHost)
            put("perm_type", type.name)
            put("decision", decision.name)
        }
        writableDatabase.insertWithOnConflict(
            "site_permissions",
            null,
            cv,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun getAllRules(): List<SitePermissionRule> {
        val list = mutableListOf<SitePermissionRule>()
        readableDatabase.query(
            "site_permissions",
            null, null, null, null, null,
            "host ASC, perm_type ASC"
        ).use { c ->
            while (c.moveToNext()) {
                val host = c.getString(c.getColumnIndexOrThrow("host"))
                val type = runCatching {
                    SitePermType.valueOf(c.getString(c.getColumnIndexOrThrow("perm_type")))
                }.getOrNull() ?: continue
                val dec = runCatching {
                    SitePermDecision.valueOf(c.getString(c.getColumnIndexOrThrow("decision")))
                }.getOrDefault(SitePermDecision.ASK)
                list.add(SitePermissionRule(host, type, dec))
            }
        }
        return list
    }

    fun clearHostRules(host: String) {
        writableDatabase.delete("site_permissions", "host=?", arrayOf(host.trim().lowercase()))
    }
}
