# GetItDone

Schlanke Self-Hosting-Anwendung für **Reintext-Notizen und Todos** (ohne Textformatierung) mit **Multi-User-Unterstützung**, **Web-Frontend**, **Docker-/Podman-Backend** und **nativer Android-App**.

## Funktionen

- **Notizen & Todos (Reintext):** Keine Textformatierung; `http://`/`https://`-URLs im Text werden automatisch erkannt und klickbar dargestellt.
- **Multi-User & Rollen:** Benutzerkonten werden ausschließlich durch Administratoren angelegt, deaktiviert oder zurückgesetzt.
- **Gemeinsame Todos & Aufgabenvergabe:** Einträge können privat bleiben, für alle freigegeben werden, gezielt mit einzelnen Nutzern geteilt und an einen Benutzer vergeben werden.
- **Prioritäten, Fokus & Mikro-Schritte:** Vier Prioritätsstufen (`Dringend`, `Hoch`, `Mittel`, `Niedrig`), eigene **Heute**-Fokusansicht (ideal bis 3 Aufgaben), **Brain Dump** (1-Feld-Schnelleingabe), **Parkplatz** für „Irgendwann“-Ideen, **Aufwand**-Tags (`< 5 Min`, `Fokus nötig`), optionale **Fälligkeiten/Erinnerungen** sowie abhakbare **Teilschritte** direkt im Todo.
- **Kategorien:** Farblich markierte Kategorien anlegen und Notizen/Todos zuweisen sowie danach filtern.
- **Bild-Upload:** PNG, JPEG, GIF und WebP (Dateiauswahl, Drag & Drop oder Strg+V/Zwischenablage) werden im persistenten Volume gespeichert und nur für berechtigte Benutzer ausgeliefert.
- **Android-App (Kotlin / Jetpack Compose):** Unterstützt das Android-**Teilen-Menü** für URLs/Text und Bilder aus anderen Apps, **Homescreen-Widget & App-Shortcuts** (inkl. „Foto → Todo“), **lokale Erinnerungen mit Snooze** (*Erledigt*, *+30 Min*, *Morgen 09:00*), **dauerhafte Anmeldung (180 Tage mit automatischer Verlängerung)**, optionale **Fingerabdruck-Entsperrung** sowie **Offline-Fähigkeit mit Outbox-Synchronisation** (lokale SQLite-Datenbank, Bild-Disk-Cache, automatischer Sync bei Netzrückkehr und `client_uuid`-Idempotenz).

## Container-Betrieb (Docker / Podman)

1. Konfiguration anlegen:
   ```bash
   cp .env.example .env
   # GETITDONE_SECRET_KEY und GETITDONE_ADMIN_PASSWORD in .env setzen
   ```
2. Container bauen und starten (je nach System mit `docker compose` oder `podman compose`):
   ```bash
   docker compose up -d --build
   # oder:
   podman compose up -d --build
   ```
3. Web-Oberfläche im Browser öffnen: `http://localhost:8080`

Alle Daten (SQLite-Datenbank `getitdone.db` und hochgeladene Bilder unter `uploads/`) liegen persistent im Volume `getitdone_data` (`/app/data`).

> Hinweis: Falls `GETITDONE_ADMIN_PASSWORD` beim allerersten Start leer bleibt, erzeugt das Backend ein zufälliges Einmal-Passwort und gibt es einmalig im Container-Log aus.

## Lokale Tests (Backend)

```bash
python3 -m venv .venv
.venv/bin/pip install -r backend/requirements.txt
.venv/bin/pytest backend/tests
```

## Android-App bauen

```bash
cd android
./gradlew assembleDebug
```

Das erzeugte APK liegt anschließend unter `android/app/build/outputs/apk/debug/app-debug.apk`.
Im Android-Emulator ist der Host-Rechner typischerweise über `http://10.0.2.2:8080` erreichbar, auf einem echten Gerät über die LAN-IP oder Domain des Servers.
