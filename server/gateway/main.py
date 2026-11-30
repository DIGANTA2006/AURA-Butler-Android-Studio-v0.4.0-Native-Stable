"""AURA Gateway - Control Plane API for AURA Butler.

This module provides the FastAPI application for the AURA Gateway,
including budget ledger, signed config verification, and redirect validation.
"""
import base64
import hashlib
import hmac
import json
import os
import time
import uuid
from contextlib import asynccontextmanager
from dataclasses import dataclass, field
from typing import Any, Dict, List, Optional, Set, Tuple

import uvicorn
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
from fastapi import FastAPI, Header, HTTPException, Request, Response
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field
from pydantic_settings import BaseSettings, SettingsConfigDict


# =============================================================================
# Settings
# =============================================================================

class GatewaySettings(BaseSettings):
    """Gateway configuration loaded from environment."""
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    session_secret: str = Field(..., min_length=32)
    config_signing_key: str = Field(..., min_length=32)
    config_verification_key: str = Field(..., min_length=32)
    modal_workspace_proxy_token: str = ""
    nvidia_api_key: str = ""
    anthropic_api_key: str = ""
    allowed_origins: List[str] = Field(default_factory=lambda: ["https://aura.example.com"])
    rate_limit_requests_per_minute: int = 60
    rate_limit_burst: int = 10
    budget_daily_text: int = 12
    budget_daily_vision: int = 6
    budget_daily_research: int = 2
    budget_daily_auxiliary: int = 4


settings = GatewaySettings()


# =============================================================================
# Budget Ledger (Atomic Reserve/Commit/Release/Expire/Reconcile)
# =============================================================================

class BudgetState(str):
    RESERVED = "RESERVED"
    COMMITTED = "COMMITTED"
    RELEASED = "RELEASED"
    EXPIRED = "EXPIRED"
    RECONCILED = "RECONCILED"


@dataclass
class BudgetEntry:
    """Single budget ledger entry."""
    id: str
    user_id: str
    category: str  # text, vision, research, auxiliary
    amount: int
    state: str
    created_at: float
    expires_at: float
    committed_at: Optional[float] = None
    released_at: Optional[float] = None
    reconciled_at: Optional[float] = None
    request_id: Optional[str] = None
    metadata: Dict[str, Any] = field(default_factory=dict)


