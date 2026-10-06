# E2E speech corpus

## 1. Purpose
The E2E tests use this corpus to measure transcription quality (WER, CER) and speed (RTF).
The corpus is small. It is in the repository.

Each clip has the WhatsApp voice note format:
- Container: Ogg. Extension: `.opus`.
- Codec: Opus (`libopus`), VoIP mode, 24 kbps.
- Mono, 16 kHz input sample rate.

Note: `ffprobe` shows a sample rate of 48000 Hz for each Opus stream, because the Opus decoder always runs at 48 kHz. The `OpusHead` header of each file has the input sample rate 16000 Hz.

## 2. Source and license
All clips come from FLEURS, the `dev` split.

| Source | License | Attribution |
|---|---|---|
| FLEURS (`google/fleurs` on Hugging Face) | CC-BY-4.0 | Conneau, A., Ma, M., Khanuja, S., Zhang, Y., Axelrod, V., Dalmia, S., Riesa, J., Rivera, C., Bapna, A. "FLEURS: Few-shot Learning Evaluation of Universal Representations of Speech." 2022. Google. https://arxiv.org/abs/2205.12446 |

Changes from the source: the script converts the audio to Ogg Opus. For `es_long.opus` and `speed_clip.opus`, it also joins clips and cuts the audio.

## 3. Files
`e2e/corpus/manifest.json` has one entry for each clip: `file`, `language`, `reference` (the FLEURS raw transcription), `durationSec`, `source`, `license`, `fleursId`.

| File | Language | Duration (s) | FLEURS id |
|---|---|---|---|
| `es_01.opus` | es | 8.41 | 1615 |
| `es_02.opus` | es | 12.13 | 1510 |
| `es_03.opus` | es | 9.19 | 1599 |
| `es_04.opus` | es | 13.69 | 1589 |
| `es_long.opus` | es | 54.35 | 1516, 1638, 1515, 1596, 1633 |
| `en_01.opus` | en | 6.55 | 1548 |
| `en_02.opus` | en | 7.93 | 1510 |
| `en_03.opus` | en | 4.15 | 1578 |
| `en_04.opus` | en | 4.93 | 1652 |
| `de_01.opus` | de | 12.97 | 1586 |
| `de_02.opus` | de | 11.35 | 1588 |
| `de_03.opus` | de | 9.01 | 1581 |
| `fr_01.opus` | fr | 14.47 | 1524 |
| `fr_02.opus` | fr | 6.01 | 1570 |
| `fr_03.opus` | fr | 7.87 | 1533 |
| `it_01.opus` | it | 7.51 | 1560 |
| `it_02.opus` | it | 8.47 | 1513 |
| `pt_01.opus` | pt | 11.83 | 1565 |
| `pt_02.opus` | pt | 14.59 | 1550 |
| `ja_01.opus` | ja | 11.11 | 1519 |
| `ja_02.opus` | ja | 7.99 | 1607 |

Special files:
- `es_long.opus` has 5 Spanish clips with 0.7 s of silence between them. It is longer than 40 s, so it tests VAD chunking. Its reference is the 5 transcriptions, joined with a space.
- `app/src/main/assets/speed_clip.opus` is the first 10.0 s of `es_long.opus` audio. The app uses it to measure the speed of a model on the device. It has no reference text. It is not in the manifest.

## 4. Selection rules
- The script uses the `dev` split of each FLEURS configuration: `es_419`, `en_us`, `de_de`, `fr_fr`, `it_it`, `pt_br`, `ja_jp`.
- It takes the first archive members, in archive order, that have a duration from 4 s to 15 s.
- It skips a member if its FLEURS id (sentence) is already in the corpus for that language. FLEURS has more than one speaker for each sentence.
- `es_long.opus` uses the Spanish clips that come after `es_04.opus`. The script adds clips until the total is 50 s or more. The total must be 70 s or less.

## 5. Regenerate the corpus
Requirements: Python 3.10 or later (standard library only), `ffmpeg` and `ffprobe` on `PATH`, and internet access.

```
python tools/fetch_corpus.py
```

The script:
1. Downloads `dev.tsv` for each language.
2. Streams `audio/dev.tar.gz` and stops when it has sufficient clips. It does not download the full archive.
3. Writes the `.opus` files to `e2e/corpus/` and the speed clip to `app/src/main/assets/`.
4. Writes `e2e/corpus/manifest.json`.

The selection is deterministic. A different `ffmpeg` or `libopus` version can give different bytes, but the same clips and references.

## 4. Format clips

`e2e/corpus/formats/` has the same speech in other audio formats, for E2E-FORMATS. They are not in `manifest.json`: the WER benchmark does not use them.

| File | Codec | Source clip |
|---|---|---|
| `es_01.amr` | AMR narrowband, 8 kHz, 12.2 kbps | `es_01.opus` |
| `es_02.amr` | AMR narrowband, 8 kHz, 12.2 kbps | `es_02.opus` |
| `es_01.awb` | AMR wideband, 16 kHz, 23.85 kbps | `es_01.opus` |
| `es_01.m4a` | AAC, 32 kbps | `es_01.opus` |
| `es_01.mp3` | MP3, 32 kbps | `es_01.opus` |
| `es_01.3gp` | AMR narrowband in 3GP | `es_01.opus` |
| `not_audio.txt` | A text file, for the refusal of a share with no audio | |

They come from the FLEURS clip of the same name (CC-BY-4.0) with `ffmpeg`.

