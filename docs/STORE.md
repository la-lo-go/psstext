# Store texts

## English

**Title:** Psstext: voice notes to text

**Short description (80 characters max):** Transcribe WhatsApp voice notes automatically, on your phone. Private.

**Full description:**

Cannot listen to a voice note now? Psstext writes it as text for you, automatically.

- Automatic: each new WhatsApp voice note becomes text with no action from you.
- Private: speech recognition runs on your phone. No audio and no text leave the device. No account, no analytics.
- Fast and accurate models: Whistle works at once. Download Canary, Parakeet or Whisper for more accuracy and more languages.
- Organized by chat, like WhatsApp. In groups, each note shows the sender.
- Powerful search: words, exact phrases, sender, chat, dates, duration, language, tags. Psstext also finds similar words when you make a typo.
- Translation for each chat, on the device.
- Player with the current word highlighted. Tap a word to go to it.
- Copy and share from the notification.
- Pin, favorites, tags, archive, Trash with undo, edit, transcribe again.
- Export, backup and restore. App lock.
- No minute limit.

Psstext needs notification access to know when a voice note arrives. It keeps only the chat name, sender, time and duration of voice notes. It never keeps the text of other messages.

Psstext is not affiliated with WhatsApp or Meta.

## Español

**Título:** Psstext: notas de voz a texto

**Descripción breve:** Transcribe las notas de voz de WhatsApp automáticamente, en tu móvil. Privado.

**Descripción completa:**

¿No puedes escuchar una nota de voz ahora? Psstext la escribe por ti, automáticamente.

- Automático: cada nota de voz nueva de WhatsApp se convierte en texto sin que hagas nada.
- Privado: el reconocimiento de voz funciona en tu móvil. Ni el audio ni el texto salen del dispositivo. Sin cuenta ni analíticas.
- Modelos rápidos y precisos: Whistle funciona desde el primer momento. Descarga Canary, Parakeet o Whisper para más precisión y más idiomas.
- Ordenado por chat, como WhatsApp. En los grupos, cada nota muestra quién la envió.
- Búsqueda potente: palabras, frases exactas, remitente, chat, fechas, duración, idioma, etiquetas. También encuentra palabras parecidas si te equivocas al escribir.
- Traducción por chat, en el dispositivo.
- Reproductor que resalta la palabra actual. Toca una palabra para ir a ella.
- Copia y comparte desde la notificación.
- Fijar, favoritos, etiquetas, archivo, papelera con deshacer, editar, volver a transcribir.
- Exportar, copia de seguridad y restaurar. Bloqueo de la app.
- Sin límite de minutos.

Psstext necesita acceso a las notificaciones para saber cuándo llega una nota de voz. Solo guarda el nombre del chat, el remitente, la hora y la duración de las notas de voz. Nunca guarda el texto de otros mensajes.

Psstext no está afiliada a WhatsApp ni a Meta.

## Notification listener explanation for Google Play review

Psstext uses `NotificationListenerService` for its core feature: automatic transcription of voice notes that the user receives in WhatsApp. When a WhatsApp notification of a voice note arrives, Psstext reads the chat name, sender, time and duration, then transcribes the matching file from the folder that the user selected. Psstext ignores all other notifications and never stores message text. All processing is on the device. The user can turn off automatic mode for each chat and can use share-in only. Demo video: to record before the Play release (docs/PLAN.md 13).
