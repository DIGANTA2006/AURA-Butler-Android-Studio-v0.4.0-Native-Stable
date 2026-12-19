"""AURA Gateway - Control Plane API for AURA Butler.

This module provides the FastAPI application for the AURA Gateway,
including budget ledger, signed config verification, and redirect validation.
"""
import base64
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
from fastapi.responses import JSONResponse
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field
from pydantic_settings import BaseSettings, SettingsConfigDict


# =============================================================================
# Settings
# =============================================================================

class GatewaySettings(BaseSettings):
    """Gateway configuration loaded from environment."""
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    # A server-to-server bearer token; do not embed this value in the Android APK.
    session_secret: str = Field(..., min_length=32)
    # Only the Ed25519 public key belongs here. The private signing key must remain
    # with the trusted configuration publisher and is not used by this verifier.
    config_verification_key: str = Field(..., min_length=40)
    allowed_origins: List[str] = Field(default_factory=lambda: ["https://aura.example.com"])
    rate_limit_requests_per_minute: int = Field(default=60, ge=1)
    rate_limit_burst: int = Field(default=10, ge=1)
    budget_daily_text: int = Field(default=12, ge=0)
    budget_daily_vision: int = Field(default=6, ge=0)
    budget_daily_research: int = Field(default=2, ge=0)
    budget_daily_auxiliary: int = Field(default=4, ge=0)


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
    """Single budget ledger entry, charged to the UTC day on which it was reserved."""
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
    budget_day_start: float = 0.0
    metadata: Dict[str, Any] = field(default_factory=dict)


