# Video Editor – Projektstatus

**Version:** 0.2.0 (Medienmanagement)
**Stand:** 07.12.2026
**Plattform:** Android 8.0+ (minSdk 26, targetSdk 35) · Kotlin 2.1 · Jetpack Compose (Material 3) · Media3 1.6

---

## 1. Ausbaustufen

| Version | Inhalt |
|---|---|
| 0.1.0 | Grundgerüst: modulare Architektur, Dark-Mode-Oberfläche, Projekte, Schnittoberfläche (Hoch/Quer), Timeline, Werkzeugleiste, Einstellungen |
| **0.2.0** | **Medienmanagement:** Import über den Dateimanager, Medienpool mit Vorschaubildern und Dateiinformationen, Player mit Ton und Vollbild, Medien zur Timeline hinzufügen, Gerätetests auf dem Emulator |

## 2. Was funktioniert

### 2.1 Medienmanagement (neu in 0.2.0)

| Bereich | Stand |
|---|---|
| **Import** | Android-Dateimanager (Storage Access Framework), Mehrfachauswahl. Formate: **MP4, MOV, WAV, MP3, AAC (.aac/.m4a), JPG, PNG**. Die Erkennung prüft zuerst die Dateiendung, dann den MIME-Typ. Nicht unterstützte Dateien (z. B. MKV, GIF) werden mit Namen gemeldet, Duplikate übersprungen, beschädigte Dateien als „nicht lesbar“ gemeldet. Fortschrittsanzeige „Importiere 2 von 5 …“. |
| **Dateizugriff** | Dateien werden **nicht kopiert**. Gespeichert wird ein dauerhafter Lesezugriff auf den URI (`takePersistableUriPermission`). Fehlt eine Datei später, zeigt der Pool „Offline“. |
| **Metadaten** | Format, MIME-Typ, Dateigröße, Dauer, Auflösung (rotationskorrigiert, auch Exif bei JPG), Bildrate, Video-Codec, Audio-Codec, Abtastrate, Kanäle, Bitrate, Importzeitpunkt. |
| **Medienpool** | Raster mit Vorschaubildern, Format-, Dauer- und Offline-Etiketten. Filter Alle/Video/Audio/Bilder mit Anzahl. Langes Drücken startet die Mehrfachauswahl („Zur Timeline“, „Entfernen“). Kontextmenü je Medium. Anzeige, wie oft ein Medium in der Timeline verwendet wird. Entfernen fragt nach, wenn Clips betroffen sind. |
| **Vorschaubilder** | Video: Einzelbild bei 10 % (max. 1 s), direkt verkleinert dekodiert. Bild: Dekodierung mit `inSampleSize`, Exif-Drehung, Transparenz auf dunklem Grund. Audio: eingebettetes Cover, sonst Symbol. |
| **Player** | Media3 ExoPlayer mit Hardware-Dekodierung. Play/Pause (auch Tippen aufs Bild), Abspielposition (m:ss.z) und Gesamtdauer, Fortschrittsregler (beim Ziehen schnelles Springen zum Keyframe, beim Loslassen exakt), ±5 s, Stummschalten, Wiederholen am Ende. **Ton** über AudioTrack mit Audiofokus; Pause beim Abziehen von Kopfhörern. |
| **Vollbild** | System-Leisten ausgeblendet. Querformat-Videos drehen automatisch ins Querformat. Steuerelemente blenden sich während der Wiedergabe nach 3 s aus und kommen per Tippen zurück. Zurück-Taste verlässt das Vollbild. Bildschirm bleibt während der Wiedergabe an. |
| **Bild- und Audioansicht** | Bilder eingepasst, bis 2048 px. Audio mit Cover/Symbol und vollständiger Transportleiste. |
| **Dateiinformationen** | Detailbereich im Player: Datei, Video/Bild, Audio, Status und Verwendung in der Timeline. Im Hochformat unter dem Bild, im Querformat als Seitenleiste. |
| **Zur Timeline** | Aus dem Pool (einzeln oder Mehrfachauswahl, in Import-Reihenfolge) oder direkt aus dem Player. Video → V1 und Originalton verknüpft auf A1; Audio → A2; Bilder → V1 mit 5 s. Der Editor übernimmt die Änderung sofort und kann sie rückgängig machen. |

### 2.2 Grundgerüst (seit 0.1.0)

