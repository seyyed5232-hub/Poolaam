package app.pool.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepoSafetyTest {
    private fun tx(
        id: Long,
        account: Long,
        time: Long,
        type: String,
        amount: Long,
        status: String = "pending",
        group: Long? = null
    ) = Tx(id, account, time, type, amount, null, 0L, group, status, "", "")

    @Test
    fun account_order_is_shared_and_new_accounts_stay_at_the_end() {
        val accounts = listOf(
            Account(10, "اول", "BANK", ""),
            Account(20, "دوم", "BANK", ""),
            Account(30, "سوم", "BANK", ""),
            Account(40, "جدید", "BANK", "")
        )
        assertEquals(listOf(30L, 10L, 20L, 40L), sortAccountsBySavedOrder(accounts, listOf(30L, 10L, 20L)).map { it.id })
        assertEquals(listOf(10L, 20L, 30L, 40L), sortAccountsBySavedOrder(accounts, emptyList()).map { it.id })
        assertEquals(listOf(20L, 30L, 10L, 40L), sortAccountsBySavedOrder(accounts, listOf(20L, 30L, 10L, 999L)).map { it.id })
    }

    @Test
    fun legacy_tx_meta_schema_gets_memo_column_without_readding_existing_columns() {
        assertTrue(txMetaNeedsMemoColumn(setOf("tx_id", "category", "title")))
        assertFalse(txMetaNeedsMemoColumn(setOf("tx_id", "category", "title", "memo")))
    }

    @Test
    fun saturating_add_prevents_signed_long_overflow() {
        assertEquals(Long.MAX_VALUE, saturatingAdd(Long.MAX_VALUE - 2L, 10L))
        assertEquals(Long.MIN_VALUE, saturatingAdd(Long.MIN_VALUE + 2L, -10L))
        assertEquals(5L, saturatingAdd(8L, -3L))
        assertEquals(-5L, saturatingAdd(-8L, 3L))
    }

    @Test
    fun saturating_subtraction_handles_long_boundaries() {
        assertEquals(Long.MAX_VALUE, saturatingSubtract(Long.MAX_VALUE, -1L))
        assertEquals(Long.MIN_VALUE, saturatingSubtract(Long.MIN_VALUE, 1L))
        assertEquals(0L, saturatingSubtract(Long.MIN_VALUE, Long.MIN_VALUE))
        assertEquals(Long.MAX_VALUE, saturatingSubtract(Long.MAX_VALUE, 0L))
        assertEquals(-10L, saturatingSubtract(5L, 15L))
    }

    @Test
    fun amount_helpers_saturate_large_products_and_minimum_magnitude() {
        assertEquals(Long.MAX_VALUE, saturatingMultiplyNonNegative(Long.MAX_VALUE, 2L))
        assertEquals(0L, saturatingMultiplyNonNegative(0L, Long.MAX_VALUE))
        assertEquals(42L, saturatingMultiplyNonNegative(6L, 7L))
        assertEquals(Long.MAX_VALUE, safeMagnitude(Long.MIN_VALUE))
        assertEquals(10L, safeMagnitude(-10L))
    }

    @Test
    fun person_settlement_handles_long_min_value_without_overflow() {
        assertEquals(-1L, settledPersonAmount(Long.MIN_VALUE, Long.MAX_VALUE))
        assertEquals(0L, settledPersonAmount(-500L, 500L))
        assertEquals(-200L, settledPersonAmount(-500L, 300L))
        assertEquals(200L, settledPersonAmount(500L, 300L))
        assertEquals(0L, settledPersonAmount(500L, 700L))
    }

    @Test
    fun transaction_search_pattern_normalizes_persian_letters_and_escapes_wildcards() {
        assertEquals("%کارت\\%\\_%", Repo.txSearchPattern(" كارت %_ "))
        assertEquals("%بانکملت%", Repo.txSearchPattern("بانک ملت"))
        assertEquals("%1000000%", Repo.txSearchPattern("1,000٬000"))
        assertEquals("%علی%", Repo.txSearchPattern("علي"))
        assertEquals("%1234567890%", Repo.txSearchPattern("۱۲۳۴۵۶۷۸۹۰"))
        assertEquals("%1234567890%", Repo.txSearchPattern("١٢٣٤٥٦٧٨٩٠"))
        val sql = Repo.txSearchSqlNormalize("sample_text")
        assertTrue(sql.contains("LOWER(sample_text)"))
        assertTrue(sql.contains("'٠', '0'"))
        assertTrue(sql.contains("'۹', '9'"))
    }

    @Test
    fun multipart_sms_requires_one_consistent_nonblank_sender() {
        assertEquals(null, smsMultipartSender(emptyList()))
        assertEquals(null, smsMultipartSender(listOf(null)))
        assertEquals(null, smsMultipartSender(listOf("")))
        assertEquals(null, smsMultipartSender(listOf("BANK", "OTHER")))
        assertEquals("BANK", smsMultipartSender(listOf("BANK", "BANK", "BANK")))
    }

    @Test
    fun sms_key_migration_adds_column_deduplicates_keys_and_creates_partial_unique_index() {
        val freshLegacy = smsKeyMigrationStatements(oldVersion = 1, hasSmsKey = false)
        assertEquals(
            listOf(
                "ALTER TABLE tx ADD COLUMN sms_key TEXT",
                "UPDATE tx SET sms_key=NULL WHERE sms_key IS NOT NULL AND id NOT IN (SELECT MIN(id) FROM tx WHERE sms_key IS NOT NULL GROUP BY sms_key)",
                "CREATE UNIQUE INDEX IF NOT EXISTS tx_sms_key_unique ON tx(sms_key) WHERE sms_key IS NOT NULL"
            ),
            freshLegacy
        )

        val legacyWithColumn = smsKeyMigrationStatements(oldVersion = 1, hasSmsKey = true)
        assertEquals(2, legacyWithColumn.size)
        assertTrue(legacyWithColumn.first().startsWith("UPDATE tx SET sms_key=NULL"))
        assertTrue(legacyWithColumn.last().contains("UNIQUE INDEX"))

        assertTrue(smsKeyMigrationStatements(oldVersion = 2, hasSmsKey = true).isEmpty())
        assertTrue(smsKeyMigrationStatements(oldVersion = 4, hasSmsKey = true).isEmpty())
    }

    @Test
    fun transfer_matching_window_clamps_at_valid_timestamp_boundaries() {
        assertEquals(1L to 300_001L, transferWindowBounds(1L, 300_000L))
        assertEquals(
            (Long.MAX_VALUE - 300_000L) to Long.MAX_VALUE,
            transferWindowBounds(Long.MAX_VALUE, 300_000L)
        )
    }

    @Test
    fun sms_account_matching_fails_closed_when_sender_or_hint_is_ambiguous() {
        val accounts = listOf(
            Account(1, "حساب اول", "BANK", "1234"),
            Account(2, "حساب دوم", "BANK", "5678"),
            Account(3, "بانک دیگر", "OTHER", "")
        )
        assertEquals(accounts[0], matchAccountForSms(accounts, "BANK", "کارت 1234"))
        assertEquals(accounts[1], matchAccountForSms(accounts, "BANK", "5678"))
        assertEquals(null, matchAccountForSms(accounts, "BANK", null))
        assertEquals(null, matchAccountForSms(accounts, "BANK", "9999"))
        assertEquals(null, matchAccountForSms(accounts, "UNKNOWN", "1234"))
        assertEquals(accounts[2], matchAccountForSms(accounts, "OTHER", null))
    }

    @Test
    fun new_transactions_must_be_inserted_unlinked() {
        val valid = tx(0, 1, 1_000_000, "out", 103_000)
        val manual = valid.copy(status = "saved", raw = "manual", note = "خرید · خوراکی")
        assertTrue(isInsertableUnlinkedTx(valid))
        assertTrue(isInsertableUnlinkedTx(manual))
        assertFalse(isSmsTransferCandidate(manual))
        assertFalse(isInsertableUnlinkedTx(valid.copy(groupId = 77L)))
        assertFalse(isInsertableUnlinkedTx(valid.copy(accountId = 0L)))
        assertFalse(isInsertableUnlinkedTx(valid.copy(amount = 0L)))
        assertFalse(isInsertableUnlinkedTx(valid.copy(type = "transfer")))
    }

    @Test
    fun deleting_a_valid_transfer_targets_both_rows_by_group_id() {
        val outgoing = tx(77, 1, 1_000_000, "out", 103_000, "saved", 77)
            .copy(fee = 3_000)
        val incoming = tx(78, 2, 1_120_000, "in", 100_000, "saved", 77)
        assertEquals(
            "group_id = ?" to "77",
            txDeleteTarget(77L, 77L, listOf(outgoing, incoming))
        )
        assertEquals("id = ?" to "10", txDeleteTarget(10L, null))
    }

    @Test
    fun persisted_transfer_group_requires_exactly_two_consistent_members() {
        val outgoing = tx(10, 1, 1_000_000, "out", 103_000, "saved", 10)
            .copy(fee = 3_000)
        val incoming = tx(11, 2, 1_120_000, "in", 100_000, "saved", 10)
        assertTrue(isValidTransferGroup(10, listOf(outgoing, incoming)))
        assertFalse(isValidTransferGroup(10, listOf(outgoing)))
        assertFalse(isValidTransferGroup(10, listOf(outgoing, incoming, incoming.copy(id = 12))))
        assertFalse(isValidTransferGroup(10, listOf(outgoing, incoming.copy(status = "pending"))))
        assertFalse(isValidTransferGroup(10, listOf(outgoing, incoming.copy(fee = 1))))
        assertFalse(isValidTransferGroup(10, listOf(outgoing.copy(id = 99), incoming)))
        assertFalse(isValidTransferGroup(10, listOf(outgoing, incoming.copy(accountId = 1))))
        assertFalse(isValidTransferGroup(10, listOf(outgoing, incoming.copy(ts = 1_400_001))))
    }

    @Test
    fun pending_transfer_display_preserves_newest_first_order() {
        val older = tx(30, 1, 1_000_000, "out", 100_000)
        val newer = tx(20, 1, 2_000_000, "out", 100_000)
        assertEquals(listOf(newer, older), pendingTransferDisplayRows(listOf(older, newer)))
    }

    @Test
    fun saving_malformed_transfer_group_targets_only_selected_transaction() {
        val out = tx(10, 1, 1_000_000, "out", 103_000, "pending", 10).copy(fee = 3_000)
        val incoming = tx(11, 2, 1_120_000, "in", 100_000, "pending", 10)
        val extra = tx(12, 3, 1_130_000, "in", 100_000, "pending", 10)
        assertEquals("group_id = ?" to "10", txSaveTarget(10, 10, listOf(out, incoming)))
        assertEquals("id = ?" to "12", txSaveTarget(12, 10, listOf(out, incoming, extra)))
        assertEquals("id = ?" to "10", txSaveTarget(10, 10, listOf(out)))
        assertEquals("id = ?" to "10", txSaveTarget(10, null))
    }

    @Test
    fun deleting_malformed_transfer_group_targets_only_selected_transaction() {
        val out = tx(10, 1, 1_000_000, "out", 103_000, "pending", 10).copy(fee = 3_000)
        val incoming = tx(11, 2, 1_120_000, "in", 100_000, "pending", 10)
        val extra = tx(12, 3, 1_130_000, "in", 100_000, "pending", 10)
        assertEquals("group_id = ?" to "10", txDeleteTarget(10, 10, listOf(out, incoming)))
        assertEquals("id = ?" to "12", txDeleteTarget(12, 10, listOf(out, incoming, extra)))
        assertEquals("id = ?" to "10", txDeleteTarget(10, 10, listOf(out)))
        assertEquals("id = ?" to "10", txDeleteTarget(10, null))
    }

    @Test
    fun transfer_details_peer_is_hidden_for_malformed_groups() {
        val outgoing = tx(10, 1, 1_000_000, "out", 103_000, "saved", 10).copy(fee = 3_000)
        val incoming = tx(11, 2, 1_120_000, "in", 100_000, "saved", 10)
        assertEquals(incoming, transferPeerFromGroup(10, listOf(outgoing, incoming), 10))
        assertEquals(null, transferPeerFromGroup(10, listOf(outgoing, incoming, incoming.copy(id = 12)), 10))
        assertEquals(null, transferPeerFromGroup(10, listOf(outgoing), 10))
        assertEquals(null, transferPeerFromGroup(10, listOf(outgoing, incoming.copy(status = "pending")), 10))
    }

    @Test
    fun transfer_notification_peer_is_returned_only_after_group_creation() {
        val candidate = tx(11, 2, 1_120_000, "in", 100_000)
        assertEquals(null, transferPeerForNotification(candidate, groupCreated = false))
        assertEquals(candidate, transferPeerForNotification(candidate, groupCreated = true))
        assertEquals(null, transferPeerForNotification(null, groupCreated = true))
    }

    @Test
    fun pending_transfer_display_does_not_hide_members_of_malformed_groups() {
        val out = tx(10, 1, 1_000_000, "out", 103_000, "pending", 10).copy(fee = 3_000)
        val incoming = tx(11, 2, 1_120_000, "in", 100_000, "pending", 10)
        val extra = tx(12, 3, 1_130_000, "in", 100_000, "pending", 10)
        assertEquals(listOf(out), pendingTransferDisplayRows(listOf(out, incoming)))
        assertEquals(listOf(extra, incoming, out), pendingTransferDisplayRows(listOf(out, incoming, extra)))
        assertEquals(listOf(incoming.copy(groupId = null), out), pendingTransferDisplayRows(listOf(out, incoming.copy(groupId = null))))
    }

    @Test
    fun transfer_pair_accepts_opposite_pending_accounts_with_valid_fee() {
        val out = tx(1, 10, 1_000_000, "out", 1_003_000)
        val incoming = tx(2, 20, 1_120_000, "in", 1_000_000)
        assertTrue(isTransferPair(out, incoming))
        assertTrue(isTransferPair(out, tx(3, 30, 1_060_000, "in", 1_000_000, status = "saved")))
    }

    @Test
    fun transfer_pair_rejects_non_pending_same_account_or_linked_rows() {
        val out = tx(1, 10, 1_000_000, "out", 100_000)
        assertFalse(isTransferPair(out, tx(2, 20, 1_000_000, "in", 100_000, status = "ignored")))
        assertFalse(isTransferPair(out, tx(3, 10, 1_000_000, "in", 100_000)))
        assertFalse(isTransferPair(out, tx(4, 20, 1_000_000, "in", 100_000, group = 7)))
        assertFalse(isTransferPair(out.copy(status = "saved"), tx(5, 20, 1_000_000, "in", 100_000, status = "saved")))
    }

    @Test
    fun transfer_pair_rejects_wrong_direction_fee_and_time_window() {
        val out = tx(1, 10, 1_000_000, "out", 105_000)
        assertFalse(isTransferPair(out, tx(2, 20, 1_000_000, "in", 100_000)))
        assertFalse(isTransferPair(out, tx(3, 20, 1_400_001, "in", 100_000)))
        assertFalse(isTransferPair(out, tx(4, 20, 1_000_000, "out", 100_000)))
    }

    @Test
    fun sms_dedupe_key_is_stable_for_same_delivery_and_changes_with_timestamp() {
        val first = smsDedupeKey("BANK", 123456L, "برداشت ۱۰۰۰۰ تومان")
        assertEquals(first, smsDedupeKey("BANK", 123456L, "برداشت ۱۰۰۰۰ تومان"))
        assertTrue(first != smsDedupeKey("BANK", 123457L, "برداشت ۱۰۰۰۰ تومان"))
    }

    @Test
    fun sms_dedupe_key_changes_when_sender_or_body_changes() {
        val base = smsDedupeKey("BANK", 123456L, "برداشت ۱۰۰۰۰ تومان")
        assertTrue(base != smsDedupeKey("OTHER", 123456L, "برداشت ۱۰۰۰۰ تومان"))
        assertTrue(base != smsDedupeKey("BANK", 123456L, "واریز ۱۰۰۰۰ تومان"))
        assertTrue(base != smsDedupeKey("BANK", 123457L, "برداشت ۱۰۰۰۰ تومان"))
    }

    @Test
    fun opening_balance_is_a_separate_time_anchor_and_does_not_count_old_sms_history() {
        val oldExpense = tx(1, 10, 100, "out", 50_000, status = "saved")
        val oldIncome = tx(2, 10, 200, "in", 20_000, status = "saved")
        val afterOpening = tx(3, 10, 1_200, "out", 7_000, status = "saved")
        assertEquals(93_000L, accountBalanceFromTransactions(
            listOf(oldExpense, oldIncome, afterOpening), openingBalance = 100_000L, openingBalanceTs = 1_000L
        ))
    }

    @Test
    fun newer_sms_balance_snapshot_supersedes_opening_balance() {
        val smsAnchor = tx(2, 10, 1_500L, "out", 1_000L, status = "saved").copy(balance = 80_000L)
        val afterSms = tx(3, 10, 1_600L, "out", 5_000L, status = "saved")
        assertEquals(75_000L, accountBalanceFromTransactions(
            listOf(smsAnchor, afterSms), openingBalance = 100_000L, openingBalanceTs = 1_000L
        ))
    }

    @Test
    fun opening_balance_migration_adds_only_missing_columns_and_preserves_existing_schema() {
        assertEquals(
            listOf(
                "ALTER TABLE accounts ADD COLUMN opening_balance INTEGER",
                "ALTER TABLE accounts ADD COLUMN opening_balance_ts INTEGER"
            ),
            accountOpeningBalanceMigrationStatements(4, setOf("id", "name", "sender", "hint"))
        )
        assertEquals(
            listOf("ALTER TABLE accounts ADD COLUMN opening_balance_ts INTEGER"),
            accountOpeningBalanceMigrationStatements(4, setOf("id", "name", "sender", "hint", "opening_balance"))
        )
        assertTrue(accountOpeningBalanceMigrationStatements(5, emptySet()).isEmpty())
    }

    @Test
    fun account_balance_saturates_when_saved_transactions_exceed_long_range() {
        val first = tx(1, 10, 100, "in", Long.MAX_VALUE - 5L, status = "saved")
        val second = tx(2, 10, 200, "in", 10L, status = "saved")
        assertEquals(Long.MAX_VALUE, accountBalanceFromTransactions(listOf(first, second)))

        val anchor = tx(3, 10, 300, "in", 1L, status = "saved").copy(balance = Long.MIN_VALUE)
        val largeExpense = tx(4, 10, 400, "out", Long.MAX_VALUE, status = "saved")
        assertEquals(Long.MIN_VALUE, accountBalanceFromTransactions(listOf(anchor, largeExpense)))
    }

    @Test
    fun account_balance_uses_only_saved_rows_after_latest_saved_balance_anchor() {
        val savedAnchor = tx(1, 10, 100, "in", 1_000, status = "saved").copy(balance = 1_000)
        val pendingWithNewerBalance = tx(2, 10, 200, "out", 500).copy(balance = 500)
        val savedAfterAnchor = tx(3, 10, 300, "in", 100, status = "saved")
        assertEquals(
            1_100L,
            accountBalanceFromTransactions(listOf(savedAnchor, pendingWithNewerBalance, savedAfterAnchor))
        )
    }

    @Test
    fun account_balance_uses_latest_timestamp_and_id_anchor_and_counts_later_same_time_rows() {
        val olderAtSameTime = tx(20, 10, 200, "in", 500, status = "saved").copy(balance = 500)
        val latestAnchor = tx(21, 10, 200, "in", 700, status = "saved").copy(balance = 700)
        val beforeAnchorAtSameTime = tx(19, 10, 200, "in", 900, status = "saved")
        val afterAnchorAtSameTime = tx(22, 10, 200, "out", 50, status = "saved")
        val laterSaved = tx(23, 10, 300, "in", 100, status = "saved")
        val laterPending = tx(24, 10, 400, "in", 9_000)
        assertEquals(
            750L,
            accountBalanceFromTransactions(
                listOf(laterPending, laterSaved, afterAnchorAtSameTime,
                    latestAnchor, beforeAnchorAtSameTime, olderAtSameTime)
            )
        )
    }

    @Test
    fun account_balance_fallback_ignores_pending_transactions() {
        val savedIn = tx(1, 10, 100, "in", 1_000, status = "saved")
        val savedOut = tx(2, 10, 200, "out", 250, status = "saved")
        val pendingIn = tx(3, 10, 300, "in", 9_000)
        assertEquals(
            750L,
            accountBalanceFromTransactions(listOf(savedIn, savedOut, pendingIn))
        )
    }

    @Test
    fun transfer_matching_rejects_rows_with_preexisting_fees() {
        val outgoing = tx(1, 10, 1_000_000, "out", 103_000).copy(fee = 3_000)
        val incoming = tx(2, 20, 1_020_000, "in", 100_000)
        assertFalse(isTransferPair(outgoing, incoming))
        assertFalse(isTransferPair(outgoing.copy(fee = 0), incoming.copy(fee = 1)))
    }

    @Test
    fun transfer_balance_moves_gross_outgoing_and_net_incoming_between_accounts() {
        val outgoing = tx(10, 1, 1_000_000, "out", 103_000, "saved", 10)
            .copy(fee = 3_000)
        val incoming = tx(11, 2, 1_020_000, "in", 100_000, "saved", 10)
        assertEquals(-103_000L, accountBalanceFromTransactions(listOf(outgoing)))
        assertEquals(100_000L, accountBalanceFromTransactions(listOf(incoming)))
    }

    @Test
    fun account_balances_keep_gross_transfer_amounts_and_ignore_pre_anchor_rows() {
        val outAnchor = tx(1, 1, 900_000, "in", 500_000, "saved").copy(balance = 500_000)
        val outgoing = tx(2, 1, 1_000_000, "out", 103_000, "saved", 2)
            .copy(fee = 3_000)
        val incomingAnchor = tx(3, 2, 900_000, "in", 200_000, "saved").copy(balance = 200_000)
        val incoming = tx(4, 2, 1_020_000, "in", 100_000, "saved", 2)
        val oldExpense = tx(5, 1, 800_000, "out", 90_000, "saved")

        assertEquals(397_000L, accountBalanceFromTransactions(listOf(
            outAnchor, outgoing, oldExpense
        )))
        assertEquals(300_000L, accountBalanceFromTransactions(listOf(
            incomingAnchor, incoming
        )))
    }

    @Test
    fun saved_timeline_collapses_only_valid_transfer_pairs() {
        val validOut = tx(10, 1, 1_000_000, "out", 103_000, "saved", 10).copy(fee = 3_000)
        val validIn = tx(11, 2, 1_020_000, "in", 100_000, "saved", 10)
        val malformedOut = tx(20, 1, 2_000_000, "out", 80_000, "saved", 20)
        val malformedIn = tx(21, 2, 2_020_000, "in", 80_000, "saved", 20)
        val extra = tx(22, 3, 2_030_000, "in", 80_000, "saved", 20)
        val rows = listOf(validOut, validIn, malformedOut, malformedIn, extra)
        assertEquals(
            listOf(validOut, malformedOut, malformedIn, extra),
            timelineTransferRows(rows, validTransferGroupIds(rows))
        )
    }

    @Test
    fun last_installment_due_date_uses_remaining_schedule_not_latest_first_due() {
        val longPlanLastDue = lastInstallmentDueTs(
            Jalali.toMillis(1405, 1, 1), 30, 36, 1
        )
        val shortPlanLastDue = lastInstallmentDueTs(
            Jalali.toMillis(1405, 6, 1), 30, 2, 1
        )
        assertTrue(longPlanLastDue > shortPlanLastDue)
        assertEquals(0L, lastInstallmentDueTs(0L, 30, 12, 1))
        assertEquals(0L, lastInstallmentDueTs(1L, 0, 12, 1))
        assertEquals(0L, lastInstallmentDueTs(1L, 30, 0, 1))
        assertEquals(0L, lastInstallmentDueTs(1L, 30, 37, 1))
    }

    @Test
    fun reports_exclude_only_valid_transfer_groups_from_income_and_expense() {
        val validOut = tx(10, 1, 1_000_000, "out", 103_000, "saved", 10).copy(fee = 3_000)
        val validIn = tx(11, 2, 1_020_000, "in", 100_000, "saved", 10)
        val malformedOut = tx(20, 1, 2_000_000, "out", 80_000, "saved", 20).copy(fee = 0)
        val malformedIn = tx(21, 2, 2_020_000, "in", 80_000, "saved", 20)
        val extra = tx(22, 3, 2_030_000, "in", 80_000, "saved", 20)
        val validGroups = validTransferGroupIds(
            listOf(validOut, validIn, malformedOut, malformedIn, extra)
        )
        assertEquals(setOf(10L), validGroups)
        assertEquals(false, txCountsAsIncome(validIn, validGroups))
        assertEquals(true, txCountsAsIncome(malformedIn, validGroups))
        assertEquals(3_000L, txExpenseAmount(validOut, validGroups))
        assertEquals(80_000L, txExpenseAmount(malformedOut, validGroups))
    }

    @Test
    fun transfer_pair_accepts_exact_time_and_fee_boundaries_but_rejects_ambiguous_data() {
        val outgoing = tx(101, 1, 1_000_000, "out", 103_000, "pending")
        val incoming = tx(102, 2, 1_300_000, "in", 100_000, "saved")
        assertTrue(isTransferPair(outgoing, incoming))
        assertTrue(isTransferPair(incoming, outgoing))

        assertFalse(isTransferPair(outgoing, incoming.copy(ts = 1_300_001)))
        assertFalse(isTransferPair(outgoing, incoming.copy(amount = 99_999)))
        assertFalse(isTransferPair(outgoing.copy(amount = 103_001), incoming))
        assertFalse(isTransferPair(outgoing, incoming.copy(accountId = outgoing.accountId)))
        assertFalse(isTransferPair(outgoing, incoming.copy(fee = 1)))
        assertFalse(isTransferPair(outgoing.copy(status = "saved"), incoming.copy(status = "saved")))
        assertFalse(isTransferPair(outgoing.copy(groupId = 999), incoming))
        assertFalse(isTransferPair(outgoing.copy(type = "other"), incoming))
    }

    @Test
    fun manually_entered_transactions_are_never_sms_transfer_candidates() {
        val sms = tx(401, 1, 1_000_000, "out", 103_000)
        val manual = sms.copy(id = 402, accountId = 2, type = "in", raw = "manual")
        assertTrue(isSmsTransferCandidate(sms))
        assertFalse(isSmsTransferCandidate(manual))
        assertFalse(hasUniqueMutualTransferMatch(sms, manual, listOf(sms)))
    }

    @Test
    fun transfer_matching_requires_unique_match_from_both_sides() {
        val outgoing = tx(301, 1, 1_000_000, "out", 103_000)
        val incoming = tx(302, 2, 1_020_000, "in", 100_000)
        val competingOutgoing = tx(303, 3, 1_030_000, "out", 103_000)

        assertTrue(hasUniqueMutualTransferMatch(outgoing, incoming, listOf(outgoing)))
        assertFalse(
            hasUniqueMutualTransferMatch(
                competingOutgoing,
                incoming,
                listOf(outgoing, competingOutgoing)
            )
        )
        assertFalse(
            hasUniqueMutualTransferMatch(
                outgoing,
                incoming,
                listOf(outgoing, competingOutgoing)
            )
        )
    }

    @Test
    fun transfer_pair_timestamp_comparison_does_not_overflow_at_long_boundary() {
        val outgoing = tx(201, 1, Long.MAX_VALUE - 100L, "out", 50_000)
        val nearbyIncoming = tx(202, 2, Long.MAX_VALUE - 200L, "in", 49_000, "saved")
        val distantIncoming = tx(203, 2, 1L, "in", 49_000, "saved")
        assertTrue(isTransferPair(outgoing, nearbyIncoming))
        assertFalse(isTransferPair(outgoing, distantIncoming))
    }

    @Test
    fun edited_transfer_member_invalidates_group_and_falls_back_to_individual_rows() {
        val outgoing = tx(501, 1, 1_000_000, "out", 103_000, "pending", 501)
            .copy(fee = 3_000)
        val incoming = tx(502, 2, 1_020_000, "in", 100_000, "pending", 501)

        assertEquals("group_id = ?" to "501", txSaveTarget(501, 501, listOf(outgoing, incoming)))

        val editedAmount = incoming.copy(amount = 99_000)
        val amountMismatch = listOf(outgoing, editedAmount)
        assertFalse(isValidTransferGroup(501, amountMismatch))
        assertEquals("id = ?" to "501", txSaveTarget(501, 501, amountMismatch))
        assertEquals("id = ?" to "501", txDeleteTarget(501, 501, amountMismatch))
        assertTrue(validTransferGroupIds(amountMismatch).isEmpty())
        assertEquals(listOf(outgoing, editedAmount), timelineTransferRows(amountMismatch, emptySet()))
        assertEquals(103_000L, txExpenseAmount(outgoing, emptySet()))
        assertTrue(txCountsAsIncome(editedAmount, emptySet()))

        val editedStatus = incoming.copy(status = "saved")
        val statusMismatch = listOf(outgoing, editedStatus)
        assertFalse(isValidTransferGroup(501, statusMismatch))
        assertEquals("id = ?" to "501", txSaveTarget(501, 501, statusMismatch))
    }

}
