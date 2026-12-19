# AURA Gateway

This service currently exposes a small control-plane API: a daily usage ledger,
Ed25519 manifest signature verification, redirect validation, an IP-based token
bucket limiter, and a health endpoint.

## Run

1. Copy `.env.example` to `.env` and replace the bearer token and public key with
   real values from a secret manager.
2. Install `requirements.txt` in a Python 3.11+ environment.
3. Start with `uvicorn main:app --host 0.0.0.0 --port 8080` from this directory.
4. Send `Authorization: Bearer <SESSION_SECRET>` with every route except `/health`.
   Budget routes also require `X-User-ID`; reserve requests must use the same ID in
   their JSON body. Entry mutations are checked against that ID.

## Operational limits

- The budget ledger is **in-memory and process-local**. It does not persist across
  restarts and does not coordinate multiple worker processes or replicas. Use a
  transactional shared database or Redis-backed implementation before horizontal
  scaling or relying on it for billing/financial enforcement.
- The bearer token is service authentication, not end-user identity proof. A
  production deployment must put the gateway behind a trusted identity layer and
  bind `X-User-ID` to a verified user identity; clients must never receive the
  service token.
- `/v1/config/verify` verifies an Ed25519 signature only. It does not apply a
  manifest to live settings. The gateway holds only the public verification key;
  the private key remains at the trusted publisher.
- The current gateway does not proxy LLM/image provider traffic. Variables for
  provider endpoints, provider API keys, Redis, and session-TTL controls are not
  part of this implementation and must not be assumed to be active.

## Tests

Run `python -m pytest -q` from this directory. `conftest.py` supplies test-only
secrets and rate limits; it must not be copied into a production environment.