| Bereich | Stand |
|---|---|
| **Startbildschirm** | Letzte Projekte, Schnellaktionen „Neues Projekt“ / „Projekt öffnen“, Kontextmenü |
| **Neues Projekt** | Seitenverhältnis (16:9, 9:16, 1:1, 4:5, 21:9), Auflösung (720p bis 4K), Bildrate (23,976 bis 60 fps) |
| **Projekte öffnen** | Suche, Sortierung, Löschen |
| **Schnittoberfläche** | Layout im Stil von Resolve, Hoch- und Querformat. Werkzeug **„Medien“** öffnet den Medienpool. |
| **Timeline** | 4 Spuren, Lineal bis auf Einzelbilder, Scrubben, Pinch-Zoom, Auswahl, Teilen, Löschen, Undo/Redo, Spur stumm/aus/gesperrt |
| **Projekteinstellungen** | Video- und Audioformat, Infos, Löschen |
| **Speicherung** | Jede Änderung sofort und atomar als JSON (`files/projects/*.vep.json`). Ältere Projektdateien bleiben lesbar. |

## 3. Architektur

### 3.1 Module

```
app                     Einstieg, Navigation, manuelle DI (AppContainer), Gerätetests (androidTest)
│
├── feature/projects    Startbildschirm + Projektbrowser
├── feature/newproject  Neues Projekt anlegen
├── feature/editor      Schnittoberfläche: Viewer, Transport, Timeline, Werkzeuge
├── feature/settings    Projekteinstellungen
├── feature/media       Medienpool + Player (neu)
│
├── core/designsystem   Theme, Komponenten, AsyncFileImage + Speicher-Cache für Bilder
├── core/data           ProjectRepository + FileProjectRepository (JSON)
├── core/model          Reines Kotlin: Projekt, Timeline, MediaAsset, MediaFileFormat, MediaInfo, TimelineOps
│
├── engine/api          Reines Kotlin: Engine-Schnittstellen inkl. MediaServices
├── engine/android      Android-Implementierung (Bordmittel + Media3)
│
└── tools/screenshots   Screenshot-Tests aller Bildschirme (Paparazzi, ohne Gerät)
```

**Abhängigkeitsregeln**

- `core/model`, `core/data` und `engine/api` sind **reine JVM-Module ohne Android**.
- Feature-Module kennen nur `core/*` und `engine/api`, nie eine konkrete Implementierung. Auch
  `feature/media` kennt weder ExoPlayer noch `MediaMetadataRetriever`.
- Nur `app` verdrahtet konkrete Klassen (`AppContainer`).
- Jeder Bildschirm besteht aus einem Wrapper (ViewModel, Dialoge, Effekte) und einem
  **zustandslosen** Inhalt (`MediaPoolContent`, `MediaPlayerContent` usw.). Plattformabhängiges wie
  Vorschaubild oder Videofläche wird als Composable-Slot hineingereicht. So lassen sich die Inhalte
  ohne Gerät rendern.

### 3.2 Datenfluss

```
UI (Compose) ──Aktion──▶ ViewModel ──TimelineOps──▶ neuer Project-Stand (revision + 1)
     ▲                       │
     │ StateFlow             ├──▶ Engine.load(project)
     └───────────────────────┴──▶ Repository.saveProject(...) ──▶ observeProject() aller Bildschirme
```

- Das Modell ist unveränderlich. Undo/Redo ist ein Stapel von Timeline-Ständen.
- **Projekt-Revision (neu):** Jede Speicherung erhöht `Project.revision`. Medienpool, Player und
  Editor arbeiten auf demselben Projekt. Der Editor übernimmt nur Stände mit **höherer** Revision.
  Eigene, verzögert zurückkommende Speicherungen überschreiben so nie eine neuere Bearbeitung,
  und fremde Änderungen, etwa „Zur Timeline“ aus dem Pool, kommen zuverlässig an.
- Alle Zeiten sind Mikrosekunden, Bildraten sind Brüche.

### 3.3 Engine-Schnittstellen (`engine/api`)

| Schnittstelle | Aufgabe | Implementierung (`engine/android`) |
|---|---|---|
| `MediaServices` | Bündelt die Mediendienste für Pool und Player | `AndroidMediaServices` |
| `MediaProbe` | Format erkennen, Metadaten lesen (`ProbeResult`: Success/Unsupported/Unreadable), Zugriff sichern, Verfügbarkeit prüfen | `AndroidMediaProbe`: MediaExtractor + MediaMetadataRetriever + BitmapFactory/Exif |
| `ThumbnailProvider` | Vorschaubild als Pfad zu einer gecachten JPEG-Datei | `AndroidThumbnailProvider` |
| `PreviewPlayer` | Wiedergabe eines Mediums: Status, Position, Dauer, Puffer, Videogröße, Spuren, Ton aus, Fehler | `Media3PreviewPlayer` (ExoPlayer) |
| `RenderTarget` | Plattformneutrale Bildausgabe (`handle` = `android.view.Surface`) | TextureView-Surface aus `feature/media` |
| `PlaybackEngine` | Timeline-Wiedergabe | `SimulatedPlaybackEngine` (noch ohne Bild/Ton) |
| `AudioEngine`, `ExportEngine` | Mischung, Export | Platzhalter |

