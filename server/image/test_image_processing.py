from __future__ import annotations

import base64
import io

import pytest
from PIL import Image

from image_processing import decode_edit_image_base64


def _encoded_image(fmt: str = "PNG", size: tuple[int, int] = (640, 480)) -> str:
    image = Image.new("RGB", size, (50, 90, 130))
    buffer = io.BytesIO()
    image.save(buffer, format=fmt)
    return base64.b64encode(buffer.getvalue()).decode("ascii")


def test_decode_supported_image_formats_to_bounded_rgb() -> None:
    for fmt in ("JPEG", "PNG", "WEBP"):
        image = decode_edit_image_base64(_encoded_image(fmt))
        assert image.mode == "RGB"
        assert image.width % 8 == 0
        assert image.height % 8 == 0
        assert max(image.size) <= 1024
        assert min(image.size) >= 256


def test_rejects_missing_or_invalid_base64() -> None:
    with pytest.raises(ValueError, match="Choose a photo"):
        decode_edit_image_base64(None)
    with pytest.raises(ValueError, match="base64"):
        decode_edit_image_base64("%%%not-base64%%")


def test_rejects_encoded_payload_above_limit_before_decoding() -> None:
    with pytest.raises(ValueError, match="too large"):
        decode_edit_image_base64("A" * (12 * 1024 * 1024))


def test_rejects_corrupt_image_bytes() -> None:
    payload = base64.b64encode(b"not-an-image").decode("ascii")
    with pytest.raises(ValueError, match="damaged|could not be decoded"):
        decode_edit_image_base64(payload)


def test_rejects_extreme_aspect_ratio() -> None:
    with pytest.raises(ValueError, match="aspect ratio"):
        decode_edit_image_base64(_encoded_image(size=(1600, 200)))
