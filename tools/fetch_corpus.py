#!/usr/bin/env python3
"""Builds the E2E speech corpus from FLEURS (CC-BY-4.0).

Writes e2e/corpus/*.opus, e2e/corpus/manifest.json and
app/src/main/assets/speed_clip.opus. Needs Python 3.10+ (stdlib only) and ffmpeg on PATH.

Selection is deterministic: the first matching members in archive order of each dev split.
The script streams each archive and stops early, so it never downloads a full split.
"""
import csv
import io
import json
import subprocess
import sys
import tarfile
import tempfile
import urllib.request
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CORPUS_DIR = ROOT / "e2e" / "corpus"
SPEED_CLIP = ROOT / "app" / "src" / "main" / "assets" / "speed_clip.opus"
BASE_URL = "https://huggingface.co/datasets/google/fleurs/resolve/main/data/{cfg}/{name}"
SAMPLE_RATE = 16000
MIN_SEC, MAX_SEC = 4.0, 15.0

# (FLEURS config, file prefix, language tag in the manifest, clip count)
LANGUAGES = [
    ("es_419", "es", "es", 4),
    ("en_us", "en", "en", 4),
    ("de_de", "de", "de", 3),
    ("fr_fr", "fr", "fr", 3),
    ("it_it", "it", "it", 2),
    ("pt_br", "pt", "pt", 2),
    ("ja_jp", "ja", "ja", 2),
]
LONG_MIN_SEC, LONG_MAX_SEC = 50.0, 70.0
LONG_GAP_SEC = 0.7
SPEED_SEC = 10.0

# WhatsApp voice notes are Ogg Opus, mono, 16 kHz, low bitrate VoIP mode.
OPUS_ARGS = ["-ac", "1", "-ar", "16000", "-c:a", "libopus", "-b:a", "24k",
             "-application", "voip", "-f", "ogg"]


def fetch_rows(cfg):
    with urllib.request.urlopen(BASE_URL.format(cfg=cfg, name="dev.tsv")) as resp:
        text = resp.read().decode("utf-8")
    rows = {}
    for row in csv.reader(io.StringIO(text), delimiter="\t", quoting=csv.QUOTE_NONE):
        # Columns: id, file name, raw text, normalized text, characters, samples, gender.
        rows.setdefault(row[1], {"id": row[0], "raw": row[2], "samples": int(row[5])})
    return rows


def wanted(row, used_ids):
    return row["id"] not in used_ids and MIN_SEC <= row["samples"] / SAMPLE_RATE <= MAX_SEC


def stream_clips(cfg, count, work_dir):
    """Returns `count` (row, wav path) pairs. Skips repeated sentence ids, because FLEURS
    has several speakers per sentence."""
    rows = fetch_rows(cfg)
    used_ids, clips = set(), []
    with urllib.request.urlopen(BASE_URL.format(cfg=cfg, name="audio/dev.tar.gz")) as resp:
        with tarfile.open(fileobj=resp, mode="r|gz") as tar:
            for member in tar:
                row = rows.get(Path(member.name).name)
                if not member.isfile() or row is None or not wanted(row, used_ids):
                    continue
                wav = work_dir / f"{cfg}_{len(clips):02d}.wav"
                wav.write_bytes(tar.extractfile(member).read())
                used_ids.add(row["id"])
                clips.append((row, wav))
                if len(clips) == count:
                    return clips
    sys.exit(f"{cfg}: only {len(clips)} of {count} clips match")


def encode(src, dst, extra=()):
    dst.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(src), *extra, *OPUS_ARGS,
                    str(dst)], check=True)


def pcm16(wav):
    # FLEURS WAVs are 32-bit float, which the wave module cannot read.
    return subprocess.run(["ffmpeg", "-loglevel", "error", "-i", str(wav), "-ac", "1",
                           "-ar", str(SAMPLE_RATE), "-f", "s16le", "-"],
                          capture_output=True, check=True).stdout


def join_wavs(wavs, dst):
    """Joins the clips as one 16-bit mono WAV with silence between them."""
    with wave.open(str(dst), "wb") as out:
        out.setparams((1, 2, SAMPLE_RATE, 0, "NONE", "not compressed"))
        for i, wav in enumerate(wavs):
            if i:
                out.writeframes(b"\0\0" * int(LONG_GAP_SEC * SAMPLE_RATE))
            out.writeframes(pcm16(wav))


def duration(path):
    out = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration",
                          "-of", "csv=p=0", str(path)], capture_output=True, text=True,
                         check=True)
    return round(float(out.stdout.strip()), 2)


def entry(file, language, reference, fleurs_id):
    return {"file": file, "language": language, "reference": reference,
            "durationSec": duration(CORPUS_DIR / file), "source": "FLEURS",
            "license": "CC-BY-4.0", "fleursId": fleurs_id}


def build_long(work_dir, extra_clips):
    """Takes the first extra Spanish clips until the joined audio reaches LONG_MIN_SEC."""
    chosen, total = [], 0.0
    for row, wav in extra_clips:
        total += row["samples"] / SAMPLE_RATE + (LONG_GAP_SEC if chosen else 0)
        chosen.append((row, wav))
        if total >= LONG_MIN_SEC:
            break
    if not LONG_MIN_SEC <= total <= LONG_MAX_SEC:
        sys.exit(f"es_long: {total:.1f} s is outside {LONG_MIN_SEC}-{LONG_MAX_SEC} s")
    joined = work_dir / "es_long.wav"
    join_wavs([wav for _, wav in chosen], joined)
    encode(joined, CORPUS_DIR / "es_long.opus")
    reference = " ".join(row["raw"] for row, _ in chosen)
    return joined, entry("es_long.opus", "es", reference,
                         ",".join(row["id"] for row, _ in chosen))


def main():
    manifest = []
    with tempfile.TemporaryDirectory() as tmp:
        work_dir = Path(tmp)
        for cfg, prefix, language, count in LANGUAGES:
            # Spanish takes 8 more clips for es_long; build_long uses only what it needs.
            clips = stream_clips(cfg, count + (8 if prefix == "es" else 0), work_dir)
            for i, (row, wav) in enumerate(clips[:count], start=1):
                name = f"{prefix}_{i:02d}.opus"
                encode(wav, CORPUS_DIR / name)
                manifest.append(entry(name, language, row["raw"], row["id"]))
                print(name, flush=True)
            if prefix == "es":
                joined, long_entry = build_long(work_dir, clips[count:])
                manifest.append(long_entry)
                print("es_long.opus", flush=True)
                encode(joined, SPEED_CLIP, ["-t", str(SPEED_SEC)])
                print(SPEED_CLIP.relative_to(ROOT).as_posix(), flush=True)
    (CORPUS_DIR / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
