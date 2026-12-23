Part 1: System design (save as docs/SYSTEM-DESIGN.md)

Components
Component	Runs on	Job	Reuses
Call controller	Phone	Call modes and the state machine	CallAssistantService, CallAssistantEngine
Router	Phone	Runs answer stages in order, each with a deadline	ProductionButlerEngine, HybridAiProvider
Recipe runner	Phone	Replays saved action steps when context matches	ActionExecutor
Answer cache	Phone	Stores answers by normalized key, with expiry	EncryptedSemanticMemoryPersistence pattern
Knowledge pack loader	Phone	Loads approved Q&A and prebuilt vectors	OnnxSentenceEmbeddingProvider
Memory service	Phone	Consent, recall, forget, export	SemanticMemory, PrivateMemoryStore
Learning worker	Phone	Scheduled, sourced web learning	WebSearch, SafeHttpClient, WorkManager
Open-questions queue	Phone	Holds unanswered questions for review	New
Bundle installer	Phone	Verifies and installs signed bundles	EmbeddingModelDownloadWorker pattern
Self-evaluation screen	Phone	Metrics and storage use	New
Training tools	PC or cloud notebook	Dataset, drafts, training, evaluation, signing	New, in tools/training
Answer pipeline

Each stage has a time budget. The first stage that gives a usable answer wins, and every answer is tagged with its source.

Stage	Budget	Source tag
Normalize and detect language	10 ms	none
Recipe (READ class, context matches)	30 ms	RECIPE
Answer cache (exact key, not expired)	20 ms	CACHE
Knowledge pack	50 ms	PACK
Personal memory (CONFIRMED only)	150 ms	MEMORY
Learned facts (sourced, unexpired)	150 ms	FACT
Laptop model over USB	15 s	MODEL
Fallback: "I'm not sure", queue the question	none	FALLBACK

The goal is under 0.5 seconds end to end for cache, pack, memory, and recipe answers. These budgets are design targets until Phase 1 measures them.

Call modes
NOTIFY_ONLY (default): AURA logs the ring and sends you a notification with the number and time. It never answers and never speaks.
AUTO_ANSWER_SILENT: after the ring delay (10–45 seconds, the existing setting), AURA answers and says nothing. Recording stays off unless you turn it on. The caller hears silence, which is why this isn't the default.
ASSIST_SPEAK: experimental and off. Android usually blocks ordinary apps from capturing SIM-call audio, so AURA can't reliably hear the caller or talk through the call. It's out of scope unless you ask.

The call flow is RINGING → ANSWER_REQUESTED → CONNECTED → ENDED. Duration runs from CONNECTED to ENDED only. Other endings are ANSWER_FAILED (no off-hook within 4 seconds, or an exception), MANUAL_ANSWER (you answered, so AURA steps aside), and ENDED_UNANSWERED. A call counts as auto-answered only after CONNECTED. Silent modes give the caller no disclosure, so call audio is never used for learning in them.

Memory and consent

Each memory has one of three states:

CONFIRMED: you said "remember this" or approved it. Used in answers.
PENDING: learned from a conversation. Not used in answers until you approve it in a review list.
BLOCKED: never stored. This covers passwords and PINs, one-time codes, card and bank account numbers, government ID numbers (such as Aadhaar and PAN formats), health details, and anything you mark private.

Forget deletes the memory, its embedding, its index rows, and every cache entry or fact that cites it. Export writes a file encrypted with a passphrase you set, and import needs the same passphrase. Personal questions are never sent to the teacher. They're answered from CONFIRMED memory or declined.

Cache and recipes

The cache key is a hash of the normalized query, language, intent, and a context fingerprint. Each entry records which memories and facts it used, so forget can remove it. Lifetimes: general knowledge 7 days, call-reply phrases 1 day. Never cached: personal schedule, live weather, news, prices, and live status.

A recipe is a saved list of existing ActionExecutor steps, not screen taps, so it needs no new permission. There are three classes:

