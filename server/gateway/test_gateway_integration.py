<write_file path="server/gateway/conftest.py")
"""Pytest configuration for gateway tests."""
import pytest
import asyncio
import sys
import os

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

# Ensure asyncio mode
pytest_asyncio_mode = "auto"


@pytest.fixture(scope="session")
def event_loop():
    """Create event loop for session."""
    loop = asyncio.new_event_loop()
    yield loop
    loop.close()
