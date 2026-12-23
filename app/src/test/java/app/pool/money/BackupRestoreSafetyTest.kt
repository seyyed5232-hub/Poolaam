package app.pool.money

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRestoreSafetyTest {

    @Test
    fun interrupted_restore_is_not_reported_successful_when_old_database_remains() {
        assertFalse(
            restoreTargetMatchesExpectedHash(
                targetIsValid = true,
                expectedHash = "restored-database-hash",
                actualHash = "old-database-hash"
            )
        )
    }

    @Test
    fun interrupted_restore_is_successful_only_when_valid_target_matches_staged_backup() {
        assertTrue(
            restoreTargetMatchesExpectedHash(
                targetIsValid = true,
                expectedHash = "same-database-hash",
                actualHash = "same-database-hash"
            )
        )
    }

    @Test
    fun invalid_target_never_counts_as_success_even_when_hash_matches() {
        assertFalse(
            restoreTargetMatchesExpectedHash(
                targetIsValid = false,
                expectedHash = "same-database-hash",
                actualHash = "same-database-hash"
            )
        )
    }

    @Test
    fun missing_or_mismatched_hash_never_counts_as_success() {
        assertFalse(restoreTargetMatchesExpectedHash(true, null, "some-hash"))
        assertFalse(restoreTargetMatchesExpectedHash(true, "some-hash", null))
        assertFalse(restoreTargetMatchesExpectedHash(true, "expected", "different"))
    }
}
