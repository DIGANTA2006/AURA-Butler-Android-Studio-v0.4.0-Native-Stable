# Third-party notices

This file records upstream components and model families referenced by the
source. It does not imply that their binaries are included in this archive.
The audited source ZIP contains no `.onnx`, `.aar`, or `.so` files. Sherpa ONNX
is declared as a Maven dependency; model weights must be obtained and installed
separately after checking their current licenses and redistribution terms.

## sherpa-onnx 1.13.4

- Project: https://github.com/k2-fsa/sherpa-onnx
- Android Maven dependency: `com.github.k2-fsa:sherpa-onnx:1.13.4` (JitPack)
- The AAR is resolved at Gradle sync/build time; it is not stored in this ZIP.
- License: Apache License 2.0

## Whisper Tiny multilingual ONNX

- Model family: OpenAI Whisper
- sherpa-onnx export:
  https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models
- Expected files: quantized encoder, quantized decoder, and token table
- Status in this archive: not included; source code references this model family

Review the upstream Whisper license before redistribution.

## GigaSpeech keyword-spotting model

- Model:
  `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01`
- Source:
  https://github.com/k2-fsa/sherpa-onnx/releases/tag/kws-models
- License recorded by the model card: Apache License 2.0
- Expected files: quantized encoder/decoder/joiner and token table, plus the
  custom `Aura` keyword file.
- Status in this archive: only keyword/token text files are present; ONNX weights
  are not included.

## Piper en_US-lessac-medium

- Model: `vits-piper-en_US-lessac-medium`
- Source:
  https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models
- Dataset and license:
  https://www.cstr.ed.ac.uk/projects/blizzard/2013/lessac_blizzard2013/license.html
- Expected files: model, tokens, and eSpeak NG data
- Status in this archive: eSpeak NG data, voice-name metadata, and token file
  are present; the ONNX model is not included.

This package is intended as a personal prototype. Re-check every upstream
license before commercial distribution or publishing to an app store.