### 3.4 Stabilität und Speichermanagement

- **Player-Lebenszyklus:** Ein Player pro Player-Bildschirm, im ViewModel gehalten. Er übersteht so
  Drehungen ohne Unterbrechung und wird in `onCleared()` vollständig freigegeben. Der ExoPlayer
  entsteht erst beim ersten `open()`. Pause bei `ON_PAUSE`, Positionsabfrage nur während der
  Wiedergabe (alle 50 ms).
- **Puffer:** Für lokale Dateien bewusst klein, 2,5 bis 15 s statt der Standardwerte bis 50 s.
- **Springen in MP3/ADTS-AAC** ohne Sprungtabelle über Constant-Bitrate-Seeking.
- **Bildfläche:** `TextureView`, damit Überblendungen, Vollbildwechsel und darüberliegende
  Steuerelemente korrekt dargestellt werden. Beim Wechsel der Fläche wird nur die alte Ausgabe gelöst
  (`detachRenderTarget`), nie versehentlich die neue.
- **Vorschaubilder:**
  - nie in voller Auflösung dekodiert (`getScaledFrameAtTime`, `inSampleSize`)
  - höchstens 2 Dekodierungen gleichzeitig, pro Medium nur eine (Mutex)
  - Bitmaps nach dem Schreiben sofort freigegeben
  - JPEG-Festplatten-Cache bis 64 MB, älteste Dateien zuerst gelöscht
  - im UI ein LRU-Speicher-Cache mit 1/16 des Heaps, nach echten Pixelbytes bemessen
  - große Einzelbilder (Bildansicht) umgehen den Cache
  - „kein Bild vorhanden“ wird gemerkt, damit z. B. Audio ohne Cover nicht ständig neu geprüft wird
- **Fehlerfälle:** Fehlende Datei, entzogene Berechtigung, nicht dekodierbares Format und beschädigter
  Container führen zu verständlichen Meldungen statt Abstürzen.

### 3.5 Technische Eckdaten

| | |
|---|---|
| Build | Gradle 8.14.3, AGP 8.10.1, Version-Catalog |
| UI | Compose BOM 2025.05.00, Material 3, Navigation Compose 2.9 (typsichere Routen) |
| Medien | Media3 ExoPlayer 1.6.1; Android MediaExtractor/MediaMetadataRetriever |
| Persistenz | kotlinx.serialization (JSON), atomar, abwärtskompatibel |
| Release-Build | R8 + Ressourcen-Shrinking (APK ca. 2 MB) |

## 4. Tests

| Ebene | Inhalt |
|---|---|
| **Unit-Tests (JVM)** | Timeline-Operationen, Timecode, Formate, **Formaterkennung** (Endung, MIME, Vorrang, Ablehnung), **Medienbeschreibungen**, Medium entfernen, Lesbarkeit alter Projektdateien, Repository |
| **Screenshots (Paparazzi)** | 21 Bildschirmzustände, darunter Medienpool (Raster, Auswahl im Querformat, Audio-Filter, Import läuft), Player (Video hoch/quer, Hochkant-Video, Vollbild, Audio, Bild) |
| **Gerätetests (Emulator, Android 10)** | Mit echten, per ffmpeg erzeugten Dateien in allen 7 Formaten (`app/src/androidTest/assets/media`). Siehe unten. |

**Gerätetests im Detail**

- `MediaEngineDeviceTest.probeReadsAllSupportedFormats`: Format, Typ, Dauer (±150 ms),
  Auflösung, Bildrate, Abtastrate, Kanäle und Codecs aller 7 Formate
- `…probeRejectsUnsupportedAndBrokenFiles`: MKV wird abgelehnt, eine beschädigte MP4 als unlesbar
  gemeldet, eine gelöschte Datei als nicht verfügbar erkannt
- `…thumbnailsAreSmallAndCached`: höchstens 320 px, Ausrichtung korrekt, unter 60 KB,
  zweiter Aufruf aus dem Cache, Audio ohne Cover ohne Fehler
- `…playerPlaysVideoAndAudioFormatsWithSound`: MP4, MOV, WAV, MP3 und AAC werden abgespielt, mit
  ausgewählter Tonspur und laufender Audio-Uhr. Geprüft werden außerdem Pause, exaktes Springen,
  Stummschalten und das Ende der Wiedergabe.
- `…brokenFileReportsPlaybackError`: Fehlerstatus mit Meldung statt Absturz
- `MediaWorkflowUiTest`: bedient die echte App. Projekt öffnen → Medien → alle 7 Medien im Pool →
  Video abspielen (Position läuft) → Vollbild → Pause (Position steht) → zur Timeline (Clip auf V1 und
  A1) → Nutzung im Pool sichtbar → Audio abspielen → Bild ansehen → Clip im Editor. Dabei entstehen
  Bildschirmfotos vom Gerät.

