# Fills the app database with fake chats and notes for UI review and screenshots. No audio, no real transcription.
# Usage: python scripts/seed-demo.py [serial]
# Constraint: the debug app must have run once on the device, so Room has created the schema.
# The script replaces all chats, notes, transcripts and tags. Settings and installed models stay.
import os, sqlite3, subprocess, sys, tempfile, time, unicodedata

SERIAL = sys.argv[1] if len(sys.argv) > 1 else "emulator-5554"
PKG = "dev.lalogo.psstext"
DB = "databases/psstext.db"
os.environ["MSYS_NO_PATHCONV"] = "1"


def adb(*args):
    return subprocess.run(["adb", "-s", SERIAL, *args], capture_output=True, check=True).stdout


def norm(text):
    plain = unicodedata.normalize("NFKD", text.lower())
    plain = "".join(c for c in plain if not unicodedata.combining(c))
    return " ".join("".join(c if c.isalnum() else " " for c in plain).split())


NOW = int(time.time() * 1000)
HOUR = 3_600_000
DAY = 24 * HOUR

# (key, title, isGroup, pinned, archived, muted, translateOn)
CHATS = [
    ("demo:familia", "Familia", 1, 1, 0, 0, 0),
    ("demo:ana", "Ana García", 0, 0, 0, 0, 0),
    ("demo:work", "Equipo Producto", 1, 0, 0, 1, 1),
    ("demo:marco", "Marco Rossi", 0, 0, 0, 0, 1),
    ("demo:gym", "Gimnasio", 1, 0, 1, 0, 0),
]

# (chat index, sender, hours ago, seconds, status, favorite, trashed, text, language, translation)
NOTES = [
    (0, "Mamá", 1, 34, "DONE", 1, 0, "Hola cariño, el domingo comemos en casa de la abuela a las dos. Trae el postre que te sale tan bien, el de limón.", "es", None),
    (0, "Papá", 3, 12, "DONE", 0, 0, "He dejado las llaves en el buzón. Llámame cuando llegues.", "es", None),
    (0, "Lucía", 0.2, 48, "RUNNING", 0, 0, None, None, None),
    (0, "Mamá", 26, 95, "DONE", 0, 0, "Te cuento lo del médico: todo bien, solo tengo que volver en tres meses para la revisión. No te preocupes, de verdad. Y dile a tu hermano que me llame, que lleva una semana sin dar señales de vida.", "es", None),
    (1, None, 2, 21, "DONE", 1, 0, "¿Quedamos mañana a las siete en la terraza de siempre? Si llueve vamos al bar de enfrente.", "es", None),
    (1, None, 5, 9, "FAILED", 0, 0, None, None, None),
    (1, None, 50, 63, "DONE", 0, 0, "Te paso la receta: dos tazas de harina, una de azúcar, tres huevos y la ralladura de un limón. Horno a ciento ochenta durante cuarenta minutos.", "es", None),
    (2, "Laura", 4, 72, "DONE", 0, 0, "The release candidate is ready. Please test the onboarding flow on small screens before Thursday.", "en", "La versión candidata está lista. Probad el flujo de bienvenida en pantallas pequeñas antes del jueves."),
    (2, "David", 6, 15, "QUEUED", 0, 0, None, None, None),
    (2, "Laura", 30, 40, "NEEDS_MODEL", 0, 0, None, None, None),
    (3, None, 8, 27, "DONE", 0, 0, "Ciao! Arrivo sabato mattina con il treno delle dieci. Mi vieni a prendere in stazione?", "it", "¡Hola! Llego el sábado por la mañana en el tren de las diez. ¿Me recoges en la estación?"),
    (0, "Papá", 5, 140, "DONE", 0, 0, "Os cuento el plan del viaje. Salimos el viernes a las ocho de la mañana desde casa, paramos a desayunar en Lerma y seguimos hasta Burgos. Allí comemos con los primos, que ya han reservado en el sitio de siempre. Por la tarde vamos a ver la catedral y el museo, y el sábado subimos al castillo si hace buen tiempo. Si llueve, tenemos plan B: el museo de la evolución humana, que a los pequeños les encantó la última vez. Volvemos el domingo después de comer, sin prisas. Traed ropa de abrigo, que por las noches refresca mucho, y algo de dinero suelto para el aparcamiento.", "es", None),
    (4, "Entrenador", 72, 18, "DONE", 0, 0, "Mañana la clase empieza a las ocho en punto. Traed agua y toalla.", "es", None),
    (1, None, 100, 11, "DONE", 0, 1, "Nada, era una prueba.", "es", None),
]