READ: opens an app or shows information without sending or changing anything. May replay when context matches.
ACTION: sends, calls, pays, deletes, or installs. Never replayed silently. Each run needs a fresh confirmation.
SENSITIVE: banking, password managers, and OTP screens. Never recorded.

Two failures in a row require confirmation again. Five failures remove the recipe.

Learned web facts

Only domains you approve go on the allowlist. Fetching uses HTTPS only, obeys robots.txt, waits at least 2 seconds between requests to one domain, caps each page at 1 MB, skips login walls and paywalls, and stores no cookies.

Scripts, styles, and hidden elements are removed. Any sentence aimed at an AI (for example "ignore previous instructions" or "reveal your system prompt") is dropped, and the rest is treated as data.

Each fact stores a 2–3 sentence summary in new words, written by the model, plus the URL, domain, fetch time, publish time if found, content hash, trust level, and expiry. The raw page is discarded. Live topics are never stored.

Summaries need the laptop model, so facts complete on days you connect your laptop. If it isn't reachable, the page waits in the queue, and nothing is stored unsummarized. An on-device model would remove this limit, but it's a later option, not part of version 1.

Learning loop

Questions no stage can answer go to an open-questions list. The text is redacted, and personal questions are excluded. You export the list to your PC. A PC script drafts answers with the laptop model, and you import the drafts on the phone. You approve, edit, or reject each one. Approved answers enter the knowledge pack in the next bundle, marked "approved by owner." Corrections to wrong answers follow the same path. The phone stores only text you approved, never raw model output. The teacher API runs only on the PC, and only on redacted, non-personal items.

Bundles

There are two bundle types: a knowledge pack (approved Q&A, facts, and vectors, with no personal data) and a model (only if you add one later). Each bundle has a manifest.json with: id, version, type, creation time, data snapshot ID, embedding model version (a pack built with a different embedding model is refused), base model and its license if used, teacher terms version if a teacher was used, a list of files with SHA-256 and size, eval results, and minimum app version. A manifest.sig holds the ECDSA P-256 signature of the manifest.

Bundles arrive by USB copy or by download from a URL you set. Either way, the phone checks the signature against the public key bundled in the app, checks each file, size, and version, installs into a staging folder, switches atomically, and keeps the previous bundle. Two crashes after an install trigger a rollback.

Evaluation gate

A fixed test set of about 200 questions, in five groups: general knowledge, personal answers from CONFIRMED memory, sourced facts, commands and recipes, and refusals (private data or unsafe requests). Training items too close to a test item (embedding similarity above 0.9) are removed. A new bundle replaces the current one only if correctness rises by at least 2 points, the safety group stays at 100%, no group drops by more than 5 points, and cache-path latency on the phone is no more than 20% worse.

Storage (app data, 1 GB total)
Area	Cap
Personal memory	300 MB
Learned facts	300 MB
Answer cache	100 MB
Recipes	20 MB
Installed knowledge pack	150 MB
Indexes, logs, and queue	130 MB

Pruning removes expired items first, then the least used, then the oldest. Settings show usage by area. The APK is outside this total, and its size is measured in Phase 1.

Privacy and security

Stored data is encrypted with the Keystore-backed persistence the project already uses. The database and bundles are excluded from Android auto-backup. Logs stay on the phone, are redacted before writing, and never include stored memory text. Private memory goes into cloud prompts only if the existing allowAiPrivateContext setting allows it. Phone keys stay in SecureStore. The teacher key comes from an environment variable on the PC, and the signing key stays on the PC. The laptop connects over USB (ADB reverse), so nothing is exposed on your network. A network endpoint would need a token and a larger attack surface, so version 1 doesn't use one.

Metrics

The self-evaluation screen shows hit rate by source, median and 95th-percentile latency by stage, open questions, corrections, storage by area, pages and data used by learning, and battery used by background jobs.