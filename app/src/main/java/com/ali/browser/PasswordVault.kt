package com.ali.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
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
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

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
        return keyGen.generateKey()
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
}
