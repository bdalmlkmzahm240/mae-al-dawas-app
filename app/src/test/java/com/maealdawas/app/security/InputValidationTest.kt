package com.maealdawas.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class InputValidationTest {

    @Test
    fun parsePositiveFiniteDouble_rejectsNaNAndInfinityAndNonPositive() {
        assertNull(InputValidation.parsePositiveFiniteDouble("NaN"))
        assertNull(InputValidation.parsePositiveFiniteDouble("Infinity"))
        assertNull(InputValidation.parsePositiveFiniteDouble("-Infinity"))
        assertNull(InputValidation.parsePositiveFiniteDouble("0"))
        assertNull(InputValidation.parsePositiveFiniteDouble("-50"))
        assertNull(InputValidation.parsePositiveFiniteDouble("1e20"))
        assertNull(InputValidation.parsePositiveFiniteDouble("abc"))
        assertEquals(125.5, InputValidation.parsePositiveFiniteDouble(" 125.5 ")!!, 0.0001)
    }

    @Test
    fun parseNonNegativeFiniteDouble_acceptsZeroAndRejectsInvalid() {
        assertEquals(0.0, InputValidation.parseNonNegativeFiniteDouble("0")!!, 0.0001)
        assertNull(InputValidation.parseNonNegativeFiniteDouble("-0.01"))
        assertNull(InputValidation.parseNonNegativeFiniteDouble("NaN"))
        assertNull(InputValidation.parseNonNegativeFiniteDouble("Infinity"))
        assertNotNull(InputValidation.parseNonNegativeFiniteDouble("50000"))
    }

    @Test
    fun isValidUuid_validatesStrictFormat() {
        assertTrue(InputValidation.isValidUuid(UUID.randomUUID().toString()))
        assertFalse(InputValidation.isValidUuid(""))
        assertFalse(InputValidation.isValidUuid("1735300000000"))
        assertFalse(InputValidation.isValidUuid("not-a-uuid"))
    }

    @Test
    fun isValidEmail_checksEmailFormat() {
        assertTrue(InputValidation.isValidEmail("user@maealdawas.com"))
        assertFalse(InputValidation.isValidEmail("bad-email"))
        assertFalse(InputValidation.isValidEmail("user@"))
        assertFalse(InputValidation.isValidEmail(""))
    }

    @Test
    fun requireHttpsUrl_blocksHttp() {
        assertEquals(
            "https://example.supabase.co",
            InputValidation.requireHttpsUrl("https://example.supabase.co")
        )
        var threw = false
        try {
            InputValidation.requireHttpsUrl("http://example.supabase.co")
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun sanitizeErrorMessage_hidesInternalDetails() {
        val leaked = RuntimeException("FATAL: relation secret_table at https://internal.host:5432/db")
        val sanitized = InputValidation.sanitizeErrorMessage(leaked, "خطأ عام")
        assertEquals("خطأ عام", sanitized)
        assertFalse(sanitized.contains("secret_table"))
        assertFalse(sanitized.contains("internal.host"))

        val authErr = RuntimeException("Invalid login credentials")
        assertEquals(
            "البريد الإلكتروني أو كلمة المرور غير صحيحة.",
            InputValidation.sanitizeErrorMessage(authErr)
        )
    }

    @Test
    fun normalizePaymentMethod_mapsArabicAndEnglish() {
        assertEquals("cash", InputValidation.normalizePaymentMethod("نقدي"))
        assertEquals("transfer", InputValidation.normalizePaymentMethod("حوالة"))
        assertEquals("wallet", InputValidation.normalizePaymentMethod("محفظة جيب"))
        assertEquals("credit", InputValidation.normalizePaymentMethod("آجل"))
        assertEquals("cash", InputValidation.normalizePaymentMethod("unknown"))
    }

    @Test
    fun sanitizeText_stripsNullBytesAndCapsLength() {
        assertEquals("abc", InputValidation.sanitizeText("  ab\u0000c  ", 10))
        assertEquals("12345", InputValidation.sanitizeText("1234567890", 5))
    }

    @Test
    fun toSafeIsoTimestamp_handlesNumericAndInvalidStrings() {
        val fromMillis = InputValidation.toSafeIsoTimestamp(1_700_000_000_000L)
        assertTrue(fromMillis.startsWith("2023-"))
        val fromInvalid = InputValidation.toSafeIsoTimestamp("DROP TABLE sales;--")
        assertTrue(fromInvalid.endsWith("Z"))
    }
}
