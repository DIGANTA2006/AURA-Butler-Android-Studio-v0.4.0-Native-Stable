"""AURA image server: text-to-image on a Modal GPU.

One-time setup, on your PC with the Modal CLI logged in:
  1. Create a long random token and store it as a Modal secret:
       modal secret create aura-image-secrets AURA_IMAGE_TOKEN=<your-random-token>
     If you later use a gated model, also add HF_TOKEN=<hugging-face-token> to that secret.
  2. Deploy:
       modal deploy aura_image_server.py
  3. Copy the printed URL that ends in .modal.run into AURA > Image studio > Setup,
     and paste the same token there.

The GPU is released after 5 minutes without requests, so you pay only while pictures
are being made. The first picture after a long pause takes longer while the model loads.
"""

import base64
import hmac
import io
import os

import modal

MODEL_ID = os.environ.get("AURA_IMAGE_MODEL", "stabilityai/sdxl-turbo")
MIN_SIDE = 256
MAX_SIDE = 1024
MAX_STEPS = 4
MAX_PROMPT_CHARS = 500

app = modal.App("aura-image-gen")

image = modal.Image.debian_slim(python_version="3.11").pip_install(
    "torch==2.4.0",
    "diffusers==0.30.3",
    "transformers==4.44.2",
    "accelerate==0.33.0",
    "safetensors==0.4.5",
    "pillow==10.4.0",
)

SECRETS = [modal.Secret.from_name("aura-image-secrets")]


def clamp_side(value) -> int:
    """SDXL works in multiples of 64 pixels, so round down inside the allowed range."""
    number = max(MIN_SIDE, min(MAX_SIDE, int(value)))
    return number - (number % 64)


@app.cls(
    image=image,
    gpu="L4",
    secrets=SECRETS,
    scaledown_window=300,
    timeout=600,
)
class ImageGenerator:
    @modal.enter()
    def load_model(self):
        import torch
        from diffusers import AutoPipelineForText2Image

        self.torch = torch
        self.pipe = AutoPipelineForText2Image.from_pretrained(
            MODEL_ID,
            torch_dtype=torch.float16,
            variant="fp16",
            use_safetensors=True,
            token=os.environ.get("HF_TOKEN") or None,
        ).to("cuda")

    @modal.fastapi_endpoint(method="POST")
    def generate(self, request: dict) -> dict:
        expected = os.environ.get("AURA_IMAGE_TOKEN", "")
        supplied = str(request.get("token", ""))
        if not expected or not supplied or not hmac.compare_digest(supplied, expected):
            return {"error": "Unauthorized: the token does not match this image server."}

        prompt = str(request.get("prompt", "")).strip()[:MAX_PROMPT_CHARS]
        if len(prompt) < 3:
            return {"error": "The prompt is too short."}

        try:
            width = clamp_side(request.get("width", 512))
            height = clamp_side(request.get("height", 512))
            steps = max(1, min(MAX_STEPS, int(request.get("steps", 2))))
            seed = request.get("seed")
            generator = None
            if seed is not None:
                generator = self.torch.Generator(device="cuda").manual_seed(int(seed))
        except (TypeError, ValueError):
            return {"error": "Width, height, steps or seed is not a number."}

        result = self.pipe(
            prompt=prompt,
            width=width,
            height=height,
            num_inference_steps=steps,
            guidance_scale=0.0,
            generator=generator,
        ).images[0]

        buffer = io.BytesIO()
        result.save(buffer, format="PNG")
        return {
            "image_base64": base64.b64encode(buffer.getvalue()).decode("ascii"),
            "model": MODEL_ID,
            "width": width,
            "height": height,
        }