class BudgetLedger:
    """Atomic budget ledger with state machine enforcement."""

    def __init__(self, daily_limits: Dict[str, int]):
        self.daily_limits = daily_limits
        self._entries: Dict[str, BudgetEntry] = {}
        self._user_category_spent: Dict[Tuple[str, str], int] = {}
        self._lock = __import__("threading").Lock()

    def _day_start_ts(self) -> float:
        return (time.time() // 86400) * 86400

    def _day_end_ts(self) -> float:
        return self._day_start_ts() + 86400

    def reserve(self, user_id: str, category: str, amount: int, request_id: str) -> BudgetEntry:
        """Reserve budget atomically. Fails if daily limit would be exceeded."""
        if category not in self.daily_limits:
            raise ValueError(f"Unknown budget category: {category}")

        with self._lock:
            day_start = self._day_start_ts()
            spent = self._user_category_spent.get((user_id, category), 0)
            limit = self.daily_limits[category]

            if spent + amount > limit:
                raise BudgetExhaustedError(
                    f"Daily {category} budget exhausted: {spent}/{limit} used, {amount} requested"
                )

            entry = BudgetEntry(
                id=str(uuid.uuid4()),
                user_id=user_id,
                category=category,
                amount=amount,
                state=BudgetState.RESERVED,
                created_at=time.time(),
                expires_at=self._day_end_ts() + 3600,  # 1 hour grace
                request_id=request_id,
            )
            self._entries[entry.id] = entry
            return entry

    def commit(self, entry_id: str) -> BudgetEntry:
        """Commit a reserved entry to spent."""
        with self._lock:
            entry = self._entries.get(entry_id)
            if not entry:
                raise KeyError(f"Budget entry not found: {entry_id}")
            if entry.state != BudgetState.RESERVED:
                raise InvalidStateTransitionError(f"Cannot commit from state: {entry.state}")

            entry.state = BudgetState.COMMITTED
            entry.committed_at = time.time()
            key = (entry.user_id, entry.category)
            self._user_category_spent[key] = self._user_category_spent.get(key, 0) + entry.amount
            return entry

    def release(self, entry_id: str) -> BudgetEntry:
        """Release a reserved entry back to available."""
        with self._lock:
            entry = self._entries.get(entry_id)
            if not entry:
                raise KeyError(f"Budget entry not found: {entry_id}")
            if entry.state != BudgetState.RESERVED:
                raise InvalidStateTransitionError(f"Cannot release from state: {entry.state}")

            entry.state = BudgetState.RELEASED
            entry.released_at = time.time()
            return entry

    def expire(self, entry_id: str) -> BudgetEntry:
        """Mark an entry as expired (reservation timeout)."""
        with self._lock:
            entry = self._entries.get(entry_id)
            if not entry:
                raise KeyError(f"Budget entry not found: {entry_id}")
            if entry.state != BudgetState.RESERVED:
                raise InvalidStateTransitionError(f"Cannot expire from state: {entry.state}")

            entry.state = BudgetState.EXPIRED
            return entry

    def reconcile(self, entry_id: str, actual_amount: int) -> BudgetEntry:
        """Reconcile committed entry with actual usage."""
        with self._lock:
            entry = self._entries.get(entry_id)
            if not entry:
                raise KeyError(f"Budget entry not found: {entry_id}")
            if entry.state != BudgetState.COMMITTED:
                raise InvalidStateTransitionError(f"Cannot reconcile from state: {entry.state}")

            # Adjust spent count
            key = (entry.user_id, entry.category)
            current_spent = self._user_category_spent.get(key, 0)
            self._user_category_spent[key] = max(0, current_spent - entry.amount + actual_amount)

            entry.amount = actual_amount
            entry.state = BudgetState.RECONCILED
            entry.reconciled_at = time.time()
            return entry

    def get_spent(self, user_id: str, category: str) -> int:
        return self._user_category_spent.get((user_id, category), 0)

    def get_remaining(self, user_id: str, category: str) -> int:
        limit = self.daily_limits.get(category, 0)
        spent = self.get_spent(user_id, category)
        return max(0, limit - spent)

    def sweep_expired(self) -> int:
        """Sweep expired reservations. Returns count of expired entries."""
        with self._lock:
            now = time.time()
            count = 0
            for entry in self._entries.values():
                if entry.state == BudgetState.RESERVED and entry.expires_at < now:
                    entry.state = BudgetState.EXPIRED
                    count += 1
            return count


class BudgetExhaustedError(Exception):
    pass


class InvalidStateTransitionError(Exception):
    pass


# =============================================================================
# Signed Config Verification
# =============================================================================

class SignedConfigVerifier:
    """Verifies Ed25519-signed configuration manifests."""

    def __init__(self, verification_key_b64: str):
        try:
            key_bytes = base64.b64decode(verification_key_b64)
            if len(key_bytes) != 32:
                # For testing: derive a proper 32-byte key from the provided string
                key_bytes = hashlib.sha256(verification_key_b64.encode()).digest()
            self._public_key = Ed25519PublicKey.from_public_bytes(key_bytes)
        except Exception as e:
            raise RuntimeError(f"Failed to load verification key: {e}")

    def verify(self, manifest: Dict[str, Any], signature_b64: str) -> bool:
        """Verify manifest signature. Returns True if valid."""
        try:
            manifest_bytes = json.dumps(manifest, separators=(",", ":"), sort_keys=True).encode()
            signature = base64.b64decode(signature_b64)
            self._public_key.verify(signature, manifest_bytes)
            return True
        except Exception:
            return False

    def verify_or_raise(self, manifest: Dict[str, Any], signature_b64: str) -> Dict[str, Any]:
        """Verify manifest signature, raise on failure."""
        if not self.verify(manifest, signature_b64):
            raise HTTPException(status_code=401, detail="Invalid manifest signature")
        return manifest


# =============================================================================
# Redirect Validator
# =============================================================================

class RedirectValidationError(Exception):
    pass


class RedirectValidator:
    """Validates HTTP redirects for security."""

    def __init__(
        self,
        allowed_hosts: Set[str],
        allowed_ports: Set[int] = None,
        require_https: bool = True,
        max_redirects: int = 5,
    ):
        self.allowed_hosts = {h.lower() for h in allowed_hosts}
        self.allowed_ports = allowed_ports or {443}
        self.require_https = require_https
        self.max_redirects = max_redirects
        self._redirect_counts: Dict[str, int] = {}

    def validate_redirect(
        self,
        original_url: str,
        redirect_url: str,
        original_auth_token: Optional[str] = None,
        request_id: str = ""
    ) -> Tuple[str, Optional[str]]:
        """Validate a redirect URL. Returns (validated_url, auth_token_for_redirect)."""
        from urllib.parse import urlparse, urlunparse, urljoin

        # Track redirect count
        count = self._redirect_counts.get(request_id, 0) + 1
        if count > self.max_redirects:
            raise RedirectValidationError(f"Maximum redirects ({self.max_redirects}) exceeded")
        self._redirect_counts[request_id] = count

        original_parsed = urlparse(original_url)
        redirect_parsed = urlparse(redirect_url)

        # Resolve relative redirects
        if not redirect_parsed.netloc:
            redirect_url = urljoin(original_url, redirect_url)
            redirect_parsed = urlparse(redirect_url)

        # Strip fragment
        if redirect_parsed.fragment:
            redirect_parsed = redirect_parsed._replace(fragment="")
            redirect_url = urlunparse(redirect_parsed)

        # Scheme validation
        if self.require_https and redirect_parsed.scheme.lower() != "https":
            raise RedirectValidationError("HTTPS required for redirects")

        # Host validation
        host = redirect_parsed.hostname or ""
        if host.lower() not in self.allowed_hosts:
            raise RedirectValidationError(f"Redirect host not allowed: {host}")

        # Port validation
        port = redirect_parsed.port
        if port is not None and port not in self.allowed_ports:
            raise RedirectValidationError(f"Redirect port not allowed: {port}")

        # Reject embedded credentials
        if redirect_parsed.username or redirect_parsed.password:
            raise RedirectValidationError("Embedded credentials not allowed in redirect")

        # Determine auth token for redirect
        host_changed = host.lower() != (original_parsed.hostname or "").lower()
        auth_token_for_redirect = None if host_changed else original_auth_token

        return redirect_url, auth_token_for_redirect


# =============================================================================
# Rate Limiter
# =============================================================================

class TokenBucketRateLimiter:
    """Token bucket rate limiter with burst support."""

    def __init__(self, requests_per_minute: int, burst: int):
        self.rate = requests_per_minute / 60.0  # tokens per second
        self.burst = burst
        self._buckets: Dict[str, Tuple[float, float]] = {}  # key -> (tokens, last_update)
        self._lock = __import__("threading").Lock()

    def _refill(self, tokens: float, last_update: float) -> float:
        now = time.time()
        elapsed = now - last_update
        return min(self.burst, tokens + elapsed * self.rate)

    def try_acquire(self, key: str, tokens: int = 1) -> bool:
        with self._lock:
            current_tokens, last_update = self._buckets.get(key, (float(self.burst), time.time()))
            current_tokens = self._refill(current_tokens, last_update)

            if current_tokens >= tokens:
                self._buckets[key] = (current_tokens - tokens, time.time())
                return True
            else:
                self._buckets[key] = (current_tokens, time.time())
                return False

    def get_retry_after(self, key: str) -> float:
        with self._lock:
            current_tokens, last_update = self._buckets.get(key, (float(self.burst), time.time()))
            current_tokens = self._refill(current_tokens, last_update)
            if current_tokens >= 1:
                return 0.0
            return (1.0 - current_tokens) / self.rate


# =============================================================================
# Request/Response Models
# =============================================================================

class BudgetStatusResponse(BaseModel):
    user_id: str
    categories: Dict[str, Dict[str, int]]  # category -> {limit, spent, remaining}


class ReserveRequest(BaseModel):
    user_id: str
    category: str
    amount: int = Field(gt=0)
    request_id: str
    metadata: Dict[str, Any] = Field(default_factory=dict)


class ReserveResponse(BaseModel):
    entry_id: str
    expires_at: float


class CommitRequest(BaseModel):
    entry_id: str


class ReleaseRequest(BaseModel):
    entry_id: str


class ReconcileRequest(BaseModel):
    entry_id: str
    actual_amount: int = Field(ge=0)


class VerifyManifestRequest(BaseModel):
    manifest: Dict[str, Any]
    signature: str


class ValidateRedirectRequest(BaseModel):
    original_url: str
    redirect_url: str
    auth_token: Optional[str] = None
    request_id: str = ""


class ValidateRedirectResponse(BaseModel):
    validated_url: str
    auth_token: Optional[str] = None


# =============================================================================
# FastAPI Application
# =============================================================================

# Global instances
budget_ledger = BudgetLedger({
    "text": settings.budget_daily_text,
    "vision": settings.budget_daily_vision,
    "research": settings.budget_daily_research,
    "auxiliary": settings.budget_daily_auxiliary,
})
config_verifier = SignedConfigVerifier(settings.config_verification_key)
redirect_validator = RedirectValidator(
    allowed_hosts=set(settings.allowed_origins) | {"api.modal.run", "aura.example.com", "diganta.example.com"},
    allowed_ports={443},
    require_https=True,
    max_redirects=5,
)
rate_limiter = TokenBucketRateLimiter(settings.rate_limit_requests_per_minute, settings.rate_limit_burst)


@asynccontextmanager
async def lifespan(app: FastAPI):
    # Startup
    yield
    # Shutdown


app = FastAPI(title="AURA Gateway", version="0.22.0", lifespan=lifespan)

app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.allowed_origins,
    allow_credentials=True,
    allow_methods=["GET", "POST"],
    allow_headers=["*"],
)


