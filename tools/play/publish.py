# /// script
# requires-python = ">=3.11"
# dependencies = ["google-api-python-client>=2.140", "google-auth>=2.30"]
# ///
"""Sends the Psstext store listing and the release bundle to Google Play as a draft release.

Every run validates only and discards its edit, unless it gets --upload. --check reads the local files only.
The app must exist in Play Console with one bundle uploaded by hand. The API cannot create an app.

Usage:
    uv run tools/play/publish.py [--check] [--track internal] [--skip-bundle] [--skip-listing] [--upload]
The service account key path comes from --json-key or PSSTEXT_PLAY_JSON_KEY.
"""

from __future__ import annotations

import argparse
import os
import sys
from pathlib import Path

from google.oauth2 import service_account
from googleapiclient.discovery import build
from googleapiclient.errors import HttpError
from googleapiclient.http import MediaFileUpload

ROOT = Path(__file__).resolve().parents[2]
METADATA = ROOT / "fastlane" / "metadata" / "android"
BUNDLE = ROOT / "app" / "build" / "outputs" / "bundle" / "release" / "app-release.aab"
GRADLE_BUILD = ROOT / "app" / "build.gradle.kts"
PACKAGE = "dev.lalogo.psstext"
SCOPE = "https://www.googleapis.com/auth/androidpublisher"
# Google Play shows the icon of the default language in every language.
DEFAULT_LANGUAGE = "en-US"
LANGUAGES = (DEFAULT_LANGUAGE, "es-ES")

# Google Play limits.
LIMITS = {"title": 30, "short_description": 80, "full_description": 4000}
CHANGELOG_LIMIT = 500
SCREENSHOT_COUNT = range(2, 9)


def read_text(path: Path, limit: int) -> str:
    if not path.is_file():
        raise SystemExit(f"Missing {path.relative_to(ROOT)}.")
    text = path.read_text(encoding="utf-8").strip()
    if not 0 < len(text) <= limit:
        raise SystemExit(f"{path.relative_to(ROOT)} has {len(text)} characters. It must have 1 to {limit}.")
    return text


def version_code() -> int:
    for line in GRADLE_BUILD.read_text(encoding="utf-8").splitlines():
        if line.strip().startswith("versionCode"):
            return int(line.split("=")[1].strip())
    raise SystemExit("versionCode not found in app/build.gradle.kts")


def listing_texts(language: str) -> dict[str, str]:
    return {name: read_text(METADATA / language / f"{name}.txt", limit) for name, limit in LIMITS.items()}


def release_notes(code: int) -> list[dict[str, str]]:
    return [
        {"language": language, "text": read_text(METADATA / language / "changelogs" / f"{code}.txt", CHANGELOG_LIMIT)}
        for language in LANGUAGES
    ]


def listing_images(language: str) -> dict[str, list[Path]]:
    images = METADATA / language / "images"
    screenshots = sorted((images / "phoneScreenshots").glob("*.png"), key=lambda p: int(p.stem))
    if len(screenshots) not in SCREENSHOT_COUNT:
        raise SystemExit(f"Found {len(screenshots)} phone screenshots for {language}. Google Play needs 2 to 8.")
    singles = {"featureGraphic": [images / "featureGraphic.png"]}
    if language == DEFAULT_LANGUAGE:
        singles["icon"] = [images / "icon.png"]
    for (file,) in singles.values():
        if not file.is_file():
            raise SystemExit(f"Missing {file.relative_to(ROOT)}.")
    return {**singles, "phoneScreenshots": screenshots}


def check_local(skip_listing: bool, skip_bundle: bool) -> None:
    if not skip_listing:
        for language in LANGUAGES:
            listing_texts(language)
            listing_images(language)
    if not skip_bundle:
        release_notes(version_code())
        if not BUNDLE.is_file():
            raise SystemExit(f"Missing {BUNDLE.relative_to(ROOT)}. Run :app:bundleRelease first.")


def sync_listing(edits, edit_id: str) -> None:
    for language in LANGUAGES:
        texts = listing_texts(language)
        body = {"title": texts["title"], "shortDescription": texts["short_description"], "fullDescription": texts["full_description"]}
        edits.listings().update(packageName=PACKAGE, editId=edit_id, language=language, body=body).execute()
        print(f"  listing texts {language}")
        for image_type, files in listing_images(language).items():
            target = {"packageName": PACKAGE, "editId": edit_id, "language": language, "imageType": image_type}
            edits.images().deleteall(**target).execute()
            for file in files:
                edits.images().upload(**target, media_body=MediaFileUpload(str(file), mimetype="image/png")).execute()
                print(f"  {language} {image_type}: {file.name}")


def sync_bundle(edits, edit_id: str, track: str) -> None:
    code = version_code()
    media = MediaFileUpload(str(BUNDLE), mimetype="application/octet-stream", resumable=True)
    uploaded = edits.bundles().upload(packageName=PACKAGE, editId=edit_id, media_body=media).execute()
    if uploaded["versionCode"] != code:
        raise SystemExit(f"The bundle has versionCode {uploaded['versionCode']}. build.gradle.kts has {code}.")
    release = {"status": "draft", "versionCodes": [str(code)], "releaseNotes": release_notes(code)}
    edits.tracks().update(packageName=PACKAGE, editId=edit_id, track=track, body={"track": track, "releases": [release]}).execute()
    print(f"  bundle versionCode {code} on track {track} (draft)")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--json-key", default=os.environ.get("PSSTEXT_PLAY_JSON_KEY"))
    parser.add_argument("--track", default="internal", help="internal, alpha (closed testing), beta, or production")
    parser.add_argument("--skip-bundle", action="store_true")
    parser.add_argument("--skip-listing", action="store_true")
    parser.add_argument("--check", action="store_true", help="check the local files and stop. No network.")
    parser.add_argument("--upload", action="store_true", help="commit the edit. Without it the edit is discarded.")
    args = parser.parse_args()

    if args.skip_bundle and args.skip_listing:
        raise SystemExit("Nothing to do.")
    check_local(args.skip_listing, args.skip_bundle)
    if args.check:
        print("The local files are ready.")
        return
    if not args.json_key or not Path(args.json_key).is_file():
        raise SystemExit("Set --json-key or PSSTEXT_PLAY_JSON_KEY to the service account key file.")

    credentials = service_account.Credentials.from_service_account_file(args.json_key, scopes=[SCOPE])
    edits = build("androidpublisher", "v3", credentials=credentials, cache_discovery=False).edits()
    edit_id = edits.insert(packageName=PACKAGE, body={}).execute()["id"]
    print(f"{'UPLOAD' if args.upload else 'VALIDATE ONLY'} {PACKAGE} (edit {edit_id})")
    try:
        if not args.skip_listing:
            sync_listing(edits, edit_id)
        if not args.skip_bundle:
            sync_bundle(edits, edit_id, args.track)
        edits.validate(packageName=PACKAGE, editId=edit_id).execute()
        if args.upload:
            edits.commit(packageName=PACKAGE, editId=edit_id).execute()
            print("Committed.")
        else:
            edits.delete(packageName=PACKAGE, editId=edit_id).execute()
            print("Valid. The edit was discarded. Run again with --upload to publish.")
    except HttpError as error:
        edits.delete(packageName=PACKAGE, editId=edit_id).execute()
        print(f"Google Play rejected the edit: {error.reason}", file=sys.stderr)
        raise SystemExit(1) from error


if __name__ == "__main__":
    main()
