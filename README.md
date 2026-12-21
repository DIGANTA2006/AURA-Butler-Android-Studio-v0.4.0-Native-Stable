# AURA Butler

A private, local-first personal assistant for Android (arm64). Voice wake-word, offline transcription and speech, encrypted memory, reminders, alarms, timers, calculator, device controls, and approved calls/messages — no cloud-AI key required for local commands.

[![Android CI](https://github.com/DIGANTA2006/AURA-Butler-Android-Studio-v0.4.0-Native-Stable/actions/workflows/android-ci.yml/badge.svg)](https://github.com/DIGANTA2006/AURA-Butler-Android-Studio-v0.4.0-Native-Stable/actions/workflows/android-ci.yml)
[![License: Apache 2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Min SDK 26](https://img.shields.io/badge/Min%20SDK-26-green.svg)](android/app/src/main/AndroidManifest.xml)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-purple.svg)](android/)

## What it does

- **Voice-first:** "Aura" wake-word detection, on-device Whisper transcription, Piper offline speech (Android TTS fallback)
- **Private memory:** encrypted local notes, preferences, reminders, alarms and timers (Android Keystore, backup disabled)
- **Device controls:** open apps/settings, volume, brightness, flashlight, camera, music, maps, calculator, date/time/device status
- **Communication:** prepare calls, SMS, WhatsApp and email for your review — you always press send
- **Live info:** weather, news and short factual answers from key-free public sources
- **Approval boundary:** every phone-changing action is shown to you first; nothing runs silently

## Quick start

1. Open `android/` in **Android Studio** (File → Open).
2. Let Gradle Sync finish, then connect an **arm64 Android phone** (API 26+, API 36 target).
3. Press **Run ▶** on the `app` configuration and grant microphone/notification permissions.
4. Open **Settings → Test AURA voice**, then enable **Wake when I say "Aura"**.
5. On Vivo/Funtouch OS, set AURA battery use to **Unrestricted** and enable **Auto start**.

> **Important:** this source does not bundle `.onnx` voice-model weights. Local wake-word, Whisper and Piper need compatible model files provisioned under `android/app/src/main/assets/voice/`. See [docs/SETUP.md](docs/SETUP.md) for the exact missing files. Without them, Android system TTS may still speak replies.

## Privacy & security

- Durable state stays on your phone; recordings and transcripts are not uploaded.
- No cloud-AI key or bearer token is hard-coded in the app.
- External actions use HTTPS only and end with your explicit approval.
- No accessibility-service auto-clicking, no automatic payments or call placement.

See [PRIVACY.md](PRIVACY.md) and [SECURITY.md](SECURITY.md).

## Tech

- Kotlin + Jetpack Compose (Material3), min SDK 26 / target SDK 36, ABI arm64-v8a
- sherpa-onnx 1.13.4 (wake-word / ASR / TTS runtime, resolved via JitPack)
- Local Python VoIP endpoint (`server/voip`) — self-hosted WebRTC AI calls, no PSTN

## Roadmap

See [docs/ROADMAP.md](docs/ROADMAP.md). Future work includes Bengali/Hindi local TTS, contact lookup with explicit permission, calendar reading, and an optional local-PC brain — always disabled by default, never requiring a cloud key.

## Third-party notices

Upstream components and model families are recorded in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Model weights must be obtained and installed separately under their own licenses.

## License

[Apache License 2.0](LICENSE)

---

AURA Butler — a personal prototype assistant. Not a commercial product; not an app-store release. Use at your own discretion.
