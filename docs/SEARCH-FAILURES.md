# Search failures

Scope: `search/` (normalization, query parser, SQL compiler, similar results). Plan: `docs/PLAN.md` section 8.
Each line gives the failure, the cause, and the required behavior. E2E-SEARCH (`SearchE2ETest`) checks the items with an ID.

## Input

| ID | Failure | Required behavior |
|---|---|---|
| S1 | Empty query, or only spaces. | Show no results and no error. Do not run SQL. |
| S2 | Unbalanced quote (`"hola mundo`). | Use the text after the quote to the end as the phrase. |
| S3 | Bad date (`since:2026-13-45`, `since:ayer`). | Ignore the operator. Show the operator as a chip with an error mark. The other terms still work. |
| S4 | Operator with no value (`from:`). | Ignore the operator. Do not match all notes because of it. |
| S5 | Only exclusions (`-hola`). | Start from all notes, then remove the excluded ones. |
| S6 | FTS reserved characters in the input (`*`, `^`, `(`, `)`, `:`, `NEAR`, `AND`, `NOT`). | Normalization removes all characters that are not letters or digits. Operator words are lower case after normalization, so FTS reads them as terms. |
| S7 | Accents and case (`Cumpleaños` vs `cumpleanos`). | Apply the same normalization to the stored text and to the query. |
| S8 | Punctuation inside a word (`¿qué?`, `hola,`). | Normalization replaces punctuation with a space. |
| S9 | Unknown operator (`foo:bar`). | Search for the words `foo` and `bar`. |
| S10 | `OR` at the start or at the end. | Ignore it. |
| S11 | Lower-case `or` is a normal word. | Only upper-case `OR` joins terms. |
| S12 | Word prefix (`cumple` must find `cumpleaños`). | Each word is an FTS prefix term (`cumple*`). |
| S13 | Name with accents in `from:` (`from:ines` vs "Inés"). | Compare normalized names in Kotlin, then filter by the exact IDs in SQL. The value must match at the start of a word of the name. A name that matches no chat and no sender gives no notes. |
| S14 | Time range over midnight (`time:22:00-02:00`). | Match times after the start or before the end. Both ends are included. SQLite `localtime` gives the time of day in the device time zone. |
| S15 | `until:` date is inclusive. | Use the end of that day in the local time zone. |
| S16 | `since:7d`, `since:today`. | Relative dates from the current local date. `Nd` is the date N days before today. `since:` starts at the start of that day. `until:` stops at the end of that day. |
| S17 | Phrase match must respect word order. | Use an FTS phrase query on normalized text. |
| S18 | `is:` with an unknown flag. | Ignore it and mark the chip. |
| S19 | Bad `time:` or `dur:` value (`time:25:00-26:00`, `dur:>abc`). | Ignore the operator and mark the chip, as in S3. |

## Data

| ID | Failure | Required behavior |
|---|---|---|
| S20 | Trashed notes appear in results. | Always filter `trashedAt IS NULL`. |
| S21 | Notes with no transcript (queued, failed). | Text terms do not match them. Operators (for example `is:failed`) do match them. |
| S22 | A translation or a summary holds the match. | The FTS table indexes `normText`, `normTranslation` and `normSummary`. |
| S23 | An edit of the text does not change the index. | Room triggers keep the external-content FTS table in sync on update. E2E checks a search after an edit (H6). |
| S24 | Too many results. | Limit to 500 rows, newest first. |
| S25 | Scripts with no spaces (Japanese). | Known limit: the FTS4 simple tokenizer makes one token of a run of letters. Prefix search finds the start of that run only. |

## Similar results

| ID | Failure | Required behavior |
|---|---|---|
| S30 | Typo with no exact result (`cumpleanyos`). | Find vocabulary words that share trigrams. Keep the words at edit distance 1 or 2. |
| S31 | Spanish spelling variants (`baca`/`vaca`, `yamar`/`llamar`, `ola`/`hola`, `sapato`/`zapato`). | Same phonetic key: b = v, ll = y, silent h, c and z = s before e and i, z = s. |
| S32 | Words shorter than 3 letters. | No trigram lookup. Phonetic lookup only. |
| S33 | A similar word gives no results. | Show nothing for it. Do not show an empty section. |
| S34 | Exact results exist. | Do not run the similar search. |
| S35 | The vocabulary is empty or old. | The code that saves a transcript, a translation, or a summary must call `Vocabulary.add` with the normalized text. Words are never removed. A similar word with no live note gives nothing (S33). |
| S36 | Too many similar words make too many queries. | Keep at most 5 candidate words for each query word. |