# =============================================================================
# Middleware
# =============================================================================

@app.middleware("http")
async def rate_limit_middleware(request: Request, call_next):
    # Skip rate limiting for health checks
    if request.url.path in ("/health", "/healthz"):
        return await call_next(request)

    client_ip = request.client.host if request.client else "unknown"
    if not rate_limiter.try_acquire(client_ip):
        retry_after = rate_limiter.get_retry_after(client_ip)
        return Response(
            content=json.dumps({"error": "Rate limit exceeded"}),
            status_code=429,
            headers={"Retry-After": str(int(retry_after) + 1), "Content-Type": "application/json"},
        )

    response = await call_next(request)
    return response


# =============================================================================
# Health Check
# =============================================================================

@app.get("/health")
async def health_check():
    return {"status": "healthy", "version": "0.22.0"}


# =============================================================================
# Budget Endpoints
# =============================================================================

@app.get("/v1/budget/status", response_model=BudgetStatusResponse)
async def budget_status(user_id: str = Header(..., alias="X-User-ID")):
    categories = {}
    for cat in ["text", "vision", "research", "auxiliary"]:
        limit = settings.__dict__.get(f"budget_daily_{cat}", 0)
        spent = budget_ledger.get_spent(user_id, cat)
        categories[cat] = {"limit": limit, "spent": spent, "remaining": max(0, limit - spent)}
    return BudgetStatusResponse(user_id=user_id, categories=categories)