class BudgetLedger:
    """Thread-safe daily ledger that accounts for both spent and pending usage.

    Storage is intentionally process-local in this release. Use a shared transactional
    database/Redis implementation before running multiple gateway replicas.
    """

    def __init__(self, daily_limits: Dict[str, int]):
        if not daily_limits or any(not isinstance(v, int) or v < 0 for v in daily_limits.values()):
            raise ValueError("Daily limits must be a non-empty mapping of non-negative integers")
        self.daily_limits = dict(daily_limits)
        self._entries: Dict[str, BudgetEntry] = {}
        self._user_category_spent: Dict[Tuple[str, str, int], int] = {}
        self._user_category_reserved: Dict[Tuple[str, str, int], int] = {}
        self._request_index: Dict[Tuple[str, str], str] = {}
        self._lock = __import__("threading").RLock()

    def _day_start_ts(self) -> float:
        return (time.time() // 86400) * 86400

    def _day_end_ts(self) -> float:
        return self._day_start_ts() + 86400

    @staticmethod
    def _key(user_id: str, category: str, day_start: float) -> Tuple[str, str, int]:
        return (user_id, category, int(day_start))

    def _move_reserved(self, entry: BudgetEntry, delta: int) -> None:
        key = self._key(entry.user_id, entry.category, entry.budget_day_start)
        current = self._user_category_reserved.get(key, 0)
        updated = current + delta
        if updated <= 0:
            self._user_category_reserved.pop(key, None)
        else:
            self._user_category_reserved[key] = updated

    def _expire_stale_locked(self, now: float) -> int:
        count = 0
        for entry in self._entries.values():
            if entry.state == BudgetState.RESERVED and entry.expires_at < now:
                self._move_reserved(entry, -entry.amount)
                entry.state = BudgetState.EXPIRED
                count += 1
        return count

    def reserve(
        self,
        user_id: str,
        category: str,
        amount: int,
        request_id: str,
        metadata: Optional[Dict[str, Any]] = None,
    ) -> BudgetEntry:
        """Atomically reserve against spent + pending usage with request idempotency."""
        user_id = str(user_id).strip()
        request_id = str(request_id).strip()
        if not user_id or len(user_id) > 128:
            raise ValueError("user_id must contain 1 to 128 non-whitespace characters")
        if not request_id or len(request_id) > 128:
            raise ValueError("request_id must contain 1 to 128 non-whitespace characters")
        if not isinstance(amount, int) or isinstance(amount, bool) or amount <= 0:
            raise ValueError("amount must be a positive integer")
        if category not in self.daily_limits:
            raise ValueError(f"Unknown budget category: {category}")
        if metadata is None:
            metadata = {}
        if not isinstance(metadata, dict):
            raise ValueError("metadata must be a JSON object")
        try:
            metadata_size = len(json.dumps(metadata, separators=(",", ":"), sort_keys=True).encode("utf-8"))
        except (TypeError, ValueError) as exc:
            raise ValueError("metadata must contain JSON-compatible values") from exc
        if metadata_size > 4096:
            raise ValueError("metadata must not exceed 4 KB")

        with self._lock:
            now = time.time()
            self._expire_stale_locked(now)
            existing_id = self._request_index.get((user_id, request_id))
            if existing_id is not None:
                existing = self._entries[existing_id]
                if existing.category != category or existing.amount != amount:
                    raise ValueError("request_id was already used with different budget parameters")
                if existing.state in {BudgetState.RESERVED, BudgetState.COMMITTED, BudgetState.RECONCILED}:
                    return existing
                raise InvalidStateTransitionError(
                    f"request_id already belongs to a {existing.state.lower()} reservation"
                )
            day_start = self._day_start_ts()
            key = self._key(user_id, category, day_start)
            spent = self._user_category_spent.get(key, 0)
            reserved = self._user_category_reserved.get(key, 0)
            limit = self.daily_limits[category]
            if spent + reserved + amount > limit:
                raise BudgetExhaustedError(
                    f"Daily {category} budget exhausted: {spent} spent + {reserved} reserved "
                    f"of {limit}, {amount} requested"
                )

            entry = BudgetEntry(
                id=str(uuid.uuid4()),
                user_id=user_id,
                category=category,
                amount=amount,
                state=BudgetState.RESERVED,
                created_at=now,
                expires_at=day_start + 86400 + 3600,
                request_id=request_id,
                budget_day_start=day_start,
                metadata=dict(metadata),
            )
            self._entries[entry.id] = entry
            self._request_index[(user_id, request_id)] = entry.id
            self._user_category_reserved[key] = reserved + amount
            return entry

    def commit(self, entry_id: str) -> BudgetEntry:
        """Commit a live reservation from reserved to spent."""
        with self._lock:
            entry = self._entries.get(entry_id)
            if not entry:
                raise KeyError(f"Budget entry not found: {entry_id}")
            if entry.state != BudgetState.RESERVED:
                raise InvalidStateTransitionError(f"Cannot commit from state: {entry.state}")
            now = time.time()
            if entry.expires_at < now:
                self._move_reserved(entry, -entry.amount)
                entry.state = BudgetState.EXPIRED
                raise InvalidStateTransitionError("Cannot commit an expired budget reservation")

            self._move_reserved(entry, -entry.amount)
            key = self._key(entry.user_id, entry.category, entry.budget_day_start)
            self._user_category_spent[key] = self._user_category_spent.get(key, 0) + entry.amount
            entry.state = BudgetState.COMMITTED
            entry.committed_at = now
            return entry

    def release(self, entry_id: str) -> BudgetEntry:
        """Release a pending reservation back to available budget."""
        with self._lock:
            self._expire_stale_locked(time.time())
            entry = self._entries.get(entry_id)
            if not entry:
                raise KeyError(f"Budget entry not found: {entry_id}")
            if entry.state != BudgetState.RESERVED:
                raise InvalidStateTransitionError(f"Cannot release from state: {entry.state}")
            self._move_reserved(entry, -entry.amount)
            entry.state = BudgetState.RELEASED
            entry.released_at = time.time()
            return entry

    def expire(self, entry_id: str) -> BudgetEntry:
        """Expire a pending reservation and return its allocation."""
        with self._lock:
            entry = self._entries.get(entry_id)
            if not entry:
                raise KeyError(f"Budget entry not found: {entry_id}")
            if entry.state != BudgetState.RESERVED:
                raise InvalidStateTransitionError(f"Cannot expire from state: {entry.state}")
            self._move_reserved(entry, -entry.amount)
            entry.state = BudgetState.EXPIRED
            return entry

    def reconcile(self, entry_id: str, actual_amount: int) -> BudgetEntry:
        """Replace committed estimate with validated actual usage."""
        if not isinstance(actual_amount, int) or isinstance(actual_amount, bool) or actual_amount < 0:
            raise ValueError("actual_amount must be a non-negative integer")
        with self._lock:
            entry = self._entries.get(entry_id)
            if not entry:
                raise KeyError(f"Budget entry not found: {entry_id}")
            if entry.state != BudgetState.COMMITTED:
                raise InvalidStateTransitionError(f"Cannot reconcile from state: {entry.state}")
            key = self._key(entry.user_id, entry.category, entry.budget_day_start)
            current_spent = self._user_category_spent.get(key, 0)
            self._user_category_spent[key] = max(0, current_spent - entry.amount + actual_amount)
            entry.amount = actual_amount
            entry.state = BudgetState.RECONCILED
            entry.reconciled_at = time.time()
            return entry

    def get_spent(self, user_id: str, category: str) -> int:
        with self._lock:
            return self._user_category_spent.get(self._key(user_id, category, self._day_start_ts()), 0)

    def get_reserved(self, user_id: str, category: str) -> int:
        with self._lock:
            self._expire_stale_locked(time.time())
            return self._user_category_reserved.get(self._key(user_id, category, self._day_start_ts()), 0)

    def get_remaining(self, user_id: str, category: str) -> int:
        limit = self.daily_limits.get(category, 0)
        return max(0, limit - self.get_spent(user_id, category) - self.get_reserved(user_id, category))

    def sweep_expired(self) -> int:
        """Expire stale reservations and release their reserved allocations."""
        with self._lock:
            return self._expire_stale_locked(time.time())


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
            key_bytes = base64.b64decode(verification_key_b64, validate=True)
            if len(key_bytes) != 32:
                raise ValueError("Ed25519 public key must decode to exactly 32 bytes")
            self._public_key = Ed25519PublicKey.from_public_bytes(key_bytes)
        except Exception as e:
            raise RuntimeError(f"Failed to load Ed25519 verification key: {e}") from e

    def verify(self, manifest: Dict[str, Any], signature_b64: str) -> bool:
        """Verify manifest signature. Returns True if valid."""
        try:
            manifest_bytes = json.dumps(manifest, separators=(",", ":"), sort_keys=True).encode()
            signature = base64.b64decode(signature_b64, validate=True)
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
    """Validates HTTPS redirects and bounds per-request redirect tracking."""

    def __init__(
        self,
        allowed_hosts: Set[str],
        allowed_ports: Set[int] = None,
        require_https: bool = True,
        max_redirects: int = 5,
        tracking_ttl_seconds: int = 600,
        max_tracked_requests: int = 10000,
    ):
        from urllib.parse import urlparse

        normalized = set()
        for configured in allowed_hosts:
            value = str(configured).strip()
            if not value:
                continue
            parsed = urlparse(value if "://" in value else "//" + value)
            host = (parsed.hostname or "").lower().rstrip(".")
            if host:
                normalized.add(host)
        if not normalized:
            raise ValueError("At least one valid allowed redirect host is required")
        if max_redirects < 1 or tracking_ttl_seconds < 1 or max_tracked_requests < 1:
            raise ValueError("Redirect limits must be positive")
        self.allowed_hosts = normalized
        self.allowed_ports = set(allowed_ports or {443})
        self.require_https = require_https
        self.max_redirects = max_redirects
        self.tracking_ttl_seconds = tracking_ttl_seconds
        self.max_tracked_requests = max_tracked_requests
        self._redirect_counts: Dict[str, Tuple[int, float]] = {}
        self._lock = __import__("threading").RLock()

    def _record_redirect(self, request_id: str) -> None:
        now = time.monotonic()
        with self._lock:
            expired = [key for key, (_, touched) in self._redirect_counts.items()
                       if now - touched > self.tracking_ttl_seconds]
            for key in expired:
                self._redirect_counts.pop(key, None)
            count, _ = self._redirect_counts.get(request_id, (0, now))
            if count + 1 > self.max_redirects:
                raise RedirectValidationError(f"Maximum redirects ({self.max_redirects}) exceeded")
            if request_id not in self._redirect_counts and len(self._redirect_counts) >= self.max_tracked_requests:
                raise RedirectValidationError("Redirect tracking capacity is temporarily full")
            self._redirect_counts[request_id] = (count + 1, now)

    def validate_redirect(
        self,
        original_url: str,
        redirect_url: str,
        original_auth_token: Optional[str] = None,
        request_id: str = "",
    ) -> Tuple[str, Optional[str]]:
        """Validate a redirect and strip credentials whenever the host changes."""
        from urllib.parse import urlparse, urlunparse, urljoin

        if not isinstance(original_url, str) or not original_url.strip():
            raise RedirectValidationError("Original URL is required")
        if not isinstance(redirect_url, str) or not redirect_url.strip():
            raise RedirectValidationError("Redirect URL is required")

        original_parsed = urlparse(original_url.strip())
        redirect_parsed = urlparse(redirect_url.strip())
        if not redirect_parsed.netloc:
            redirect_url = urljoin(original_url.strip(), redirect_url.strip())
            redirect_parsed = urlparse(redirect_url)

        if redirect_parsed.fragment:
            redirect_parsed = redirect_parsed._replace(fragment="")
            redirect_url = urlunparse(redirect_parsed)

        scheme = redirect_parsed.scheme.lower()
        if self.require_https and scheme != "https":
            raise RedirectValidationError("HTTPS required for redirects")
        if scheme not in {"https", "http"}:
            raise RedirectValidationError("Unsupported redirect URL scheme")

        host = (redirect_parsed.hostname or "").lower().rstrip(".")
        if not host:
            raise RedirectValidationError("Redirect URL must include a valid host")
        if host not in self.allowed_hosts:
            raise RedirectValidationError(f"Redirect host not allowed: {host}")

        try:
            port = redirect_parsed.port
        except ValueError as exc:
            raise RedirectValidationError("Redirect URL contains an invalid port") from exc
        if port is not None and port not in self.allowed_ports:
            raise RedirectValidationError(f"Redirect port not allowed: {port}")
        if redirect_parsed.username or redirect_parsed.password:
            raise RedirectValidationError("Embedded credentials not allowed in redirect")

        original_host = (original_parsed.hostname or "").lower().rstrip(".")
        auth_token_for_redirect = None if host != original_host else original_auth_token
        rid = str(request_id).strip() or uuid.uuid4().hex
        self._record_redirect(rid)
        return redirect_url, auth_token_for_redirect


# =============================================================================
# Rate Limiter
# =============================================================================

class TokenBucketRateLimiter:
    """Bounded token-bucket rate limiter with monotonic-clock accounting."""

    def __init__(self, requests_per_minute: int, burst: int, max_buckets: int = 10000):
        if requests_per_minute < 1 or burst < 1 or max_buckets < 1:
            raise ValueError("Rate-limit settings must be positive")
        self.rate = requests_per_minute / 60.0
        self.burst = burst
        self.max_buckets = max_buckets
        self._buckets: Dict[str, Tuple[float, float]] = {}
        self._lock = __import__("threading").Lock()

    def _refill(self, tokens: float, last_update: float, now: float) -> float:
        return min(self.burst, tokens + max(0.0, now - last_update) * self.rate)

    def _get_bucket(self, key: str, now: float) -> Tuple[float, float]:
        bucket = self._buckets.get(key)
        if bucket is not None:
            return bucket
        if len(self._buckets) >= self.max_buckets:
            stale = [k for k, (_, touched) in self._buckets.items() if now - touched > 600]
            for old_key in stale:
                self._buckets.pop(old_key, None)
            if len(self._buckets) >= self.max_buckets:
                oldest = min(self._buckets, key=lambda k: self._buckets[k][1])
                self._buckets.pop(oldest, None)
        return float(self.burst), now

    def try_acquire(self, key: str, tokens: int = 1) -> bool:
        if not isinstance(tokens, int) or isinstance(tokens, bool) or tokens < 1 or tokens > self.burst:
            return False
        now = time.monotonic()
        with self._lock:
            current_tokens, last_update = self._get_bucket(str(key), now)
            current_tokens = self._refill(current_tokens, last_update, now)
            if current_tokens >= tokens:
                self._buckets[str(key)] = (current_tokens - tokens, now)
                return True
            self._buckets[str(key)] = (current_tokens, now)
            return False

    def get_retry_after(self, key: str) -> float:
        now = time.monotonic()
        with self._lock:
            current_tokens, last_update = self._get_bucket(str(key), now)
            current_tokens = self._refill(current_tokens, last_update, now)
            if current_tokens >= 1:
                return 0.0
            return (1.0 - current_tokens) / self.rate


# =============================================================================
# Request/Response Models
# =============================================================================

class BudgetStatusResponse(BaseModel):
    user_id: str
    categories: Dict[str, Dict[str, int]]  # category -> {limit, spent, reserved, remaining}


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
    original_url: str = Field(min_length=8, max_length=2048)
    redirect_url: str = Field(min_length=1, max_length=2048)
    auth_token: Optional[str] = Field(default=None, max_length=4096)
    request_id: str = Field(min_length=8, max_length=128)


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
    # Health checks are intentionally public; every operational route requires the
    # configured gateway service token, compared in constant time.
    if request.url.path in ("/health", "/healthz") or request.method == "OPTIONS":
        return await call_next(request)

    client_ip = request.client.host if request.client else "unknown"
    if not rate_limiter.try_acquire(client_ip):
        retry_after = rate_limiter.get_retry_after(client_ip)
        return JSONResponse(
            {"detail": "Rate limit exceeded"},
            status_code=429,
            headers={"Retry-After": str(max(1, int(retry_after) + 1))},
        )

    authorization = request.headers.get("Authorization", "")
    scheme, _, supplied = authorization.partition(" ")
    if (
        scheme.lower() != "bearer"
        or not supplied
        or not hmac.compare_digest(supplied.strip(), settings.session_secret)
    ):
        return JSONResponse(
            {"detail": "Valid gateway bearer token required"},
            status_code=401,
            headers={"WWW-Authenticate": "Bearer"},
        )
    return await call_next(request)


# =============================================================================
# Health Check
# =============================================================================

@app.get("/health")
async def health_check():
    return {"status": "healthy", "version": "0.22.0"}


# =============================================================================
# Budget Endpoints
# =============================================================================

def _assert_entry_owner(entry_id: str, user_id: str) -> None:
    with budget_ledger._lock:
        entry = budget_ledger._entries.get(entry_id)
        if entry is None:
            raise HTTPException(status_code=404, detail="Budget entry not found")
        if entry.user_id != user_id:
            raise HTTPException(status_code=403, detail="Budget entry belongs to another user")


@app.get("/v1/budget/status", response_model=BudgetStatusResponse)
async def budget_status(user_id: str = Header(..., alias="X-User-ID")):
    user_id = user_id.strip()
    if not user_id or len(user_id) > 128:
        raise HTTPException(status_code=422, detail="Invalid X-User-ID")
    categories = {}
    for cat in ["text", "vision", "research", "auxiliary"]:
        limit = getattr(settings, f"budget_daily_{cat}", 0)
        spent = budget_ledger.get_spent(user_id, cat)
        reserved = budget_ledger.get_reserved(user_id, cat)
        categories[cat] = {
            "limit": limit,
            "spent": spent,
            "reserved": reserved,
            "remaining": max(0, limit - spent - reserved),
        }
    return BudgetStatusResponse(user_id=user_id, categories=categories)


@app.post("/v1/budget/reserve", response_model=ReserveResponse)
async def budget_reserve(request: ReserveRequest, user_id: str = Header(..., alias="X-User-ID")):
    if request.user_id.strip() != user_id.strip():
        raise HTTPException(status_code=403, detail="Request user_id does not match X-User-ID")
    try:
        entry = budget_ledger.reserve(
            request.user_id,
            request.category,
            request.amount,
            request.request_id,
            metadata=request.metadata,
        )
    except BudgetExhaustedError as exc:
        raise HTTPException(status_code=429, detail=str(exc))
    except InvalidStateTransitionError as exc:
        raise HTTPException(status_code=409, detail=str(exc))
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc))
    return ReserveResponse(entry_id=entry.id, expires_at=entry.expires_at)


