# Video Editor – Projektstatus

**Version:** 0.1.0 (Grundgerüst)
**Stand:** 07.12.2026
**Plattform:** Android 8.0+ (minSdk 26, targetSdk 35) · Kotlin 2.1 · Jetpack Compose (Material 3)

---

## 1. Ziel dieser Ausbaustufe

Ein stabiles, sauber geschichtetes Fundament für eine professionelle Videoschnitt-App auf dem
Smartphone, mit hochwertiger Oberfläche im Dark Mode. Umfangreiche Schnittfunktionen und die
eigentliche Medien-Engine sind **bewusst noch nicht** enthalten. Die Schnittstellen dafür
stehen aber schon fest.

## 2. Was funktioniert

| Bereich | Stand |
|---|---|
| **Startbildschirm** | Projektübersicht mit den letzten Projekten (adaptives Raster), Schnellaktionen „Neues Projekt“ / „Projekt öffnen“, Leerzustand, Kontextmenü (Öffnen, Einstellungen, Löschen mit Rückfrage) |
| **Neues Projekt** | Name, Seitenverhältnis (16:9, 9:16, 1:1, 4:5, 21:9), Auflösung (720p bis 4K), Bildrate (23,976 bis 60 fps), Live-Formatvorschau; im Querformat zweispaltig |
| **Projekte öffnen** | Projektbrowser mit Suche, Sortierung (geändert, Name, erstellt, Dauer) und Löschen; im Querformat zweispaltig |
| **Schnittoberfläche** | Layout im Stil von Resolve, getrennt für Hoch- und Querformat (siehe 4.) |
| **Vorschaufenster** | Bildfläche im Projektformat, eingepasst; zeigt den Clip an der Abspielposition (Platzhalter bis zur Video-Engine), Drittel-Raster sowie Action-/Title-Safe-Hilfslinien zuschaltbar |
| **Transport** | Timecode (HH:MM:SS:FF) und Gesamtdauer, Abspielen/Pause (simulierte Wiedergabe in Echtzeit), Einzelbild vor/zurück, Sprung an Anfang/Ende |
| **Timeline** | Zeitlineal mit adaptiven Marken (bis auf Einzelbilder), 4 Spuren (V2, V1, A1, A2), feststehender Playhead in der Mitte, Wischen = Scrubben, Pinch = Zoom, Tippen auf Lineal = Springen, Tippen auf Clip = Auswahl; Spurköpfe mit Stumm/Ausblenden und Sperren |
| **Werkzeugleiste** | 5 Kategorien (Schnitt, Audio, Text, Effekte, Farbe) mit 23 Werkzeugen; im Hochformat unten, im Querformat als Inspector-Seitenleiste |
| **Grundfunktionen** | Medien-Import (Video/Audio/Bild über den System-Dateidialog, echte Metadaten), Teilen am Playhead, Löschen, Undo/Redo (100 Schritte), verknüpfte Bild-/Tonclips |
| **Projekteinstellungen** | Name, Seitenverhältnis, Auflösung, Bildrate, Abtastrate, Kanäle, Projektinfos, Löschen; Rückfrage bei ungespeicherten Änderungen |
| **Speicherung** | Jede Änderung wird sofort und atomar als JSON gespeichert (`files/projects/*.vep.json`) |

Werkzeuge mit einem kleinen Punkt am Symbol sind Platzhalter. Beim Antippen erscheint ein Hinweis,
dass sie in einer späteren Version kommen.

## 3. Architektur

### 3.1 Module

```
app                     Einstieg: Application, MainActivity, Navigation, manuelle DI (AppContainer)
│
├── feature/projects    Startbildschirm + Projektbrowser
├── feature/newproject  Neues Projekt anlegen
├── feature/editor      Schnittoberfläche: Viewer, Transport, Timeline, Werkzeuge
├── feature/settings    Projekteinstellungen
│
├── core/designsystem   Theme (Farben, Typografie, Formen), wiederverwendbare Komponenten
├── core/data           ProjectRepository (Schnittstelle) + FileProjectRepository (JSON)
├── core/model          Reines Kotlin: Project, Timeline, Track, Clip, Formate, Timecode, TimelineOps
│
├── engine/api          Reines Kotlin: Engine-Schnittstellen (Playback, Audio, Probe, Export)
├── engine/android      Android-Implementierung der Engine (heute: Preview-Engine)
│
└── tools/screenshots   Screenshot-Tests aller Bildschirme (Paparazzi, ohne Gerät)
```

**Abhängigkeitsregeln**

- `core/model`, `core/data` und `engine/api` sind **reine JVM-Module ohne Android**. Sie sind dadurch
  schnell testbar und könnten später auch auf anderen Plattformen laufen.
