package com.afiq.italeem

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// MARK: - Unified IIUM Accounts: iTa'leem Saved Login (with TOTP Authenticator) + Recent Login Logs

@Serializable
data class LoginLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val service: String,
    val detail: String,
    val ok: Boolean,
    val atMillis: Long = System.currentTimeMillis()
)

object IIUMLoginStore {
    private const val KEY_LOGS = "iium.login.logs.v1"
    private const val KEY_ITALEEM_ENABLED = "iium.italeem.enabled"
    private const val KEY_ITALEEM_MATRIC = "iium.italeem.matric"
    private const val KEY_ITALEEM_LAST = "iium.italeem.lastLogin"
    private const val SEC_MATRIC = "iium.italeem.sec.matric"
    private const val SEC_PASSWORD = "iium.italeem.sec.password"
    private const val SEC_TOTP = "iium.italeem.sec.totp"
    private const val SEC_ONE_TIME_OTP = "iium.italeem.sec.otp"
    private const val MAX_LOGS = 20

    var italeemEnabled by mutableStateOf(false)
        private set
    var italeemMatric by mutableStateOf("")
        private set
    var hasTotpSecret by mutableStateOf(false)
        private set
    var hasOneTimeOtp by mutableStateOf(false)
        private set
    var italeemLastLoginMillis by mutableStateOf<Long?>(null)
        private set
    var logs by mutableStateOf<List<LoginLogEntry>>(emptyList())
        private set

    private var loaded = false

    fun loadIfNeeded() {
        if (loaded) return
        loaded = true
        val p = Prefs.plain
        italeemMatric = p.getString(KEY_ITALEEM_MATRIC, "").orEmpty()
        italeemLastLoginMillis = p.getLong(KEY_ITALEEM_LAST, 0L).takeIf { it > 0L }
        val savedSecret = Prefs.secure.getString(SEC_TOTP, "").orEmpty()
        val savedOtp = Prefs.secure.getString(SEC_ONE_TIME_OTP, "").orEmpty()
        val savedPass = Prefs.secure.getString(SEC_PASSWORD, "").orEmpty()
        hasTotpSecret = savedSecret.isNotEmpty()
        hasOneTimeOtp = savedOtp.length == 6
        italeemEnabled = p.getBoolean(KEY_ITALEEM_ENABLED, false) && italeemMatric.isNotEmpty() && savedPass.isNotEmpty()
        logs = tryOrNull {
            p.getString(KEY_LOGS, null)?.let { AppJson.decodeFromString(ListSerializer(LoginLogEntry.serializer()), it) }
        } ?: emptyList()
    }

    /** True if [raw] is a 6-digit Authenticator code (spaces/dashes allowed). */
    fun isSixDigitCode(raw: String): Boolean {
        val t = raw.trim()
        if (t.isEmpty() || !t.all { it.isDigit() || it == ' ' || it == '-' }) return false
        return t.count { it.isDigit() } == 6
    }

    /** Extracts a normalized Base32 secret from either a raw setup key or an otpauth:// URI. */
    fun extractBase32Secret(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val extracted = if (trimmed.contains("secret=", ignoreCase = true)) {
            Regex("""[?&]secret=([^&\s]+)""", RegexOption.IGNORE_CASE)
                .find(trimmed)?.groupValues?.getOrNull(1) ?: trimmed
        } else {
            trimmed
        }
        return extracted
            .uppercase(Locale.US)
            .filter { it in 'A'..'Z' || it in '2'..'7' }
    }

    fun saveItaleemCredentials(matric: String, password: String, totpRaw: String) {
        loadIfNeeded()
        val cleanMatric = matric.trim()
        val isOtp = isSixDigitCode(totpRaw)
        val cleanOtp = if (isOtp) totpRaw.filter { it.isDigit() } else ""
        val cleanSecret = if (isOtp) "" else extractBase32Secret(totpRaw)
        val se = Prefs.secure.edit()
            .putString(SEC_MATRIC, cleanMatric)
            .putString(SEC_PASSWORD, password)
        when {
            isOtp -> se.putString(SEC_ONE_TIME_OTP, cleanOtp).remove(SEC_TOTP)
            cleanSecret.isNotEmpty() -> se.putString(SEC_TOTP, cleanSecret).remove(SEC_ONE_TIME_OTP)
            else -> se.remove(SEC_TOTP).remove(SEC_ONE_TIME_OTP)
        }
        se.apply()

        italeemMatric = cleanMatric
        hasTotpSecret = cleanSecret.isNotEmpty()
        hasOneTimeOtp = isOtp
        italeemEnabled = cleanMatric.isNotEmpty() && password.isNotEmpty()
        Prefs.plain.edit()
            .putBoolean(KEY_ITALEEM_ENABLED, italeemEnabled)
            .putString(KEY_ITALEEM_MATRIC, cleanMatric)
            .apply()

        recordLog(
            service = "iTa'leem",
            detail = when {
                hasTotpSecret -> "Saved login + Authenticator key"
                hasOneTimeOtp -> "Saved login + 2FA code"
                else -> "Saved login enabled"
            },
            ok = true
        )
    }

