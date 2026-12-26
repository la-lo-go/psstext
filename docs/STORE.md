# Store listing

The texts, release notes and images are in `fastlane/metadata/android/` (`en-US`, `es-ES`). `tools/play/publish.py` sends them to Google Play. The publish steps and the answers for Play Console are in `docs/RELEASE.md`.

Images: `node tools/store-assets/generate.cjs` makes the icon and the feature graphic from the launcher icon. The phone screenshots go to `en-US/images/phoneScreenshots/1.png` to `8.png`. Use the demo data (`scripts/seed-demo.py`), never real chats.

## Price claims

Do not write "free", "gratis", a price or a promotion in the title, short description, icon, feature graphic, screenshots or video. Google Play also advises against it in the full description ([listing practices](https://support.google.com/googleplay/android-developer/answer/13393723), [metadata policy](https://support.google.com/googleplay/android-developer/answer/9898842), checked on 2026-12-26). The listing says "No subscription, no in-app purchases, no ads" in the full description. Material outside Google Play can say "completely free".
