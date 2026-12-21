package app.pool.money

import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SqliteMigrationIntegrationTest {

    @Test
    fun legacy_sms_key_migration_preserves_rows_and_clears_only_duplicate_keys() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { statement ->
                statement.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, raw TEXT NOT NULL, sms_key TEXT)")
                statement.execute(
                    "INSERT INTO tx(id,raw,sms_key) VALUES (1,'first','duplicate'),(2,'duplicate','duplicate'),(3,'unique','other')"
                )
            }

            smsKeyMigrationStatements(oldVersion = 1, hasSmsKey = true).forEach { sql ->
                db.createStatement().use { it.execute(sql) }
            }

            val rowCount = db.createStatement().executeQuery("SELECT COUNT(*) FROM tx")
            rowCount.use { assertTrue(it.next()); assertEquals(3, it.getInt(1)) }

            val keys = db.createStatement().executeQuery("SELECT id,sms_key FROM tx ORDER BY id")
            keys.use {
                assertTrue(it.next()); assertEquals(1, it.getInt(1)); assertEquals("duplicate", it.getString(2))
                assertTrue(it.next()); assertEquals(2, it.getInt(1)); assertEquals(null as String?, it.getString(2))
                assertTrue(it.next()); assertEquals(3, it.getInt(1)); assertEquals("other", it.getString(2))
            }

            var duplicateRejected = false
            try {
                db.createStatement().use {
                    it.executeUpdate("INSERT INTO tx(id,raw,sms_key) VALUES (4,'again','duplicate')")
                }
            } catch (_: java.sql.SQLException) {
                duplicateRejected = true
            }
            assertTrue("Unique index must reject a duplicate non-null SMS key", duplicateRejected)
        }
    }

    @Test
    fun legacy_sms_key_migration_adds_missing_column_before_indexing() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use {
                it.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, raw TEXT NOT NULL)")
                it.execute("INSERT INTO tx(id,raw) VALUES (1,'legacy')")
            }
            smsKeyMigrationStatements(oldVersion = 1, hasSmsKey = false).forEach { sql ->
                db.createStatement().use { it.execute(sql) }
            }
            val columns = db.createStatement().executeQuery("PRAGMA table_info(tx)")
            val names = HashSet<String>()
            columns.use { while (it.next()) names.add(it.getString("name")) }
            assertTrue(names.contains("sms_key"))
            val count = db.createStatement().executeQuery("SELECT COUNT(*) FROM tx")
            count.use { assertTrue(it.next()); assertEquals(1, it.getInt(1)) }
        }
    }

    @Test
    fun legacy_tx_meta_migration_adds_memo_with_empty_default_and_keeps_existing_data() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { statement ->
                statement.execute(
                    "CREATE TABLE tx_meta (tx_id INTEGER PRIMARY KEY, category TEXT NOT NULL DEFAULT '', title TEXT NOT NULL DEFAULT '')"
                )
                statement.execute("INSERT INTO tx_meta(tx_id,category,title) VALUES (7,'خوراکی','خرید')")
            }

            val columns = db.createStatement().executeQuery("PRAGMA table_info(tx_meta)")
            val names = HashSet<String>()
            columns.use { while (it.next()) names.add(it.getString("name")) }
            val migration = txMetaMemoMigrationSql(names)
                ?: throw AssertionError("Legacy tx_meta schema must require memo migration")
            db.createStatement().use { it.execute(migration) }

            val row = db.createStatement().executeQuery(
                "SELECT tx_id,category,title,memo FROM tx_meta WHERE tx_id=7"
            )
            row.use {
                assertTrue(it.next())
                assertEquals(7, it.getInt(1))
                assertEquals("خوراکی", it.getString(2))
                assertEquals("خرید", it.getString(3))
                assertEquals("", it.getString(4))
            }

            val updatedColumns = db.createStatement().executeQuery("PRAGMA table_info(tx_meta)")
            val updatedNames = HashSet<String>()
            updatedColumns.use { while (it.next()) updatedNames.add(it.getString("name")) }
            assertFalse(txMetaMemoMigrationSql(updatedNames) != null)
        }
    }

    @Test
    fun installment_payment_eligibility_sql_rejects_invalid_legacy_rows() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { statement ->
                statement.execute(
                    "CREATE TABLE installments (" +
                        "id INTEGER PRIMARY KEY, active INTEGER, total_count INTEGER, paid_count INTEGER, " +
                        "first_due_ts INTEGER, interval_days INTEGER, installment_amount INTEGER, total_amount INTEGER)"
                )
                statement.execute(
                    "INSERT INTO installments VALUES " +
                        "(1,1,2,0,1000,30,50,100)," +
                        "(2,1,37,0,1000,30,50,1850)," +
                        "(3,1,2,-1,1000,30,50,100)," +
                        "(4,1,2,0,0,30,50,100)," +
                        "(5,1,2,0,1000,0,50,100)," +
                        "(6,1,2,0,1000,30,0,0)," +
                        "(7,1,2,0,1000,30,50,99)," +
                        "(8,0,2,0,1000,30,50,100)," +
                        "(9,1,2,2,1000,30,50,100)"
                )
            }
            val eligible = db.createStatement().executeQuery(
                "SELECT id FROM installments WHERE $INSTALLMENT_PAYMENT_ELIGIBILITY"
            )
            val ids = ArrayList<Long>()
            eligible.use { while (it.next()) ids.add(it.getLong(1)) }
            assertEquals(listOf(1L), ids)
        }
    }

    @Test
    fun legacy_database_gets_transfer_group_index_idempotently() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use {
                it.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, group_id INTEGER)")
            }
            val migration = transferGroupIndexMigrationSql(oldVersion = 3)
                ?: throw AssertionError("Version 3 database requires transfer group index")
            db.createStatement().use { it.execute(migration); it.execute(migration) }

            val indexes = db.createStatement().executeQuery("PRAGMA index_list(tx)")
            val names = HashSet<String>()
            indexes.use { while (it.next()) names.add(it.getString("name")) }
            assertTrue(names.contains("tx_group_id"))
            assertEquals(null as String?, transferGroupIndexMigrationSql(oldVersion = 4))
        }
    }

    @Test
    fun installment_payment_uses_real_schema_column_and_rejects_invalid_rows() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { statement ->
                statement.execute(
                    "CREATE TABLE installments (" +
                        "id INTEGER PRIMARY KEY, active INTEGER NOT NULL, total_count INTEGER NOT NULL, " +
                        "paid_count INTEGER NOT NULL, first_due_ts INTEGER NOT NULL, interval_days INTEGER NOT NULL, " +
                        "installment_amount INTEGER NOT NULL, total_amount INTEGER NOT NULL)"
                )
                statement.execute(
                    "INSERT INTO installments VALUES " +
                        "(1,1,6,0,1800000000000,30,250000,1500000)," +
                        "(2,1,6,0,1800000000000,30,0,1500000)," +
                        "(3,1,6,0,1800000000000,30,250000,1400000)"
                )
            }

            val eligible = db.prepareStatement(
                "SELECT id,first_due_ts,interval_days FROM installments WHERE id=? AND $INSTALLMENT_PAYMENT_ELIGIBILITY"
            )
            eligible.use {
                it.setLong(1, 1)
                val row = it.executeQuery()
                row.use { result -> assertTrue(result.next()); assertEquals(1, result.getInt(1)) }
                it.setLong(1, 2)
                val invalid = it.executeQuery()
                invalid.use { result -> assertFalse(result.next()) }
                it.setLong(1, 3)
                val inconsistent = it.executeQuery()
                inconsistent.use { result -> assertFalse(result.next()) }
            }

            val update = db.prepareStatement(
                "UPDATE installments SET paid_count=paid_count+1 WHERE id=? AND $INSTALLMENT_PAYMENT_ELIGIBILITY"
            )
            update.use {
                it.setLong(1, 1)
                assertEquals(1, it.executeUpdate())
                it.setLong(1, 2)
                assertEquals(0, it.executeUpdate())
                it.setLong(1, 3)
                assertEquals(0, it.executeUpdate())
            }

            val counts = db.createStatement().executeQuery("SELECT id,paid_count FROM installments ORDER BY id")
            counts.use {
                assertTrue(it.next()); assertEquals(1, it.getInt(1)); assertEquals(1, it.getInt(2))
                assertTrue(it.next()); assertEquals(2, it.getInt(1)); assertEquals(0, it.getInt(2))
                assertTrue(it.next()); assertEquals(3, it.getInt(1)); assertEquals(0, it.getInt(2))
            }
        }
    }

    @Test
    fun sms_key_migration_is_not_reapplied_after_schema_version_two() {
        assertTrue(smsKeyMigrationStatements(oldVersion = 2, hasSmsKey = true).isEmpty())
    }
}
