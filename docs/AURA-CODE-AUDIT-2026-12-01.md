# AURA Butler — source archive audit and repair report

**Audit date:** 1 December 2026  
**Input:** `AURA-Butler-Android-Studio-v0.4.0-Native-Stable-main (4).zip`  
**Android app configuration:** `versionName 0.20.0`, `versionCode 29`, `minSdk 26`, `targetSdk 36`, Java/Kotlin 17, `arm64-v8a` only.

## Executive result

The archive contains a substantial Android application, Python services, tests, deployment/configuration files, and documentation. The audit counted **266 source/build files containing 54,906 physical lines** (**50,309 nonblank lines**). Kotlin is the largest part of the codebase.

Several real defects were repaired in the working copy, including the Image Studio NVIDIA validation request, missing Auto provider fallback, nonfunctional Modal photo-edit path, gateway budget/accounting/redirect/authentication defects, a malformed gateway test file, and misleading voice-pack readiness reporting.

The project is **not yet verified as a working Android APK**. The Gradle wrapper could not download Gradle 8.13 in this environment, and no Android SDK or connected handset was available. More importantly, this ZIP contains no ONNX model weights, so local wake-word detection, Whisper transcription, and Piper speech cannot work from the archive as supplied. The corrected app now reports that state instead of claiming those models are installed.

## Source-code line count

Counts use physical lines, so blank lines and comments are included. They include source and build/configuration files with the listed extensions, and exclude Markdown, JSON, images, model/binary files, and generated caches.

| File type | Files | Physical lines | Nonblank lines |
|---|---:|---:|---:|
| Kotlin (`.kt`) | 235 | 51,453 | 47,324 |
| Python (`.py`) | 16 | 2,747 | 2,367 |
| Android XML (`.xml`) | 7 | 222 | 203 |
| YAML (`.yml`) | 2 | 196 | 174 |
| Gradle Kotlin DSL (`.kts`) | 3 | 182 | 156 |
| Batch (`.bat`) | 1 | 94 | 73 |
| Properties (`.properties`) | 2 | 12 | 12 |
| **Total** | **266** | **54,906** | **50,309** |

These counts include tests. The Kotlin source tree contains 281 `@Test` annotations across 56 test files, plus one Android instrumentation test annotation. The Android tests were not executable in this environment.

## Defects fixed

### Image Studio

1. **NVIDIA FLUX validation error shown in the supplied screenshot.** The request explicitly sent `cfg_scale` and `mode`; the live endpoint's validation response said the former was below its minimum and the latter was an unsupported field. The client now omits those optional fields and translates HTTP 422/Pydantic details into a short user-facing error rather than exposing the raw response structure.
2. **Auto routing did not retain a final Free provider.** If a configured provider was present but unavailable, Auto could exhaust the configured candidates without trying Free. Auto now appends Free as its last candidate. Explicit provider choices still do not silently switch providers.
3. **Modal “Edit photo” was not editing the selected photo.** The Android client already sent `mode=edit` and `image_base64`, but the server always used the text-to-image pipeline. The server now creates an image-to-image pipeline from the loaded pipeline, decodes and validates the uploaded photo, and returns the edited result. Input size, format, pixel count and aspect ratio are bounded. SDXL-Turbo edit inference is kept at a minimum of two steps.
4. Added five Python tests for supported image formats, malformed/empty input, oversized payloads, corrupt images, and extreme aspect ratios. Added targeted Kotlin tests for provider fallback and NVIDIA validation parsing.

### Gateway

1. Replaced the malformed `server/gateway/test_gateway_integration.py` file, which began with a stray file-writing marker and was not valid Python, with real HTTP-level tests. Added a pytest fixture file for deterministic test settings.
2. Daily-budget reservations now count against the cap while pending, are scoped by user/category/UTC day, release on expiry, and handle concurrent reserve operations under a lock. Added idempotency and request-state validation, metadata bounds, and remaining-budget accounting.
3. Redirect validation now normalizes configured origins and validates scheme, hostname, port and credentials; it strips authorization when a redirect changes host and bounds tracking state.
4. Gateway routes now require the configured service bearer token (except health/preflight routes), and budget mutations check the requested owner against the user header. Malformed Ed25519 verification keys fail closed.
5. Removed unused Redis requirements and misleading environment settings from the gateway example. Added documentation explaining what is and is not implemented.

**Gateway limitation that remains:** the ledger is process-local and in-memory. A process restart loses its usage state, and multiple gateway instances will not share counters. The service bearer token is machine-to-machine protection, not proof of an end-user identity. Production deployment still needs persistent shared storage and a trusted identity layer that binds each user ID to an authenticated user.

### Build/dependency and readiness reporting

1. The original Gradle script referenced `android/app/libs/sherpa-onnx-v1.13.4.aar`, but that file and directory were absent. The app now declares Sherpa ONNX as a Maven dependency through JitPack. This dependency declaration was not resolved by Gradle here because network access was unavailable.
2. The Settings page previously displayed “Offline voice pack installed” when it found only `VOICE_NAME.txt`. It now checks all required wake-word, Whisper and Piper asset groups and displays a missing-model warning.
3. AURA Doctor now checks the full required file groups, not just one encoder path.
4. Updated README, setup and third-party notices to distinguish code support, text metadata, native runtime dependencies and actual model binaries.

