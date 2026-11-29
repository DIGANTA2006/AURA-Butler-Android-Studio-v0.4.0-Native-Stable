# AURA handover - version 0.20.0

AURA is an Android assistant (Kotlin, Jetpack Compose, minSdk 26) for one owner and
phone. This file explains what the phase scripts added, how to apply them, how to
build a signed release, and what is still open.

## What changed, by phase

Apply the phases in this order. Each script refuses to run if its prerequisite is missing
and never leaves a half-applied tree. Each script also has `-Undo`.

1. **Apply-AURA-Phase1-Voice-Bengali.ps1** - replies are spoken only for voice turns
   (mic button or the word "Aura"). Romanized Bengali is converted to Bengali script
   before speech (`voice/RomanizedBengali.kt`).
2. **Apply-AURA-Phase1b-Alert-Filter.ps1** - important notifications are spoken only from
   WhatsApp, mail and college sources. Other apps stay on screen.
3. **Apply-AURA-Phase2-Safety.ps1** - Privacy and security center: cache clearing
   (`maintenance/CacheCleaner.kt`), offline link checker (`LinkSafetyChecker.kt`),
   installed-app and accessibility review (`DeviceSecurityAudit.kt`), and a clear message
   when Bengali or Hindi voice data is missing.
4. **Apply-AURA-Phase3-Chats.ps1** - multiple chats, pinned chats, projects with their own
   instructions, and search. Threads are stored encrypted (`chat/ChatThreadRepository.kt`).
5. **Apply-AURA-Phase4-FileTools.ps1** - compress an image to a KB/MB target, resize, PDF to
   JPG/PNG, and images to PDF, all on the phone (`files/FileTools.kt`).
6. **Apply-AURA-Phase5-WebDeepThink.ps1** - multi-source web search with numbered sources,
   and Deep think (`web/`). Command messages are never routed to research.
7. **Apply-AURA-Phase6-ImageStudio.ps1** - image studio with Modal GPU, OpenAI and free
   providers (`image/`). Writes `server/image/aura_image_server.py` for Modal.
8. **Apply-AURA-Phase6b-NvidiaOneKey.ps1** - one NVIDIA key runs Nemotron chat, a vision
   model and FLUX images (`data/NvidiaRules.kt`, `NvidiaAiProvider.kt`,
   `NvidiaVisionClient.kt`, `image/NvidiaImageClient.kt`).
9. **Apply-AURA-Phase7-LiquidGlass.ps1** - animated glass backdrop, translucent surfaces,
   rounder shapes, and a tilting navigation bar (`ui/theme/Theme.kt`).
10. **Apply-AURA-Phase8-Hardening.ps1** - NVIDIA streaming, release signing, version 0.20.0,
    `Build-AURA-Release.ps1`, and these documents.

The phases were tested in this order, on copies of the source. Running them in any other
order is untested.

## Building

- Debug build: open `android` in Android Studio, then Build > Rebuild Project.
- Signed release: run `powershell -ExecutionPolicy Bypass -File .\Build-AURA-Release.ps1`
  from the project root. The first run creates a signing key in
  `%USERPROFILE%\aura-release-keys` and writes `android\keystore.properties`.
  Both files are ignored by git.

**Back up the key file and `keystore.properties` somewhere safe.** If they are lost, no
future update can install over the installed app, and it would have to be removed first.

## Configuration (all keys live on the phone, encrypted)

- **NVIDIA API key** - Settings. Runs chat (Nemotron 3 Super), vision (fallback) and images
  (FLUX.1 schnell).
- **Modal image URL and token** - Image studio > Setup. Optional GPU images. Deploy
  `server/image/aura_image_server.py` with the Modal CLI.
- **OpenAI key** - Image studio > Setup. Optional paid images.
- **Groq and Gemini keys, Modal vision endpoint** - existing Settings fields, unchanged.

## Security notes

- No secrets are stored in the source. A scan of the source found none.
- Backups are disabled (`allowBackup=false`). Cleartext traffic is off except localhost.
- Only the launcher, the dialer intent and the in-call service are exported. The in-call
  service is protected by a system permission.
- Keys are stored with EncryptedSharedPreferences. They are not logged.
- Web results and screen text are treated as untrusted content in prompts.

## Known limits and open items

- **Not device-tested.** The phases were checked by parsing every Kotlin file with a
  Kotlin grammar, by unit-test rules in Python, and by applying each script to copies of
  the source. The app has not been compiled or run in this environment. The device checklist
  is the real test: see `docs/DEVICE-TEST-CHECKLIST.md`.
- **`AuraApp.kt` is one 2,600-line file.** It works, but it should be split into screens.
  Do that after the first device run, one screen at a time.
- **Two cache-clearing paths.** The voice command "clear cache" uses the older path in
  `ActionExecutor`. The Privacy center uses `CacheCleaner`. Both clear only cache folders.
- **Animated backdrop** redraws continuously and uses a little battery.
- **NVIDIA** uses the same daily text guard as Groq, because it is a metered public API.
  NVIDIA's free tier has rate limits. Chat falls back to other providers when they occur.
- **Image providers** other than Modal and OpenAI are the free public service (quality and
  availability vary) and NVIDIA FLUX (response format from NVIDIA's documentation).
- **Vision fallback** needs a vision model on the NVIDIA key. The app finds one in the live
  model list. If none is listed, the message says so.
- **Bengali speech** needs Bengali voice data on the phone (Google Text-to-speech settings).
- **Telephony and the 125 ms sleep in `OwnerVoiceGuard`** were not changed.

## Where the decisions live

- Chat provider order: `data/HybridAiProvider.kt` (`tryNvidia`, then the existing providers).
- Notification speech rules: `analyzer/ImportantMessageSentinel.kt` (`isSpeakableSource`).
- Voice-turn gate: `ButlerViewModel.kt` (`voiceSpeechSequence`) and `ui/AuraApp.kt`.
- Glass look: `ui/theme/Theme.kt` (alpha values in the surface rows).