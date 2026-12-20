package com.ali.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class PasswordEntry(
    val id: Long,
    val site: String,
    val username: String,
    val password: String,
    val updatedAt: Long
)

class PasswordVault(context: Context) :
    SQLiteOpenHelper(context, "ali_password_vault.db", null, 1) {

    companion object {
        private const val KEY_ALIAS = "ali_browser_vault_aes_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        @Volatile
        private var cachedKey: SecretKey? = null
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS passwords (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                site TEXT NOT NULL,
                username TEXT NOT NULL,
                password_enc TEXT NOT NULL,
                iv_b64 TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun getOrCreateKey(): SecretKey {
        cachedKey?.let { return it }
        synchronized(PasswordVault::class.java) {
            cachedKey?.let { return it }
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) {
                cachedKey = existing
                return existing
            }
            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            val created = keyGen.generateKey()
            cachedKey = created
            return created
        }
    }

    private fun encrypt(plainText: String): Pair<String, String> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(encrypted, Base64.NO_WRAP) to
            Base64.encodeToString(iv, Base64.NO_WRAP)
    }

    private fun decrypt(encB64: String, ivB64: String): String {
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(Base64.decode(encB64, Base64.NO_WRAP))
            String(plain, Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun saveEntry(site: String, username: String, password: String): Long {
        val (enc, iv) = encrypt(password)
        val cv = ContentValues().apply {
            put("site", site.trim())
            put("username", username.trim())
            put("password_enc", enc)
            put("iv_b64", iv)
            put("updated_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("passwords", null, cv)
    }

    fun updateEntry(id: Long, site: String, username: String, password: String) {
        val (enc, iv) = encrypt(password)
        val cv = ContentValues().apply {
            put("site", site.trim())
            put("username", username.trim())
            put("password_enc", enc)
            put("iv_b64", iv)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.update("passwords", cv, "id=?", arrayOf(id.toString()))
    }

    fun upsertLogin(site: String, username: String, password: String) {
        val cleanSite = site.trim()
        val cleanUser = username.trim()
        if (cleanSite.isBlank() || password.isBlank()) return
        val existing = findMatchingForUrl(cleanSite).firstOrNull {
            it.username.equals(cleanUser, ignoreCase = true)
        }
        if (existing != null) {
            updateEntry(existing.id, existing.site, cleanUser, password)
        } else {
            saveEntry(cleanSite, cleanUser, password)
        }
    }

    fun deleteEntry(id: Long) {
        writableDatabase.delete("passwords", "id=?", arrayOf(id.toString()))
    }

    fun getAllEntries(query: String = ""): List<PasswordEntry> {
        val list = mutableListOf<PasswordEntry>()
        val cleanQ = query.trim()
        val selection = if (cleanQ.isBlank()) null else "site LIKE ? OR username LIKE ?"
        val args = if (cleanQ.isBlank()) null else arrayOf("%$cleanQ%", "%$cleanQ%")
        readableDatabase.query(
            "passwords", null, selection, args, null, null, "updated_at DESC"
        ).use { c ->
            while (c.moveToNext()) {
                val enc = c.getString(c.getColumnIndexOrThrow("password_enc"))
                val iv = c.getString(c.getColumnIndexOrThrow("iv_b64"))
                list.add(
                    PasswordEntry(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        site = c.getString(c.getColumnIndexOrThrow("site")),
                        username = c.getString(c.getColumnIndexOrThrow("username")),
                        password = decrypt(enc, iv),
                        updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"))
                    )
                )
            }
        }
        return list
    }

    /**
     * Fast domain lookup: filters in SQLite first and only decrypts matching entries.
     */
    fun findMatchingForUrl(urlOrHost: String): List<PasswordEntry> {
        val raw = urlOrHost.trim()
        if (raw.isBlank()) return emptyList()
        val host = extractCleanHost(raw)
        if (host.isBlank()) return emptyList()

        val rootDomain = extractRootDomain(host)
        val candidates = mutableListOf<PasswordEntry>()

        // Pre-filter rows in SQLite so we avoid decrypting the entire vault on every login form
        readableDatabase.query(
            "passwords",
            null,
            "LOWER(site) LIKE ? OR LOWER(site) LIKE ?",
            arrayOf("%$host%", "%$rootDomain%"),
            null,
            null,
            "updated_at DESC"
        ).use { c ->
            while (c.moveToNext()) {
                val site = c.getString(c.getColumnIndexOrThrow("site"))
                val savedHost = extractCleanHost(site)
                if (savedHost == host || host.endsWith(".$savedHost") || savedHost.endsWith(".$host")) {
                    val enc = c.getString(c.getColumnIndexOrThrow("password_enc"))
                    val iv = c.getString(c.getColumnIndexOrThrow("iv_b64"))
                    candidates.add(
                        PasswordEntry(
                            id = c.getLong(c.getColumnIndexOrThrow("id")),
                            site = site,
                            username = c.getString(c.getColumnIndexOrThrow("username")),
                            password = decrypt(enc, iv),
                            updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"))
                        )
                    )
                }
            }
        }
        return candidates
    }

    private fun extractCleanHost(urlOrHost: String): String {
        val trimmed = urlOrHost.trim()
        return try {
            val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else {
                "https://$trimmed"
            }
            Uri.parse(normalized).host?.lowercase()?.removePrefix("www.").orEmpty()
                .ifBlank { trimmed.lowercase().removePrefix("www.") }
        } catch (_: Exception) {
            trimmed.lowercase().removePrefix("www.")
        }
    }

    private fun extractRootDomain(host: String): String {
        val parts = host.split('.')
        return if (parts.size >= 2) {
            parts.takeLast(2).joinToString(".")
        } else {
            host
        }
    }

    fun importFromCsv(csvText: String): Int {
        val rows = parseCsvRows(csvText)
        if (rows.isEmpty()) return 0

        val header = rows.first().map { it.trim().removePrefix("\uFEFF").lowercase() }
        val urlIdx = header.indexOfFirst { it in listOf("url", "origin", "website", "site", "login_uri") }
        val nameIdx = header.indexOfFirst { it in listOf("name", "title") }
        val userIdx = header.indexOfFirst { it in listOf("username", "user", "login", "email", "login_username") }
        val passIdx = header.indexOfFirst { it in listOf("password", "pass", "login_password") }

        val hasHeader = passIdx >= 0 || urlIdx >= 0 || userIdx >= 0
        val startIndex = if (hasHeader) 1 else 0

        val existingKeys = getAllEntries().map {
            "${it.site.lowercase()}|${it.username.lowercase()}|${it.password}"
        }.toMutableSet()

        var imported = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (i in startIndex until rows.size) {
                val cols = rows[i]
                if (cols.isEmpty()) continue

                val rawUrl = if (hasHeader && urlIdx in cols.indices) cols[urlIdx].trim()
                else if (cols.size >= 4) cols[1].trim() else cols.getOrNull(0)?.trim().orEmpty()

                val rawName = if (hasHeader && nameIdx in cols.indices) cols[nameIdx].trim() else ""
                val site = rawUrl.ifBlank { rawName }

                val username = if (hasHeader && userIdx in cols.indices) cols[userIdx].trim()
                else if (cols.size >= 4) cols[2].trim() else cols.getOrNull(1)?.trim().orEmpty()

                val password = if (hasHeader && passIdx in cols.indices) cols[passIdx]
                else if (cols.size >= 4) cols[3] else cols.getOrNull(2).orEmpty()

                if (site.isBlank() || password.isBlank()) continue

                val key = "${site.lowercase()}|${username.lowercase()}|$password"
                if (key in existingKeys) continue

                saveEntry(site = site, username = username, password = password)
                existingKeys.add(key)
                imported++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return imported
    }

    fun exportToCsv(): String {
        val sb = StringBuilder()
        sb.appendLine("name,url,username,password")
        getAllEntries().forEach { e ->
            sb.appendLine("${csvEscape(e.site)},${csvEscape(e.site)},${csvEscape(e.username)},${csvEscape(e.password)}")
        }
        return sb.toString()
    }

    private fun csvEscape(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else value
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val result = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else inQuotes = false
                } else field.append(ch)
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> Unit
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        if (currentRow.any { it.isNotBlank() }) result.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotBlank() }) result.add(currentRow.toList())
        }
        return result
    }
}
