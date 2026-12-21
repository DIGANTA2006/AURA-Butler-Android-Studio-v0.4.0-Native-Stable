# Contributing to AURA Butler

Thank you for your interest in AURA Butler — a private, local-first personal assistant for Android.

## How to contribute

1. **Fork** the repository and create a feature branch from `main`.
2. **Make your changes** in the `android/` module (Kotlin/Compose) or `server/` (Python VoIP).
3. **Test:** run `./gradlew testDebugUnitTest lintDebug assembleDebug` from `android/`, and `python -m unittest` from `server/voip/`.
4. **Open a pull request** against `main`. Describe what changed and how you tested it.

## Guidelines

- Keep local-first: prefer on-device processing over cloud APIs.
- Do not hard-code API keys, tokens, or signing credentials. Use `.env.example` patterns and `.gitignore` for secrets.
- Every phone-changing action must keep an explicit user approval boundary.
- Model weights (`.onnx`) are not bundled and must not be committed.
- Follow the existing code style (Kotlin official, AndroidX, Compose Material3).

## Reporting issues

Use GitHub Issues. For security concerns, see [SECURITY.md](SECURITY.md) instead of opening a public issue.

## License

By contributing, you agree your contributions are licensed under the [Apache License 2.0](LICENSE).
