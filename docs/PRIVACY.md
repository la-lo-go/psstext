# Psstext privacy policy

Last change: 2026-10-06.

## Summary

Psstext transcribes your WhatsApp voice notes on your phone. No audio and no text leave your phone. Psstext has no account, no server, no analytics and no crash reporter.

## Data that Psstext reads

| Data | Why | Where it stays |
|---|---|---|
| Voice note files in the WhatsApp voice notes folder that you select | To transcribe them. Psstext does not copy the files. It keeps a link to each file. | Your phone |
| WhatsApp notifications about voice notes | To know when a voice note arrives and from which chat. Psstext keeps only the chat name, the sender name, the time, the duration and the chat picture. It does not keep the text of other messages. Unused data is deleted after 24 hours. | Your phone |
| Audio files that you share to Psstext | To transcribe them. | Your phone |

## Data that Psstext makes

Transcripts, translations, summaries, tags and settings. They stay in the app storage on your phone. Android does not include them in cloud backups (`allowBackup` is off). You can export them or make a backup file. You select where the file goes.

## Network

Psstext uses the network only to download:
- Speech models, from Hugging Face (huggingface.co). The request contains the file name only.
- Translation languages, through Google ML Kit, when you turn on translation for a chat.

Google ML Kit (translation and language identification) is a Google library that runs on the phone. Google can collect usage data about the library itself, but not your audio or text. See the Google ML Kit terms: https://developers.google.com/ml-kit/terms.

## Permissions

| Permission | Why |
|---|---|
| Notification access | To start a transcription when a voice note arrives. |
| Notifications | To show the transcript. |
| Internet, network state | To download models and translation languages. |
| Foreground service | Long transcriptions and downloads. |
| Biometric | Optional app lock. |

## Delete your data

Clear the app data in Android Settings, or uninstall Psstext. This deletes all transcripts and models. Your WhatsApp files do not change.

## Contact

https://github.com/la-lo-go/psstext/issues
