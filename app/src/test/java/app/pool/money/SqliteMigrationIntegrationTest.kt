package app.pool.money

import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SqliteMigrationIntegrationTest {

    @Test
    fun opening_balance_migration_preserves_existing_accounts_and_adds_nullable_baseline_columns() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { statement ->
                statement.execute("CREATE TABLE accounts (id INTEGER PRIMARY KEY, name TEXT NOT NULL, sender TEXT NOT NULL, hint TEXT NOT NULL DEFAULT '')")
                statement.execute("INSERT INTO accounts(id,name,sender,hint) VALUES (7,'حساب قبلی','BANK','1234')")
            }
            val columns = HashSet<String>()
            db.createStatement().executeQuery("PRAGMA table_info(accounts)").use { cursor ->
                while (cursor.next()) columns.add(cursor.getString("name"))
            }
            accountOpeningBalanceMigrationStatements(4, columns).forEach { sql ->
                db.createStatement().use { it.execute(sql) }
            }
            val row = db.createStatement().executeQuery(
                "SELECT id,name,sender,hint,opening_balance,opening_balance_ts FROM accounts WHERE id=7"
            )
            row.use {
                assertTrue(it.next())
                assertEquals(7, it.getInt(1))
                assertEquals("حساب قبلی", it.getString(2))
                assertEquals("BANK", it.getString(3))
                assertEquals("1234", it.getString(4))
                assertTrue(it.getObject(5) == null)
                assertTrue(it.getObject(6) == null)
            }
            assertTrue(accountOpeningBalanceMigrationStatements(5, setOf("opening_balance", "opening_balance_ts")).isEmpty())
        }
    }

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
    fun legacy_tx_meta_migration_adds_title_without_losing_category_or_memo() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { statement ->
                statement.execute("CREATE TABLE tx_meta (tx_id INTEGER PRIMARY KEY, category TEXT NOT NULL DEFAULT '', memo TEXT NOT NULL DEFAULT '')")
                statement.execute("INSERT INTO tx_meta(tx_id,category,memo) VALUES (9,'خوراکی','یادداشت قبلی')")
            }
            val columns = db.createStatement().executeQuery("PRAGMA table_info(tx_meta)")
            val names = HashSet<String>()
            columns.use { while (it.next()) names.add(it.getString("name")) }
            val migration = txMetaTitleMigrationSql(names) ?: throw AssertionError("Title migration expected")
            db.createStatement().use { it.execute(migration) }
            val row = db.createStatement().executeQuery("SELECT tx_id,category,title,memo FROM tx_meta WHERE tx_id=9")
            row.use {
                assertTrue(it.next())
                assertEquals(9, it.getInt(1))
                assertEquals("خوراکی", it.getString(2))
                assertEquals("", it.getString(3))
                assertEquals("یادداشت قبلی", it.getString(4))
            }
            val updated = db.createStatement().executeQuery("PRAGMA table_info(tx_meta)")
            val updatedNames = HashSet<String>()
            updated.use { while (it.next()) updatedNames.add(it.getString("name")) }
            assertEquals(null, txMetaTitleMigrationSql(updatedNames))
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

    // These tests exercise SQLite's real transaction and constraint behavior using
    // the same guarded SQL patterns as Repo. They do not invoke Android Repo APIs.
    @Test
    fun duplicate_sms_insert_is_ignored_without_creating_a_second_transaction() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use {
                it.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, sms_key TEXT)")
                it.execute("CREATE UNIQUE INDEX tx_sms_key_unique ON tx(sms_key) WHERE sms_key IS NOT NULL")
            }
            val insert = db.prepareStatement("INSERT OR IGNORE INTO tx(id,sms_key) VALUES (?,?)")
            insert.use {
                it.setLong(1, 1L); it.setString(2, "same-delivery")
                assertEquals(1, it.executeUpdate())
                it.setLong(1, 2L); it.setString(2, "same-delivery")
                assertEquals(0, it.executeUpdate())
            }
            db.createStatement().executeQuery("SELECT COUNT(*) FROM tx").use {
                assertTrue(it.next())
                assertEquals(1, it.getInt(1))
            }
        }
    }

    @Test
    fun sms_transfer_match_rolls_back_insert_when_only_one_pair_member_updates() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { s ->
                s.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, group_id INTEGER, status TEXT)")
                s.execute("INSERT INTO tx VALUES (10,NULL,'pending')")
                s.execute(
                    "CREATE TRIGGER ignore_incoming_link BEFORE UPDATE ON tx " +
                        "WHEN OLD.id=11 BEGIN SELECT RAISE(IGNORE); END"
                )
            }
            db.autoCommit = false
            try {
                db.createStatement().executeUpdate("INSERT INTO tx VALUES (11,NULL,'pending')")
                val out = db.prepareStatement(
                    "UPDATE tx SET group_id=10 WHERE id=10 AND group_id IS NULL AND status='pending'"
                )
                out.use { assertEquals(1, it.executeUpdate()) }
                val incoming = db.prepareStatement(
                    "UPDATE tx SET group_id=10 WHERE id=11 AND group_id IS NULL AND status='pending'"
                )
                val changed = incoming.use { it.executeUpdate() }
                assertEquals(0, changed)
                db.rollback()
            } finally {
                db.autoCommit = true
            }
            db.createStatement().executeQuery("SELECT COUNT(*) FROM tx").use {
                assertTrue(it.next()); assertEquals(1, it.getInt(1))
            }
            db.createStatement().executeQuery("SELECT group_id FROM tx WHERE id=10").use {
                assertTrue(it.next()); assertEquals(null, it.getObject(1))
            }
        }
    }

    @Test
    fun manual_transfer_link_rolls_back_first_update_if_second_update_fails() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { s ->
                s.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, group_id INTEGER)")
                s.execute("INSERT INTO tx VALUES (20,NULL),(21,NULL)")
                s.execute(
                    "CREATE TRIGGER ignore_second_link BEFORE UPDATE ON tx " +
                        "WHEN OLD.id=21 BEGIN SELECT RAISE(IGNORE); END"
                )
            }
            db.autoCommit = false
            try {
                val out = db.prepareStatement(
                    "UPDATE tx SET group_id=20 WHERE id=20 AND group_id IS NULL"
                )
                out.use { assertEquals(1, it.executeUpdate()) }
                val incoming = db.prepareStatement(
                    "UPDATE tx SET group_id=20 WHERE id=21 AND group_id IS NULL"
                )
                incoming.use { assertEquals(0, it.executeUpdate()) }
                db.rollback()
            } finally {
                db.autoCommit = true
            }
            val rows = db.createStatement().executeQuery("SELECT id,group_id FROM tx ORDER BY id")
            rows.use {
                assertTrue(it.next()); assertEquals(20, it.getInt(1)); assertEquals(null as Integer?, it.getObject(2) as Integer?)
                assertTrue(it.next()); assertEquals(21, it.getInt(1)); assertEquals(null as Integer?, it.getObject(2) as Integer?)
            }
        }
    }

    @Test
    fun grouped_confirmation_rolls_back_when_update_count_is_not_two() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { s ->
                s.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, status TEXT NOT NULL)")
                s.execute("INSERT INTO tx VALUES (30,'pending'),(31,'pending')")
                s.execute(
                    "CREATE TRIGGER ignore_second_confirmation BEFORE UPDATE ON tx " +
                        "WHEN OLD.id=31 BEGIN SELECT RAISE(IGNORE); END"
                )
            }
            db.autoCommit = false
            try {
                val changed = db.createStatement().executeUpdate(
                    "UPDATE tx SET status='saved' WHERE id IN (30,31) AND status='pending'"
                )
                assertEquals(1, changed)
                // Repo commits a grouped transition only when exactly two rows changed.
                db.rollback()
            } finally {
                db.autoCommit = true
            }
            val rows = db.createStatement().executeQuery("SELECT status FROM tx ORDER BY id")
            rows.use {
                assertTrue(it.next()); assertEquals("pending", it.getString(1))
                assertTrue(it.next()); assertEquals("pending", it.getString(1))
            }
        }
    }

    @Test
    fun transaction_category_schema_migration_preserves_legacy_rows_and_cleans_only_orphan_splits() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { s ->
                s.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, note TEXT NOT NULL, type TEXT NOT NULL)")
                s.execute("CREATE TABLE tx_meta (tx_id INTEGER PRIMARY KEY, memo TEXT NOT NULL DEFAULT '')")
                s.execute("INSERT INTO tx VALUES (1,'خرید · خوراکی · نان','out')")
                s.execute("INSERT INTO tx_meta VALUES (1,'یادداشت قبلی')")
            }

            transactionCategorySchemaStatements().forEach { sql ->
                db.createStatement().use { it.execute(sql) }
            }
            db.createStatement().use { s ->
                s.execute("ALTER TABLE tx_meta ADD COLUMN category_id INTEGER")
                s.execute("ALTER TABLE tx_meta ADD COLUMN subcategory_id INTEGER")
                s.execute("INSERT INTO tx_categories(id,name,kind) VALUES (10,'خوراکی','expense')")
                s.execute("INSERT INTO tx_split_parts(tx_id,amount,category_id,note) VALUES (1,60,10,'بخش معتبر')")
                s.execute("INSERT INTO tx_split_parts(tx_id,amount,category_id,note) VALUES (999,40,10,'بخش یتیم')")
                s.execute(transactionCategoryOrphanCleanupSql())
            }

            db.createStatement().executeQuery("SELECT note,type FROM tx WHERE id=1").use {
                assertTrue(it.next())
                assertEquals("خرید · خوراکی · نان", it.getString(1))
                assertEquals("out", it.getString(2))
            }
            db.createStatement().executeQuery("SELECT memo FROM tx_meta WHERE tx_id=1").use {
                assertTrue(it.next())
                assertEquals("یادداشت قبلی", it.getString(1))
            }
            db.createStatement().executeQuery("SELECT tx_id,amount FROM tx_split_parts").use {
                assertTrue(it.next())
                assertEquals(1, it.getLong(1))
                assertEquals(60L, it.getLong(2))
                assertFalse(it.next())
            }

            var rejectedNonPositiveSplit = false
            try {
                db.createStatement().executeUpdate(
                    "INSERT INTO tx_split_parts(tx_id,amount,category_id) VALUES (1,0,10)"
                )
            } catch (_: java.sql.SQLException) {
                rejectedNonPositiveSplit = true
            }
            assertTrue("Split schema must reject zero-value parts", rejectedNonPositiveSplit)
            assertEquals("خوراکی", legacyCategoryNameFromNote("خرید · خوراکی · نان"))
            assertEquals(null, legacyCategoryNameFromNote("خرید بدون دسته"))
        }
    }

    @Test
    fun deleting_transaction_and_metadata_is_atomic_when_transaction_delete_fails() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { s ->
                s.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY)")
                s.execute("CREATE TABLE tx_meta (tx_id INTEGER PRIMARY KEY, memo TEXT)")
                s.execute("INSERT INTO tx VALUES (40)")
                s.execute("INSERT INTO tx_meta VALUES (40,'keep-me')")
                s.execute(
                    "CREATE TRIGGER reject_tx_delete BEFORE DELETE ON tx " +
                        "BEGIN SELECT RAISE(ABORT,'forced delete failure'); END"
                )
            }
            db.autoCommit = false
            try {
                db.createStatement().executeUpdate(
                    "DELETE FROM tx_meta WHERE tx_id IN (SELECT id FROM tx WHERE id=40)"
                )
                try {
                    db.createStatement().executeUpdate("DELETE FROM tx WHERE id=40")
                    throw AssertionError("Expected the transaction delete trigger to abort")
                } catch (_: java.sql.SQLException) {
                    db.rollback()
                }
            } finally {
                db.autoCommit = true
            }
            db.createStatement().executeQuery("SELECT memo FROM tx_meta WHERE tx_id=40").use {
                assertTrue(it.next()); assertEquals("keep-me", it.getString(1))
            }
            db.createStatement().executeQuery("SELECT COUNT(*) FROM tx WHERE id=40").use {
                assertTrue(it.next()); assertEquals(1, it.getInt(1))
            }
        }
    }


    @Test
    fun extra_db_style_schema_migration_rolls_back_schema_data_and_marker_together() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { s ->
                s.execute("CREATE TABLE installments (id INTEGER PRIMARY KEY, interval_days INTEGER NOT NULL)")
                s.execute("INSERT INTO installments VALUES (1,14)")
                s.execute("CREATE TABLE app_migrations (migration_key TEXT PRIMARY KEY, applied_at INTEGER NOT NULL)")
            }
            db.autoCommit = false
            try {
                db.createStatement().use { s ->
                    s.execute("ALTER TABLE installments ADD COLUMN anchor_day INTEGER NOT NULL DEFAULT 0")
                    s.executeUpdate("UPDATE installments SET interval_days=30")
                    s.executeUpdate("INSERT INTO app_migrations(migration_key,applied_at) VALUES ('monthly_anchor_day_v1',1)")
                    // Simulate a later migration statement failing before setTransactionSuccessful.
                    s.execute("ALTER TABLE missing_legacy_table ADD COLUMN broken INTEGER")
                }
                db.commit()
                throw AssertionError("Expected a later migration statement to fail")
            } catch (_: java.sql.SQLException) {
                db.rollback()
            } finally {
                db.autoCommit = true
            }

            val columns = db.createStatement().executeQuery("PRAGMA table_info(installments)")
            val names = HashSet<String>()
            columns.use { while (it.next()) names.add(it.getString("name")) }
            assertFalse("Earlier DDL must roll back with the migration", names.contains("anchor_day"))
            db.createStatement().executeQuery("SELECT interval_days FROM installments WHERE id=1").use {
                assertTrue(it.next()); assertEquals(14, it.getInt(1))
            }
            db.createStatement().executeQuery(
                "SELECT COUNT(*) FROM app_migrations WHERE migration_key='monthly_anchor_day_v1'"
            ).use { assertTrue(it.next()); assertEquals(0, it.getInt(1)) }
        }
    }

    @Test
    fun extra_db_style_migration_marker_makes_one_time_updates_idempotent() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { s ->
                s.execute("CREATE TABLE installments (id INTEGER PRIMARY KEY, remind_after INTEGER NOT NULL)")
                s.execute("INSERT INTO installments VALUES (1,0)")
                s.execute("CREATE TABLE app_migrations (migration_key TEXT PRIMARY KEY, applied_at INTEGER NOT NULL)")
            }

            fun runOneTimeMigration() {
                db.autoCommit = false
                try {
                    val applied = db.prepareStatement(
                        "SELECT 1 FROM app_migrations WHERE migration_key=?"
                    ).use { q ->
                        q.setString(1, "enable_installment_after_reminder_v1")
                        q.executeQuery().use { it.next() }
                    }
                    if (!applied) {
                        db.createStatement().executeUpdate("UPDATE installments SET remind_after=1")
                        db.prepareStatement(
                            "INSERT OR IGNORE INTO app_migrations(migration_key,applied_at) VALUES (?,?)"
                        ).use {
                            it.setString(1, "enable_installment_after_reminder_v1")
                            it.setLong(2, 1L)
                            it.executeUpdate()
                        }
                    }
                    db.commit()
                } catch (failure: Throwable) {
                    db.rollback()
                    throw failure
                } finally {
                    db.autoCommit = true
                }
            }

            runOneTimeMigration()
            db.createStatement().executeUpdate("UPDATE installments SET remind_after=0 WHERE id=1")
            runOneTimeMigration()

            db.createStatement().executeQuery("SELECT remind_after FROM installments WHERE id=1").use {
                assertTrue(it.next())
                assertEquals("A committed migration must not reapply its one-time data update", 0, it.getInt(1))
            }
            db.createStatement().executeQuery(
                "SELECT COUNT(*) FROM app_migrations WHERE migration_key='enable_installment_after_reminder_v1'"
            ).use { assertTrue(it.next()); assertEquals(1, it.getInt(1)) }
        }
    }


    @Test
    fun valid_transfer_confirmation_saves_both_members_and_is_one_way() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { st ->
                st.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, group_id INTEGER, status TEXT NOT NULL, note TEXT NOT NULL DEFAULT '')")
                st.execute("INSERT INTO tx VALUES (70,70,'pending','outgoing'),(71,70,'pending','incoming')")
            }
            db.autoCommit = false
            try {
                val changed = db.createStatement().executeUpdate(
                    "UPDATE tx SET status='saved' WHERE group_id=70 AND status='pending'"
                )
                assertEquals(2, changed)
                db.createStatement().executeUpdate("UPDATE tx SET note='confirmed' WHERE id=70")
                db.commit()
            } finally {
                db.autoCommit = true
            }
            db.createStatement().executeQuery("SELECT id,status,note FROM tx ORDER BY id").use {
                assertTrue(it.next()); assertEquals(70, it.getInt(1)); assertEquals("saved", it.getString(2)); assertEquals("confirmed", it.getString(3))
                assertTrue(it.next()); assertEquals(71, it.getInt(1)); assertEquals("saved", it.getString(2)); assertEquals("incoming", it.getString(3))
            }
            val staleConfirmation = db.createStatement().executeUpdate(
                "UPDATE tx SET status='saved' WHERE group_id=70 AND status='pending'"
            )
            assertEquals("A repeated confirmation must not change already-saved rows", 0, staleConfirmation)
        }
    }

    @Test
    fun deleting_valid_transfer_removes_both_rows_and_both_metadata_records() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { st ->
                st.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, group_id INTEGER)")
                st.execute("CREATE TABLE tx_meta (tx_id INTEGER PRIMARY KEY, memo TEXT)")
                st.execute("INSERT INTO tx VALUES (80,80),(81,80)")
                st.execute("INSERT INTO tx_meta VALUES (80,'out-meta'),(81,'in-meta')")
            }
            db.autoCommit = false
            try {
                db.createStatement().executeUpdate(
                    "DELETE FROM tx_meta WHERE tx_id IN (SELECT id FROM tx WHERE group_id=80)"
                )
                assertEquals(2, db.createStatement().executeUpdate("DELETE FROM tx WHERE group_id=80"))
                db.commit()
            } finally {
                db.autoCommit = true
            }
            db.createStatement().executeQuery("SELECT COUNT(*) FROM tx").use {
                assertTrue(it.next()); assertEquals(0, it.getInt(1))
            }
            db.createStatement().executeQuery("SELECT COUNT(*) FROM tx_meta").use {
                assertTrue(it.next()); assertEquals(0, it.getInt(1))
            }
        }
    }

    @Test
    fun deleting_malformed_transfer_group_removes_only_selected_row_and_its_metadata() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { st ->
                st.execute("CREATE TABLE tx (id INTEGER PRIMARY KEY, group_id INTEGER)")
                st.execute("CREATE TABLE tx_meta (tx_id INTEGER PRIMARY KEY, memo TEXT)")
                // Three members make this group invalid; deletion must fall back to the selected ID.
                st.execute("INSERT INTO tx VALUES (90,90),(91,90),(92,90)")
                st.execute("INSERT INTO tx_meta VALUES (90,'selected'),(91,'peer-a'),(92,'peer-b')")
            }
            db.autoCommit = false
            try {
                db.createStatement().executeUpdate(
                    "DELETE FROM tx_meta WHERE tx_id IN (SELECT id FROM tx WHERE id=90)"
                )
                assertEquals(1, db.createStatement().executeUpdate("DELETE FROM tx WHERE id=90"))
                db.commit()
            } finally {
                db.autoCommit = true
            }
            db.createStatement().executeQuery("SELECT id FROM tx ORDER BY id").use {
                assertTrue(it.next()); assertEquals(91, it.getInt(1))
                assertTrue(it.next()); assertEquals(92, it.getInt(1))
            }
            db.createStatement().executeQuery("SELECT tx_id FROM tx_meta ORDER BY tx_id").use {
                assertTrue(it.next()); assertEquals(91, it.getInt(1))
                assertTrue(it.next()); assertEquals(92, it.getInt(1))
            }
        }
    }



    @Test
    fun default_category_seeding_does_not_recreate_a_renamed_default() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { st ->
                st.execute(
                    "CREATE TABLE tx_categories (id INTEGER PRIMARY KEY, name TEXT NOT NULL, kind TEXT NOT NULL)"
                )
                st.execute(
                    "CREATE TABLE tx_category_migrations (migration_key TEXT PRIMARY KEY)"
                )
                // Existing installs already had their defaults seeded. A renamed
                // default is now the only row and must not trigger reseeding.
                st.execute("INSERT INTO tx_categories VALUES (1,'خوراکی‌های روزمره','expense')")
            }

            val count = db.createStatement().executeQuery("SELECT COUNT(*) FROM tx_categories").use {
                assertTrue(it.next()); it.getInt(1)
            }
            assertFalse(shouldSeedDefaultTransactionCategories(count, seedMarkerApplied = false))

            db.createStatement().execute(
                "INSERT INTO tx_category_migrations(migration_key) VALUES ('default_categories_v1')"
            )
            assertFalse(shouldSeedDefaultTransactionCategories(count, seedMarkerApplied = true))

            db.createStatement().executeQuery("SELECT name FROM tx_categories").use {
                assertTrue(it.next())
                assertEquals("خوراکی‌های روزمره", it.getString(1))
                assertFalse(it.next())
            }
        }

        // A genuinely fresh install still receives the default catalogue.
        assertTrue(shouldSeedDefaultTransactionCategories(0, seedMarkerApplied = false))
    }


    @Test
    fun archived_category_names_are_still_detected_before_rename_or_subcategory_move() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { st ->
                st.execute(
                    "CREATE TABLE tx_categories (" +
                        "id INTEGER PRIMARY KEY, name TEXT NOT NULL COLLATE NOCASE, " +
                        "kind TEXT NOT NULL, parent_id INTEGER, archived INTEGER NOT NULL DEFAULT 0, " +
                        "UNIQUE(name,parent_id,kind))"
                )
                st.execute("INSERT INTO tx_categories(id,name,kind,parent_id,archived) VALUES " +
                    "(1,'خوراکی','expense',NULL,1)," +
                    "(2,'حمل‌ونقل','expense',NULL,0)," +
                    "(3,'خانه','expense',NULL,0)," +
                    "(4,'سوخت','expense',3,1)," +
                    "(5,'قبض','expense',2,0),(6,'سوخت','expense',2,1)")
            }

            // Root categories allow NULL parent IDs in SQLite's UNIQUE constraint,
            // so the application must detect archived-name conflicts explicitly.
            val rootConflict = db.createStatement().executeQuery(
                "SELECT 1 FROM tx_categories WHERE name='خوراکی' COLLATE NOCASE " +
                    "AND parent_id IS (SELECT parent_id FROM tx_categories WHERE id=2) " +
                    "AND kind=(SELECT kind FROM tx_categories WHERE id=2) AND id<>2"
            )
            rootConflict.use { assertTrue(it.next()) }

            val childRenameConflict = db.createStatement().executeQuery(
                "SELECT 1 FROM tx_categories WHERE name='سوخت' COLLATE NOCASE " +
                    "AND parent_id IS (SELECT parent_id FROM tx_categories WHERE id=5) " +
                    "AND kind=(SELECT kind FROM tx_categories WHERE id=5) AND id<>5"
            )
            childRenameConflict.use { assertTrue(it.next()) }
            db.createStatement().execute("DELETE FROM tx_categories WHERE id=6")
            db.createStatement().execute("UPDATE tx_categories SET name='سوخت' WHERE id=5")

            // A subcategory move must also see archived siblings, otherwise the
            // UNIQUE(name,parent_id,kind) constraint rejects the update at runtime.
            val childConflict = db.createStatement().executeQuery(
                "SELECT 1 FROM tx_categories child JOIN tx_categories other ON other.parent_id=3 " +
                    "WHERE child.id=5 AND other.id<>child.id AND other.name=child.name COLLATE NOCASE"
            )
            childConflict.use { assertTrue(it.next()) }
        }
    }


}