- Feature-Module kennen nur `core/*` und `engine/api`, **nie** eine konkrete Engine-Implementierung.
- Nur `app` verdrahtet konkrete Klassen (`AppContainer`). Eine neue Engine wird an genau einer Stelle
  eingetauscht.
- Feature-Module kennen sich gegenseitig nicht; die Navigation liegt in `app`.
- Jeder Bildschirm besteht aus einem dünnen Wrapper (`HomeScreen`: ViewModel, Dialoge, Effekte)
  und einem **zustandslosen** Inhalt (`HomeContent`: nur Zustand + Callbacks). Die Inhalte sind
  dadurch ohne Gerät renderbar und testbar.

### 3.2 Datenfluss (UDF)

```
UI (Compose)  ──Aktion──▶  ViewModel  ──TimelineOps──▶  neuer Project-Stand
     ▲                        │
     │ StateFlow              ├──▶ Engine.load(project)          (Wiedergabe, Audio)
     └────────────────────────┴──▶ Repository.saveProject(...)  (sofort gespeichert)
```

- Das Datenmodell ist **unveränderlich**. Jede Bearbeitung erzeugt einen neuen `Project`-Stand.
  Dadurch ist Undo/Redo nur ein Stapel von `Timeline`-Ständen, und Engine-Threads können
  Projektstände ohne Sperren lesen.
- `TimelineOps` enthält alle Bearbeitungen als reine Funktionen und ist mit Unit-Tests abgedeckt.
- Alle Zeiten sind Mikrosekunden (`Long`). Bildraten sind Brüche (`24000/1001`), damit NTSC-Raten
  exakt bleiben.
- Die Abspielposition kommt ausschließlich aus `PlaybackEngine.state`. Viewer, Timecode und
  Timeline-Playhead lesen dieselbe Quelle.

### 3.3 Engine-Schnittstellen (`engine/api`)

| Schnittstelle | Aufgabe | Heute (`engine/android`) | Geplant |
|---|---|---|---|
| `PlaybackEngine` | Taktgeber, Play/Pause/Seek, Einzelbild, `attachRenderTarget()` | `SimulatedPlaybackEngine` (Echtzeit-Uhr ohne Dekodierung) | Media3 ExoPlayer / MediaCodec mit Composition, Ausgabe auf `Surface` |
| `AudioEngine` | Mischung, Pegel (`AudioMeter`), Master-Gain | `SilentAudioEngine` | Oboe/AAudio-Mixer, Pegelanzeige, Effekte pro Spur |
| `MediaProbe` | Metadaten beim Import | `AndroidMediaProbe` (**echt**: Dauer, Auflösung, Rotation, Tonspur) | Thumbnails, Wellenformen, Proxy-Erzeugung |
| `ExportEngine` | Rendern in eine Datei | `UnavailableExportEngine` | Media3 Transformer, H.264/HEVC, Fortschritt, Hintergrund-Export |
| `EditorEngine` | Fassade + `EngineCapabilities` | `PreviewEditorEngine` | gleiche Fassade, neue Implementierung |

Jede Schnittoberfläche bekommt über `EditorEngineFactory.create()` eine eigene Engine-Instanz.
Diese wird beim Verlassen (`ViewModel.onCleared`) freigegeben.

### 3.4 Oberfläche

- **Nur Dark Mode**, neutrale Graphit-Töne, ein blauer Akzent, roter Playhead, farbcodierte Clips
  (Video blau, Bild violett, Audio grün). Monospace-Ziffern für Timecodes.
- **Hochformat:** Kopfzeile → Viewer → Transport → Timeline → Werkzeugleiste (Daumenbereich).
- **Querformat:** Kopfzeile → [Viewer + Transport | Inspector-Seitenleiste] → Timeline über die
  volle Breite. Das entspricht der Edit-Page von DaVinci Resolve.
- Die Anordnung hängt von der tatsächlich verfügbaren Fläche ab (`BoxWithConstraints`), nicht nur
  von der Geräteausrichtung. Das funktioniert dadurch auch im Split-Screen und auf Tablets.
- Bei Drehung wird die Activity nicht neu erstellt (`configChanges`). Wiedergabe und Zustand bleiben
  erhalten.
- Edge-to-Edge mit korrekten System-Insets.

### 3.5 Technische Eckdaten