    fun clearItaleemCredentials() {
        loadIfNeeded()
        Prefs.secure.edit()
            .remove(SEC_MATRIC)
            .remove(SEC_PASSWORD)
            .remove(SEC_TOTP)
            .remove(SEC_ONE_TIME_OTP)
            .apply()
        italeemEnabled = false
        italeemMatric = ""
        hasTotpSecret = false
        hasOneTimeOtp = false
        Prefs.plain.edit()
            .putBoolean(KEY_ITALEEM_ENABLED, false)
            .remove(KEY_ITALEEM_MATRIC)
            .apply()
        recordLog("iTa'leem", "Saved login removed", true)
    }

    /** Returns the active 6-digit OTP to auto-fill: live TOTP from setup key, or saved 6-digit code. */
    fun activeOtpForLogin(): String? =
        currentTotpCode()?.first ?: Prefs.secure.getString(SEC_ONE_TIME_OTP, "")?.takeIf { it.length == 6 }

    fun loadItaleemCredentials(): Triple<String, String, String>? {
        val m = Prefs.secure.getString(SEC_MATRIC, "").orEmpty()
        val p = Prefs.secure.getString(SEC_PASSWORD, "").orEmpty()
        val t = Prefs.secure.getString(SEC_TOTP, "").orEmpty()
        return if (m.isNotEmpty() && p.isNotEmpty()) Triple(m, p, t) else null
    }

    /** Generates the current 6-digit RFC 6238 TOTP code and seconds remaining in the 30s window. */
    fun currentTotpCode(nowMillis: Long = System.currentTimeMillis()): Pair<String, Int>? {
        val secret = Prefs.secure.getString(SEC_TOTP, "").orEmpty()
        if (secret.isEmpty()) return null
        val key = decodeBase32(secret) ?: return null
        val epochSec = nowMillis / 1000L
        val counter = epochSec / 30L
        val remaining = (30L - (epochSec % 30L)).toInt()
        return try {
            val mac = Mac.getInstance("HmacSHA1")
            mac.init(SecretKeySpec(key, "HmacSHA1"))
            val data = ByteBuffer.allocate(8).putLong(counter).array()
            val hash = mac.doFinal(data)
            val offset = hash[hash.size - 1].toInt() and 0x0F
            val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
            val otp = (binary % 1_000_000).toString().padStart(6, '0')
            otp to remaining
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeBase32(input: String): ByteArray? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = input.uppercase(Locale.US).filter { it in alphabet }
        if (clean.isEmpty()) return null
        var buffer = 0
        var bitsLeft = 0
        val out = ArrayList<Byte>((clean.length * 5) / 8)
        for (ch in clean) {
            val val5 = alphabet.indexOf(ch)
            if (val5 < 0) return null
            buffer = (buffer shl 5) or val5
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                out.add(((buffer shr bitsLeft) and 0xFF).toByte())
            }
        }
        return if (out.isEmpty()) null else out.toByteArray()
    }

    fun recordLog(service: String, detail: String, ok: Boolean) {
        try {
            loadIfNeeded()
        } catch (_: Throwable) {
            return
        }
        val entry = LoginLogEntry(service = service, detail = detail, ok = ok)
        val next = (listOf(entry) + logs).take(MAX_LOGS)
        logs = next
        val edit = Prefs.plain.edit()
            .putString(KEY_LOGS, AppJson.encodeToString(ListSerializer(LoginLogEntry.serializer()), next))
        if (service == "iTa'leem" && ok) {
            italeemLastLoginMillis = entry.atMillis
            edit.putLong(KEY_ITALEEM_LAST, entry.atMillis)
        }
        edit.apply()
    }

    fun clearLogs() {
        loadIfNeeded()
        logs = emptyList()
        Prefs.plain.edit().remove(KEY_LOGS).apply()
    }

    fun formatLogTime(millis: Long): String {
        val today = Calendar.getInstance()
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val sameDay = today.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
            today.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR)
        val pattern = if (sameDay) "h:mm a" else "d MMM, h:mm a"
        return SimpleDateFormat(pattern, Locale.US).format(Date(millis))
    }
}
