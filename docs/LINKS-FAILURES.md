# Smart link failures

Scope: `ui/components/SmartText.kt` and its use in the note text of the chat screen. Dates, addresses, phone numbers, emails and URLs in a transcript become links.
Each line gives the failure, the cause, and the required behavior.

| ID | Failure | Required behavior |
|---|---|---|
| L1 | `generateLinks` runs on the main thread and is slow (it loads a model the first time). | Run it on `Dispatchers.Default`. Show the plain text first. Add the links when the result comes. |
| L2 | The system classifier gives no links for the language of the text, or the device has no classifier. | Fall back to `Patterns.WEB_URL`, `Patterns.EMAIL_ADDRESS` and `Patterns.PHONE` (a phone needs 7 digits or more). Dates and addresses have no fallback. |
| L3 | The text is longer than `TextClassifier.getMaxGenerateLinksTextLength()`. | Send only that length. The rest has no links. |
| L4 | A link and the word highlight of the player, or the search highlight, on the same chars. | The link is an extra span layer. The highlight styles stay. |
| L5 | A tap on a link starts the wrong action, or no app can open the intent. | Use the action of `classifyText` for the link. If no activity resolves it, show a short message "No app can open this". |
| L6 | A long press on the note text opens the note menu. | A tap on a link opens the link. A tap on other text and the long press keep their actions. |
| L7 | A false link (a number that is not a phone). | Known limit. The link only opens an app; it changes no data. |
| L8 | The text changes (edit, transcribe again, translation shown). | The cache key is the text. A new text gets new links. |
| L9 | A hidden note (`docs/CLASSIFY-FAILURES.md` K54). | No links until the user shows the text. |
| L10 | Privacy: the classifier sends text off the device. | The system `TextClassifier` runs on the device. The app sends no text to a network service. |
