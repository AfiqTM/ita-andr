package com.afiq.italeem

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Server-verified access gate + runtime APK signature check.
 * The allowlist lives in Cloudflare KV (`android_allowed`), NOT in the APK, and the APK never ships ACCESS_KEY.
 */
object ServerGate {
    const val BASE_URL = "https://italeem-auto-attendance.mod-italeem.workers.dev"

    // SHA-256 fingerprint of italeem.keystore (checked at runtime so re-signed / tampered APKs refuse access)
    private const val EXPECTED_CERT_SHA256 =
        "9E:3F:83:8E:50:0D:DB:31:BE:E5:73:0F:27:66:0C:5D:F3:86:BF:01:79:F7:98:1C:BB:24:EF:3F:0A:9E:32:3B"

    private const val KEY_USER_TOKEN = "server_gate_user_token"

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    sealed interface Result {
        data class Allowed(val sessionToken: String) : Result
        data class Denied(val message: String) : Result
        data class Unreachable(val message: String) : Result
    }

    @Serializable
    private data class CheckRequest(val token: String)

    @Serializable
    private data class CheckResponse(
        val ok: Boolean = false,
        val sessionToken: String? = null,
        val error: String? = null,
    )

    var userToken: String
        get() = Prefs.secure.getString(KEY_USER_TOKEN, "") ?: ""
        set(value) {
            if (value.isEmpty()) Prefs.secure.edit().remove(KEY_USER_TOKEN).apply()
            else Prefs.secure.edit().putString(KEY_USER_TOKEN, value).apply()
        }

    fun clearToken() {
        userToken = ""
    }

    /** Returns false if the APK was re-signed with a different certificate than italeem.keystore. */
    fun verifySignature(context: Context): Boolean {
        return try {
            val pm = context.packageManager
            val pkg = context.packageName
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
            if (certBytes == null) return false
            val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
            val actual = digest.joinToString(":") { "%02X".format(it) }
            actual.equals(EXPECTED_CERT_SHA256, ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    /** Verifies the Moodle wstoken against the Cloudflare Worker allowlist (`POST /auth/check`). */
    suspend fun verify(wstoken: String): Result = withContext(Dispatchers.IO) {
        try {
            val payload = json.encodeToString(CheckRequest.serializer(), CheckRequest(wstoken))
            val req = Request.Builder()
                .url("$BASE_URL/auth/check")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                val parsed = runCatching { json.decodeFromString(CheckResponse.serializer(), body) }.getOrNull()
                when {
                    res.isSuccessful && parsed?.ok == true && !parsed.sessionToken.isNullOrEmpty() -> {
                        userToken = parsed.sessionToken
                        Result.Allowed(parsed.sessionToken)
                    }
                    res.code == 403 -> {
                        clearToken()
                        Result.Denied(parsed?.error ?: "Your name is not allowed to use the app")
                    }
                    res.code == 401 -> {
                        Result.Denied(parsed?.error ?: "Invalid iTa'leem session")
                    }
                    else -> Result.Unreachable("Couldn't verify access right now (HTTP ${res.code}). Try again in a moment.")
                }
            }
        } catch (_: Exception) {
            Result.Unreachable("Couldn't verify access right now. Check your internet connection and try again.")
        }
    }
}
