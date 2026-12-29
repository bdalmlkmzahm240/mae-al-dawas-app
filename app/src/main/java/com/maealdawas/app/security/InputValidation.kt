package com.maealdawas.app.security

import java.time.Instant
import java.util.UUID

object InputValidation {

    const val MAX_FINANCIAL_AMOUNT = 1_000_000_000.0
    const val MAX_QUANTITY = 1_000_000.0
    const val MAX_TEXT_LENGTH = 200
    const val MAX_NOTES_LENGTH = 1_000
    const val MIN_LOGIN_PASSWORD_LENGTH = 6
    const val MIN_REGISTER_PASSWORD_LENGTH = 8
    const val MAX_PASSWORD_LENGTH = 128

    val ALLOWED_ROLES = setOf(
        "manager",
        "distributor",
        "accountant",
        "warehouse"
    )

    val ALLOWED_SALE_STATUSES = setOf(
        "paid",
        "partial",
        "pending",
        "completed"
    )

    val ALLOWED_PAYMENT_METHODS = setOf(
        "cash",
        "transfer",
        "wallet",
        "credit"
    )

    val ALLOWED_MOVEMENT_TYPES = setOf(
        "addition",
        "withdrawal",
        "in",
        "out",
        "adjustment"
    )

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun parseFiniteDouble(value: String): Double? {
        val parsed = value.trim().toDoubleOrNull() ?: return null
        return if (parsed.isFinite()) parsed else null
    }

    fun parsePositiveFiniteDouble(
        value: String,
        max: Double = MAX_FINANCIAL_AMOUNT
    ): Double? {
        val parsed = parseFiniteDouble(value) ?: return null
        return if (parsed > 0.0 && parsed <= max) parsed else null
    }

    fun parseNonNegativeFiniteDouble(
        value: String,
        max: Double = MAX_FINANCIAL_AMOUNT
    ): Double? {
        val parsed = parseFiniteDouble(value) ?: return null
        return if (parsed >= 0.0 && parsed <= max) parsed else null
    }

    fun isValidUuid(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val parsed = UUID.fromString(trimmed)
            parsed.toString().equals(trimmed, ignoreCase = true)
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    fun isValidEmail(email: String): Boolean {
        val trimmed = email.trim()
        return trimmed.length in 5..254 && EMAIL_REGEX.matches(trimmed)
    }

    fun sanitizeText(value: String, maxLength: Int = MAX_TEXT_LENGTH): String {
        val cleaned = value
            .replace("\u0000", "")
            .trim()
        return if (cleaned.length > maxLength) {
            cleaned.substring(0, maxLength)
        } else {
            cleaned
        }
    }

    fun normalizePaymentMethod(value: String): String {
        return when (value.trim().lowercase()) {
            "نقدي", "نقد", "cash" -> "cash"
            "تحويل", "تحويل بنكي", "حوالة", "transfer" -> "transfer"
            "محفظة", "محفظة جيب", "wallet" -> "wallet"
            "آجل", "اجل", "credit" -> "credit"
            else -> "cash"
        }
    }

    fun toSafeIsoTimestamp(raw: Any?): String {
        return when (raw) {
            is Number -> {
                val millis = raw.toLong()
                if (millis > 0L) Instant.ofEpochMilli(millis).toString()
                else Instant.now().toString()
            }
            is String -> {
                try {
                    Instant.parse(raw.trim()).toString()
                } catch (_: Exception) {
                    Instant.now().toString()
                }
            }
            else -> Instant.now().toString()
        }
    }

    fun requireHttpsUrl(url: String): String {
        val trimmed = url.trim()
        require(trimmed.startsWith("https://")) {
            "Supabase URL must use HTTPS."
        }
        return trimmed
    }

    fun sanitizeErrorMessage(
        error: Throwable,
        fallback: String = "تعذر إكمال العملية، يرجى المحاولة لاحقاً."
    ): String {
        val className = error::class.java.simpleName
        if (className == "AccountAccessException") {
            return error.message?.takeIf { it.isNotBlank() } ?: fallback
        }

        val raw = error.message?.lowercase().orEmpty()
        return when {
            raw.contains("unknownhost") ||
                raw.contains("failed to connect") ||
                raw.contains("timeout") ||
                raw.contains("network") ->
                "تعذر الاتصال بالخادم. تحقق من اتصال الإنترنت."

            raw.contains("invalid login credentials") ||
                raw.contains("invalid_grant") ->
                "البريد الإلكتروني أو كلمة المرور غير صحيحة."

            raw.contains("email not confirmed") ->
                "يرجى تأكيد البريد الإلكتروني أولاً."

            raw.contains("jwt") ||
                raw.contains("401") ||
                raw.contains("unauthorized") ->
                "انتهت الجلسة أو ليس لديك صلاحية. يرجى تسجيل الدخول مجدداً."

            raw.contains("403") ||
                raw.contains("row-level security") ||
                raw.contains("permission denied") ->
                "ليست لديك صلاحية لتنفيذ هذه العملية."

            raw.contains("rate limit") ||
                raw.contains("429") ->
                "تم تجاوز عدد المحاولات المسموح بها. يرجى الانتظار قليلاً."

            else -> fallback
        }
    }
}