| | |
|---|---|
| Build | Gradle 8.14.3, AGP 8.10.1, Version-Catalog (`gradle/libs.versions.toml`) |
| UI | Compose BOM 2025.05.00, Material 3, Navigation Compose 2.9 (typsichere Routen) |
| Nebenläufigkeit | Kotlin Coroutines/Flow, `StateFlow` pro ViewModel |
| Persistenz | kotlinx.serialization (JSON), atomares Schreiben, Schreiben nicht abbrechbar |
| DI | Manuell (`AppContainer`); Umstieg auf Hilt jederzeit möglich |
| Tests | JUnit 4: `TimelineOpsTest`, `FormatAndTimecodeTest`, `FileProjectRepositoryTest`; Paparazzi: 11 Screenshots (Start, Browser, Neues Projekt, Editor hoch/quer, Einstellungen) |
| Release-Build | R8 + Ressourcen-Shrinking |

## 4. Build & Installation

Jeder Push auf `main` startet den GitHub-Actions-Workflow `.github/workflows/android.yml`:

1. Unit-Tests (`core/model`, `core/data`)
2. `assembleDebug` und `assembleRelease`
3. Screenshots aller Bildschirme mit Paparazzi (`Screenshots-<Nummer>.zip`)
4. Upload als Workflow-Artefakt **und** als Vorab-Release `build-<Nummer>` unter
   *Releases* im Repository

**Installieren:** Auf dem Handy die Datei `VideoEditor-<Nummer>.apk` aus dem neuesten Release laden
und öffnen. Dafür muss die Installation aus unbekannten Quellen erlaubt sein. Die `-debug`-Variante
ist eine separate App (`.debug`) für die Entwicklung.

**Lokal bauen:** `./gradlew assembleRelease` (JDK 17, Android SDK 35).

**Signatur:** Release-Builds werden mit dem öffentlichen Vorschau-Schlüssel `keystore/preview.jks`
signiert. So lassen sich neue CI-Builds über alte installieren. Dieser Schlüssel ist **nicht geheim**
und vor einer Veröffentlichung im Play Store durch einen privaten Schlüssel aus GitHub Secrets zu
ersetzen.

## 5. Bekannte Einschränkungen

- Keine Bild- oder Tonausgabe: Die Wiedergabe bewegt nur den Playhead. Der Viewer zeigt den aktiven
  Clip als Platzhalter.
- Clips lassen sich nicht verschieben oder trimmen. Importe werden hinten angehängt (Video → V1 + A1,
  Audio → A2).
- Export ist noch nicht vorhanden (Hinweis beim Antippen).
- Texte sind direkt im Code auf Deutsch, noch nicht in `strings.xml`.
- Feste Spuranzahl (4). Kein vertikales Scrollen der Timeline.
- Keine Instrumentierungstests auf Geräten. Die UI ist über Screenshots abgedeckt, Interaktionen
  noch nicht.

## 6. Nächste Schritte (Vorschlag)

1. **Video-Engine:** Media3 (`ExoPlayer` + `Composition`) hinter `PlaybackEngine`, Ausgabe über
   `RenderTarget`/`Surface` im Viewer, Thumbnails in Clips.
2. **Timeline-Bearbeitung:** Clips verschieben und trimmen (Griffe), Snapping, Ripple-Delete,
   Mehrfachauswahl, Spuren hinzufügen/entfernen, vertikales Scrollen.
3. **Audio-Engine:** Wellenformen, Pegelanzeige, Lautstärke pro Clip/Spur, Ein-/Ausblenden.
4. **Export:** Media3 Transformer mit Fortschrittsanzeige und Foreground-Service.
5. **Qualität:** Strings auslagern (i18n), Compose-UI-Tests, Baseline-Profile, Crash-Reporting.
6. **Signatur:** Release-Schlüssel als GitHub Secret und Umstellung des Workflows.

## 7. Verzeichnisübersicht

```
.github/workflows/android.yml       CI: Tests, APKs, Vorab-Release
app/                                Application, MainActivity, Navigation, Ressourcen, Icon
core/model/                         Datenmodell, TimelineOps, Timecode (+ Tests)
core/data/                          ProjectRepository, FileProjectRepository (+ Tests)
core/designsystem/                  VideoEditorTheme, VeColors, Komponenten, Formatierung
engine/api/                         Engine-Schnittstellen
engine/android/                     PreviewEditorEngine, SimulatedPlaybackEngine, AndroidMediaProbe
feature/projects/                   HomeScreen, ProjectBrowserScreen
feature/newproject/                 NewProjectScreen
feature/editor/                     EditorScreen, PreviewPane, TimelinePane, ToolPanel, EditorTools
feature/settings/                   ProjectSettingsScreen
tools/screenshots/                  Paparazzi-Screenshot-Tests mit Beispielprojekten
keystore/preview.jks                Öffentlicher Vorschau-Signaturschlüssel
```
