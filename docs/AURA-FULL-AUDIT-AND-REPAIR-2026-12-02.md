# AURA Butler — Full Source Audit and Consolidated Repair Report

**Audit date:** 2 December 2026  
**Baseline source:** `AURA-Butler-Android-Studio-v0.4.0-Audited-Fixed(1).zip` (the latest audited archive uploaded in this conversation)  
**Working tree:** `AURA-Butler-Android-Studio-v0.4.0-Audited-Repaired`  
**Scope:** Android/Kotlin application, unit tests, Python gateway/VoIP/image services, build/deployment configuration, routing, persistence, voice, media, endpoint safety, and documentation.

## Executive result

This is a source-level audit and repair of the uploaded audited archive. The repair consolidates previously scattered changes and adds MP4 container validation. The server tests and pure-JVM Kotlin smoke checks pass in this environment. A complete Android Gradle build and live handset/API acceptance test remain **unverified** because Gradle 8.13 could not be downloaded (`UnknownHostException: services.gradle.org`) and no Android SDK is installed in this environment.

The package is not represented as production-certified. Items which require a real Android phone, valid personal API credentials, or live Modal/NVIDIA deployment access are listed as not verified rather than marked successful.

## Repository inventory

| Item | Count |
|---|---:|
| Files in repaired project (excluding generated Python caches) | 673 |
| Kotlin files (main, tests, instrumentation) | 243 |
| Kotlin main-source files | 183 |
| Kotlin unit-test files | 59 |
| Python source/test files | 16 |
| Android XML files | 7 |
| Gradle Kotlin DSL files | 3 |
| Kotlin physical lines (including tests/comments/blank lines) | 52,949 |
| Python physical lines | 2,747 |
| Android XML physical lines | 222 |
| Gradle Kotlin DSL physical lines | 182 |
| Batch physical lines | 94 |
| Properties physical lines | 12 |
| Unit-test annotations (`@Test`) | 301 |

Counts are physical lines and include tests. They are inventory figures, not a measure of completed feature coverage.

## Confirmed source repairs included

### 1. Encrypted settings and private-memory recovery

- Encrypted preference factories probe `SharedPreferences.all` during construction because encrypted preference decryption can be lazy.
- Keystore/EncryptedSharedPreferences failures no longer automatically delete encrypted preference files or regenerate replacement keys over inaccessible data.
- AURA can fall back to explicitly temporary in-memory preferences for the current process. `commit()` does not claim persistent success; Settings reports that values are temporary and will not survive restart.
- Private and temporal memory ciphers do not silently create a new key if encrypted rows exist but the old key is absent. The existing encrypted database is retained.
- `SecureStore` catches inaccessible-memory errors for ordinary recall/save paths, reports that recall/save is unavailable, and lets the current assistant turn continue without inventing a successful memory operation.
- Explicit “forget memory” commands return an honest error when the encrypted store cannot be opened; they do not say “nothing matched” and do not delete records.
- Chat-thread parsing quarantines malformed persisted text before a later save can replace its live key. If a safe quarantine cannot be committed, the original value remains untouched.

### 2. Local endpoint classification and student-budget metering

- Local/private endpoint detection covers loopback, RFC1918 IPv4, IPv4 link-local, IPv6 loopback, IPv6 unique-local, IPv6 link-local, `.localhost`, `.local`, `.lan`, and `.home.arpa`.
- IPv4-mapped IPv6 literals are handled even when the JVM normalizes them to a four-byte IPv4 address.
- Public IPv4-mapped IPv6 addresses remain metered; malformed and relative endpoints fail closed as metered.
- `StudentBudgetGuard` bypasses external quota accounting for classified local endpoints, while `DEVICE_ONLY` remains non-networked.

### 3. Response formatting and provider output

- The legacy `ResponseQualityGate` overload no longer imposes hidden 50,000/200,000/500,000-character truncation limits.
- Long responses are preserved, duplicate prose is normalized, and fenced code blocks are not run through prose deduplication.
- Ordinary Kotlin regex strings use valid/raw escapes; the static Kotlin escape scan found no invalid ordinary-string escapes.

### 4. Image, HTTP and Cosmos limits

- Image generation's configured maximum response allowance is aligned with `SafeHttpClient.MAX_ALLOWED_RESPONSE_BYTES` (8 MiB); a 12 MiB allowance was previously rejected by the shared HTTP client before the request could succeed.
- Cosmos' read timeout is aligned with the shared HTTP client's 300,000 ms maximum; a 360,000 ms request would have failed local argument validation.
- Cosmos supports `text2video` and `video2video` in the Studio UI. A source clip must be explicitly selected, must be an MP4 container, and is capped at 8 MiB before Base64 upload.
- Added `Mp4ContainerValidator` to inspect ISO-BMFF top-level boxes and require a structurally valid `ftyp` box. This prevents a renamed arbitrary file from being uploaded as an MP4.
- A `202 Accepted` Cosmos job is reported as asynchronous and is not silently resubmitted; duplicate job/charge risk is avoided. Verified asynchronous status polling is still not implemented.
- Cosmos image-to-video is not exposed in this app UI.

### 5. AI provider/model routing and diagnostics

