# Psstext

Android app that transcribes WhatsApp voice notes on the device, automatically. No audio and no text leave the device.

- Plan: `docs/PLAN.md`. Rules: `AGENTS.md`. Risk spike: `docs/H0-SPIKE.md`.
- Failure lists: `docs/*-FAILURES.md`. Test corpus: `docs/CORPUS.md`.

## Build

Requirements: JDK 17, Android SDK with NDK 27.2.12479018 and CMake 3.31.6.

```
./gradlew :app:assembleDebug
```

The first build downloads pinned binary inputs into `.deps/` and checks their SHA-256: the sherpa-onnx AAR, the Needle engine (`libneedle.a`, `needle.h`), the Whistle weights and the Silero VAD model.

## Checks

```
./gradlew :app:detektComplexity
powershell -File scripts/e2e.ps1 -Api 36
powershell -File scripts/e2e.ps1 -Api 31
```

The E2E run writes its artifacts (JSON reports, screenshots) to `e2e-artifacts/<time>-api<level>/`.

## Release

See `docs/RELEASE.md`. Privacy policy: `docs/PRIVACY.md`.

## License

Apache-2.0. Model and data licenses: Settings > Licenses in the app, and `docs/CORPUS.md`.