## Feature inventory and verification status

| Feature area | Source inspection result | What was actually verified |
|---|---|---|
| Deterministic command engine, planning and app UI | Source modules present | Not Android-build or device verified |
| Encrypted local profile/memory, notes and reminders | Source modules present | Not run on a handset in this audit |
| Alarms, timers, calculator and Android device actions | Source modules present | Not run on a handset in this audit |
| Wake-word detection (sherpa-onnx) | Runtime code and KWS token/keyword text files present; encoder/decoder/joiner ONNX weights absent | Cannot run from this ZIP as supplied |
| Offline Whisper transcription | Runtime code and token table present; encoder/decoder ONNX weights absent | Cannot run from this ZIP as supplied |
| Piper offline speech | Runtime code, tokens, voice-name metadata and eSpeak data present; Piper ONNX model absent | Cannot run from this ZIP as supplied; Android system TTS may work if the device has a suitable installed voice |
| Semantic embedding download | Worker/source exists and downloads a pinned model rather than bundling it | Network download and device execution not tested |
| Image Studio generation | Provider clients and routing source present; NVIDIA validation and Auto fallback fixes added | 9 targeted Kotlin tests passed; no live provider request was made |
| Image Studio photo editing | Gemini/Qwen/OpenAI/Modal client paths present; Modal now performs img2img instead of ignoring the source photo | 5 Python image-input tests passed; no live Modal or external-provider inference was run |
| PDF/image file tools | Source and diagnostics present | Android file-picker/export behaviour not device tested |
| Maintenance/cache cleanup | Cache cleaner limits removal to AURA cache locations; reports are written under Downloads/Butler/Reports | Static source inspection only |
| App/link/file security checks | Metadata and heuristic checks are present | **Not a real antivirus engine.** It cannot guarantee malware detection/removal. Google Play Protect remains the installed-app malware scanner; file/link heuristics are warnings, not proof of safety |
| Native SIM telephony | Telecom/InCallService and owner-controlled call UI source exists | Not Android-build or handset verified; automatic answering and spoken call-control commands are not connected |
| SIM call AI audio | No supported third-party two-way SIM PCM capture/injection path | Not implemented; no AI conversation on normal carrier calls is claimed |
| App-to-owner-hosted AI VoIP | WebRTC/signalling/security/privacy source exists | Python security/privacy/ASR checks pass; Docker, model inference, TURN/media and device acceptance not tested |
| Gateway | Budget/auth/redirect source and tests present | Python tests pass; persistence and production identity remain unresolved |

## Verification performed

- `python3 -m pytest -q server --tb=short`: **64 passed, 4 subtests passed**.
- `python3 -m compileall -q server`: passed.
- A targeted Kotlin harness compiled and executed the Image Studio routing/parser tests: **9 passed**. This used the pure Kotlin source and a small JUnit-compatible test shim; it was not Gradle's Android test task.
- XML parse: **7 files passed**.
- YAML parse: **2 files passed**.
- JSON parse: **2 files passed**.
- Source scan for `TODO`, `FIXME`, `NotImplementedError`, and malformed `<write_file` markers in code: none found after repairs.
- Common local secret/config file scan: no `.env` secrets, `local.properties`, keystore, PEM, P12, or SSH private-key files found; only `.env.example` templates are included.

### Android build could not be verified

The command `bash ./gradlew -p . testDebugUnitTest --no-daemon --stacktrace` was attempted from the Android project. The wrapper tried to download Gradle 8.13 from `services.gradle.org` and stopped with `UnknownHostException`. No Android SDK (`ANDROID_HOME`), installed Gradle executable, or ADB executable was available. Consequently these were **not** verified:

- `compileDebugKotlin`, Android unit/instrumentation tests, lint, `assembleDebug` or release packaging/signing;
- resolution of the Sherpa Maven dependency on a real network;
- runtime behavior on Vivo/other Android hardware;
- external API calls, Modal GPU deployment/inference, Docker deployment, WebRTC media, or native phone-call behaviour.

## Before treating this as production-ready

1. Provision compatible, legally redistributable KWS, Whisper and Piper ONNX weights at the paths listed in `docs/SETUP.md`; validate hashes and model compatibility before use.
2. Build with Android Studio on a networked machine with Android SDK 36 and run the Android unit/instrumentation tests, lint and APK install.
3. Install on the target phone and run the Maintenance screen's full test suite. Be aware that provider smoke tests and Image Studio may consume API quota/paid credits; the UI asks before those full tests.
4. Test permissions, wake-listener battery behaviour, TTS languages, image picker, Downloads/Pictures output, native call handling and WebRTC media on the actual handset.
5. Move gateway budget state to a shared persistent store and integrate trusted end-user authentication before production use.
6. Provision the VoIP server's Docker image, TURN/TLS configuration and local model files, then test call setup, consent, media and cleanup end-to-end.

## Bottom line

This repair archive contains source fixes and the available test suites pass. It is **not a signed APK, not a verified Android build, and not a ready-to-run offline voice package**. The missing ONNX weights and the unverified Android/device deployment are the two largest blockers.
