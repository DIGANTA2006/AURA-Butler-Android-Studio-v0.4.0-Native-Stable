# AURA device test checklist - version 0.20.0

Run these on the signed release APK, on the phone that will be used daily. Tick each
item, and write down any surprise. A failed item is a bug report: note the steps and
what happened.

Before you start
- [ ] Install the release APK over the previous build (same key, so it updates).
- [ ] Grant microphone, notifications and notification access when asked.
- [ ] Settings > NVIDIA API key: paste the key, Save. Chat and AI toggles turn on.

Voice and speech (Phase 1)
- [ ] Type a question in chat with "Aura" listening on: the reply is NOT spoken.
- [ ] Tap the mic and ask a question: the reply IS spoken.
- [ ] Say "Aura" and a command: the reply IS spoken.
- [ ] Ask in romanized Bengali ("Bolchi kichu habe nato"): it is read in Bengali.
      (Needs Bengali voice data; without it you see the install message.)
- [ ] Turn Bengali voice data off: AURA shows the install message, not a silent failure.

Notifications (Phase 1b)
- [ ] A WhatsApp message: spoken when important.
- [ ] A mail message: spoken when important.
- [ ] An SMS or a Slack message: NOT spoken (it stays on screen).
- [ ] A bank alert: NOT spoken.

Privacy and security (Phase 2)
- [ ] Settings > Privacy and security opens.
- [ ] Clear app cache: the size drops, and chats, memory and settings are still there.
- [ ] Check a link: `https://www.google.com` is "No warning signs";
      `http://paypal-secure-login.xyz/verify` is "High risk"; `bit.ly/abc` is "Caution".
- [ ] Scan installed apps: lists apps with sensitive access, or says none were found.
- [ ] Open Android security: the security settings open.

Chats (Phase 3)
- [ ] The chat icon in the top bar opens the chat list.
- [ ] Your earlier conversation appears as the first chat, unchanged.
- [ ] New chat starts an empty conversation; the old one is kept.
- [ ] Switching chats while AURA is replying shows the "wait" message.
- [ ] Pin a chat: it moves to Pinned. Rename it. Delete it (with confirmation).
- [ ] New project with instructions; move a chat into it; start a chat in the project.
- [ ] Search finds a word from an old message and shows a snippet.

File tools (Phase 4)
- [ ] Compress a photo to 200 KB: the result is under 200 KB and looks right (not sideways).
- [ ] Resize a photo to 50 percent.
- [ ] Convert a 2-page PDF to JPG: two images appear in Downloads/AURA.
- [ ] Make a PDF from three photos: one PDF with three pages.

Web and Deep think (Phase 5)
- [ ] Ask "what is quantum entanglement?" with Deep think OFF: an answer, sources optional.
- [ ] Turn Deep think ON (brain icon) and ask the same question: numbered sources follow the answer.
- [ ] With Deep think ON, "open YouTube" still opens YouTube (not a research answer).
- [ ] With Deep think ON, "what is my battery level?" still uses the phone, not the web.

Image studio (Phase 6)
- [ ] Image studio opens from the picture icon in the top bar.
- [ ] Auto with the NVIDIA key set: a picture appears and is saved to Pictures/AURA.
- [ ] Switch to Free (no key): a picture appears, or the error message says why.
- [ ] Switch to Modal or OpenAI without a key: the message says to add the key.

NVIDIA one key (Phase 6b)
- [ ] Chat with provider Automatic: the answer arrives, and text streams in while it is
      being written (NVIDIA streaming).
- [ ] Analyze a picture with no Modal set up: the NVIDIA vision fallback answers.
- [ ] Close and reopen the app: the NVIDIA key is still there.

Liquid glass (Phase 7)
- [ ] The soft colour backdrop shows behind screens, in light and dark mode.
- [ ] Cards, the composer, the top bar and the bottom bar look translucent.
- [ ] Text is easy to read on every screen (chat, settings, memory, plans, analyzer).
- [ ] Dragging across the bottom bar tilts it slightly and springs back.

Release build and general checks
- [ ] The release APK starts (R8 has not removed anything needed). Try every screen.
- [ ] Rotate the phone on the chat and settings screens: nothing is lost, nothing crashes.
- [ ] Lock the phone with the wake word on: "Aura" still works after unlocking.
- [ ] Battery after one hour of normal use with the wake word on: note the percentage drop.
- [ ] No crash after 30 minutes of mixed use (chat, voice, images, settings).

Sign-off
- Tester:
- Phone model and Android version:
- Build (version and SHA-256 printed by Build-AURA-Release.ps1):
- Failed items and steps to reproduce: