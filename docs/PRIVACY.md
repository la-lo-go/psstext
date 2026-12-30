# Psstext privacy policy

Last change: 2026-12-26. Psstext is an Android app by la-lo-go.

## Summary

Psstext transcribes your WhatsApp voice notes on your phone. No audio and no text leave your phone. Psstext has no account, no server and no ads. The developer receives no data from the app. A Google library in the app sends technical data to Google (see "Google ML Kit").

## Data that Psstext reads

| Data | Why | Where it stays |
|---|---|---|
| Voice note files in the WhatsApp voice notes folder that you select | To transcribe them. Psstext does not copy the files. It keeps a link to each file. | Your phone |
| Call recordings in the folder that you select (optional) | To transcribe them. Psstext does not record calls. It reads the contact name from the file name. | Your phone |
| WhatsApp notifications, also when the app is closed | To know when a voice note arrives and from which chat. Psstext keeps only the chat name, the sender name, the time, the duration and the chat picture. It does not keep the text of other messages. It deletes unused notification data after 24 hours. | Your phone |
| Audio files that you share to Psstext | To transcribe them. | Your phone |

## Data that Psstext makes

Transcripts, translations, summaries, tags and settings. They stay in the private storage of the app on your phone. Android does not include them in cloud backups. You can export them, share them or make a backup file. You select where the file goes.

## Network

Psstext uses the network only for:
- Speech models, from Hugging Face (huggingface.co) and GitHub (github.com), when you or a setting starts a download. The request contains no audio, no text and no account. As with every download, the server sees your IP address.
- Translation languages, through Google ML Kit, when you turn on translation for a chat.
- The technical data of Google ML Kit.

All these connections use HTTPS.

## Google ML Kit

Google ML Kit translates text, identifies its language and, on some phones, summarizes it. It does this on the phone. Google does not receive your audio or your text.
The library sends technical data to Google for diagnostics and usage analytics: phone model and Android version, app version, an identifier for the installation or the device, performance, error codes, and the languages in use. Google does not give this data to third parties. See https://developers.google.com/ml-kit/android-data-disclosure and https://developers.google.com/ml-kit/terms.

## Sharing

Psstext does not sell or share your data. Text leaves the app only when you copy, share or export it.

## Permissions

| Permission | Why |
|---|---|
| Notification access | To start a transcription when a voice note arrives. |
| Notifications | To show the transcript. |
| Internet, network state | To download models and translation languages. |
| Foreground service | Long transcriptions, downloads, and playback of a voice note from its notification. |
| Biometric | Optional app lock. Psstext never receives your biometric data. |

## Keep and delete your data

Psstext keeps your data until you delete it. You can delete a note, a chat or all data in the app. Deleted notes stay in the Trash until you empty it. You can also turn on the automatic delete of old notes: it then also empties the Trash after 30 days. To delete everything, use "Delete all chats" in Settings, clear the app data in Android Settings, or uninstall Psstext. Your WhatsApp files do not change.

## Children

Psstext is not made for children.

## Changes

A new version of this policy has a new date at the top. The current version is always on this page.

## Contact

https://github.com/la-lo-go/psstext/issues
