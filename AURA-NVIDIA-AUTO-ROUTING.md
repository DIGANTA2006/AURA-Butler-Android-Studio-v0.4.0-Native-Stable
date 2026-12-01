# AURA NVIDIA automatic task routing

AURA reuses the NVIDIA API key already saved in encrypted settings. It does not add another key field, put credentials in source code, or write secrets to logs. Task-specific NVIDIA routes can run even when a different provider (such as Gemini) is selected for ordinary chat. The global cloud-AI switch and `DEVICE_ONLY` mode still block cloud requests.

## Routes implemented in this update

| Task | Route | Activation / limits |
|---|---|---|
| General chat | NVIDIA Nemotron when chat provider is Automatic/NVIDIA | Existing chat-provider selection remains respected. Selecting Gemini/Groq for normal chat does not block the task-specific NVIDIA tools below. |
| Text translation | `nvidia/riva-translate-4b-instruct-v2` | NVIDIA Free Endpoint using the OpenAI-compatible Chat Completions API. AURA routes explicit supported language pairs, for example `Translate from English to Hindi: ...`. The model lists 37 languages and does not include Bengali; unsupported pairs continue through the selected general chat model. |
| Text-to-image | FLUX.2 Klein 4B | Image Studio Auto tries NVIDIA first when the saved key is present, then configured Modal/OpenAI providers. This client uses the documented hosted text-to-image mode, one sample, up to four steps and the model's supported dimensions. Endpoint entitlement/rate limits can still apply. |
| Image / screenshot / document-image reasoning | An NVIDIA vision model discovered from the authenticated `/v1/models` catalogue | Uses only a model actually listed for the saved key and an OpenAI-compatible vision route. If unavailable, AURA falls back to the configured private Gemma vision endpoint. This can reason about a document page image, but is not a dedicated OCR or structured table extractor. |
| Text-to-video | Cosmos3 Nano | Added Cosmos Video Studio. Sends a short text-to-video request to NVIDIA's documented endpoint and saves a returned MP4 under `Movies/AURA`. The current UI uses 480p 16:9, 25 frames at 24 fps. Access and response-size limits still apply. |

## Models in the supplied list that are not key-only hosted routes

- **Qwen Image Edit:** `qwen-image-edit` and the specialised PCB model `qwen-image-edit-nvpcb-ovsl2sl` are listed as Downloadable. The PCB variant is for NVIDIA PCB-inspection solder-light style conversion, not general photo editing. AURA does not send arbitrary photo bytes to a made-up hosted endpoint; use a separately deployed Qwen NIM before enabling this route. The spelling in the supplied message omitted the final `l`.
- **FLUX image editing:** NVIDIA's hosted FLUX.2 Klein API reference limits its preview image input to predefined sample images. The local/deployed NIM image-editing API supports real image inputs, but that requires a deployed NIM endpoint. This update therefore enables text-to-image, not arbitrary user-photo editing.
- **Nemotron Page Elements v3, Table Structure v1, and Graphic Elements v1:** NVIDIA lists these as Downloadable models. Their object-detection APIs are for a running NIM deployment; they are not treated as guaranteed public key-only hosted endpoints. AURA currently uses an available NVIDIA vision model or private Gemma for document-image questions. Dedicated page/table/chart extraction can be enabled after a valid deployed NIM endpoint is configured.
- **Whisper Large V3 / Parakeet ASR:** NVIDIA's Whisper Try API uses Riva gRPC through NVCF; it is not the same as a REST Chat Completions endpoint. This update does not add the Riva gRPC client/protobuf stack. AURA therefore keeps its bundled offline Whisper engine for speech recognition. A future Riva gRPC integration can use the same stored NVIDIA key and function ID without replacing the offline fallback.
- **Riva Translate 1.6B:** Downloadable/deployment-based; this update uses the hosted 4B Free Endpoint instead.
- **Cosmos3 Nano Reasoner:** the model card describes vLLM-compatible serving and Linux deployment. AURA only prefers it for image reasoning if the authenticated hosted model catalogue actually returns it; otherwise another callable NVIDIA vision model is used. Video-file reasoning is not wired into the UI in this update.
- **FourCastNet:** Downloadable weather/climate model, not a general weather HTTP API. It requires a deployed GPU inference/data pipeline; AURA keeps its existing weather route.

## Privacy and operating mode

Cloud image, document-image, translation and video requests transmit the selected prompt and/or media to NVIDIA. NVIDIA's trial-service notices say inputs and outputs may be recorded for service operation, security, and product improvement. Do not send confidential documents, credentials, or sensitive personal data unless the applicable service terms and permissions allow it. `DEVICE_ONLY` mode and the global cloud-AI off switch disable these cloud routes.
