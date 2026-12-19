"""Bounded image decoding helpers for the AURA Modal image endpoint."""

from __future__ import annotations

import base64
import binascii
import io

MAX_EDIT_IMAGE_BYTES = 8 * 1024 * 1024
MAX_EDIT_IMAGE_PIXELS = 4_000_000
MAX_EDIT_SIDE = 1024
MIN_EDIT_SIDE = 256


def decode_edit_image_base64(encoded: object):
    """Decode an uploaded image safely and normalize it for SDXL-Turbo img2img.

    The endpoint accepts JPEG, PNG, or WEBP bytes, applies EXIF orientation,
    rejects decompression bombs/oversized uploads, and returns an RGB PIL image.
    The shortest edge is kept at least 256px and the longest edge at most 1024px.
    """
    if not isinstance(encoded, str) or not encoded.strip():
        raise ValueError("Choose a photo before requesting Modal image editing.")

    max_encoded_chars = ((MAX_EDIT_IMAGE_BYTES + 2) // 3) * 4 + 8
    if len(encoded) > max_encoded_chars:
        raise ValueError("The photo is too large for Modal editing. Choose a smaller image.")

    try:
        raw = base64.b64decode(encoded, validate=True)
    except (binascii.Error, ValueError) as exc:
        raise ValueError("The selected photo payload is not valid base64.") from exc

    if not raw or len(raw) > MAX_EDIT_IMAGE_BYTES:
        raise ValueError("The photo is empty or larger than the 8 MB editing limit.")

    try:
        from PIL import Image, ImageOps

        with Image.open(io.BytesIO(raw)) as source:
            if source.format not in {"JPEG", "PNG", "WEBP"}:
                raise ValueError("Modal editing supports JPEG, PNG, and WEBP photos.")
            width, height = source.size
            if width < 1 or height < 1 or width * height > MAX_EDIT_IMAGE_PIXELS:
                raise ValueError("The photo dimensions exceed the safe 4-megapixel editing limit.")
            if max(width, height) / min(width, height) > 4:
                raise ValueError("The photo aspect ratio is too extreme for Modal editing.")

            image = ImageOps.exif_transpose(source).convert("RGB")
            image.thumbnail((MAX_EDIT_SIDE, MAX_EDIT_SIDE), Image.Resampling.LANCZOS)

        # SDXL uses latent dimensions in multiples of eight. Round both axes
        # independently to the nearest valid size while keeping the original ratio.
        width, height = image.size
        scale = 1.0
        if max(width, height) > MAX_EDIT_SIDE:
            scale = MAX_EDIT_SIDE / max(width, height)
        if min(width, height) * scale < MIN_EDIT_SIDE:
            scale = max(scale, MIN_EDIT_SIDE / min(width, height))
        out_width = max(MIN_EDIT_SIDE, min(MAX_EDIT_SIDE, int(round(width * scale / 8) * 8)))
        out_height = max(MIN_EDIT_SIDE, min(MAX_EDIT_SIDE, int(round(height * scale / 8) * 8)))
        if image.size != (out_width, out_height):
            image = image.resize((out_width, out_height), Image.Resampling.LANCZOS)
        return image
    except ValueError:
        raise
    except Exception as exc:
        # Pillow's decompression-bomb and truncated/corrupt-image errors should
        # never leak stack traces or crash the Modal request handler.
        raise ValueError("The selected photo is damaged or could not be decoded.") from exc
