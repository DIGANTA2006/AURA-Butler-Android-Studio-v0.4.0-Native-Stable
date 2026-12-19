"""Tests for budget ledger functionality."""
import sys
import os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import pytest
from main import BudgetLedger, BudgetExhaustedError, InvalidStateTransitionError


class TestBudgetLedger:
    """Test cases for BudgetLedger."""

    def setup_method(self):
        self.ledger = BudgetLedger({
            "text": 10,
            "vision": 5,
            "research": 2,
            "auxiliary": 3,
        })

    def test_reserve_within_limit(self):
        """Reserve within daily limit should succeed."""
        entry = self.ledger.reserve("user1", "text", 3, "req-1")
        assert entry.state == "RESERVED"
        assert entry.amount == 3
        assert entry.user_id == "user1"
        assert entry.category == "text"

    def test_reserve_exceeds_limit(self):
        """Reserve exceeding daily limit should fail."""
        entry = self.ledger.reserve("user1", "text", 8, "req-1")
        self.ledger.commit(entry.id)  # Must commit to count as spent
        with pytest.raises(BudgetExhaustedError):
            self.ledger.reserve("user1", "text", 5, "req-2")

    def test_commit_reserved(self):
        """Commit a reserved entry."""
        entry = self.ledger.reserve("user1", "text", 3, "req-1")
        committed = self.ledger.commit(entry.id)
        assert committed.state == "COMMITTED"
        assert committed.committed_at is not None
        assert self.ledger.get_spent("user1", "text") == 3

    def test_release_reserved(self):
        """Release a reserved entry."""
        entry = self.ledger.reserve("user1", "text", 3, "req-1")
        released = self.ledger.release(entry.id)
        assert released.state == "RELEASED"
        assert released.released_at is not None
        assert self.ledger.get_spent("user1", "text") == 0

    def test_expire_reserved(self):
        """Expire a reserved entry."""
        entry = self.ledger.reserve("user1", "text", 3, "req-1")
        expired = self.ledger.expire(entry.id)
        assert expired.state == "EXPIRED"
        assert self.ledger.get_spent("user1", "text") == 0

    def test_reconcile_committed(self):
        """Reconcile a committed entry with actual usage."""
        entry = self.ledger.reserve("user1", "text", 5, "req-1")
        self.ledger.commit(entry.id)
        reconciled = self.ledger.reconcile(entry.id, 3)
        assert reconciled.state == "RECONCILED"
        assert reconciled.amount == 3
        assert self.ledger.get_spent("user1", "text") == 3

    def test_invalid_state_transitions(self):
        """Invalid state transitions should raise."""
        entry = self.ledger.reserve("user1", "text", 3, "req-1")
        self.ledger.commit(entry.id)
        
        with pytest.raises(InvalidStateTransitionError):
            self.ledger.release(entry.id)
        
        with pytest.raises(InvalidStateTransitionError):
            self.ledger.expire(entry.id)

    def test_unknown_category(self):
        """Unknown category should raise."""
        with pytest.raises(ValueError):
            self.ledger.reserve("user1", "unknown", 1, "req-1")


    def test_pending_reservations_are_counted_before_commit(self):
        self.ledger.reserve("user1", "text", 7, "req-1")
        with pytest.raises(BudgetExhaustedError):
            self.ledger.reserve("user1", "text", 4, "req-2")
        assert self.ledger.get_reserved("user1", "text") == 7
        assert self.ledger.get_remaining("user1", "text") == 3

    def test_concurrent_reservations_cannot_exceed_daily_limit(self):
        from concurrent.futures import ThreadPoolExecutor

        def attempt(index):
            try:
                self.ledger.reserve("user-concurrent", "text", 3, f"req-{index}")
                return True
            except BudgetExhaustedError:
                return False

        with ThreadPoolExecutor(max_workers=12) as pool:
            results = list(pool.map(attempt, range(12)))
        assert sum(results) == 3
        assert self.ledger.get_reserved("user-concurrent", "text") == 9

    def test_daily_spend_rolls_over_at_utc_day_boundary(self):
        import time
        day = (time.time() // 86400) * 86400
        self.ledger._day_start_ts = lambda: day
        entry = self.ledger.reserve("user1", "text", 8, "req-old-day")
        self.ledger.commit(entry.id)
        assert self.ledger.get_spent("user1", "text") == 8

        self.ledger._day_start_ts = lambda: day + 86400
        assert self.ledger.get_spent("user1", "text") == 0
        next_day = self.ledger.reserve("user1", "text", 8, "req-new-day")
        assert next_day.state == "RESERVED"

    def test_invalid_amount_rejected_even_when_ledger_called_directly(self):
        for amount in (0, -1, True):
            with pytest.raises(ValueError):
                self.ledger.reserve("user1", "text", amount, f"req-{amount}")


    def test_reserve_is_idempotent_for_repeated_request_id(self):
        first = self.ledger.reserve("user1", "text", 4, "same-request", {"job": "chat"})
        retry = self.ledger.reserve("user1", "text", 4, "same-request", {"job": "chat"})
        assert retry.id == first.id
        assert retry.metadata == {"job": "chat"}
        assert self.ledger.get_reserved("user1", "text") == 4

    def test_request_id_cannot_be_reused_with_different_parameters(self):
        self.ledger.reserve("user1", "text", 4, "same-request")
        with pytest.raises(ValueError, match="different budget parameters"):
            self.ledger.reserve("user1", "text", 5, "same-request")

    def test_expired_reservation_is_released_when_budget_is_read(self):
        entry = self.ledger.reserve("user1", "text", 7, "req-expired")
        entry.expires_at = 0
        assert self.ledger.get_remaining("user1", "text") == 10
        assert entry.state == "EXPIRED"

    def test_metadata_is_limited_and_json_serializable(self):
        with pytest.raises(ValueError, match="4 KB"):
            self.ledger.reserve("user1", "text", 1, "req-large-meta", {"payload": "x" * 5000})
        with pytest.raises(ValueError, match="JSON-compatible"):
            self.ledger.reserve("user1", "text", 1, "req-bad-meta", {"payload": object()})

    def test_get_remaining(self):
        """Get remaining budget."""
        entry = self.ledger.reserve("user1", "text", 3, "req-1")
        self.ledger.commit(entry.id)
        assert self.ledger.get_remaining("user1", "text") == 7

    def test_sweep_expired(self):
        """Sweep expired reservations."""
        entry = self.ledger.reserve("user1", "text", 3, "req-1")
        # Manually set expiry to past
        entry.expires_at = 0
        count = self.ledger.sweep_expired()
        assert count == 1
        assert entry.state == "EXPIRED"


if __name__ == "__main__":
    pytest.main([__file__, "-v"])
