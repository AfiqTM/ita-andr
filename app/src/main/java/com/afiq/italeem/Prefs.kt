package com.afiq.italeem

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** plain = harmless settings; secure = token + website cookie (Android Keystore backed, like the iOS Keychain). */
object Prefs {
    lateinit var appContext: Context
    lateinit var plain: SharedPreferences
    lateinit var secure: SharedPreferences

    fun init(c: Context) {
        appContext = c.applicationContext
        plain = c.getSharedPreferences("italeem", Context.MODE_PRIVATE)
        secure = try {
            val key = MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                c, "italeem_secure", key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            c.getSharedPreferences("italeem_secure_fallback", Context.MODE_PRIVATE)
        }
    }

    fun saveSession(s: Session) {
        secure.edit().putString("session", AppJson.encodeToString(Session.serializer(), s)).apply()
    }

    fun loadSession(): Session? = try {
        secure.getString("session", null)?.let { AppJson.decodeFromString(Session.serializer(), it) }
    } catch (e: Exception) { null }

    fun deleteSession() { secure.edit().remove("session").apply() }

    // Cached identity so names / widget sync work offline
    fun saveSite(s: SiteInfo) {
        plain.edit().putString("site", AppJson.encodeToString(SiteInfo.serializer(), s)).apply()
    }
    fun loadSite(): SiteInfo? = try {
        plain.getString("site", null)?.let { AppJson.decodeFromString(SiteInfo.serializer(), it) }
    } catch (e: Exception) { null }
    fun deleteSite() { plain.edit().remove("site").apply() }
}
