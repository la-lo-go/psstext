# Download failures

Scope: `models/` (DownloadWorker, SpeedMeter, ModelManager, DownloadReceiver). Plan: `docs/PLAN.md` section 7.
Each line gives the failure and the required behavior.
The worker writes the error code to the output key `error`. The codes are: `network`, `storage`, `html`, `sha`, `length`, `model`, `http_<code>`.

## Network

| ID | Failure | Required behavior |
|---|---|---|
| D1 | No network when the user starts the download. | WorkManager keeps the job in the queue with a network constraint. The UI shows "Waiting for network". |
| D2 | Metered network (mobile data) and the "Wi-Fi only" setting is on. | The constraint is `UNMETERED`. The job waits for Wi-Fi. |
| D3 | The user starts a download on mobile data for one time. | Replace the waiting job with a job that has the `CONNECTED` constraint. The `.part` file keeps the bytes that are already downloaded. |
| D4 | The connection stops during a file. | Keep the `.part` file. Return `retry` (WorkManager backoff). After 3 attempts, fail with `network`. |
| D5 | Timeout on connect or on read, or another I/O error. | Same as D4. |
| D6 | The server returns 5xx, 408 or 429. | Same as D4. The code is `http_<code>`. |
| D7 | The server returns another 4xx (for example 404). | Fail with `http_<code>`. Do not retry. |
| D8 | The server returns an HTML page (captive portal, login page, error page). | `Content-Type` starts with `text/html`: fail with `html`. Do not write the body to the `.part` file. |
| D9 | The server redirects (Hugging Face to a CDN). | `HttpURLConnection` follows the redirect on HTTPS. It sends the `Range` header again. |
| D10 | Redirect from HTTPS to HTTP. | `HttpURLConnection` does not follow it. The 3xx code gives `http_<code>`. |

## Partial file and resume

| ID | Failure | Required behavior |
|---|---|---|
| D20 | A `.part` file exists from an earlier attempt. | Send `Range: bytes=<part length>-`. Read the `.part` file again to start the SHA-256 digest. |
| D21 | The server ignores `Range` and returns 200. | Reset the digest. Write the file again from byte 0. |
| D22 | The `.part` file has the full length (the process stopped before the hash check). | Do not send a request. Verify the `.part` file. |
| D23 | The server returns 416 (the range is not satisfiable). | Delete the `.part` file. Return `retry`. |
| D24 | The `.part` file is longer than the catalog length. | Delete it. Start from byte 0. |
| D25 | `Content-Length` is not the expected number of bytes (catalog length minus the `.part` length). | Delete the `.part` file. Fail with `length`. |
| D26 | The stream ends before the expected length. | Keep the `.part` file. Same as D4. |
| D27 | The stream gives more bytes than the catalog length. | Stop at the catalog length. Delete the `.part` file. Fail with `length`. |
| D28 | The user cancels the download. | WorkManager stops the coroutine. Keep the `.part` file for a later resume. |
| D29 | The system kills the process during a file. | Same as D20 on the next run. |

## Verification

| ID | Failure | Required behavior |
|---|---|---|
| D40 | The SHA-256 of a file is not the catalog value. | Delete the file. Fail with `sha`. |
| D41 | A file is complete from an earlier run. | A `.ok` marker next to the file shows that the hash was correct. Skip the file. Do not read it again. |
| D42 | A file has the correct length but no `.ok` marker (the process stopped after the rename). | Calculate the hash again. If it is correct, write the marker. If not, delete the file. |
| D43 | The catalog has a model ID that is not known, or the model is bundled. | Unknown ID: fail with `model`. Bundled: return success and do nothing. |

## Storage

| ID | Failure | Required behavior |
|---|---|---|
| D50 | Not sufficient free space for the remaining bytes of a file. | Before each file, check `StatFs` for the remaining bytes plus a 50 MB margin. Fail with `storage`. |
| D51 | A write fails (disk full, I/O error). | Fail with `storage`. Keep the `.part` file. |
| D52 | The rename from `.part` to the final name fails. | Fail with `storage`. |
| D53 | The user deletes the model during a download. | `delete` cancels the job first, then removes the folder and the row. |

## Foreground and notification

| ID | Failure | Required behavior |
|---|---|---|
| D60 | The system does not let the app start a foreground service (app in the background, API 31+). | Catch the exception. Continue the download as a normal job. |
| D61 | The user did not give `POST_NOTIFICATIONS`. | The download continues. The system does not show the notification. |
| D62 | Too many progress updates. | Update the progress and the notification at most one time each second. |

## After the download

| ID | Failure | Required behavior |
|---|---|---|
| D70 | The speed clip does not decode, or the engine does not load. | Save the model with the speed `null`. The download is a success. |
| D71 | The engine crashes in native code during the speed test. | A `.speed` marker in the model folder shows that a test started. On the next run, skip the test and save the speed `null`. Do not repeat the crash. |
| D72 | The default model is the bundled model. | Make the new model the default. |
| D73 | Notes wait with the status `NEEDS_MODEL`. | Put each note in the transcription queue again. The resolver selects the model again. |
| D74 | The user deletes the default model. | Make the bundled model the default. |
| D75 | The user tries to delete the bundled model. | Do nothing. |
