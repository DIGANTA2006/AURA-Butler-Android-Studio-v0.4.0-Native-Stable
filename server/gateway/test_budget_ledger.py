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
