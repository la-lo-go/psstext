# Store listing

The texts, release notes and images are in `fastlane/metadata/android/` (`en-US`, `es-ES`). `tools/play/publish.py` sends them to Google Play. The publish steps and the answers for Play Console are in `docs/RELEASE.md`.

Images: `node tools/store-assets/generate.cjs` makes all the images in both languages. It uses the launcher icon and the raw screenshots in `tools/store-assets/screens/`.

- Google Play: the icon, the feature graphic and seven phone screenshots. They go to `<language>/images/`.
- Social networks and web: three images for each language. They go to `tools/store-assets/social/`. They say "completely free", so do not send them to Google Play.

To change a screenshot, use an emulator with demo data, the brand color (dynamic colors off) and the demo status bar at 12:00. The size is 1080x2400. Never use real chats.

## Price claims

Do not write "free", "gratis", a price or a promotion in the title, short description, icon, feature graphic, screenshots or video. Google Play also advises against it in the full description ([listing practices](https://support.google.com/googleplay/android-developer/answer/13393723), [metadata policy](https://support.google.com/googleplay/android-developer/answer/9898842), checked on 2026-12-26). The listing says "No subscription, no in-app purchases, no ads" in the full description. Material outside Google Play can say "completely free".
