"""Deterministic, non-production environment for gateway tests."""
import base64
import os
import sys
from pathlib import Path

GATEWAY_DIR = Path(__file__).resolve().parent
if str(GATEWAY_DIR) not in sys.path:
    sys.path.insert(0, str(GATEWAY_DIR))

os.environ.setdefault("SESSION_SECRET", "aura-gateway-test-session-secret-32-bytes-minimum")
os.environ.setdefault(
    "CONFIG_VERIFICATION_KEY",
    base64.b64encode(bytes(range(32))).decode("ascii"),
)
os.environ.setdefault("ALLOWED_ORIGINS", '["https://aura.example.com"]')
os.environ.setdefault("RATE_LIMIT_BURST", "100")
os.environ.setdefault("RATE_LIMIT_REQUESTS_PER_MINUTE", "6000")