TAGS = {"receta": [6], "importante": [0, 4]}


def seed(path):
    c = sqlite3.connect(path)
    for table in ("note_tag", "tag", "transcript", "note", "chat", "hint"):
        c.execute(f"DELETE FROM {table}")
    c.execute("INSERT INTO transcript_fts(transcript_fts) VALUES ('rebuild')")
    c.execute("DELETE FROM sqlite_sequence")
    chat_ids = []
    for key, title, group, pinned, archived, muted, translate in CHATS:
        cur = c.execute(
            "INSERT INTO chat(source,key,title,isGroup,avatarPath,pinned,archived,autoOn,muted,languageLock,modelLock,translateOn,renamed)"
            " VALUES ('whatsapp',?,?,?,NULL,?,?,1,?,NULL,NULL,?,0)",
            (key, title, group, pinned, archived, muted, translate),
        )
        chat_ids.append(cur.lastrowid)
    note_ids = []
    for i, (chat, sender, ago, secs, status, fav, trashed, text, lang, translation) in enumerate(NOTES):
        at = NOW - int(ago * HOUR)
        cur = c.execute(
            "INSERT INTO note(chatId,sender,documentId,uri,receivedAt,durationMs,status,attribution,favorite,trashedAt,fileMissing,detail,usedFallbackModel)"
            " VALUES (?,?,?,?,?,?,?,'CONFIRMED',?,?,0,NULL,0)",
            (chat_ids[chat], sender, f"demo:{i}", f"content://demo/{i}.opus", at, secs * 1000, status, fav, NOW - DAY if trashed else None),
        )
        note_ids.append(cur.lastrowid)
        if text:
            c.execute(
                "INSERT INTO transcript(noteId,text,normText,language,modelId,wordsJson,edited,translation,normTranslation,translationLanguage,summary,normSummary,processingMs,createdAt,previousText)"
                " VALUES (?,?,?,?,'whistle',NULL,0,?,?,?,NULL,NULL,?,?,NULL)",
                (cur.lastrowid, text, norm(text), lang, translation, translation and norm(translation), translation and "es", secs * 300, at + 5000),
            )
    c.execute("INSERT INTO transcript_fts(transcript_fts) VALUES ('rebuild')")
    for name, notes in TAGS.items():
        tag = c.execute("INSERT INTO tag(name) VALUES (?)", (name,)).lastrowid
        c.executemany("INSERT INTO note_tag(noteId,tagId) VALUES (?,?)", [(note_ids[n], tag) for n in notes])
    c.commit()
    c.close()


def main():
    adb("shell", "am", "force-stop", PKG)
    tmp = tempfile.mkdtemp()
    local = os.path.join(tmp, "psstext.db")
    # Room keeps recent pages in the WAL. Pull the three files together, then fold the WAL into the main file.
    for suffix in ("", "-wal", "-shm"):
        part = subprocess.run(["adb", "-s", SERIAL, "exec-out", "run-as", PKG, "cat", DB + suffix], capture_output=True)
        if part.returncode == 0 and part.stdout:
            open(local + suffix, "wb").write(part.stdout)
    c = sqlite3.connect(local)
    c.execute("PRAGMA wal_checkpoint(TRUNCATE)")
    c.execute("PRAGMA journal_mode=DELETE")
    c.close()
    seed(local)
    # run-as cannot read stdin reliably. It can copy a file that adb pushed to /data/local/tmp.
    adb("push", local, "/data/local/tmp/psstext-seed.db")
    adb("shell", "run-as", PKG, "rm", "-f", DB + "-wal", DB + "-shm")
    adb("shell", "run-as", PKG, "cp", "/data/local/tmp/psstext-seed.db", DB)
    adb("shell", "rm", "/data/local/tmp/psstext-seed.db")
    print(f"Seeded {len(CHATS)} chats and {len(NOTES)} notes on {SERIAL}.")

main()