- Dedicated Riva translation credentials flow through `HybridAiProvider` to the translation client; the main NVIDIA key remains a fallback.
- Dedicated Cosmos credentials are used by the Cosmos Studio entry point.
- Per-model key storage uses encrypted preferences and does not silently delete saved keys if the Android Keystore cannot open them.
- NVIDIA catalogue visibility is not treated as proof that every specialist model has inference entitlement.
- AURA Health distinguishes configuration/key-catalogue checks from actual inference smoke tests. Quota-consuming media tests require an explicit user action/confirmation and use synthetic content.
- Speech NIM and FourCastNet are explicitly identified as configuration slots without active runtime clients in this Android build; a saved key alone is not reported as a working feature.
- Auto image routing keeps Free as a final fallback after configured NVIDIA/Modal/OpenAI routes; an explicitly selected provider does not silently switch.

### 6. Voice and conversational behavior

- The current audited ZIP's active path uses `WakeWordService`, `AuraVoiceRuntime`, `VoiceAudioRecorder`, `OwnerVoiceGuard`, `AdaptiveSpeechDetector`, `FastSystemSpeaker`/Piper, and `SpeechContinuationStack`. It does not require transplanting the unrelated 17-state experimental files from the older dirty snapshot.
- Follow-up timing uses a policy with an 8-second default and bounded configuration.
- The wake service includes segmented/interrupted speech handling and priority controls; natural barge-in is intentionally disabled when the device cannot provide the required AEC path rather than pretending that acoustic echo suppression is active.
- Device-specific microphone selection, Bengali recognition accuracy, AEC, noise rejection, speaker false-accept/false-reject rates, and interruption latency are not certified by JVM tests.

## Automated checks performed here

| Check | Result |
|---|---|
| Python AST parse | 16/16 files, no syntax errors |
| Python gateway/VoIP/image tests | **64 passed, 4 subtests passed** |
| Kotlin duplicate imports | 0 across 243 Kotlin files |
| Kotlin invalid ordinary-string escapes | 0 |
| Merge-conflict markers in source/config/docs | 0 |
| Obvious code placeholders (`YOUR_MODAL_APP`, `NotImplementedError`, `TODO()`, stub throws) | 0 |
| Local endpoint classifier JVM smoke | 6 local + 4 public/invalid assertions passed |
| Response formatter JVM smoke | 550,123 characters preserved; code/salutation checks passed |
| Voice command classifier JVM smoke | 14 control cases + 3 completeness cases passed |
| Assistant speech preferences JVM smoke | Rate and volume clamp/mute/unmute checks passed |
| Follow-up policy JVM smoke | 11 timing assertions passed |
| MP4 container validator JVM smoke | 4 structural checks passed |
| Full Android Gradle unit/build tasks | **BLOCKED** — Gradle 8.13 distribution could not be downloaded in this environment |
| Live provider key/inference tests | **NOT RUN** — require the user's credentials and live provider endpoints |
| Real handset microphone/AEC/TTS/call tests | **NOT RUN** — require the target Android phone |

## Security and deployment observations

- No obvious NVIDIA/Gemini/OpenAI private-key patterns or PEM private-key blocks were found in the included source tree. This is not a Git-history or APK/AAB secret scan; those remain separate release gates.
- The Android manifest disables app backup and the privileged/binding services are not exported for general use. The default dialer role is not silently assumed; ordinary apps cannot answer carrier calls as the system dialer.
- The gateway requires a server-side bearer secret and uses constant-time comparison. Its budget ledger is explicitly process-local; multiple production replicas require shared transactional storage (for example, a database/Redis-backed ledger) to enforce a consistent cross-instance limit.
- Modal deployment auth/decorator state and live HTTP 303 behavior cannot be verified from local source alone. A sanitized live deployment probe is still required.

## Assets and local configuration

The uploaded audited ZIP contains **zero** `.onnx`, `.tflite`, `.pt`, `.pth`, `.safetensors`, or `.gguf` model-weight files. The previous local source-snapshot metadata recorded seven local model binaries but excluded their bytes from that source snapshot. The installer supplied alongside this package preserves model-weight files, `.git`, `local.properties`, `.env` files, Firebase `google-services.json`, and signing material from the user's existing project when it creates the new active project tree. It also keeps the complete previous project as a dated sibling backup.

## Remaining engineering gates (not falsely marked complete)

1. Run `:app:testDebugUnitTest` and `:app:assembleDebug` on the user's Windows/Android Studio installation after Gradle 8.13 and the Android SDK are available.
2. Execute the new AURA Health connection and specialist-model tests with actual keys on the user's phone. Do not send API keys into chat or diagnostic reports.
3. Verify microphone route selection, Whisper model loading, Bengali/Banglish transcripts, AEC support, wake-word false activations, admin speaker verification, and TTS interruption on the physical device.
4. Add Cosmos asynchronous job polling only after the live endpoint's job/result contract is verified; do not retry a `202` request blindly.
5. Implement a proper permission-scoped SAF file-tool broker for agent file access. Existing Android file-picker features do not grant unrestricted access to other apps' private data or system files.
6. Implement sentence/chunk streaming TTS in the foreground chat path if first-audio latency is to approach an always-on assistant. Existing speech segmentation/interruption in the wake-service path is not the same as incremental TTS for all foreground chat responses.
7. Add live image-consent parity, redirect-origin, APK secret, Git-history secret, and multi-replica gateway-ledger tests before public release.

**Release statement:** Source repairs and local regression checks are prepared. Android compilation, live service entitlements, real-phone behavior, and production deployment remain unverified; this report does not certify production readiness.
