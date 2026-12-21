package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsDedupeTest {

    @Test
    fun multipart_sms_requires_every_segment_to_have_the_same_nonblank_sender() {
        assertEquals("+989121234567", smsMultipartSender(listOf("+989121234567", "+989121234567")))
        assertNull(smsMultipartSender(listOf("+989121234567", "BANK")))
        assertNull(smsMultipartSender(listOf("+989121234567", null)))
        assertNull(smsMultipartSender(emptyList()))
        assertNull(smsMultipartSender(listOf("  ")))
    }


    @Test
    fun sms_account_matching_requires_unique_sender_or_unique_hint() {
        val first = Account(1L, "Bank A", "BANK", "1234")
        val second = Account(2L, "Bank B", "BANK", "5678")
        val otherSender = Account(3L, "Other", "OTHER", "")

        assertEquals(first, matchAccountForSms(listOf(first, second, otherSender), "BANK", "991234"))
        assertEquals(second, matchAccountForSms(listOf(first, second), "BANK", "005678"))
        assertNull(matchAccountForSms(listOf(first, second), "BANK", null))
        assertNull(matchAccountForSms(listOf(first, second), "BANK", "000000"))
        assertNull(matchAccountForSms(listOf(first, first.copy(id = 4L, hint = "34")), "BANK", "1234"))
        assertNull(matchAccountForSms(listOf(first), "OTHER", "991234"))
    }

    @Test
    fun sms_account_matching_keeps_sender_only_accounts_compatible() {
        val account = Account(1L, "Bank", "BANK", "")
        assertEquals(account, matchAccountForSms(listOf(account), "BANK", "unrecognized-hint"))
        assertEquals(account, matchAccountForSms(listOf(account), "BANK", null))
    }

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

    @Test
    fun legacy_sms_key_migration_clears_duplicate_keys_and_enforces_uniqueness() {
        java.sql.DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { st ->
                st.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, sms_key TEXT)")
                st.execute("INSERT INTO tx(id, sms_key) VALUES (1, 'duplicate'), (2, 'duplicate'), (3, 'unique')")
            }

            smsKeyMigrationStatements(oldVersion = 1, hasSmsKey = true).forEach { sql ->
                db.createStatement().use { it.execute(sql) }
            }

            db.createStatement().use { st ->
                st.executeQuery("SELECT sms_key FROM tx WHERE id=1").use {
                    assertTrue(it.next())
                    assertEquals("duplicate", it.getString(1))
                }
                st.executeQuery("SELECT sms_key FROM tx WHERE id=2").use {
                    assertTrue(it.next())
                    assertNull(it.getString(1))
                }
                st.execute("INSERT INTO tx(id, sms_key) VALUES (4, NULL), (5, NULL)")
            }

            var duplicateRejected = false
            try {
                db.createStatement().use {
                    it.execute("INSERT INTO tx(id, sms_key) VALUES (6, 'duplicate')")
                }
            } catch (_: java.sql.SQLException) {
                duplicateRejected = true
            }
            assertTrue(duplicateRejected)
        }
    }

    @Test
    fun legacy_sms_key_migration_adds_missing_column_and_unique_index() {
        java.sql.DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { it.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY)") }

            smsKeyMigrationStatements(oldVersion = 1, hasSmsKey = false).forEach { sql ->
                db.createStatement().use { it.execute(sql) }
            }

            db.createStatement().use { st ->
                st.execute("INSERT INTO tx(id, sms_key) VALUES (1, 'same')")
            }
            var duplicateRejected = false
            try {
                db.createStatement().use {
                    it.execute("INSERT INTO tx(id, sms_key) VALUES (2, 'same')")
                }
            } catch (_: java.sql.SQLException) {
                duplicateRejected = true
            }
            assertTrue(duplicateRejected)
            assertTrue(smsKeyMigrationStatements(oldVersion = 2, hasSmsKey = true).isEmpty())
        }
    }

}
