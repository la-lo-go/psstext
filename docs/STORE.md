# Store listing

The texts, release notes and images are in `fastlane/metadata/android/` (`en-US`, `es-ES`). `tools/play/publish.py` sends them to Google Play. The publish steps and the answers for Play Console are in `docs/RELEASE.md`.

Images: `node tools/store-assets/generate.cjs` makes the icon and the feature graphic from the launcher icon. The phone screenshots go to `en-US/images/phoneScreenshots/1.png` to `8.png`. Use the demo data (`scripts/seed-demo.py`), never real chats.