@app.post("/v1/budget/commit")
async def budget_commit(request: CommitRequest, user_id: str = Header(..., alias="X-User-ID")):
    _assert_entry_owner(request.entry_id, user_id.strip())
    try:
        entry = budget_ledger.commit(request.entry_id)
    except InvalidStateTransitionError as exc:
        raise HTTPException(status_code=409, detail=str(exc))
    return {"status": "committed", "entry_id": entry.id}


@app.post("/v1/budget/release")
async def budget_release(request: ReleaseRequest, user_id: str = Header(..., alias="X-User-ID")):
    _assert_entry_owner(request.entry_id, user_id.strip())
    try:
        entry = budget_ledger.release(request.entry_id)
    except InvalidStateTransitionError as exc:
        raise HTTPException(status_code=409, detail=str(exc))
    return {"status": "released", "entry_id": entry.id}


@app.post("/v1/budget/reconcile")
async def budget_reconcile(request: ReconcileRequest, user_id: str = Header(..., alias="X-User-ID")):
    _assert_entry_owner(request.entry_id, user_id.strip())
    try:
        entry = budget_ledger.reconcile(request.entry_id, request.actual_amount)
    except InvalidStateTransitionError as exc:
        raise HTTPException(status_code=409, detail=str(exc))
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc))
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
