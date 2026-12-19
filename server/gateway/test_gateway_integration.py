"""HTTP-level integration tests for gateway auth, budget and redirects."""
from __future__ import annotations

import os
import uuid

from fastapi.testclient import TestClient

from main import SignedConfigVerifier, app

client = TestClient(app)
AUTH = {"Authorization": f"Bearer {os.environ['SESSION_SECRET']}"}


def user_headers(user_id: str) -> dict[str, str]:
    return {**AUTH, "X-User-ID": user_id}


def test_health_is_public():
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["status"] == "healthy"


def test_operational_routes_require_gateway_token():
    response = client.get("/v1/budget/status", headers={"X-User-ID": "test-user"})
    assert response.status_code == 401
    assert response.headers["www-authenticate"] == "Bearer"


def test_budget_reserve_commit_and_status_are_scoped_to_user():
    user_id = f"test-{uuid.uuid4().hex}"
    headers = user_headers(user_id)
    reserve = client.post(
        "/v1/budget/reserve",
        headers=headers,
        json={"user_id": user_id, "category": "text", "amount": 2, "request_id": uuid.uuid4().hex},
    )
    assert reserve.status_code == 200, reserve.text
    entry_id = reserve.json()["entry_id"]

    status = client.get("/v1/budget/status", headers=headers)
    assert status.status_code == 200
    assert status.json()["categories"]["text"] == {
        "limit": 12, "spent": 0, "reserved": 2, "remaining": 10
    }

    commit = client.post("/v1/budget/commit", headers=headers, json={"entry_id": entry_id})
    assert commit.status_code == 200, commit.text
    status = client.get("/v1/budget/status", headers=headers)
    assert status.json()["categories"]["text"] == {
        "limit": 12, "spent": 2, "reserved": 0, "remaining": 10
    }


def test_budget_request_cannot_claim_another_user():
    user_id = f"test-{uuid.uuid4().hex}"
    response = client.post(
        "/v1/budget/reserve",
        headers=user_headers("different-user"),
        json={"user_id": user_id, "category": "text", "amount": 1, "request_id": uuid.uuid4().hex},
    )
    assert response.status_code == 403


def test_budget_entry_cannot_be_committed_by_another_user():
    owner = f"owner-{uuid.uuid4().hex}"
    reserve = client.post(
        "/v1/budget/reserve",
        headers=user_headers(owner),
        json={"user_id": owner, "category": "text", "amount": 1, "request_id": uuid.uuid4().hex},
    )
    assert reserve.status_code == 200, reserve.text
    response = client.post(
        "/v1/budget/commit",
        headers=user_headers(f"other-{uuid.uuid4().hex}"),
        json={"entry_id": reserve.json()["entry_id"]},
    )
    assert response.status_code == 403


def test_redirect_uses_host_from_allowed_origin_url():
    response = client.post(
        "/v1/redirect/validate",
        headers=AUTH,
        json={
            "original_url": "https://api.modal.run/v1/request",
            "redirect_url": "https://aura.example.com/v1/request",
            "auth_token": "do-not-forward",
            "request_id": uuid.uuid4().hex,
        },
    )
    assert response.status_code == 200, response.text
    assert response.json()["validated_url"] == "https://aura.example.com/v1/request"
    assert response.json()["auth_token"] is None


def test_redirect_rejects_invalid_port_without_server_error():
    response = client.post(
        "/v1/redirect/validate",
        headers=AUTH,
        json={
            "original_url": "https://api.modal.run/start",
            "redirect_url": "https://api.modal.run:bad/path",
            "request_id": uuid.uuid4().hex,
        },
    )
    assert response.status_code in (400, 422)


def test_redirect_rejects_external_host():
    response = client.post(
        "/v1/redirect/validate",
        headers=AUTH,
        json={
            "original_url": "https://api.modal.run/start",
            "redirect_url": "https://evil.example/steal",
            "request_id": uuid.uuid4().hex,
        },
    )
    assert response.status_code == 400


def test_ed25519_manifest_signature_is_checked_and_malformed_key_fails_closed():
    import base64
    import json
    from cryptography.hazmat.primitives import serialization
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

    private_key = Ed25519PrivateKey.generate()
    public_bytes = private_key.public_key().public_bytes(
        encoding=serialization.Encoding.Raw,
        format=serialization.PublicFormat.Raw,
    )
    verifier = SignedConfigVerifier(base64.b64encode(public_bytes).decode("ascii"))
    manifest = {"version": 1, "feature": "image-studio"}
    payload = json.dumps(manifest, separators=(",", ":"), sort_keys=True).encode()
    signature = base64.b64encode(private_key.sign(payload)).decode("ascii")
    assert verifier.verify(manifest, signature)
    assert not verifier.verify({"version": 2}, signature)

    try:
        SignedConfigVerifier("not-a-valid-public-key")
    except RuntimeError:
        pass
    else:
        raise AssertionError("Malformed public key was accepted")


def test_cors_preflight_does_not_require_bearer_token():
    response = client.options(
        "/v1/budget/status",
        headers={
            "Origin": "https://aura.example.com",
            "Access-Control-Request-Method": "GET",
            "Access-Control-Request-Headers": "authorization,x-user-id",
        },
    )
    assert response.status_code == 200, response.text
    assert response.headers.get("access-control-allow-origin") == "https://aura.example.com"


def test_redirect_api_requires_a_stable_request_id_for_loop_protection():
    missing = client.post(
        "/v1/redirect/validate",
        headers=AUTH,
        json={"original_url": "https://api.modal.run/start", "redirect_url": "/next"},
    )
    assert missing.status_code == 422

    request_id = uuid.uuid4().hex
    for index in range(5):
        response = client.post(
            "/v1/redirect/validate",
            headers=AUTH,
            json={
                "original_url": "https://api.modal.run/start",
                "redirect_url": f"https://api.modal.run/step-{index}",
                "request_id": request_id,
            },
        )
        assert response.status_code == 200, response.text
    sixth = client.post(
        "/v1/redirect/validate",
        headers=AUTH,
        json={
            "original_url": "https://api.modal.run/start",
            "redirect_url": "https://api.modal.run/step-6",
            "request_id": request_id,
        },
    )
    assert sixth.status_code == 400