@app.post("/v1/budget/reserve", response_model=ReserveResponse)
async def budget_reserve(request: ReserveRequest):
    entry = budget_ledger.reserve(request.user_id, request.category, request.amount, request.request_id)
    return ReserveResponse(entry_id=entry.id, expires_at=entry.expires_at)


@app.post("/v1/budget/commit")
async def budget_commit(request: CommitRequest):
    entry = budget_ledger.commit(request.entry_id)
    return {"status": "committed", "entry_id": entry.id}


@app.post("/v1/budget/release")
async def budget_release(request: ReleaseRequest):
    entry = budget_ledger.release(request.entry_id)
    return {"status": "released", "entry_id": entry.id}


@app.post("/v1/budget/reconcile")
async def budget_reconcile(request: ReconcileRequest):
    entry = budget_ledger.reconcile(request.entry_id, request.actual_amount)
    return {"status": "reconciled", "entry_id": entry.id, "actual_amount": entry.amount}


@app.post("/v1/budget/sweep")
async def budget_sweep():
    count = budget_ledger.sweep_expired()
    return {"expired_count": count}


# =============================================================================
# Config Verification Endpoints
# =============================================================================

@app.post("/v1/config/verify")
async def verify_manifest(request: VerifyManifestRequest):
    verified = config_verifier.verify_or_raise(request.manifest, request.signature)
    return {"verified": True, "manifest": verified}


# =============================================================================
# Redirect Validation Endpoints
# =============================================================================

@app.post("/v1/redirect/validate", response_model=ValidateRedirectResponse)
async def validate_redirect(request: ValidateRedirectRequest):
    try:
        validated_url, auth_token = redirect_validator.validate_redirect(
            request.original_url,
            request.redirect_url,
            request.auth_token,
            request.request_id,
        )
        return ValidateRedirectResponse(validated_url=validated_url, auth_token=auth_token)
    except RedirectValidationError as e:
        raise HTTPException(status_code=400, detail=str(e))


# =============================================================================
# Main Entry Point
# =============================================================================

if __name__ == "__main__":
    uvicorn.run(app, host="0.0.0.0", port=8080)
