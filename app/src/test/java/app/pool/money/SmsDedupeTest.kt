package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsDedupeTest {

    @Test
    fun dedupe_key_is_stable_for_trimmed_sender_and_body() {
        val key = smsDedupeKey("  +989121234567  ", 1_765_000_000_000L, "  واریز ۱۰۰۰۰۰ ریال  ")
        assertEquals(
            key,
            smsDedupeKey("+989121234567", 1_765_000_000_000L, "واریز ۱۰۰۰۰۰ ریال")
        )
        assertEquals(64, key.length)
        assertTrue(key.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun dedupe_key_changes_when_sender_timestamp_or_body_changes() {
        val base = smsDedupeKey("bank", 123_456L, "message")
        assertNotEquals(base, smsDedupeKey("other-bank", 123_456L, "message"))
        assertNotEquals(base, smsDedupeKey("bank", 123_457L, "message"))
        assertNotEquals(base, smsDedupeKey("bank", 123_456L, "different message"))
    }
}
