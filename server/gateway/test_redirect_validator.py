"""Tests for redirect validation logic."""
import sys
import os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import pytest
from main import RedirectValidator, RedirectValidationError


class TestRedirectValidator:
    """Test cases for RedirectValidator."""

    def setup_method(self):
        self.validator = RedirectValidator(
            allowed_hosts={"api.modal.run", "aura.example.com", "diganta.example.com"},
            allowed_ports={443},
            require_https=True
        )

    def test_valid_same_host_redirect(self):
        """Redirect to same host should be allowed."""
        original = "https://api.modal.run/v1/chat/completions"
        redirect = "https://api.modal.run/v1/chat/completions?stream=true"
        result = self.validator.validate_redirect(original, redirect, "test-token", "req-1")
        assert result[0] == redirect
        assert result[1] == "test-token"

    def test_valid_allowed_host_redirect(self):
        """Redirect to allowed host should be allowed."""
        original = "https://api.modal.run/v1/chat/completions"
        redirect = "https://aura.example.com/v1/chat/completions"
        result = self.validator.validate_redirect(original, redirect, "test-token", "req-1")
        assert result[0] == redirect
        assert result[1] is None  # Token stripped on host change

    def test_invalid_host_rejected(self):
        """Redirect to non-allowed host should be rejected."""
        original = "https://api.modal.run/v1/chat/completions"
        redirect = "https://evil.com/steal"
        with pytest.raises(RedirectValidationError, match="not allowed"):
            self.validator.validate_redirect(original, redirect, "test-token", "req-1")

    def test_http_downgrade_rejected(self):
        """HTTP downgrade should be rejected."""
        original = "https://api.modal.run/v1/chat/completions"
        redirect = "http://api.modal.run/v1/chat/completions"
        with pytest.raises(RedirectValidationError, match="HTTPS required"):
            self.validator.validate_redirect(original, redirect, "test-token", "req-1")

    def test_non_standard_port_rejected(self):
        """Non-standard port should be rejected."""
        original = "https://api.modal.run:443/v1/chat/completions"
        redirect = "https://api.modal.run:8443/v1/chat/completions"
        with pytest.raises(RedirectValidationError, match="Redirect port not allowed: 8443"):
            self.validator.validate_redirect(original, redirect, "test-token", "req-1")

    def test_token_stripped_on_host_change(self):
        """Authorization token should be stripped when host changes."""
        original = "https://api.modal.run/v1/chat/completions"
        redirect = "https://aura.example.com/v1/chat/completions"
        result = self.validator.validate_redirect(original, redirect, "secret-token", "req-1")
        assert result[1] is None

    def test_relative_redirect_resolved(self):
        """Relative redirect should be resolved against original."""
        original = "https://api.modal.run/v1/chat/completions"
        redirect = "/v1/chat/completions?stream=true"
        result = self.validator.validate_redirect(original, redirect, "test-token", "req-1")
        assert result[0] == "https://api.modal.run/v1/chat/completions?stream=true"

    def test_fragment_stripped(self):
        """URL fragments should be stripped."""
        original = "https://api.modal.run/v1/chat/completions"
        redirect = "https://api.modal.run/v1/chat/completions#fragment"
        result = self.validator.validate_redirect(original, redirect, "test-token", "req-1")
        assert result[0] == "https://api.modal.run/v1/chat/completions"

    def test_query_preserved(self):
        """Query parameters should be preserved."""
        original = "https://api.modal.run/v1/chat/completions"
        redirect = "https://api.modal.run/v1/chat/completions?param=value"
        result = self.validator.validate_redirect(original, redirect, "test-token", "req-1")
        assert "param=value" in result[0]

    def test_max_redirects_enforced(self):
        """Maximum redirect count should be enforced."""
        validator = RedirectValidator(
            allowed_hosts={"api.modal.run"},
            allowed_ports={443},
            require_https=True,
            max_redirects=2
        )
        original = "https://api.modal.run/start"
        current = original
        # First redirect (count=1)
        current, _ = validator.validate_redirect(current, "https://api.modal.run/step1", "token", "req-1")
        # Second redirect (count=2)
        current, _ = validator.validate_redirect(current, "https://api.modal.run/step2", "token", "req-1")
        # Third redirect should fail (count=3 > max_redirects=2)
        with pytest.raises(RedirectValidationError, match="Maximum redirects"):
            validator.validate_redirect(current, "https://api.modal.run/step3", "token", "req-1")


if __name__ == "__main__":
    pytest.main([__file__, "-v"])