Nicht automatisiert ist die Auswahl im System-Dateimanager selbst (fremde System-UI). Die Tests
nutzen dieselbe Import-Logik mit Dateien aus dem App-Cache.

**Durch die Gerätetests gefundener und behobener Fehler:** JPG und PNG wurden beim Import als
„nicht lesbar“ gemeldet, weil das Auslesen der Bildgröße (`inJustDecodeBounds`) absichtlich `null`
liefert. Außerdem überdeckte die zunächst verwendete `SurfaceView` die Kopfzeile des Players.

## 5. Build & Installation

Jeder Push auf `main` startet `.github/workflows/android.yml`:

1. Unit-Tests, `assembleDebug`, `assembleRelease`, Test-APK
2. Paparazzi-Screenshots (`Screenshots-<Nr>.zip`)
3. Android-Emulator (API 29, Pixel 6) starten, Gerätetests ausführen
4. Vorab-Release `build-<Nr>` mit APKs, `Geraetetests-<Nr>.txt` (Ergebnisliste),
   `Geraete-Screenshots-<Nr>.zip` und `Geraete-Logcat-<Nr>.txt`
5. Der Lauf schlägt fehl, wenn ein Gerätetest fehlschlägt. Das Release wird trotzdem
   veröffentlicht, die Ergebnisliste zeigt dann, was nicht bestanden hat.

**Installieren:** `VideoEditor-<Nr>.apk` aus dem neuesten Release öffnen (Installation aus
unbekannten Quellen erlauben). Release-Builds sind mit dem öffentlichen Vorschau-Schlüssel
`keystore/preview.jks` signiert und lassen sich übereinander installieren. Vor einer
Store-Veröffentlichung ist er durch einen geheimen Schlüssel zu ersetzen.

**Lokal:** `./gradlew assembleRelease`; Gerätetests mit `./gradlew connectedDebugAndroidTest`.

## 6. Bekannte Einschränkungen

- Die **Timeline-Wiedergabe** im Editor ist weiterhin simuliert. Echtes Bild und echter Ton gibt es
  bisher im Medien-Player (Quell-Monitor), noch nicht im Timeline-Viewer.
- Clips lassen sich noch nicht verschieben oder trimmen. Hinzufügen hängt hinten an.
- Persistente URI-Berechtigungen sind von Android begrenzt (128 bzw. 512 je App). Beim Entfernen
  eines Mediums wird die Berechtigung noch nicht zurückgegeben.
- Keine Wellenformen für Audio und keine Filmstreifen in Clips.
- Kein Export. Texte stehen noch direkt im Code, nicht in `strings.xml`.

## 7. Nächste Schritte (Vorschlag)

1. **Timeline-Engine mit Media3:** echte Wiedergabe der Timeline im Editor-Viewer (Composition aus
   V1/A1/A2), Vorschaubilder auf den Clips.
2. **Timeline-Bearbeitung:** Verschieben, Trimmen, Snapping, Ripple, Drag & Drop aus dem Medienpool.
3. **Audio:** Wellenformen, Pegelanzeige, Lautstärke pro Clip und Spur.
4. **Medienpool:** Ordner/Bins, Sortierung, Suche, Proxy-Erzeugung für 4K, URI-Berechtigungen
   beim Entfernen freigeben.
5. **Export** mit Media3 Transformer und Foreground-Service.

## 8. Verzeichnisübersicht

```
.github/workflows/android.yml       CI: Tests, APKs, Screenshots, Emulator-Gerätetests, Release
app/src/androidTest/                Gerätetests + Testmedien (MP4, MOV, WAV, MP3, AAC, JPG, PNG)
core/model/                         Projekt, Timeline, MediaAsset, MediaFileFormat, MediaInfo (+ Tests)
core/data/                          ProjectRepository, FileProjectRepository (+ Tests)
core/designsystem/                  Theme, Komponenten, AsyncFileImage/ImageMemoryCache
engine/api/                         Schnittstellen: MediaServices, MediaProbe, ThumbnailProvider, PreviewPlayer …
engine/android/                     AndroidMediaProbe, AndroidThumbnailProvider, Media3PreviewPlayer, Preview-Engine
feature/media/                      MediaPoolScreen, MediaPlayerScreen (+ ViewModels)
feature/editor/ … feature/settings/ Übrige Bildschirme
tools/screenshots/                  Paparazzi-Screenshot-Tests
keystore/preview.jks                Öffentlicher Vorschau-Signaturschlüssel
```
